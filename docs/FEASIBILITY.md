# Technical feasibility, architecture, and first networking PoC

Date: 2026-12-24  
Scope: audit of the existing Friendly repository. This document does not mark the Android-to-Android internet-sharing objective as complete.

## 1. Current project assessment

The repository already contains a substantial Kotlin/Compose Android app and a Supabase control plane. It should be extended rather than replaced.

| Area | What exists | What is not proven |
| --- | --- | --- |
| Android application | Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines/Flow, Hilt, Room, DataStore, and the five requested navigation destinations are present. | Compose rendering and accessibility still need physical-device and accessibility testing. |
| Authentication and devices | Supabase Auth REST calls, device registration, Keystore-backed identity storage, and `friendly_*` migrations are present. | Live sign-in, two-user authorization, revocation, and Realtime behavior have not been verified end to end. |
| Pairing | Expiring invites, hashed pairing codes, approval/rejection/revocation RPCs, QR generation/scanning, gallery decoding, invite sharing, and clipboard paste are present. | Two-phone pairing, replay/rate-limit behavior, and live approval flows remain unverified. |
| Receiver VPN | `FriendlyVpnService`, WireGuard configuration, the maintained `com.wireguard.android:tunnel` backend, VPN consent, DNS/HTTPS probes, statistics, and reconnect logic are present in source. | No physical-device TUN, WireGuard handshake, DNS, HTTPS, UDP, QUIC, IPv4/IPv6, or recovery test has been performed. |
| STUN/TURN | RFC STUN binding and TURN allocation primitives and a server-only TURN credential issuer are present. | There is no complete ICE candidate exchange/nomination, direct encrypted L3 data path, configured coturn service, or TURN-carried WireGuard fallback. |
| Provider gateway | The app deliberately reports stock-phone provider forwarding as unavailable and offers an external-gateway invite flow. | There is no Provider-phone packet ingress, kernel forwarding, NAT, or Provider egress implementation. The external gateway is not the Provider phone. |
| Testing and release | JVM unit tests and GitHub-hosted debug APK CI exist. | There is no two-physical-phone test report, signed release APK, or production readiness evidence. |

The existing fail-closed rule is important: a TUN interface, a WireGuard handshake, or a successful Supabase response is not sufficient to display an internet-connected state. The receiver still requires fresh VPN-network DNS/HTTPS checks, a WireGuard handshake, and nonzero traffic counters. UDP/DNS and QUIC must be reported separately.

## 2. Technical feasibility report

### Android `VpnService` boundary

Android's [VPN guide](https://developer.android.com/develop/connectivity/vpn) describes a VPN app as reading outgoing IP packets from its local TUN interface, processing them, and writing incoming packets back to that interface. The [VpnService API](https://developer.android.com/reference/android/net/VpnService) exposes VPN preparation, TUN establishment, socket protection, and underlying-network selection. It does not expose an app API to enable Linux kernel forwarding, install iptables/NAT rules, or turn the Provider phone into a router for another phone.

Consequently, a stock, non-root Provider phone cannot transparently forward arbitrary receiver IP packets through its mobile-data/Wi-Fi interface merely by creating another `VpnService`. A userspace TCP proxy is not equivalent: it does not transparently carry arbitrary UDP, QUIC, ICMP, IPv6, or full-device traffic. Custom ROMs and rooted devices require a separate, reviewed implementation and testing; they are not assumed to be available.

### Direct P2P and relay are transport mechanisms, not a Provider router

ICE/STUN can discover candidates and establish connectivity between two peers. WebRTC DataChannel or another encrypted transport can carry application data, but neither automatically supplies Provider-side IP forwarding/NAT. TURN can relay peer traffic, but it does not make the Provider phone the internet gateway. A complete design therefore needs both:

1. an authenticated, encrypted peer transport; and
2. a real Provider-side L3 gateway with packet ingress, forwarding/NAT, DNS handling, and internet egress.

Supabase must remain the control plane only. It must never carry VPN packets or be described as the internet relay.

### Feasibility decision

- **Exact objective on a stock Android Provider:** not feasible with the public app APIs. The required kernel forwarding/NAT capability is unavailable without root, a privileged/custom system component, or another authorized gateway.
- **Rooted/custom Provider:** technically possible only with a separately designed and reviewed packet-forwarding implementation. It requires explicit hardware, root/custom-ROM approval, and real-device validation.
- **External authorized WireGuard gateway:** the safest non-root alternative already represented in the app, but its egress is the gateway's egress. It does **not** satisfy the requirement that Receiver traffic exit through the Provider phone and must never be silently substituted for that requirement.
- **Userspace per-app proxy:** possible only as a reduced-scope alternative for explicitly supported protocols. It is not full-device internet sharing and is not an acceptance-criteria solution.

No non-root alternative currently available in this repository meets every final acceptance criterion. The exact Provider-egress requirement therefore remains a hard engineering gate, not a UI task.

## 3. Proposed architecture

```text
Supabase Auth + PostgreSQL + RLS + Realtime
  authentication, device registry, pairing/approval/revocation,
  presence, ICE signaling (future), short-lived TURN credentials
  ---- control metadata only; never VPN packets ----

PROVIDER PHONE                         RECEIVER PHONE
+---------------------------+          +---------------------------+
| Rooted/custom gateway     |          | Android VpnService / TUN  |
| (required for Provider    |          | WireGuard/ICE L3 transport|
|  egress on stock Android) |          +-------------+-------------+
| packet ingress + forwarding|          | direct ICE/STUN path      |
| NAT + DNS + TCP/UDP       |  encrypted | or TURN relay path        |
| Provider internet egress  |  L3 packets|                           |
+-------------+-------------+          +-------------+-------------+
              | direct or relay                  |
              +---- authorized gateway --------+
```

For the exact objective, the Provider-side rooted/custom gateway is mandatory. For the existing external-gateway alternative, the diagram's egress point is the external gateway and the UI must say so explicitly. WebRTC DataChannel is not selected as a shortcut around the L3 gateway requirement.

## 4. Implementation plan and phase gates

1. **Feasibility and primitive proofs (current step).** Preserve working code, document the Android boundary, and run a real UDP STUN exchange test. Do not claim a Provider-to-Receiver packet path from this test.
2. **Control plane hardening.** Add and test ICE candidate signaling, presence, replay/rate-limit protections, and short-lived credential lifecycle with participant-only RLS/RPCs. Verify live Auth and two-user flows before using them as proof.
3. **Transport selection.** Prefer a maintained L3 WireGuard integration for full IP forwarding. If WebRTC DataChannel is considered, specify its packet framing, reliable ordering, congestion control, key exchange, and Android integration first; DataChannel alone is not an L3 VPN.
4. **Provider gateway.** For the exact objective, implement and review rooted/custom packet ingress, forwarding/NAT, DNS, TCP/UDP, IPv4/IPv6, interface selection, and lifecycle. Keep the external-gateway mode separate and clearly labeled.
5. **Receiver VPN integration.** Connect the actual transport to TUN, protect tunnel sockets, handle permission revocation and network changes, and retain fail-closed connectivity/counter checks.
6. **Direct and relay route management.** Implement ICE connectivity checks/nomination, fresh direct-failure detection, automatic TURN fallback, reconnects, and explicit `DIRECT`/`RELAY` state only after a real data-path probe.
7. **Security and UI diagnostics.** Complete authenticated key exchange, replay protection, revocation, secret handling, and meaningful diagnostics without exposing keys or tokens.
8. **Real-device QA and release.** Run the two-phone matrix below, compare public egress IPs, measure performance/recovery, fix critical issues, and only then build a signed release APK.

A phase is not complete because it compiles. Each phase requires the evidence listed in its gate.

## 5. First working networking proof of concept

`app/src/test/java/app/friendly/network/StunClientNetworkTest.kt` starts a real loopback UDP STUN server, sends a real Binding Request through the existing `StunClient`, and validates the transaction and XOR-MAPPED-ADDRESS result. It uses actual sockets and no external service or mock network result.

This proves only the STUN/UDP primitive: datagram I/O, message encoding/parsing, transaction matching, and reflexive address decoding. It does **not** prove ICE, direct P2P, TURN relay, Android `VpnService`, Provider forwarding/NAT, Provider egress, or full-device TCP/UDP/DNS/HTTPS/QUIC support. The required Provider-to-Receiver packet-path proof remains blocked on stock Android.

## Real-device acceptance matrix (not run)

The following must be executed on two physical phones with recorded build IDs, network types, timestamps, and raw results before any acceptance claim:

- secure pairing, approval, replay/rate limiting, revocation, and session termination;
- direct connectivity where NAT permits and automatic relay fallback where configured;
- Receiver public egress IP equals the Provider's public egress IP for the exact Provider-gateway mode;
- TCP, UDP, DNS over UDP/TCP, HTTPS, QUIC where supported, IPv4, and IPv6 where supported;
- Wi-Fi/mobile-data switching, temporary loss, backgrounding, screen lock, VPN permission revocation, and reconnection;
- latency, throughput, packet loss, CPU, memory, battery use, and recovery time;
- cleanup and no leaked routes, sockets, credentials, or active sessions.

No result in this matrix is claimed yet.
