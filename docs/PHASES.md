# Implementation phases and honest status

Status distinguishes source, CI, and schema checks from live device and end-to-end validation. The current [feasibility report](FEASIBILITY.md) records the Android Provider-gateway boundary, the native tethering distinction, and the limited real-UDP STUN PoC; none is a Provider-to-Receiver internet-sharing proof.

| Phase | Source status | Verification / remaining limitation |
| --- | --- | --- |
| 1. Android project and orange design system | Implemented | GitHub CI compiled the app and assembled a debug APK; Compose rendering on a device is pending |
| 2. Navigation, onboarding, local state | Implemented | Compose UI tests and device rendering pending |
| 3. Supabase Auth, profiles, devices | Implemented, migrated, and connected to `my-ai-phone` | Schema, RLS, and least-privilege grants verified; email Auth is enabled, but live sign-in and two-user tests are pending |
| 4. Pairing and signaling | Implemented in source and deployed isolated schema, including external-gateway invites, camera/gallery QR scanning, invite-link paste, and PNG/link sharing | Two-phone approval, live Realtime delivery, RLS, revocation, and physical-device sharing/scanning tests pending |
| 5. Provider gateway | Ordinary app-initiated stock-phone forwarding blocked; external gateway invite flow implemented | Full IP forwarding/NAT requires an approved native system/privileged/rooted path or separately operated gateway; no live gateway was tested |
| 6. Receiver VPN and WireGuard | Implemented in source | Native tunnel, VPN consent, DNS/HTTPS/counters require physical-device validation |
| 7. Direct P2P / ICE | STUN primitive plus a real loopback UDP STUN integration test | Full ICE negotiation, direct encrypted L3 data-plane validation, and physical-device testing are not complete |
| 8. TURN relay | Allocation primitive, RFC long-term credential key, and deployed credential Edge Function | Function is active, but coturn `TURN_AUTH_SECRET`/`TURN_URLS` are not configured; relay bridge and fallback testing are incomplete |
| 9. Monitoring and recovery | Counters, backoff, limits, WorkManager presence, and local/remote session ID separation implemented | Network switching, battery, and long-running tests pending |
| 10. Real-device tests and release APK | Not performed | Requires two physical phones and a configured signing/backend environment |

## Supabase deployment evidence

On 2026-12-24, migrations `friendly_initial_schema`, `friendly_pairing_hardening`, `friendly_turn_authorization`, and `friendly_least_privilege` were applied to `my-ai-phone` (`jalsglwgpibndemurkmv`). Verification confirmed six Friendly tables, fifteen Friendly functions, RLS policies, Realtime publication, and least-privilege grants. The pre-existing `profiles` columns and auth triggers were preserved. The `turn-credentials` Edge Function is active; coturn credentials and a live data path are still required.

## CI evidence

On 2026-12-24, commit `49317f9` passed both the push run [`51605370903`](https://github.com/surafel5509-del/Friendly/actions/runs/51605370903) and pull-request run [`51605377145`](https://github.com/surafel5509-del/Friendly/actions/runs/51605377145). The jobs configured the public Supabase client settings, completed unit tests, assembled the debug APK, and uploaded the `friendly-debug-apk` artifacts (push artifact ID `17775464083`; pull-request artifact ID `17775779841`). The artifacts were uploaded successfully; downloading them into this sandbox was not performed, so no local APK inspection is claimed.

`python3 scripts/verify_source.py` also passed for 71 Kotlin files. That offline check does not replace Gradle, Android lint, Supabase integration, or physical-device testing. CI does not establish release readiness; physical-device and live backend validation remain pending.

Run `./gradlew testDebugUnitTest assembleDebug` in Android Studio or CI, then `./gradlew connectedDebugAndroidTest` on a device. See `docs/NETWORKING.md` before interpreting any Connected state.
