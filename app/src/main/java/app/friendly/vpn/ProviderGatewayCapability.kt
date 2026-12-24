package app.friendly.vpn

import app.friendly.domain.GatewayCapability
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android exposes no rootless API for enabling kernel forwarding/NAT for another device.
 * This implementation therefore refuses to advertise provider mode on a stock device.
 */
@Singleton
class ProviderGatewayCapability @Inject constructor() {
    fun evaluate(): GatewayCapability = GatewayCapability(
        providerForwardingAvailable = false,
        reason = "Stock Android cannot forward another phone's IP packets through this app. " +
            "Use a privileged rooted gateway or a separately operated WireGuard gateway; " +
            "TCP proxying is not represented as full internet sharing."
    )
}
