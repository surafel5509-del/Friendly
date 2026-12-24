package app.friendly.vpn

import app.friendly.domain.TunnelProfile
import com.wireguard.config.Config
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WireGuardConfigFactory @Inject constructor() {
    fun create(profile: TunnelProfile): Config {
        val interfaceBuilder = Interface.Builder()
            .addAddress(InetNetwork.parse(profile.address))
            .parsePrivateKey(profile.privateKeyBase64)
            .setMtu(profile.mtu)
        if (profile.dnsServers.isNotEmpty()) {
            interfaceBuilder.parseDnsServers(profile.dnsServers.joinToString(","))
        }
        val endpointHost = profile.endpointHost.removePrefix("[").removeSuffix("]")
        val endpoint = if (endpointHost.contains(':')) {
            "[$endpointHost]:${profile.endpointPort}"
        } else "$endpointHost:${profile.endpointPort}"
        val peer = Peer.Builder()
            .parsePublicKey(profile.gatewayPublicKeyBase64)
            .parseEndpoint(endpoint)
            .parseAllowedIPs(profile.allowedIps.joinToString(","))
            .setPersistentKeepalive(profile.persistentKeepaliveSeconds)
            .build()
        return Config.Builder()
            .setInterface(interfaceBuilder.build())
            .addPeer(peer)
            .build()
    }
}
