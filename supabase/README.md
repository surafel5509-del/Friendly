# Supabase backend

Apply `migrations/20261224000000_friendly.sql`, then `migrations/20261224000001_pairing_hardening.sql`, then `migrations/20261224000002_turn_authorization.sql` to a **new, disposable Supabase project** using the dashboard SQL editor or Supabase CLI. The migrations enable RLS on every table and expose only security-definer RPCs for privileged transitions. The final migration adds the participant-only approved-session lookup used by the TURN issuer and publishes pairing events for Realtime.

## Authentication

1. Create a Supabase project and enable Email auth.
2. In Android Studio, create an untracked `local.properties` file:

   ```properties
   SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
   SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
   ```

   Use the **publishable/anon** key only. Never put a `service_role`/`secret` key in `local.properties`, source, logs, or an APK. The Android build reads these values into public `BuildConfig` fields.
3. If email confirmation is enabled, confirm the test account before pairing.

## Data plane separation

Supabase Auth, PostgreSQL, and Realtime are control-plane services only. Realtime carries small pairing/device change events and has a slow polling fallback. It is never used to carry IP packets.

## TURN credentials edge function

`functions/turn-credentials` issues 10-minute credentials for a **separately operated coturn server** configured with `use-auth-secret`. It verifies the user's JWT and requires an approved pairing through the participant-only `list_approved_pairing_sessions` RPC (the hardening migration deliberately revokes direct pairing-table reads). Configure these function secrets in Supabase:

- `TURN_AUTH_SECRET`: the long random secret shared only with coturn.
- `TURN_URLS`: comma-separated `turn:`/`turns:` URIs.
- `SUPABASE_PUBLISHABLE_KEY` (or `SUPABASE_ANON_KEY`).

`SUPABASE_URL` is supplied by the Functions runtime. Do not put the TURN secret in Android resources. The function returns credentials, not a tunnel; the receiver still needs a real relay data path and successful connectivity checks before Connected is shown.

## Gateway configuration

The pairing RPC requires a verified public gateway configuration containing a WireGuard public key, endpoint host/port, tunnel addresses, DNS servers, allowed routes, and MTU. A stock Android provider cannot satisfy the forwarding/NAT requirement. Use a separately operated, privileged gateway and follow `docs/NETWORKING.md`; do not mark provider mode complete on an unmodified phone.
