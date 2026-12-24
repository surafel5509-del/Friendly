package app.friendly.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

data class ConnectivityProbeReport(
    val vpnNetwork: Boolean,
    val dnsResolved: Boolean,
    val httpsStatus: Int,
    val udpDnsResolved: Boolean = false
)

@Singleton
class TunnelConnectivityProbe @Inject constructor(
    @ApplicationContext private val context: Context,
    private val udpDnsProbe: UdpDnsProbe
) {
    suspend fun probe(): ConnectivityProbeReport = withContext(Dispatchers.IO) {
        check(VpnService.prepare(context) == null) { "Android VPN permission has not been granted" }
        val network = awaitVpnNetwork()
        val capabilities = connectivityManager.getNetworkCapabilities(network)
        check(capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        ) { "The active network is not the Friendly VPN" }
        // Network.getAllByName requires API 29. On older releases use the explicit
        // network-bound UDP probe instead of accidentally resolving through another network.
        val udpDnsResolved = udpDnsProbe.probe(network)
        val dnsResolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val dns = network.getAllByName("connectivitycheck.gstatic.com")
            check(dns.isNotEmpty()) { "DNS did not resolve through the tunnel" }
            true
        } else {
            udpDnsResolved
        }
        val connection = network.openConnection(URL("https://connectivitycheck.gstatic.com/generate_204")) as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            val status = connection.responseCode
            check(status == HttpURLConnection.HTTP_NO_CONTENT) { "Tunnel HTTPS check returned HTTP $status" }
            ConnectivityProbeReport(true, dnsResolved, status, udpDnsResolved)
        } finally {
            connection.disconnect()
        }
    }

    private val connectivityManager: ConnectivityManager
        get() = context.getSystemService(ConnectivityManager::class.java)

    private suspend fun awaitVpnNetwork(): Network {
        connectivityManager.allNetworks.firstOrNull { isVpn(it) }?.let { return it }
        return withTimeout(10_000L) {
            suspendCancellableCoroutine { continuation ->
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .build()
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (isVpn(network) && continuation.isActive) {
                            continuation.resume(network)
                            runCatching { connectivityManager.unregisterNetworkCallback(this) }
                        }
                    }
                }
                continuation.invokeOnCancellation {
                    runCatching { connectivityManager.unregisterNetworkCallback(callback) }
                }
                connectivityManager.registerNetworkCallback(request, callback)
            }
        }
    }

    private fun isVpn(network: Network): Boolean {
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }
}
