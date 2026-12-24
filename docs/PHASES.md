# Implementation phases and honest status

Status describes source implementation, not a claim of device verification.

| Phase | Source status | Verification / remaining limitation |
| --- | --- | --- |
| 1. Android project and orange design system | Implemented | Gradle/lint/APK not built in this sandbox; SDK/dependency hosts unavailable |
| 2. Navigation, onboarding, local state | Implemented | Compose UI tests and device rendering pending |
| 3. Supabase Auth, profiles, devices | Implemented in source and migration | Migration and live Auth integration not applied/tested |
| 4. Pairing and signaling | Implemented in source and migration | Two-phone approval, Realtime, and RLS integration tests pending |
| 5. Provider gateway | Blocked on stock Android | Requires privileged forwarding/NAT; no fake provider mode |
| 6. Receiver VPN and WireGuard | Implemented in source | Native tunnel, VPN consent, DNS/HTTPS/counters require physical-device validation |
| 7. Direct P2P / ICE | STUN primitive only | Full ICE negotiation and data-plane validation not complete |
| 8. TURN relay | Allocation primitive and Edge Function | TURN-to-WireGuard relay bridge and fallback testing not complete |
| 9. Monitoring and recovery | Counters, backoff, limits, WorkManager presence implemented | Network switching, battery, and long-running tests pending |
| 10. Real-device tests and release APK | Not performed | Requires two physical phones and a configured signing/backend environment |

Run `./gradlew testDebugUnitTest assembleDebug` in Android Studio or CI, then `./gradlew connectedDebugAndroidTest` on a device. See `docs/NETWORKING.md` before interpreting any Connected state.
