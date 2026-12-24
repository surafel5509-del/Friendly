package app.friendly.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {
    private val generator = PairingCodeGenerator()

    @Test fun `invite round trip and hash`() {
        val id = UUID.randomUUID().toString()
        val invite = generator.invite(id)
        assertEquals(invite, PairingCodeGenerator.parseInvite(invite.toUri()))
        assertTrue(PairingCodeGenerator.matches(id, invite.code, PairingCodeGenerator.hash(id, invite.code)))
        assertFalse(PairingCodeGenerator.matches(id, invite.code, PairingCodeGenerator.hash(id, "23456789ABCDEFGHJKMNP")))
    }

    @Test fun `codes are unique and malformed invites are rejected`() {
        assertNotEquals(generator.generate(), generator.generate())
        assertNull(PairingCodeGenerator.parseInvite("https://example.com/not-friendly"))
        assertNull(PairingCodeGenerator.parseInvite("friendly://pair/not-a-uuid?code=23456789ABCDEFGHJKMNP"))
    }
}
