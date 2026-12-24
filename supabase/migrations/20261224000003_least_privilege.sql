-- Supabase default privileges can otherwise leave broad table grants on new objects.
-- Apply after the three Friendly migrations; clients use RPCs and limited column updates.
revoke all on public.friendly_profiles, public.friendly_devices, public.friendly_pairing_sessions,
    public.friendly_connection_sessions, public.friendly_usage_events, public.friendly_pairing_events
    from anon, authenticated;

grant select on public.friendly_profiles, public.friendly_devices, public.friendly_connection_sessions,
    public.friendly_usage_events, public.friendly_pairing_events to authenticated;

-- Device presence and usage counters use column-limited updates. Pairing transitions use RPCs only.
grant update (name, last_seen_at, online, total_rx_bytes, total_tx_bytes)
    on public.friendly_devices to authenticated;

-- No direct client INSERT, UPDATE, DELETE, or TRUNCATE on Friendly tables remains.
