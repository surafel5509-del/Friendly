-- Authorize the server-only TURN credential issuer without granting direct table reads.
-- Apply after 20261224000000_friendly.sql and 20261224000001_pairing_hardening.sql.

create or replace function public.friendly_list_approved_pairing_sessions()
returns setof uuid
language sql stable security definer set search_path = public, pg_temp as $$
    select id
    from public.friendly_pairing_sessions
    where status = 'APPROVED'
      and revoked_at is null
      and expires_at > floor(extract(epoch from clock_timestamp()) * 1000)::bigint
      and (provider_id = auth.uid() or receiver_id = auth.uid())
    order by created_at desc
    limit 1;
$$;

revoke all on function public.friendly_list_approved_pairing_sessions() from public, anon;
grant execute on function public.friendly_list_approved_pairing_sessions() to authenticated;

-- Realtime is a control-plane optimization only; clients still poll as a fallback.
do $migration$
begin
    if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
       and not exists (
           select 1 from pg_publication_tables
           where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'friendly_pairing_events'
       ) then
        alter publication supabase_realtime add table public.friendly_pairing_events;
    end if;
end
$migration$;
