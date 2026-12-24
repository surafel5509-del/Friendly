package app.friendly.domain

/**
 * A fail-closed state machine. In particular, TUNNEL_UP only enters VERIFYING; it never enters
 * CONNECTED. The latter requires a separate VERIFIED event from the connectivity probe.
 */
class ConnectionStateMachine(initial: ConnectionStatus = ConnectionStatus.DISCONNECTED) {
    private var current: ConnectionStatus = initial

    val status: ConnectionStatus get() = current

    @Synchronized
    fun transition(event: ConnectionEvent): ConnectionStatus {
        val next = when (current to event) {
            ConnectionStatus.DISCONNECTED to ConnectionEvent.START -> ConnectionStatus.CONNECTING
            ConnectionStatus.DISCONNECTED to ConnectionEvent.RESET -> ConnectionStatus.DISCONNECTED
            ConnectionStatus.CONNECTING to ConnectionEvent.TUNNEL_UP -> ConnectionStatus.VERIFYING
            ConnectionStatus.CONNECTING to ConnectionEvent.CONNECTION_LOST -> ConnectionStatus.RECONNECTING
            ConnectionStatus.CONNECTING to ConnectionEvent.STOP -> ConnectionStatus.DISCONNECTING
            ConnectionStatus.CONNECTING to ConnectionEvent.FAIL -> ConnectionStatus.ERROR
            ConnectionStatus.VERIFYING to ConnectionEvent.VERIFIED -> ConnectionStatus.CONNECTED
            ConnectionStatus.VERIFYING to ConnectionEvent.CONNECTION_LOST -> ConnectionStatus.RECONNECTING
            ConnectionStatus.VERIFYING to ConnectionEvent.STOP -> ConnectionStatus.DISCONNECTING
            ConnectionStatus.VERIFYING to ConnectionEvent.FAIL -> ConnectionStatus.ERROR
            ConnectionStatus.CONNECTED to ConnectionEvent.CONNECTION_LOST -> ConnectionStatus.RECONNECTING
            ConnectionStatus.CONNECTED to ConnectionEvent.STOP -> ConnectionStatus.DISCONNECTING
            ConnectionStatus.CONNECTED to ConnectionEvent.FAIL -> ConnectionStatus.ERROR
            ConnectionStatus.RECONNECTING to ConnectionEvent.RETRY -> ConnectionStatus.CONNECTING
            ConnectionStatus.RECONNECTING to ConnectionEvent.TUNNEL_UP -> ConnectionStatus.VERIFYING
            ConnectionStatus.RECONNECTING to ConnectionEvent.STOP -> ConnectionStatus.DISCONNECTING
            ConnectionStatus.RECONNECTING to ConnectionEvent.FAIL -> ConnectionStatus.ERROR
            ConnectionStatus.DISCONNECTING to ConnectionEvent.STOPPED -> ConnectionStatus.DISCONNECTED
            ConnectionStatus.DISCONNECTING to ConnectionEvent.FAIL -> ConnectionStatus.ERROR
            ConnectionStatus.ERROR to ConnectionEvent.RETRY -> ConnectionStatus.CONNECTING
            ConnectionStatus.ERROR to ConnectionEvent.RESET -> ConnectionStatus.DISCONNECTED
            else -> current
        }
        current = next
        return current
    }

    @Synchronized
    fun reset() {
        current = ConnectionStatus.DISCONNECTED
    }
}
