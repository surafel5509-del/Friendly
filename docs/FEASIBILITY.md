# Friendly technical feasibility and architecture closeout

Date: 2026-12-24

Decision: **Option 4 — feasibility report only**.

Scope: audit the existing Friendly repository, document the Android boundary, and preserve the original non-root Provider-to-Receiver objective. This document does not mark internet sharing as complete and does not authorize a new architecture.

## Executive conclusion

Friendly has useful Android, pairing, control-plane, Receiver-VPN, and protocol-primitive code, but it has **not demonstrated a Provider-to-Receiver packet path or Provider internet egress**. A successful build, a TUN interface, a WireGuard handshake, or a loopback STUN exchange is not proof of sharing.

The precise conclusion is:

- An ordinary non-root Android app cannot use `VpnService`, ICE/STUN, WebRTC DataChannel, TURN, or `LocalOnlyHotspot` to turn the Provider phone into a general IP router for another phone.
- Android **does** have native internet-tethering functionality. API 36 `TetheringManager` is distinct from `LocalOnlyHotspot`; native tethering can configure DHCP, forwarding/NAT, and DNS. However, its start/configuration path is permission-, entitlement-, carrier-, and device-dependent. It is not a verified general third-party API for Friendly.
- A user manually enabling Android's own hotspot could be a legitimate system-mediated alternative without root or purchased infrastructure, but it is a **different architecture**, is not implemented here, and requires explicit approval plus real two-phone validation. It must not be described as Friendly currently providing Provider sharing.
- The original requirement remains: Receiver traffic must exit through the Provider phone's actual mobile-data/Wi-Fi internet. A VPS, external gateway, or TCP/HTTP proxy must never be silently substituted for that egress.

No gateway, proxy, VPS, root, custom-OS, or tethering implementation was added as part of this closeout.

## 1. Exact Provider-side full-device forwarding limitation

### Required packet path

For the original Friendly-mediated objective, the required path is:

```text
Receiver application
  -> Receiver Android VpnService / local TUN
  -> authenticated encrypted L3 transport
       (direct ICE/STUN path, or explicitly reported TURN relay fallback)
  -> Provider downstream interface
  -> Provider kernel/system forwarding and routing/NAT as appropriate
  -> Provider mobile-data or Wi-Fi upstream
  -> internet
```

Supabase is the control plane only: authentication, device registration, pairing/approval/revocation, presence, signaling metadata, and short-lived credential issuance. It must never carry VPN packets or be described as the internet relay.

### What is missing on the Provider

A normal Android app sandbox does not give Friendly the ability to configure another device's traffic as a router. In particular, the Provider needs all of the following, and the current app implements none of them:

| Required Provider function | Why an ordinary app cannot assume it | Current Friendly status |
| --- | --- | --- |
| Downstream link and client addressing | A downstream interface, DHCP/address configuration, and appropriate IPv4/IPv6 prefixes must exist before another device can send IP packets to the Provider. | No Provider downstream interface or DHCP implementation. |
| Packet ingress | The Provider must receive the Receiver's IP packets on an interface that is actually routed to it. A Provider `VpnService` only reads/writes its own local TUN interface. | No Provider packet ingress. |
| Kernel forwarding and routing | Linux forwarding and interface routing are system/kernel operations, not public `VpnService` operations. | No `ip_forward`, route, or equivalent Provider configuration. |
| NAT/routing as appropriate | IPv4 tethering commonly uses NAT; IPv6 uses routing/prefix mechanisms and must be tested separately. A userspace socket proxy does not perform either transparently. | No Provider NAT or IPv6 routing implementation. |
| DNS forwarding/configuration | Full-device DNS behavior depends on the downstream and upstream DNS path, not just a Receiver-side HTTPS check. | No Provider DNS forwarding implementation or live DNS test. |
| Upstream selection and lifecycle | The Provider must select and protect its actual mobile/Wi-Fi upstream, handle network changes, and tear down routes/sockets cleanly. | No Provider-side upstream gateway lifecycle. |

Android's [`VpnService` API](https://developer.android.com/reference/android/net/VpnService) and [VPN guide](https://developer.android.com/develop/connectivity/vpn) describe a **local virtual interface**: the app reads outgoing packets from that interface, processes them, and writes incoming packets back. User consent, `protect`, and `Builder.establish` manage that local VPN lifecycle. They do not expose `ip_forward`, iptables/NAT configuration, or a public API for routing another phone's packets through the Provider's physical interface. Consent to create a VPN is not router privilege.

This leads to three important distinctions:

1. **A Provider `VpnService` is not enough.** It can tunnel the Provider's own app traffic; it cannot capture arbitrary Receiver traffic merely because both phones run Friendly.
2. **A userspace HTTP/TCP proxy is not full-device sharing.** It terminates application protocols and sockets; it does not transparently carry arbitrary IP packets, UDP, QUIC, ICMP, IPv6, or every Receiver application.
3. **ICE/STUN/WebRTC/TURN are transports, not a Provider router.** STUN can discover candidates; DataChannel can carry application data; TURN can relay peer traffic. None automatically supplies Provider-side packet ingress, forwarding/NAT, DNS, or upstream egress.

### Acceptance consequence

A connection is not accepted until two physical phones demonstrate the actual data path and the Receiver's public egress IP equals the Provider's public egress IP for the exact Provider-gateway mode. TCP, UDP, DNS over UDP/TCP, HTTPS, QUIC where supported, IPv4, and IPv6 where supported must be tested independently. A Receiver-only probe, a successful handshake, or a relay server's IP is insufficient.

## 2. Working implementation components and evidence

The existing implementation should be preserved and extended only after approval. The following table separates source/build evidence from live networking evidence.

| Area | What exists in the repository | What is not proven |
| --- | --- | --- |
| Android application | Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines/Flow, Hilt DI, Room, DataStore, modular clean-architecture packages, and the requested navigation destinations are present. | Compose rendering, accessibility, and physical-device behavior remain unverified. |
| Invite sharing | The invite-sharing implementation from `49317f9` through `d4d50c9` is preserved, including QR generation/scanning, gallery decoding, invite-link paste, PNG/link sharing, and the hints-aware QR decode fix in `d4d50c9`. | Live two-phone camera/gallery/share-sheet, approval, Realtime delivery, replay/rate-limit, revocation, and session termination tests remain outstanding. |
| Supabase control plane | Friendly schema/RLS migrations, least-privilege grants, pairing hardening, and the server-side `turn-credentials` Edge Function are present; the migrations and function were deployed to the isolated `my-ai-phone` project. | Live Auth sign-in, two-user authorization, Realtime behavior, and coturn/TURN operation are not verified. A previous Realtime health response reported `db_connected:false` and `replication_connected:false`; that is not a passing live check. |
| Receiver VPN | `FriendlyVpnService`, WireGuard configuration, the maintained `com.wireguard.android:tunnel` backend, VPN consent, probes, counters, and reconnect logic are present in source under `app/src/main/java/app/friendly/vpn/`. | No physical-device TUN, WireGuard handshake, DNS, HTTPS, UDP, QUIC, IPv4/IPv6, or recovery test has been performed. This is Receiver/local-TUN work, not Provider forwarding. |
| STUN/TURN primitives | `StunClient`, `StunCodec`, `TurnClient`, and `TurnCrypto` implement protocol primitives. `StunClientNetworkTest.kt` performs a real loopback UDP STUN Binding Request and validates transaction/XOR-MAPPED-ADDRESS handling. | No complete ICE candidate exchange/nomination, direct encrypted L3 data path, configured coturn service, or TURN-carried WireGuard fallback is complete. The loopback test proves only the STUN/UDP primitive. |
| Fail-closed connection policy | Domain states and routing/packet policies require fresh VPN-network DNS/HTTPS checks, a WireGuard handshake, and nonzero traffic counters before displaying a connected state. UDP/DNS is reported separately. | No live end-to-end connection has been certified; QUIC is not certified by the HTTPS gate. |
| CI and APKs | Baseline commit `0d3f555` passed push run `51616658323` and PR run `51616664003`, including unit tests and debug APK builds. The non-expired debug APK artifacts checked were `17781057591` and `17779499234`. | CI proves compilation/tests/build artifacts only. It does not prove Provider egress, live Supabase behavior, two-phone networking, signed release readiness, or device compatibility. |

`app/src/test/java/app/friendly/network/StunClientNetworkTest.kt` starts a real loopback UDP STUN server, sends a real Binding Request through the existing `StunClient`, and validates the transaction and XOR-MAPPED-ADDRESS result using actual sockets, with no external service or mock network result. It proves only datagram I/O, message encoding/parsing, transaction matching, and reflexive address decoding. It does **not** prove ICE, direct P2P, TURN relay, Android `VpnService`, Provider forwarding/NAT/egress, or full-device TCP/UDP/DNS/HTTPS/QUIC support.

The baseline `0d3f555` documentation and PoC commit is retained as the starting point for this closeout. No local Java/Kotlin/ADB toolchain or physical-device result is claimed here; the build evidence above is from GitHub Actions.

## 3. Hardware, Android capabilities, and alternative architectures

True Provider-originated sharing requires a Provider-side L3 gateway. The possible categories are not interchangeable, and none is authorized by this report.

| Category | Could it provide actual Provider egress? | Conditions and limitation |
| --- | --- | --- |
| User-enabled native Android hotspot/tethering | **Potentially yes, without root or purchased infrastructure.** The Android system can perform DHCP, forwarding/NAT/routing, and DNS for clients. | Requires device hardware/firmware, Android release, user settings, and often carrier entitlement. STA+AP concurrency determines whether the Provider can tether while retaining a particular Wi-Fi upstream. The user must enable the system hotspot; Friendly does not control it. This is a separate architecture requiring explicit approval and two-phone tests. |
| API 36 `TetheringManager` called by Friendly | **Not verified for an ordinary third-party Friendly app.** Native support exists, but the service enforces privileges and provisioning. | A platform-signed/preinstalled privileged component, device-owner app, or carrier-privileged app may have a supported path. That changes the deployment/trust model and is not the current ordinary non-root APK. No reflection or permission bypass is proposed. |
| Rooted/custom Android Provider | **Technically possible with a separately designed netd/kernel forwarding implementation.** | Requires root/custom-OS approval, compatibility and security review, and real-device validation. It is not implemented or recommended as the immediate next step. |
| OEM/carrier/system component | **Potentially yes, if the device vendor explicitly supports it.** | A privileged component can be non-root in the sense of not having root shell access, but it is not a normal third-party app. Device-specific API, entitlement, and acceptable-use review are required. |
| Separately operated authorized gateway | It may provide a working tunnel, but **its egress is the gateway's egress**. | It does not satisfy the exact Provider-phone requirement and must remain a separately labeled alternative, never a silent substitute. No purchase or deployment is approved. |
| Userspace per-app HTTP/TCP proxy | It can support explicitly implemented application protocols, but **not transparent full-device sharing**. | It does not meet the TCP/UDP/DNS/QUIC/IPv4/IPv6 full-device acceptance criteria and is not proposed as a substitute. |

Hardware and capability checks for any future native-tethering experiment must include the Provider's Android/API level, Wi-Fi AP and firmware support, STA+AP concurrency where Wi-Fi upstream is desired, Receiver compatibility, mobile/Wi-Fi upstream, IPv4/IPv6 behavior, DNS, and carrier provisioning. No special hardware purchase or infrastructure charge is authorized. No alternative currently implemented in this repository meets every final acceptance criterion.

## 4. Native hotspot and tethering APIs

### `LocalOnlyHotspot` is not internet tethering

Android's official [local-only hotspot guide](https://developer.android.com/develop/connectivity/wifi/localonlyhotspot) explicitly says that the network created by `startLocalOnlyHotspot` **“won't have Internet access.”** It supports communication between connected devices, not forwarding through the Provider's mobile/Wi-Fi upstream. Therefore `LocalOnlyHotspot` cannot satisfy this objective, even if the Receiver can communicate with the Provider locally.

### API 36 `TetheringManager` is a different native facility

The [API 36 `TetheringManager` reference](https://developer.android.com/reference/android/net/TetheringManager) exposes `TETHERING_WIFI`, `CONNECTIVITY_SCOPE_GLOBAL`, start/stop operations, provisioning, and errors including `TETHER_ERROR_NO_CHANGE_TETHERING_PERMISSION` and `TETHER_ERROR_NO_ACCESS_TETHERING_PERMISSION`. The [request builder reference](https://developer.android.com/reference/android/net/TetheringManager.TetheringRequest.Builder) exposes Soft AP configuration; non-system Wi-Fi callers must specify a configuration, and `setSoftApConfiguration` is documented as requiring `TETHER_PRIVILEGED`.

The inspected AOSP `sdk-release` implementation explains why this is not the same as a local-only hotspot:

- [`TetheringManager.java`](https://android.googlesource.com/platform/packages/modules/Connectivity/+/refs/heads/sdk-release/Tethering/common/TetheringLib/src/android/net/TetheringManager.java) describes native tethering setup, including DHCP, IPv4 forwarding/NAT, and DNS forwarding to an active upstream. Its public start method is annotated as conditionally requiring the hidden `TETHER_PRIVILEGED` permission.
- [`TetheringService.java`](https://android.googlesource.com/platform/packages/modules/Connectivity/+/refs/heads/sdk-release/Tethering/src/com/android/networkstack/tethering/TetheringService.java) checks the caller. It permits `TETHER_PRIVILEGED`, and has a device-owner/carrier-privileged exception for a Wi-Fi request with a `SoftApConfiguration`. With the Soft AP configuration path enabled, it explicitly prevents the old third-party `WRITE_SETTINGS` fallback. Entitlement/provisioning and device restrictions can still deny or disable tethering.
- [`Tethering.java`](https://android.googlesource.com/platform/packages/modules/Connectivity/+/refs/heads/sdk-release/Tethering/src/com/android/networkstack/tethering/Tethering.java) shows the system calling `netd` forwarding/tethering operations and configuring upstream DNS. Those are privileged system operations, not capabilities granted to Friendly by declaring a manifest permission.
- The [AOSP framework manifest](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/sdk-release/core/res/AndroidManifest.xml) defines `android.permission.TETHER_PRIVILEGED` as `signature|privileged` and says it is not for third-party applications. The [Android Soft AP guide](https://source.android.com/docs/core/connect/wifi-softap) also describes device/HAL/firmware and Settings/framework support requirements.

The exact released/device behavior must be verified on the actual phones; the AOSP source is implementation evidence, not a device test. The constants and global-scope name do not themselves grant an ordinary app permission to enable internet tethering.

### Precise answer

| Question | Answer |
| --- | --- |
| Does Android have a legitimate native internet-sharing mechanism? | **Yes, potentially**: system tethering can forward through the Provider's upstream, subject to device/carrier/user controls. |
| Does `LocalOnlyHotspot` provide that mechanism? | **No.** It explicitly has no Internet access. |
| Can an ordinary non-root Friendly app be assumed to start full tethering with API 36? | **No verified general path.** Privilege, configuration, entitlement, and device restrictions apply; no Friendly implementation or device proof exists. |
| Could a user manually enable the system hotspot be a legitimate alternative? | **Potentially, but only as a separately approved system-mediated architecture.** It needs real Provider-egress and protocol tests and must not be presented as an existing Friendly feature. |
| Is “all hotspot sharing is impossible” accurate? | **No.** That would be too broad. The accurate claim is that Friendly has no verified ordinary-app API path, and `LocalOnlyHotspot` is not internet sharing. |

No hidden-API reflection, permission bypass, or tethering code was added.

## 5. Safest next steps without root or purchased infrastructure

### Now — within Option 4

1. Stop at this report. Preserve the existing invite flow, Receiver VPN source, STUN/TURN primitives, loopback UDP STUN test, CI results, and debug APK artifacts. Do not delete or rewrite working components.
2. Keep the original objective and the fail-closed rule. Do not display `CONNECTED`, `DIRECT`, or `RELAY` without a real data-path probe and the required evidence.
3. Record a non-invasive device inventory for the two intended phones: make/model, Android/API level, carrier, Provider upstream, hotspot/tethering support, STA+AP concurrency, IPv4/IPv6, and DNS capabilities. This is information gathering only; no device changes were made.
4. The existing invite-sharing implementation's live two-device verification remains outstanding. If later requested, test that existing flow without changing its architecture; do not treat it as networking acceptance.

### Only after explicit architecture approval

- **Manual native-hotspot experiment:** have the user enable Android's own hotspot on the Provider, connect the Receiver to it, and record the actual upstream and public egress IPs on both phones. Test TCP, UDP, DNS over UDP/TCP, HTTPS, QUIC where supported, IPv4/IPv6 where supported, and reconnection. Also record whether Friendly is bypassed by the hotspot connection. This would test Android native sharing, not prove Friendly's Provider/Receiver tunnel, and would require a separate design decision.
- **Strict app-controlled non-root Provider requirement:** if no documented device/carrier-supported API exists, record the stock-device limitation rather than claiming success. Any rooted/custom-OS, privileged/OEM, external-gateway, or proxy alternative needs a separate explicit decision and security review.
- **Existing external-gateway mode:** keep it clearly labeled as gateway egress. It is not an acceptable silent fallback for the original requirement.

### Acceptance gates for any later implementation

- Authenticated encryption, certificate validation, secure pairing with expiration/rate limiting/replay protection, approval, revocation, and session termination.
- RLS for every user-owned table; service-role keys, permanent TURN credentials, private keys, passwords, and tokens kept out of source, APK, logs, and client configuration; secure backend issuance and Android Keystore.
- Direct/Relay state based on a fresh actual probe, automatic TURN fallback only when configured, and explicit limitation documentation.
- Two physical phones with recorded build IDs, network types, timestamps, raw results, public-egress-IP comparison, protocol tests, network switching, revocation, reconnection, performance, and cleanup.
- No purchase, infrastructure charge/deployment, root/custom OS change, or acceptable-use-prohibited deployment without explicit approval and verification of each infrastructure provider's acceptable-use policy.

**Stop here:** no new architecture or networking implementation is approved by this report.

## Original architecture and phased plan (reference only)

The target stack remains Kotlin, Compose/Material 3, MVVM, Coroutines/Flow, Android `VpnService`, modular clean architecture, Hilt DI, automated tests, and Supabase as control plane only. The original Provider-mediated design remains:

```text
Supabase Auth + PostgreSQL + RLS + Realtime
  authentication, device registry, pairing/approval/revocation,
  presence, ICE signaling (future), short-lived TURN credentials
  ---- control metadata only; never VPN packets ----

PROVIDER PHONE                         RECEIVER PHONE
+---------------------------+          +---------------------------+
| Provider L3 gateway:      |          | Android VpnService / TUN  |
| native system tethering,  |          | WireGuard/ICE L3 transport|
| privileged component, or  |          +-------------+-------------+
| rooted/custom netd path   |          | direct ICE/STUN path      |
| (none implemented here)   |  encrypted | or TURN relay path        |
| ingress + forwarding/NAT  |  L3 packets|                           |
| DNS + Provider egress     |            +-------------+-------------+
+-------------+-------------+                        |
              | direct or relay                      |
              +---- authorized transport ------------+
```

The diagram is a requirements model, not a claim that any Provider gateway exists. A user-manual native hotspot may be a different system-mediated design and needs its own approval.

The phased plan remains gated as follows:

1. **Feasibility and primitive proofs:** completed only to the documented baseline; real loopback UDP STUN is not Provider sharing.
2. **Control plane hardening:** source/schema work exists; live Auth, two-user, Realtime, replay/rate-limit, revocation, and credential lifecycle checks remain.
3. **Transport selection:** make ICE/STUN with WebRTC DataChannel the primary candidate, or justify another encrypted L3 transport. If DataChannel is considered, specify its packet framing, reliable ordering, congestion control, key exchange, and Android integration first; complete candidate negotiation and route state before use. DataChannel alone is not an L3 VPN.
4. **Provider gateway:** blocked pending an approved native/privileged/rooted path and actual Provider egress proof.
5. **Receiver VPN integration:** source exists; physical TUN/WireGuard/DNS/HTTPS/counter validation remains.
6. **Direct and relay route management:** full ICE, connectivity checks/nomination, fresh direct-failure detection, configured TURN fallback, reconnects, and explicit `DIRECT`/`RELAY` state remain incomplete.
7. **Security and UI diagnostics:** complete key exchange, certificate validation, replay protection, revocation, secret handling, and non-sensitive diagnostics.
8. **Real-device QA and release:** run the matrix below and only then consider a signed release APK.

Each later phase must include its applicable backend/schema changes, documentation, automated tests, device report, and APK deliverables. A phase is not complete because it compiles; CI alone is not completion.

## Real-device acceptance matrix (not run)

The following must be executed on two physical phones with recorded build IDs, network types, timestamps, and raw results before any acceptance claim:

- secure pairing, approval, replay/rate limiting, revocation, and session termination;
- direct connectivity where NAT permits and automatic relay fallback where configured, with explicit `DIRECT`/`RELAY` state;
- Receiver public egress IP equals the Provider's public egress IP for the exact Provider-gateway mode;
- TCP, UDP, DNS over UDP/TCP, HTTPS, QUIC where supported, IPv4, and IPv6 where supported;
- Wi-Fi/mobile-data switching, temporary loss, backgrounding, screen lock, VPN permission revocation, and reconnection;
- latency, throughput, packet loss, CPU, memory, battery use, and recovery time;
- cleanup and no leaked routes, sockets, credentials, or active sessions.

No result in this matrix is claimed yet.

## Sources and verification boundary

Official Android references and AOSP `sdk-release` source were inspected on 2026-12-24 for the tethering analysis. Device-specific behavior and live networking remain unverified. The repository's offline check and prior GitHub Actions results are build/source evidence only; no physical two-phone test, live coturn relay, or Provider-egress claim is made.
