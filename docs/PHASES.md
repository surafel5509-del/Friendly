# Implementation phases and honest status

Status describes source implementation and CI evidence, not a claim of device or backend verification.

| Phase | Source status | Verification / remaining limitation |
| --- | --- | --- |
| 1. Android project and orange design system | Implemented | GitHub CI compiled the app and assembled a debug APK; Compose rendering on a device is pending |
| 2. Navigation, onboarding, local state | Implemented | Compose UI tests and device rendering pending |
| 3. Supabase Auth, profiles, devices | Implemented, migrated, and connected to `my-ai-phone` | Schema, RLS, and least-privilege grants verified; email Auth is enabled, but live sign-in and two-user tests are pending |
| 4. Pairing and signaling | Implemented in source and deployed isolated schema, including external-gateway invites | Two-phone approval, live Realtime delivery, RLS, and revocation integration tests pending |
| 5. Provider gateway | Stock-phone forwarding blocked; external gateway invite flow implemented | Full IP forwarding/NAT requires a privileged rooted gateway or separately operated gateway; no live gateway was tested |
| 6. Receiver VPN and WireGuard | Implemented in source | Native tunnel, VPN consent, DNS/HTTPS/counters require physical-device validation |
| 7. Direct P2P / ICE | STUN primitive only | Full ICE negotiation and data-plane validation are not complete |
| 8. TURN relay | Allocation primitive, RFC long-term credential key, and deployed credential Edge Function | Function is active, but coturn `TURN_AUTH_SECRET`/`TURN_URLS` are not configured; relay bridge and fallback testing are incomplete |
| 9. Monitoring and recovery | Counters, backoff, limits, WorkManager presence, and local/remote session ID separation implemented | Network switching, battery, and long-running tests pending |
| 10. Real-device tests and release APK | Not performed | Requires two physical phones and a configured signing/backend environment |

## Supabase deployment evidence

On 2026-12-24, migrations `friendly_initial_schema`, `friendly_pairing_hardening`, `friendly_turn_authorization`, and `friendly_least_privilege` were applied to `my-ai-phone` (`jalsglwgpibndemurkmv`). Verification confirmed six Friendly tables, fifteen Friendly functions, RLS policies, Realtime publication, and least-privilege grants. The pre-existing `profiles` columns and auth triggers were preserved. The `turn-credentials` Edge Function is active; coturn credentials and a live data path are still required.

## CI evidence

On 2026-12-24, commit `0400636` passed both the push run [`51590987766`](https://github.com/surafel5509-del/Friendly/actions/runs/51590987766) and pull-request run [`51591000616`](https://github.com/surafel5509-del/Friendly/actions/runs/51591000616). The jobs completed unit tests, debug APK assembly, and upload of the `friendly-debug-apk` artifact. The artifact was uploaded successfully; downloading it into this sandbox was blocked by the artifact blob network connection, so no local APK inspection is claimed.

`python3 scripts/verify_source.py` also passed for 67 Kotlin files. That offline check does not replace Gradle, Android lint, Supabase integration, or physical-device testing.

Run `./gradlew testDebugUnitTest assembleDebug` in Android Studio or CI, then `./gradlew connectedDebugAndroidTest` on a device. See `docs/NETWORKING.md` before interpreting any Connected state.
