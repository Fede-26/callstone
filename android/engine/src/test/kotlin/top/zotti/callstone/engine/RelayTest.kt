package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import top.zotti.callstone.engine.protocol.Packet

class RelayTest {
    private val minute = 60_000L
    private val digipeater = Digipeater()
    private val gateway = Gateway()

    private fun packet(line: String) = Packet.parseTnc2(line.toByteArray(Charsets.ISO_8859_1))!!

    private fun repeat(line: String, now: Long = 0) = digipeater.repeat(packet(line), "N0CALL-1", now)?.let { String(it.toTnc2()) }

    private fun up(line: String, answers: Boolean = true, now: Long = 0) =
        gateway.toInternet(packet(line), "N0CALL-1", answers, now)?.let { String(it.toTnc2()) }

    private fun down(line: String, now: Long = 0) =
        gateway.toRadio(packet(line), "N0CALL-1", "APZCST", listOf("WIDE1-1"), now)?.let { String(it.toTnc2()) }

    @Test
    fun `repeats who asks for a fill-in digipeater or for this one`() {
        assertEquals("N1CALL>APRS,N0CALL-1*,WIDE2-1:>a", repeat("N1CALL>APRS,WIDE1-1,WIDE2-1:>a"))
        assertEquals("N1CALL>APRS,N2CALL,N0CALL-1*:>b", repeat("N1CALL>APRS,N2CALL*,N0CALL-1:>b"))
    }

    @Test
    fun `leaves the other packets alone`() {
        for (path in listOf("", ",WIDE2-1", ",WIDE2-2", ",WIDE1", ",N2CALL*,WIDE2-1", ",N2CALL,WIDE1-1", ",WIDE1-1*", ",N0CALL-1*")) {
            assertNull(path, repeat("N1CALL>APRS$path:>a"))
        }
        assertNull(repeat("N0CALL-1>APRS,WIDE1-1:>a"))
    }

    @Test
    fun `repeats a packet once, whatever way it comes`() {
        assertNotNull(repeat("N1CALL>APRS,WIDE1-1:>a"))
        assertNull(repeat("N1CALL>APRS,WIDE1-1:>a", 29_999))
        assertNull(repeat("N1CALL>APRS,N2CALL*,WIDE1-1:>a", 29_999))
        assertNotNull(repeat("N1CALL>APRS,WIDE1-1:>b", 29_999))
        assertNotNull(repeat("N1CALL>APRS,WIDE1-1:>a", 30_000))
    }

    @Test
    fun `passes to the Internet what the radio hears`() {
        assertEquals("N1CALL>APRS,N2CALL*,WIDE2-1,qAR,N0CALL-1:>a", up("N1CALL>APRS,N2CALL*,WIDE2-1:>a"))
        assertEquals("N1CALL>APRS,qAO,N0CALL-1:>a", up("N1CALL>APRS:>a", answers = false))
        // The station inside, without its gateway.
        assertEquals("N3CALL>APRS,N4CALL*,qAR,N0CALL-1:>a", up("N2CALL>APRS:}N3CALL>APRS,N4CALL*:>a"))
    }

    @Test
    fun `keeps away from the Internet what must stay on the radio`() {
        val lines = listOf(
            "N1CALL>APRS,TCPIP*:>a", "N1CALL>APRS,TCPXX*:>a", "N1CALL>APRS,WIDE1-1,NOGATE:>a", "N1CALL>APRS,RFONLY:>a", "N1CALL>APRS:?APRS?",
            "N2CALL>APRS:}N1CALL>APRS,TCPIP,N2CALL*:>a", "N2CALL>APRS:}broken", "N0CALL-1>APRS,N2CALL*:>a", "N1CALL>APRS:>" + "a".repeat(500),
        )
        for (line in lines) assertNull(line, up(line))
    }

    @Test
    fun `a line ending cannot start another packet`() {
        val packet = Packet("N1CALL", "APRS", emptyList(), ">a\r\nN9CALL>APRS:>false".toByteArray())
        assertEquals("N1CALL>APRS,qAR,N0CALL-1:>a", String(gateway.toInternet(packet, "N0CALL-1", true, 0)!!.toTnc2()))
    }

    private val message = "N5CALL>APRS,TCPIP*,qAC,T2TEST::N1CALL   :Hello{1"

    @Test
    fun `brings to the radio the messages for a station nearby, then the position of who wrote`() {
        val position = "N5CALL>APRS,TCPIP*,qAC,T2TEST:=4530.15N/00907.41E-"
        assertNull(down(message))
        up("N1CALL>APRS,N2CALL,N3CALL*:>a")
        assertNull(down(position))
        assertEquals("N0CALL-1>APZCST,WIDE1-1:}N5CALL>APRS,TCPIP,N0CALL-1*::N1CALL   :Hello{1", down(message))
        assertEquals("N0CALL-1>APZCST,WIDE1-1:}N5CALL>APRS,TCPIP,N0CALL-1*:=4530.15N/00907.41E-", down(position))
        assertNull(down(position))
        assertNotNull(down("N5CALL>APRS,TCPIP*,qAC,T2TEST::N1CALL   :ack7"))
        assertNull(down("N5CALL>APRS,TCPIP*,qAC,T2TEST:>Hello"))
        assertNull(down(message, 60 * minute))
    }

    @Test
    fun `keeps a message away from the radio when nobody needs it there`() {
        up("N1CALL>APRS,N2CALL,N3CALL,N4CALL*:>too far")
        assertNull(down(message))
        up("N1CALL>APRS:>near")
        assertNull(down(message.replace("TCPIP*", "TCPXX*")))
        assertNull(down(message.replace("qAC", "NOGATE,qAC")))
        assertNull(down(message.replace("N1CALL   ", "N0CALL-1 ")))
        assertNotNull(down(message))
        // The writer is on the radio too: the other one heard it already.
        up("N5CALL>APRS:>near")
        assertNull(down(message))
        // This one reads its messages on the Internet.
        assertNull(down("N1CALL>APRS,TCPIP*,qAC,T2TEST:>online"))
        assertNull(down(message.replace("N5CALL", "N6CALL")))
    }

    @Test
    fun `does not fill the channel`() {
        up("N1CALL>APRS:>near")
        fun passed(from: Long) = (0 until 10).count { down(message, from + it) != null }
        assertEquals(listOf(6, 6, 6, 2), (0L..3L).map { passed(it * minute) })
        assertEquals(6, passed(5 * minute + 10))
    }
}
