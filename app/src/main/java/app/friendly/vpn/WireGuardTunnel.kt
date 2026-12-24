package app.friendly.vpn

import com.wireguard.android.backend.Tunnel

class WireGuardTunnel(private val listener: (Tunnel.State) -> Unit) : Tunnel {
    override fun getName(): String = "friendly0"
    override fun onStateChange(newState: Tunnel.State) = listener(newState)
}
