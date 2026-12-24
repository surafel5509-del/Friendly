# Networking architecture and verified scope

See [FEASIBILITY.md](FEASIBILITY.md) for the current assessment, architecture decision, implementation gates, and the limited real-UDP STUN PoC. That PoC is not evidence of Provider internet sharing.

## What Android allows

Android `VpnService` creates a local TUN interface and captures the local phone's traffic. It does **not** expose a supported ordinary-app API to enable `net.ipv4.ip_forward`, install NAT rules, or forward another phone's packets through the provider phone's physical interface. A provider implementation therefore needs an approved native system-tethering path, a privileged/rooted gateway, or a separately operated gateway. Native tethering is device-, privilege-, and entitlement-dependent; see the feasibility report. A TCP proxy is not full IP forwarding and is not represented as such here.

## Receiver data path implemented in source

1. The receiver obtains an approved pairing profile from Supabase.
2. A WireGuard key pair is generated locally; the private key is encrypted with Android Keystore.
3. Android VPN consent is requested with `VpnService.prepare()`.
4. The maintained `com.wireguard.android:tunnel` `GoBackend` creates the userspace TUN interface and protects its UDP sockets.
5. `FriendlyVpnService` supplies the foreground notification and lifecycle wrapper.
6. The controller waits for a VPN-network callback, resolves DNS, performs an HTTPS connectivity check, and requires a WireGuard handshake plus nonzero traffic counters.
7. Only then does the state machine enter `CONNECTED`. A TUN interface or WireGuard handshake alone is insufficient.
8. Live counters come from `GoBackend.getStatistics`; rates are calculated from counter deltas. Room stores measured samples and session history.

The HTTPS gate does not certify every protocol. A separate UDP/DNS probe is reported independently. QUIC is not certified by this implementation. IPv4 and IPv6 are supported by the WireGuard configuration and STUN address codec where the gateway and network permit them.

## Direct connectivity and relay

`StunClient` implements RFC 5389 binding requests and IPv4/IPv6 XOR-address decoding. `TurnClient` implements a UDP TURN Allocate request with RFC 5766 long-term credential derivation (`MD5(username:realm:password)`), MESSAGE-INTEGRITY, and FINGERPRINT. The Supabase `turn-credentials` Edge Function can issue short-lived credentials to a separately operated coturn server using `use-auth-secret`; its participant-only approved-session RPC replaces the direct table read that the hardening migration revokes.

These are real protocol primitives, **not a completed ICE or TURN-carried WireGuard data path**. Full ICE candidate negotiation, connectivity checks, nomination, and a TURN-to-WireGuard bridge remain engineering work. No direct/relay route is displayed as active without a fresh successful probe and an actual data path. Supabase Realtime is never a bandwidth relay.

## Provider gateway

`ProviderGatewayCapability` deliberately returns unavailable for an ordinary app-initiated Provider forward on stock Android; native system tethering is a separate, constrained path documented in the feasibility report. The Connect screen instead offers an **external gateway invite** flow: the operator supplies a separately operated gateway's public WireGuard key, endpoint, and routes, registers the phone as a pairing participant, and creates a real pairing session. The phone is not represented as the forwarding gateway. The gateway must be reviewed and authorized to configure forwarding/NAT and install the receiver peer; supplying its public configuration does not prove that it is reachable or secure. Rooted-device and server-gateway implementations require separate security review and real-device testing.

## Test matrix still required

Use two physical phones and record results for: pairing approval/revocation; direct and relay paths; HTTPS; DNS over TCP and UDP; TCP; UDP; QUIC; IPv4/IPv6; Wi-Fi/mobile switching; disconnect/reconnect; background lifecycle; battery use; and cleanup after VPN permission denial. Do not mark these complete from UI tests or a successful TUN creation.
