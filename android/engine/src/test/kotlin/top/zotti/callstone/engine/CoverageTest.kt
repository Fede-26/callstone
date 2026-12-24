package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.protocol.Packet

class CoverageTest {
    private val coverage = Coverage()

    private fun packet(line: String) = Packet.parseTnc2(line.toByteArray())!!

    @Test
    fun `knows which gateway brought a packet from the radio`() {
        fun gateway(line: String) = Coverage.gateway(packet(line), "N0CALL")
        assertEquals("N1CALL-10", gateway("N0CALL>APRS,N2CALL*,WIDE2-1,qAR,N1CALL-10:>a"))
        assertEquals("N1CALL", gateway("N0CALL>APRS,WIDE1-1,qAO,N1CALL:>a"))
        for (line in listOf("N0CALL>APRS,TCPIP*,qAC,T2TEST:>a", "N0CALL>APRS,qAR,N0CALL:>a", "N3CALL>APRS,qAR,N1CALL:>a", "N0CALL>APRS,qAR:>a")) {
            assertNull(line, gateway(line))
        }
    }

    @Test
    fun `a test ends with an answer or after a minute`() {
        val gated = packet("N0CALL>APRS,qAR,N1CALL:>a")
        // Any packet is good news, also without a test.
        assertFalse(coverage.hear(gated, "N0CALL", 5))
        assertEquals(5L, coverage.heard?.time)
        coverage.begin(1000)
        assertTrue(coverage.waits())
        coverage.left(30_000)
        assertFalse(coverage.waits() || coverage.expire(89_999))
        assertTrue(coverage.expire(90_000))
        assertEquals(90_000L, coverage.silent)
        coverage.begin(100_000)
        coverage.left(100_000)
        assertTrue(coverage.hear(gated, "N0CALL", 110_000))
        assertFalse(coverage.testing)
    }

    @Test
    fun `a test that never sent anything says nothing`() {
        coverage.begin(0)
        assertTrue(coverage.expire(60_000))
        assertNull(coverage.silent)
    }

    @Test
    fun `a cancelled test says nothing`() {
        assertFalse(coverage.cancel())
        coverage.begin(0)
        coverage.left(0)
        assertTrue(coverage.cancel())
        assertFalse(coverage.testing || coverage.expire(60_000))
        assertNull(coverage.silent)
    }
}
