package app.friendly.vpn

import android.content.Context
import app.friendly.data.ConnectionSessionRepository
import app.friendly.data.preferences.AppPreferences
import app.friendly.domain.ConnectionEvent
import app.friendly.domain.ConnectionSession
import app.friendly.domain.ConnectionStateData
import app.friendly.domain.ConnectionStatus
import app.friendly.domain.TunnelProfile
import app.friendly.domain.UsageStatistics
import app.friendly.domain.UsageSnapshot
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WireGuardConnectionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val configFactory: WireGuardConfigFactory,
    private val probe: TunnelConnectivityProbe,
    private val sessions: ConnectionSessionRepository,
    preferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMachine = app.friendly.domain.ConnectionStateMachine()
    private val _state = MutableStateFlow(ConnectionStateData())
    val state: StateFlow<ConnectionStateData> = _state.asStateFlow()

    private val backend: GoBackend by lazy { GoBackend(VpnContextWrapper(context)) }
    private val tunnel = WireGuardTunnel { tunnelState ->
        when (tunnelState) {
            Tunnel.State.UP -> scope.launch { onTunnelUp() }
            Tunnel.State.DOWN -> scope.launch { onTunnelDown() }
            else -> Unit
        }
    }
    private val usage = UsageStatistics()
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeProfile: TunnelProfile? = null
    private var activeSession: ConnectionSession? = null
    private var lastPersistedSample: Long = 0L
    private var failureCount = 0
    private var reconnectionCount = 0
    private var stopping = false
    private var dataLimitReached = false
    private var dataLimitBytes: Long = 0L
    var autoReconnect: Boolean = true

    init {
        scope.launch {
            preferences.snapshot.collect {
                autoReconnect = it.autoReconnect
                dataLimitBytes = it.dataLimitBytes
            }
        }
    }

    fun connect(profile: TunnelProfile) = startConnection(profile, isReconnect = false)

    fun disconnect() {
        if (stopping) return
        stopping = true
        reconnectJob?.cancel()
        connectJob?.cancel()
        statsJob?.cancel()
        scope.launch {
            when (stateMachine.status) {
                ConnectionStatus.DISCONNECTED -> Unit
                ConnectionStatus.ERROR -> stateMachine.transition(ConnectionEvent.RESET)
                else -> {
                    stateMachine.transition(ConnectionEvent.STOP)
                    _state.update { it.copy(status = stateMachine.status, message = "Disconnecting") }
                }
            }
            try { backend.setState(tunnel, Tunnel.State.DOWN, null) } catch (_: Exception) { }
            runCatching { finishActiveSession("Disconnected by user") }
            if (stateMachine.status != ConnectionStatus.DISCONNECTED) {
                stateMachine.transition(ConnectionEvent.STOPPED)
            }
            _state.update { ConnectionStateData(status = ConnectionStatus.DISCONNECTED) }
            activeProfile = null
            activeSession = null
            stopping = false
        }
    }

    private fun startConnection(profile: TunnelProfile, isReconnect: Boolean) {
        if (connectJob?.isActive == true || stopping) return
        activeProfile = profile
        if (!isReconnect) {
            failureCount = 0
            reconnectionCount = 0
            dataLimitReached = false
            usage.reset()
        }
        connectJob = scope.launch {
            when (stateMachine.status) {
                ConnectionStatus.DISCONNECTED -> stateMachine.transition(ConnectionEvent.START)
                ConnectionStatus.ERROR, ConnectionStatus.RECONNECTING -> stateMachine.transition(ConnectionEvent.RETRY)
                else -> Unit
            }
            _state.update {
                ConnectionStateData(
                    status = stateMachine.status,
                    pairingSessionId = profile.sessionId,
                    failureCount = failureCount,
                    reconnectionCount = reconnectionCount
                )
            }
            try {
                val config = withContext(Dispatchers.IO) { configFactory.create(profile) }
                backend.setState(tunnel, Tunnel.State.UP, config)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                fail(error)
            }
        }
    }

    private suspend fun onTunnelUp() {
        val profile = activeProfile ?: return
        if (stopping || stateMachine.status == ConnectionStatus.DISCONNECTING ||
            stateMachine.status == ConnectionStatus.CONNECTED || stateMachine.status == ConnectionStatus.VERIFYING ||
            stateMachine.status == ConnectionStatus.DISCONNECTED || stateMachine.status == ConnectionStatus.ERROR
        ) return
        stateMachine.transition(ConnectionEvent.TUNNEL_UP)
        _state.update { it.copy(status = stateMachine.status, message = "Verifying internet through the tunnel") }
        startStats()
        try {
            val probeReport = probe.probe()
            val verifiedStats = awaitVerifiedStats()
            stateMachine.transition(ConnectionEvent.VERIFIED)
            _state.update {
                it.copy(
                    status = stateMachine.status,
                    usage = verifiedStats,
                    message = if (probeReport.udpDnsResolved) {
                        "HTTPS and UDP/DNS verified through WireGuard; QUIC not certified"
                    } else {
                        "HTTPS verified through WireGuard; UDP/DNS and QUIC not verified"
                    },
                    failureCount = failureCount,
                    reconnectionCount = reconnectionCount
                )
            }
            startActiveSession(profile)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            fail(error)
        }
    }

    private suspend fun awaitVerifiedStats(): UsageSnapshot {
        for (attempt in 0 until 10) {
            val statistics = backend.getStatistics(tunnel)
            val handshake = statistics.peers().maxOfOrNull { peer ->
                statistics.peer(peer)?.latestHandshakeEpochMillis ?: 0L
            } ?: 0L
            val snapshot = usage.update(statistics.totalRx(), statistics.totalTx(), System.currentTimeMillis(), handshake)
            if (handshake > 0L && statistics.totalRx() + statistics.totalTx() > 0L) return snapshot
            delay(500L)
        }
        throw IllegalStateException("WireGuard handshake or traffic counters did not confirm the data path")
    }

    private fun startStats() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                try {
                    val statistics = backend.getStatistics(tunnel)
                    val handshake = statistics.peers().maxOfOrNull { peer ->
                        statistics.peer(peer)?.latestHandshakeEpochMillis ?: 0L
                    } ?: 0L
                    val snapshot = usage.update(statistics.totalRx(), statistics.totalTx(), System.currentTimeMillis(), handshake)
                    _state.update { it.copy(usage = snapshot) }
                    if (dataLimitBytes > 0L && snapshot.rxBytes + snapshot.txBytes >= dataLimitBytes && !dataLimitReached) {
                        limitReached()
                        return@launch
                    }
                    val session = activeSession
                    if (session != null && snapshot.sampledAt - lastPersistedSample >= 5_000L &&
                        (snapshot.rxBytes != 0L || snapshot.txBytes != 0L)
                    ) {
                        lastPersistedSample = snapshot.sampledAt
                        sessions.recordUsage(session.id, snapshot)
                    }
                } catch (_: Exception) {
                    // A real tunnel-down callback drives reconnection; polling errors stay quiet.
                }
                delay(1_000L)
            }
        }
    }

    private suspend fun startActiveSession(profile: TunnelProfile) {
        try {
            activeSession = sessions.start(profile.sessionId)
            lastPersistedSample = 0L
        } catch (_: Exception) {
            _state.update { it.copy(message = "Connected; session history could not be synchronized") }
        }
    }

    private suspend fun onTunnelDown() {
        if (stopping || stateMachine.status == ConnectionStatus.DISCONNECTED ||
            stateMachine.status == ConnectionStatus.DISCONNECTING
        ) return
        if (stateMachine.status == ConnectionStatus.ERROR) {
            scheduleReconnect()
            return
        }
        reconnectionCount += 1
        failureCount += 1
        stateMachine.transition(ConnectionEvent.CONNECTION_LOST)
        _state.update {
            it.copy(
                status = stateMachine.status,
                message = "Tunnel interrupted; reconnecting with backoff",
                reconnectionCount = reconnectionCount,
                failureCount = failureCount
            )
        }
        runCatching { finishActiveSession("Tunnel interrupted") }
        scheduleReconnect()
    }

    private suspend fun fail(error: Throwable) {
        if (stopping) return
        failureCount += 1
        if (stateMachine.status != ConnectionStatus.DISCONNECTING && stateMachine.status != ConnectionStatus.ERROR) {
            stateMachine.transition(ConnectionEvent.FAIL)
        }
        _state.update {
            it.copy(
                status = if (stateMachine.status == ConnectionStatus.DISCONNECTED) ConnectionStatus.ERROR else stateMachine.status,
                message = error.friendlyMessage(),
                failureCount = failureCount,
                reconnectionCount = reconnectionCount
            )
        }
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        statsJob?.cancel()
        runCatching { finishActiveSession(error.friendlyMessage()) }
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        val profile = activeProfile ?: return
        if (!autoReconnect || reconnectJob?.isActive == true || failureCount >= 5 || stopping) return
        reconnectJob = scope.launch {
            val delayMillis = (2_000L shl (reconnectionCount.coerceAtLeast(1) - 1).coerceAtMost(4)).coerceAtMost(30_000L)
            delay(delayMillis)
            if (!stopping && activeProfile == profile) startConnection(profile, isReconnect = true)
        }
    }

    private suspend fun limitReached() {
        dataLimitReached = true
        stopping = true
        if (stateMachine.status != ConnectionStatus.DISCONNECTING && stateMachine.status != ConnectionStatus.ERROR) {
            stateMachine.transition(ConnectionEvent.FAIL)
        }
        _state.update { it.copy(status = stateMachine.status, message = "Data limit reached; tunnel stopped") }
        statsJob?.cancel()
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        runCatching { finishActiveSession("Data limit reached") }
        activeProfile = null
        stopping = false
    }

    private suspend fun finishActiveSession(error: String?) {
        val session = activeSession ?: return
        val snapshot = _state.value.usage ?: return
        sessions.finish(
            session = session,
            usageSnapshot = snapshot,
            method = _state.value.method,
            failureCount = failureCount,
            reconnectionCount = reconnectionCount,
            failureMessage = error
        )
        activeSession = null
    }

    private fun Throwable.friendlyMessage(): String = when (this) {
        is SecurityException -> "Android VPN permission was denied or another VPN is active"
        is IllegalStateException -> message ?: "The tunnel could not be established"
        else -> "The tunnel could not be established. Check the gateway and network connection."
    }
}
