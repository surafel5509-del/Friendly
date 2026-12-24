-- Hardening migration: apply after 20261224000000_friendly.sql.
-- Gateway configuration is returned only by authorized RPCs, never by a direct table read.
create table if not exists public.pairing_events (
    id bigint generated always as identity primary key,
    session_id uuid not null references public.pairing_sessions(id) on delete cascade,
    provider_id uuid not null references auth.users(id) on delete cascade,
    receiver_id uuid references auth.users(id) on delete cascade,
    status text not null,
    updated_at timestamptz not null default clock_timestamp()
);
create index if not exists pairing_events_session_idx on public.pairing_events(session_id, id desc);
alter table public.pairing_events enable row level security;
drop policy if exists "pairing_events_select_participant" on public.pairing_events;
create policy "pairing_events_select_participant" on public.pairing_events for select to authenticated using (
    provider_id = auth.uid() or receiver_id = auth.uid()
);
revoke all on public.pairing_events from anon;
grant select on public.pairing_events to authenticated;
revoke insert, update, delete on public.pairing_events from authenticated;

create or replace function public.publish_pairing_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
    insert into public.pairing_events(session_id, provider_id, receiver_id, status)
    values (new.id, new.provider_id, new.receiver_id, new.status);
    return new;
end;
$$;
drop trigger if exists pairing_sessions_publish_event on public.pairing_sessions;
create trigger pairing_sessions_publish_event after insert or update on public.pairing_sessions
    for each row execute function public.publish_pairing_event();
revoke all on function public.publish_pairing_event() from public, anon;
-- Trigger functions cannot be invoked as ordinary SQL functions; grant trigger execution only.
grant execute on function public.publish_pairing_event() to authenticated, anon;
grant execute on function public.handle_new_user() to authenticated, anon;

-- The devices policy uses a definer helper so it does not require direct pairing-table reads.
create or replace function public.can_view_device(p_owner uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
    select p_owner = auth.uid() or exists (
        select 1 from public.pairing_sessions ps
        where ps.status = 'APPROVED' and ps.revoked_at is null
          and ((ps.provider_id = auth.uid() and ps.receiver_id = p_owner)
            or (ps.receiver_id = auth.uid() and ps.provider_id = p_owner))
    );
$$;
revoke all on function public.can_view_device(uuid) from public, anon;
grant execute on function public.can_view_device(uuid) to authenticated;
drop policy if exists "devices_select_owner_or_pair" on public.devices;
create policy "devices_select_owner_or_pair" on public.devices for select to authenticated using (
    public.can_view_device(owner_id)
);

-- No direct PostgREST read of pairing_sessions. RPCs below are the only row source.
revoke select on public.pairing_sessions from authenticated;

create or replace function public.get_pairing_session(p_session_id uuid) returns jsonb
language plpgsql security definer set search_path = public, pg_temp as $$
begin
    if not exists (select 1 from public.pairing_sessions where id = p_session_id
                   and (provider_id = auth.uid() or receiver_id = auth.uid())) then
        raise exception 'Pairing session not found';
    end if;
    return (select jsonb_build_object(
        'id', id, 'provider_id', provider_id, 'receiver_id', receiver_id, 'status', status,
        'expires_at', expires_at,
        'gateway_config', case when status = 'APPROVED' or auth.uid() = provider_id then gateway_config else null end,
        'receiver_address', case when status = 'APPROVED' or auth.uid() = provider_id then receiver_address else null end
    ) from public.pairing_sessions where id = p_session_id);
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
    -- A pending receiver must not receive gateway connection information.
    return public.get_pairing_session(p_session_id);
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
    return public.get_pairing_session(p_session_id);
end;
$$;

revoke all on function public.get_pairing_session(uuid) from public, anon;
revoke all on function public.join_pairing_session(uuid,text,text) from public, anon;
revoke all on function public.revoke_pairing_session(uuid) from public, anon;
grant execute on function public.get_pairing_session(uuid) to authenticated;
grant execute on function public.join_pairing_session(uuid,text,text) to authenticated;
grant execute on function public.revoke_pairing_session(uuid) to authenticated;
