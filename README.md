# Friendly

A premium orange Android internet-sharing project built with Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines/Flow, Hilt, Room, DataStore, WorkManager, Supabase, and the maintained WireGuard Android tunnel library.

> **Engineering status:** this is a substantial source implementation, not a certified production VPN or release APK. An ordinary non-root Friendly app cannot provide Provider forwarding/NAT through `VpnService`; native system tethering is device- and privilege-dependent. Full ICE and TURN-carried tunnel fallback are not complete. See `docs/PHASES.md`, `docs/NETWORKING.md`, and `docs/FEASIBILITY.md`; no fake connection or statistics are used.

## Open in Android Studio

1. Install JDK 17 and Android SDK 36.
2. Copy `local.properties.example` to `local.properties` and set `sdk.dir` plus the **public** Supabase URL and publishable key.
3. Apply all four migrations in `supabase/migrations/` (in filename order) to a disposable or isolated Supabase project. Friendly objects use the `friendly_` prefix so they can coexist with another app's schema.
4. Open the repository and run `./gradlew testDebugUnitTest assembleDebug`.

Never put a Supabase service-role key, TURN shared secret, WireGuard private key, or pairing code in source, logs, resources, or client configuration. `gradle/supabase.public.properties` contains only the public URL/publishable key used by CI debug builds; replace it when targeting another project.

## Architecture

- `domain`: fail-closed connection state machine, pairing codes, route policy, packet inspection, measured usage.
- `data`: Room entities/DAOs, DataStore preferences, Auth/device/pairing/session repositories, presence worker.
- `network`: Supabase REST/Realtime clients, STUN and TURN protocol clients.
- `security`: Android Keystore AES/GCM storage and per-device WireGuard identities.
- `vpn`: foreground VPN service, WireGuard configuration/backend, connectivity probes, recovery and limits.
- `ui`: Compose Material 3 orange design system and Home, Connect, Devices, Activity, Settings destinations.
- `supabase`: RLS migration and server-only TURN credential function.

The app deliberately separates a TUN interface, a WireGuard handshake, and verified internet connectivity. `CONNECTED` requires VPN-network DNS/HTTPS checks plus handshake and nonzero traffic counters. UDP/DNS is reported separately; QUIC is not certified.

## Invite sharing and recovery

The Connect screen supports camera QR scanning, gallery/file-image QR decoding, clipboard paste of a complete Friendly invite link, and sharing a generated invite as both a PNG QR image and its link. Image selection uses Android's content picker and does not request broad photo or storage permission. Uploaded images are decoded off the UI thread; unreadable images and non-Friendly QR contents produce actionable errors.

These are source and CI-verified features. Physical-phone camera, gallery, share-sheet, Supabase approval, and two-phone VPN behavior still require device validation.

## Verification

```bash
python3 scripts/verify_source.py
./gradlew testDebugUnitTest assembleDebug
# With a physical device connected:
./gradlew connectedDebugAndroidTest
```

The offline script is only a sanity check. CI runs unit tests and builds a debug APK on GitHub-hosted Android tooling. Real two-phone networking, Supabase integration, battery, and release-signing tests remain required.

## Security and platform notes

- Only the Supabase publishable key belongs in the Android build.
- Private keys and auth tokens use Android Keystore-backed AES/GCM storage; backups are disabled.
- Pairing codes are high entropy, expire after 10 minutes, and are hashed by security-definer RPCs.
- RLS restricts profiles, devices, pairing sessions, connection sessions, and usage events.
- Realtime and polling carry control metadata only, never VPN packets.
- Provider forwarding through a phone requires an approved native system/privileged/rooted path or a separately operated gateway. The Connect screen can create an invite for an external gateway, but does not represent the phone as the forwarding gateway or substitute gateway egress for Provider egress. TCP proxying is not full internet sharing.
