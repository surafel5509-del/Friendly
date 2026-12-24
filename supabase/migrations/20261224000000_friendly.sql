-- Friendly control plane. Apply with the Supabase dashboard SQL editor or `supabase db push`.
-- This migration contains no credentials and does not configure a data-plane relay.
create extension if not exists pgcrypto with schema extensions;

create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text not null default '',
    created_at timestamptz not null default now()
);

create table if not exists public.devices (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    name text not null check (char_length(name) between 1 and 80),
    public_key text not null unique,
    last_seen_at bigint,
    online boolean not null default false,
    revoked_at timestamptz,
    total_rx_bytes bigint not null default 0 check (total_rx_bytes >= 0),
    total_tx_bytes bigint not null default 0 check (total_tx_bytes >= 0),
    created_at timestamptz not null default now()
);

create table if not exists public.pairing_sessions (
    id uuid primary key default gen_random_uuid(),
    provider_id uuid not null references auth.users(id) on delete cascade,
    receiver_id uuid references auth.users(id) on delete cascade,
    provider_device_id uuid references public.devices(id) on delete set null,
    receiver_device_id uuid references public.devices(id) on delete set null,
    code_hash text not null,
    status text not null default 'WAITING' check (status in ('WAITING','PENDING_APPROVAL','APPROVED','REJECTED','EXPIRED','REVOKED')),
    provider_public_key text not null,
    receiver_public_key text,
    gateway_config jsonb,
    receiver_address text,
    expires_at bigint not null,
    created_at timestamptz not null default now(),
    approved_at timestamptz,
    revoked_at timestamptz
);

create table if not exists public.connection_sessions (
    id uuid primary key default gen_random_uuid(),
    pairing_session_id uuid not null unique references public.pairing_sessions(id) on delete cascade,
    provider_id uuid not null references auth.users(id) on delete cascade,
    receiver_id uuid not null references auth.users(id) on delete cascade,
    started_at bigint not null,
    ended_at bigint,
    duration_seconds bigint not null default 0 check (duration_seconds >= 0),
    rx_bytes bigint not null default 0 check (rx_bytes >= 0),
    tx_bytes bigint not null default 0 check (tx_bytes >= 0),
    method text not null default 'UNKNOWN' check (method in ('UNKNOWN','DIRECT','RELAY')),
    failure_count integer not null default 0 check (failure_count >= 0),
    reconnection_count integer not null default 0 check (reconnection_count >= 0),
    failure_message text
);

create table if not exists public.usage_events (
    id bigint generated always as identity primary key,
    connection_session_id uuid not null references public.connection_sessions(id) on delete cascade,
    sampled_at bigint not null,
    rx_bytes bigint not null check (rx_bytes >= 0),
    tx_bytes bigint not null check (tx_bytes >= 0)
);

create index if not exists devices_owner_idx on public.devices(owner_id);
create index if not exists pairing_provider_idx on public.pairing_sessions(provider_id, created_at desc);
create index if not exists pairing_receiver_idx on public.pairing_sessions(receiver_id, created_at desc);
create index if not exists connection_provider_idx on public.connection_sessions(provider_id, started_at desc);
create index if not exists connection_receiver_idx on public.connection_sessions(receiver_id, started_at desc);
create index if not exists usage_session_idx on public.usage_events(connection_session_id, sampled_at);

alter table public.profiles enable row level security;
alter table public.devices enable row level security;
alter table public.pairing_sessions enable row level security;
alter table public.connection_sessions enable row level security;
alter table public.usage_events enable row level security;

-- Profiles are private to their owner.
drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own" on public.profiles for select to authenticated using (id = auth.uid());
drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own" on public.profiles for insert to authenticated with check (id = auth.uid());
drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own" on public.profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- A device owner can administer their row. Paired participants can read the other device.
-- Writes are performed by the security-definer RPCs below; column grants limit ordinary updates.
drop policy if exists "devices_select_owner_or_pair" on public.devices;
create policy "devices_select_owner_or_pair" on public.devices for select to authenticated using (
    owner_id = auth.uid() or exists (
        select 1 from public.pairing_sessions ps
        where ps.status = 'APPROVED' and ps.revoked_at is null
          and ((ps.provider_id = auth.uid() and ps.receiver_id = devices.owner_id)
            or (ps.receiver_id = auth.uid() and ps.provider_id = devices.owner_id))
    )
);
drop policy if exists "devices_update_owner" on public.devices;
create policy "devices_update_owner" on public.devices for update to authenticated
    using (owner_id = auth.uid()) with check (owner_id = auth.uid());

-- Only participants can read a pairing row. All transitions go through RPCs.
drop policy if exists "pairing_select_participant" on public.pairing_sessions;
create policy "pairing_select_participant" on public.pairing_sessions for select to authenticated using (
    provider_id = auth.uid() or receiver_id = auth.uid()
);

drop policy if exists "connection_select_participant" on public.connection_sessions;
create policy "connection_select_participant" on public.connection_sessions for select to authenticated using (
    provider_id = auth.uid() or receiver_id = auth.uid()
);
drop policy if exists "usage_select_participant" on public.usage_events;
create policy "usage_select_participant" on public.usage_events for select to authenticated using (
    exists (select 1 from public.connection_sessions cs
            where cs.id = usage_events.connection_session_id
              and (cs.provider_id = auth.uid() or cs.receiver_id = auth.uid()))
);

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
    insert into public.profiles(id, display_name)
    values (new.id, coalesce(new.raw_user_meta_data ->> 'display_name', ''))
    on conflict (id) do nothing;
    return new;
end;
$$;
drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created after insert on auth.users
    for each row execute function public.handle_new_user();

create or replace function public.register_device(
    p_device_id uuid, p_public_key text, p_name text
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
    v_device public.devices%rowtype;
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    if p_public_key !~ '^[A-Za-z0-9+/]{43}=$' then raise exception 'Invalid device public key'; end if;
    if char_length(trim(p_name)) not between 1 and 80 then raise exception 'Invalid device name'; end if;
    insert into public.devices(id, owner_id, name, public_key, last_seen_at, online)
    values (p_device_id, auth.uid(), trim(p_name), p_public_key,
            floor(extract(epoch from clock_timestamp()) * 1000)::bigint, true)
    on conflict (id) do update set
        name = excluded.name, last_seen_at = excluded.last_seen_at, online = true
        where public.devices.owner_id = auth.uid() and public.devices.public_key = excluded.public_key;
    if not found then raise exception 'Device identity does not belong to this account'; end if;
    select * into v_device from public.devices where id = p_device_id;
    return jsonb_build_object('device', to_jsonb(v_device));
end;
$$;

create or replace function public.create_pairing_session(
    p_code text, p_provider_public_key text, p_gateway_config jsonb
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
    v_id uuid := gen_random_uuid();
    v_device_id uuid;
    v_expires bigint;
    v_address text;
    v_config jsonb;
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    if p_code !~ '^[23456789ABCDEFGHJKMNPQRSTVWXYZ]{20,64}$' then raise exception 'Invalid pairing code'; end if;
    if p_gateway_config is null or not (p_gateway_config ? 'public_key') or not (p_gateway_config ? 'endpoint_host')
       or not (p_gateway_config ? 'endpoint_port') then
        raise exception 'A verified gateway configuration is required';
    end if;
    if (p_gateway_config ->> 'endpoint_port')::int not between 1 and 65535 then raise exception 'Invalid gateway port'; end if;
    if (p_gateway_config ->> 'mtu')::int not between 576 and 65535 then raise exception 'Invalid MTU'; end if;
    select id into v_device_id from public.devices
    where owner_id = auth.uid() and public_key = p_provider_public_key and revoked_at is null;
    if v_device_id is null then raise exception 'Register the provider device first'; end if;
    v_expires := floor(extract(epoch from clock_timestamp()) * 1000)::bigint + 10 * 60 * 1000;
    -- The address is only an inner tunnel address; it is not a public endpoint or credential.
    v_address := '10.77.' || (2 + floor(random() * 253))::int || '.' || (2 + floor(random() * 253))::int || '/32';
    v_config := p_gateway_config || jsonb_build_object('receiver_address', v_address);
    insert into public.pairing_sessions(
        id, provider_id, provider_device_id, code_hash, provider_public_key,
        gateway_config, receiver_address, expires_at
    ) values (
        v_id, auth.uid(), v_device_id,
        encode(digest(v_id::text || ':' || p_code, 'sha256'), 'hex'),
        p_provider_public_key, v_config, v_address, v_expires
    );
    return (select jsonb_build_object(
        'id', id, 'provider_id', provider_id, 'receiver_id', receiver_id, 'status', status,
        'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address
    ) from public.pairing_sessions where id = v_id);
end;
$$;

create or replace function public.join_pairing_session(
    p_session_id uuid, p_code text, p_receiver_public_key text
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
    v_session public.pairing_sessions%rowtype;
    v_device_id uuid;
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    select * into v_session from public.pairing_sessions where id = p_session_id for update;
    if v_session.id is null or v_session.expires_at <= floor(extract(epoch from clock_timestamp()) * 1000)::bigint then
        raise exception 'Pairing session expired';
    end if;
    if v_session.status <> 'WAITING' or v_session.receiver_id is not null then raise exception 'Pairing session is not available'; end if;
    if v_session.code_hash <> encode(digest(p_session_id::text || ':' || p_code, 'sha256'), 'hex') then
        raise exception 'Pairing code is incorrect';
    end if;
    if p_receiver_public_key !~ '^[A-Za-z0-9+/]{43}=$' then raise exception 'Invalid receiver public key'; end if;
    select id into v_device_id from public.devices
    where owner_id = auth.uid() and public_key = p_receiver_public_key and revoked_at is null;
    if v_device_id is null then raise exception 'Register the receiver device first'; end if;
    update public.pairing_sessions set receiver_id = auth.uid(), receiver_device_id = v_device_id,
        receiver_public_key = p_receiver_public_key, status = 'PENDING_APPROVAL'
    where id = p_session_id;
    return (select jsonb_build_object(
        'id', id, 'provider_id', provider_id, 'receiver_id', receiver_id, 'status', status,
        'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address
    ) from public.pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.approve_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_session public.pairing_sessions%rowtype;
begin
    select * into v_session from public.pairing_sessions where id = p_session_id for update;
    if v_session.provider_id is distinct from auth.uid() then raise exception 'Only the provider can approve'; end if;
    if v_session.status <> 'PENDING_APPROVAL' or v_session.receiver_id is null or v_session.gateway_config is null then
        raise exception 'Pairing is not ready for approval';
    end if;
    if v_session.expires_at <= floor(extract(epoch from clock_timestamp()) * 1000)::bigint then
        update public.pairing_sessions set status = 'EXPIRED' where id = p_session_id;
        raise exception 'Pairing session expired';
    end if;
    update public.pairing_sessions set status = 'APPROVED', approved_at = clock_timestamp() where id = p_session_id;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.reject_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.pairing_sessions where id = p_session_id and provider_id = auth.uid() and status = 'PENDING_APPROVAL') then
        raise exception 'Only the provider can reject a pending pairing';
    end if;
    update public.pairing_sessions set status = 'REJECTED', revoked_at = clock_timestamp() where id = p_session_id;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.revoke_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.pairing_sessions where id = p_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid())) then
        raise exception 'Pairing session not found';
    end if;
    update public.pairing_sessions set status = 'REVOKED', revoked_at = clock_timestamp() where id = p_session_id;
    update public.connection_sessions set ended_at = floor(extract(epoch from clock_timestamp()) * 1000)::bigint,
        duration_seconds = greatest(0, floor(extract(epoch from clock_timestamp()) * 1000)::bigint - started_at) / 1000
    where pairing_session_id = p_session_id and ended_at is null;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.get_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.pairing_sessions where id = p_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid())) then
        raise exception 'Pairing session not found';
    end if;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.revoke_device(p_device_id uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.devices where id = p_device_id and owner_id = auth.uid()) then
        raise exception 'Device not found';
    end if;
    update public.devices set revoked_at = clock_timestamp(), online = false where id = p_device_id;
    update public.pairing_sessions set status = 'REVOKED', revoked_at = clock_timestamp()
    where (provider_device_id = p_device_id or receiver_device_id = p_device_id) and status in ('WAITING','PENDING_APPROVAL','APPROVED');
end;
$$;

create or replace function public.remove_device(p_device_id uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    perform public.revoke_device(p_device_id);
    delete from public.devices where id = p_device_id and owner_id = auth.uid();
end;
$$;

create or replace function public.start_connection_session(p_pairing_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_pair public.pairing_sessions%rowtype; v_id uuid := gen_random_uuid(); v_now bigint;
begin
    select * into v_pair from public.pairing_sessions where id = p_pairing_session_id;
    if v_pair.id is null or v_pair.status <> 'APPROVED' or v_pair.receiver_id is null
       or (v_pair.provider_id <> auth.uid() and v_pair.receiver_id <> auth.uid()) then
        raise exception 'An approved pairing is required';
    end if;
    if exists (select 1 from public.connection_sessions where pairing_session_id = p_pairing_session_id and ended_at is null) then
        raise exception 'A connection session is already active';
    end if;
    v_now := floor(extract(epoch from clock_timestamp()) * 1000)::bigint;
    insert into public.connection_sessions(id, pairing_session_id, provider_id, receiver_id, started_at)
    values (v_id, p_pairing_session_id, v_pair.provider_id, v_pair.receiver_id, v_now);
    return (select to_jsonb(cs) from public.connection_sessions cs where id = v_id);
end;
$$;

create or replace function public.finish_connection_session(
    p_connection_session_id uuid, p_rx_bytes bigint, p_tx_bytes bigint, p_duration_seconds bigint,
    p_method text, p_failure_count integer, p_reconnection_count integer, p_failure_message text default null
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.connection_sessions where id = p_connection_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid()) and ended_at is null) then
        raise exception 'Active connection session not found';
    end if;
    if p_rx_bytes < 0 or p_tx_bytes < 0 or p_duration_seconds < 0 or p_failure_count < 0 or p_reconnection_count < 0 then
        raise exception 'Usage values cannot be negative';
    end if;
    update public.connection_sessions set ended_at = floor(extract(epoch from clock_timestamp()) * 1000)::bigint,
        duration_seconds = p_duration_seconds, rx_bytes = p_rx_bytes, tx_bytes = p_tx_bytes,
        method = p_method, failure_count = p_failure_count, reconnection_count = p_reconnection_count,
        failure_message = p_failure_message
    where id = p_connection_session_id;
    return (select to_jsonb(cs) from public.connection_sessions cs where id = p_connection_session_id);
end;
$$;

-- Do not grant broad table writes to clients. RPCs enforce ownership and state transitions.
revoke all on public.profiles, public.devices, public.pairing_sessions, public.connection_sessions, public.usage_events from anon;
grant select on public.profiles, public.devices, public.pairing_sessions, public.connection_sessions, public.usage_events to authenticated;
revoke update, insert, delete on public.devices, public.pairing_sessions, public.connection_sessions, public.usage_events from authenticated;
grant update (name, last_seen_at, online, total_rx_bytes, total_tx_bytes) on public.devices to authenticated;

revoke all on function public.handle_new_user() from public, anon;
revoke all on function public.register_device(uuid,text,text) from public, anon;
revoke all on function public.create_pairing_session(text,text,jsonb) from public, anon;
revoke all on function public.join_pairing_session(uuid,text,text) from public, anon;
revoke all on function public.approve_pairing_session(uuid) from public, anon;
revoke all on function public.reject_pairing_session(uuid) from public, anon;
revoke all on function public.revoke_pairing_session(uuid) from public, anon;
revoke all on function public.get_pairing_session(uuid) from public, anon;
revoke all on function public.revoke_device(uuid) from public, anon;
revoke all on function public.remove_device(uuid) from public, anon;
revoke all on function public.start_connection_session(uuid) from public, anon;
revoke all on function public.finish_connection_session(uuid,bigint,bigint,bigint,text,integer,integer,text) from public, anon;
grant execute on function public.register_device(uuid,text,text) to authenticated;
grant execute on function public.create_pairing_session(text,text,jsonb) to authenticated;
grant execute on function public.join_pairing_session(uuid,text,text) to authenticated;
grant execute on function public.approve_pairing_session(uuid) to authenticated;
grant execute on function public.reject_pairing_session(uuid) to authenticated;
grant execute on function public.revoke_pairing_session(uuid) to authenticated;
grant execute on function public.get_pairing_session(uuid) to authenticated;
grant execute on function public.revoke_device(uuid) to authenticated;
grant execute on function public.remove_device(uuid) to authenticated;
grant execute on function public.start_connection_session(uuid) to authenticated;
grant execute on function public.finish_connection_session(uuid,bigint,bigint,bigint,text,integer,integer,text) to authenticated;
