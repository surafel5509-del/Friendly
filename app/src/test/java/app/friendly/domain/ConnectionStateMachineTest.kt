package app.friendly.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionStateMachineTest {
    @Test fun `tunnel up is not connected`() {
        val machine = ConnectionStateMachine()
        machine.transition(ConnectionEvent.START)
        machine.transition(ConnectionEvent.TUNNEL_UP)
        assertEquals(ConnectionStatus.VERIFYING, machine.status)
    }

    @Test fun `only verified probe enters connected`() {
        val machine = ConnectionStateMachine()
        machine.transition(ConnectionEvent.START)
        machine.transition(ConnectionEvent.TUNNEL_UP)
        machine.transition(ConnectionEvent.VERIFIED)
        assertEquals(ConnectionStatus.CONNECTED, machine.status)
    }

    @Test fun `invalid verified event fails closed`() {
        val machine = ConnectionStateMachine()
        machine.transition(ConnectionEvent.VERIFIED)
        assertEquals(ConnectionStatus.DISCONNECTED, machine.status)
    }
}
