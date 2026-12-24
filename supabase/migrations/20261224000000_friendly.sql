-- Friendly control plane. Apply with the Supabase dashboard SQL editor or `supabase db push`.
-- This migration contains no credentials and does not configure a data-plane relay.
create extension if not exists pgcrypto with schema extensions;

create table if not exists public.friendly_profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text not null default '',
    created_at timestamptz not null default now()
);

create table if not exists public.friendly_devices (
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

create table if not exists public.friendly_pairing_sessions (
    id uuid primary key default gen_random_uuid(),
    provider_id uuid not null references auth.users(id) on delete cascade,
    receiver_id uuid references auth.users(id) on delete cascade,
    provider_device_id uuid references public.friendly_devices(id) on delete set null,
    receiver_device_id uuid references public.friendly_devices(id) on delete set null,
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

create table if not exists public.friendly_connection_sessions (
    id uuid primary key default gen_random_uuid(),
    pairing_session_id uuid not null unique references public.friendly_pairing_sessions(id) on delete cascade,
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

create table if not exists public.friendly_usage_events (
    id bigint generated always as identity primary key,
    connection_session_id uuid not null references public.friendly_connection_sessions(id) on delete cascade,
    sampled_at bigint not null,
    rx_bytes bigint not null check (rx_bytes >= 0),
    tx_bytes bigint not null check (tx_bytes >= 0)
);

create index if not exists friendly_devices_owner_idx on public.friendly_devices(owner_id);
create index if not exists friendly_pairing_provider_idx on public.friendly_pairing_sessions(provider_id, created_at desc);
create index if not exists friendly_pairing_receiver_idx on public.friendly_pairing_sessions(receiver_id, created_at desc);
create index if not exists friendly_connection_provider_idx on public.friendly_connection_sessions(provider_id, started_at desc);
create index if not exists friendly_connection_receiver_idx on public.friendly_connection_sessions(receiver_id, started_at desc);
create index if not exists friendly_usage_session_idx on public.friendly_usage_events(connection_session_id, sampled_at);

alter table public.friendly_profiles enable row level security;
alter table public.friendly_devices enable row level security;
alter table public.friendly_pairing_sessions enable row level security;
alter table public.friendly_connection_sessions enable row level security;
alter table public.friendly_usage_events enable row level security;

-- Profiles are private to their owner.
drop policy if exists "friendly_profiles_select_own" on public.friendly_profiles;
create policy "friendly_profiles_select_own" on public.friendly_profiles for select to authenticated using (id = auth.uid());
drop policy if exists "friendly_profiles_insert_own" on public.friendly_profiles;
create policy "friendly_profiles_insert_own" on public.friendly_profiles for insert to authenticated with check (id = auth.uid());
drop policy if exists "friendly_profiles_update_own" on public.friendly_profiles;
create policy "friendly_profiles_update_own" on public.friendly_profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- A device owner can administer their row. Paired participants can read the other device.
-- Writes are performed by the security-definer RPCs below; column grants limit ordinary updates.
drop policy if exists "friendly_devices_select_owner_or_pair" on public.friendly_devices;
create policy "friendly_devices_select_owner_or_pair" on public.friendly_devices for select to authenticated using (
    owner_id = auth.uid() or exists (
        select 1 from public.friendly_pairing_sessions ps
        where ps.status = 'APPROVED' and ps.revoked_at is null
          and ((ps.provider_id = auth.uid() and ps.receiver_id = friendly_devices.owner_id)
            or (ps.receiver_id = auth.uid() and ps.provider_id = friendly_devices.owner_id))
    )
);
drop policy if exists "friendly_devices_update_owner" on public.friendly_devices;
create policy "friendly_devices_update_owner" on public.friendly_devices for update to authenticated
    using (owner_id = auth.uid()) with check (owner_id = auth.uid());

-- Only participants can read a pairing row. All transitions go through RPCs.
drop policy if exists "friendly_pairing_select_participant" on public.friendly_pairing_sessions;
create policy "friendly_pairing_select_participant" on public.friendly_pairing_sessions for select to authenticated using (
    provider_id = auth.uid() or receiver_id = auth.uid()
);

drop policy if exists "friendly_connection_select_participant" on public.friendly_connection_sessions;
create policy "friendly_connection_select_participant" on public.friendly_connection_sessions for select to authenticated using (
    provider_id = auth.uid() or receiver_id = auth.uid()
);
drop policy if exists "friendly_usage_select_participant" on public.friendly_usage_events;
create policy "friendly_usage_select_participant" on public.friendly_usage_events for select to authenticated using (
    exists (select 1 from public.friendly_connection_sessions cs
            where cs.id = friendly_usage_events.connection_session_id
              and (cs.provider_id = auth.uid() or cs.receiver_id = auth.uid()))
);

create or replace function public.friendly_handle_new_user()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
    insert into public.friendly_profiles(id, display_name)
    values (new.id, coalesce(new.raw_user_meta_data ->> 'display_name', ''))
    on conflict (id) do nothing;
    return new;
end;
$$;
drop trigger if exists friendly_on_auth_user_created on auth.users;
create trigger friendly_on_auth_user_created after insert on auth.users
    for each row execute function public.friendly_handle_new_user();

create or replace function public.friendly_register_device(
    p_device_id uuid, p_public_key text, p_name text
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
    v_device public.friendly_devices%rowtype;
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    if p_public_key !~ '^[A-Za-z0-9+/]{43}=$' then raise exception 'Invalid device public key'; end if;
    if char_length(trim(p_name)) not between 1 and 80 then raise exception 'Invalid device name'; end if;
    insert into public.friendly_devices(id, owner_id, name, public_key, last_seen_at, online)
    values (p_device_id, auth.uid(), trim(p_name), p_public_key,
            floor(extract(epoch from clock_timestamp()) * 1000)::bigint, true)
    on conflict (id) do update set
        name = excluded.name, last_seen_at = excluded.last_seen_at, online = true
        where public.friendly_devices.owner_id = auth.uid() and public.friendly_devices.public_key = excluded.public_key;
    if not found then raise exception 'Device identity does not belong to this account'; end if;
    select * into v_device from public.friendly_devices where id = p_device_id;
    return jsonb_build_object('device', to_jsonb(v_device));
end;
$$;

create or replace function public.friendly_create_pairing_session(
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
    select id into v_device_id from public.friendly_devices
    where owner_id = auth.uid() and public_key = p_provider_public_key and revoked_at is null;
    if v_device_id is null then raise exception 'Register the provider device first'; end if;
    v_expires := floor(extract(epoch from clock_timestamp()) * 1000)::bigint + 10 * 60 * 1000;
    -- The address is only an inner tunnel address; it is not a public endpoint or credential.
    v_address := '10.77.' || (2 + floor(random() * 253))::int || '.' || (2 + floor(random() * 253))::int || '/32';
    v_config := p_gateway_config || jsonb_build_object('receiver_address', v_address);
    insert into public.friendly_pairing_sessions(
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
    ) from public.friendly_pairing_sessions where id = v_id);
end;
$$;

create or replace function public.friendly_join_pairing_session(
    p_session_id uuid, p_code text, p_receiver_public_key text
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
    v_session public.friendly_pairing_sessions%rowtype;
    v_device_id uuid;
begin
    if auth.uid() is null then raise exception 'Authentication required'; end if;
    select * into v_session from public.friendly_pairing_sessions where id = p_session_id for update;
    if v_session.id is null or v_session.expires_at <= floor(extract(epoch from clock_timestamp()) * 1000)::bigint then
        raise exception 'Pairing session expired';
    end if;
    if v_session.status <> 'WAITING' or v_session.receiver_id is not null then raise exception 'Pairing session is not available'; end if;
    if v_session.code_hash <> encode(digest(p_session_id::text || ':' || p_code, 'sha256'), 'hex') then
        raise exception 'Pairing code is incorrect';
    end if;
    if p_receiver_public_key !~ '^[A-Za-z0-9+/]{43}=$' then raise exception 'Invalid receiver public key'; end if;
    select id into v_device_id from public.friendly_devices
    where owner_id = auth.uid() and public_key = p_receiver_public_key and revoked_at is null;
    if v_device_id is null then raise exception 'Register the receiver device first'; end if;
    update public.friendly_pairing_sessions set receiver_id = auth.uid(), receiver_device_id = v_device_id,
        receiver_public_key = p_receiver_public_key, status = 'PENDING_APPROVAL'
    where id = p_session_id;
    return (select jsonb_build_object(
        'id', id, 'provider_id', provider_id, 'receiver_id', receiver_id, 'status', status,
        'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address
    ) from public.friendly_pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.friendly_approve_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_session public.friendly_pairing_sessions%rowtype;
begin
    select * into v_session from public.friendly_pairing_sessions where id = p_session_id for update;
    if v_session.provider_id is distinct from auth.uid() then raise exception 'Only the provider can approve'; end if;
    if v_session.status <> 'PENDING_APPROVAL' or v_session.receiver_id is null or v_session.gateway_config is null then
        raise exception 'Pairing is not ready for approval';
    end if;
    if v_session.expires_at <= floor(extract(epoch from clock_timestamp()) * 1000)::bigint then
        update public.friendly_pairing_sessions set status = 'EXPIRED' where id = p_session_id;
        raise exception 'Pairing session expired';
    end if;
    update public.friendly_pairing_sessions set status = 'APPROVED', approved_at = clock_timestamp() where id = p_session_id;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.friendly_pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.friendly_reject_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.friendly_pairing_sessions where id = p_session_id and provider_id = auth.uid() and status = 'PENDING_APPROVAL') then
        raise exception 'Only the provider can reject a pending pairing';
    end if;
    update public.friendly_pairing_sessions set status = 'REJECTED', revoked_at = clock_timestamp() where id = p_session_id;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.friendly_pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.friendly_revoke_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.friendly_pairing_sessions where id = p_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid())) then
        raise exception 'Pairing session not found';
    end if;
    update public.friendly_pairing_sessions set status = 'REVOKED', revoked_at = clock_timestamp() where id = p_session_id;
    update public.friendly_connection_sessions set ended_at = floor(extract(epoch from clock_timestamp()) * 1000)::bigint,
        duration_seconds = greatest(0, floor(extract(epoch from clock_timestamp()) * 1000)::bigint - started_at) / 1000
    where pairing_session_id = p_session_id and ended_at is null;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.friendly_pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.friendly_get_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.friendly_pairing_sessions where id = p_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid())) then
        raise exception 'Pairing session not found';
    end if;
    return (select jsonb_build_object('id', id, 'provider_id', provider_id, 'receiver_id', receiver_id,
        'status', status, 'expires_at', expires_at, 'gateway_config', gateway_config, 'receiver_address', receiver_address)
        from public.friendly_pairing_sessions where id = p_session_id);
end;
$$;

create or replace function public.friendly_revoke_device(p_device_id uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.friendly_devices where id = p_device_id and owner_id = auth.uid()) then
        raise exception 'Device not found';
    end if;
    update public.friendly_devices set revoked_at = clock_timestamp(), online = false where id = p_device_id;
    update public.friendly_pairing_sessions set status = 'REVOKED', revoked_at = clock_timestamp()
    where (provider_device_id = p_device_id or receiver_device_id = p_device_id) and status in ('WAITING','PENDING_APPROVAL','APPROVED');
end;
$$;

create or replace function public.friendly_remove_device(p_device_id uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    perform public.friendly_revoke_device(p_device_id);
    delete from public.friendly_devices where id = p_device_id and owner_id = auth.uid();
end;
$$;

create or replace function public.friendly_start_connection_session(p_pairing_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_pair public.friendly_pairing_sessions%rowtype; v_id uuid := gen_random_uuid(); v_now bigint;
begin
    select * into v_pair from public.friendly_pairing_sessions where id = p_pairing_session_id;
    if v_pair.id is null or v_pair.status <> 'APPROVED' or v_pair.receiver_id is null
       or (v_pair.provider_id <> auth.uid() and v_pair.receiver_id <> auth.uid()) then
        raise exception 'An approved pairing is required';
    end if;
    if exists (select 1 from public.friendly_connection_sessions where pairing_session_id = p_pairing_session_id and ended_at is null) then
        raise exception 'A connection session is already active';
    end if;
    v_now := floor(extract(epoch from clock_timestamp()) * 1000)::bigint;
    insert into public.friendly_connection_sessions(id, pairing_session_id, provider_id, receiver_id, started_at)
    values (v_id, p_pairing_session_id, v_pair.provider_id, v_pair.receiver_id, v_now);
    return (select to_jsonb(cs) from public.friendly_connection_sessions cs where id = v_id);
end;
$$;

create or replace function public.friendly_finish_connection_session(
    p_connection_session_id uuid, p_rx_bytes bigint, p_tx_bytes bigint, p_duration_seconds bigint,
    p_method text, p_failure_count integer, p_reconnection_count integer, p_failure_message text default null
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.friendly_connection_sessions where id = p_connection_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid()) and ended_at is null) then
        raise exception 'Active connection session not found';
    end if;
    if p_rx_bytes < 0 or p_tx_bytes < 0 or p_duration_seconds < 0 or p_failure_count < 0 or p_reconnection_count < 0 then
        raise exception 'Usage values cannot be negative';
    end if;
    update public.friendly_connection_sessions set ended_at = floor(extract(epoch from clock_timestamp()) * 1000)::bigint,
        duration_seconds = p_duration_seconds, rx_bytes = p_rx_bytes, tx_bytes = p_tx_bytes,
        method = p_method, failure_count = p_failure_count, reconnection_count = p_reconnection_count,
        failure_message = p_failure_message
    where id = p_connection_session_id;
    return (select to_jsonb(cs) from public.friendly_connection_sessions cs where id = p_connection_session_id);
end;
$$;

-- Do not grant broad table writes to clients. RPCs enforce ownership and state transitions.
revoke all on public.friendly_profiles, public.friendly_devices, public.friendly_pairing_sessions, public.friendly_connection_sessions, public.friendly_usage_events from anon, authenticated;
grant select on public.friendly_profiles, public.friendly_devices, public.friendly_pairing_sessions, public.friendly_connection_sessions, public.friendly_usage_events to authenticated;
grant update (name, last_seen_at, online, total_rx_bytes, total_tx_bytes) on public.friendly_devices to authenticated;

revoke all on function public.friendly_handle_new_user() from public, anon;
revoke all on function public.friendly_register_device(uuid,text,text) from public, anon;
revoke all on function public.friendly_create_pairing_session(text,text,jsonb) from public, anon;
revoke all on function public.friendly_join_pairing_session(uuid,text,text) from public, anon;
revoke all on function public.friendly_approve_pairing_session(uuid) from public, anon;
revoke all on function public.friendly_reject_pairing_session(uuid) from public, anon;
revoke all on function public.friendly_revoke_pairing_session(uuid) from public, anon;
revoke all on function public.friendly_get_pairing_session(uuid) from public, anon;
revoke all on function public.friendly_revoke_device(uuid) from public, anon;
revoke all on function public.friendly_remove_device(uuid) from public, anon;
revoke all on function public.friendly_start_connection_session(uuid) from public, anon;
revoke all on function public.friendly_finish_connection_session(uuid,bigint,bigint,bigint,text,integer,integer,text) from public, anon;
grant execute on function public.friendly_register_device(uuid,text,text) to authenticated;
grant execute on function public.friendly_create_pairing_session(text,text,jsonb) to authenticated;
grant execute on function public.friendly_join_pairing_session(uuid,text,text) to authenticated;
grant execute on function public.friendly_approve_pairing_session(uuid) to authenticated;
grant execute on function public.friendly_reject_pairing_session(uuid) to authenticated;
grant execute on function public.friendly_revoke_pairing_session(uuid) to authenticated;
grant execute on function public.friendly_get_pairing_session(uuid) to authenticated;
grant execute on function public.friendly_revoke_device(uuid) to authenticated;
grant execute on function public.friendly_remove_device(uuid) to authenticated;
grant execute on function public.friendly_start_connection_session(uuid) to authenticated;
grant execute on function public.friendly_finish_connection_session(uuid,bigint,bigint,bigint,text,integer,integer,text) to authenticated;
