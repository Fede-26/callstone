package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import top.zotti.callstone.engine.protocol.Packet

class PacketsTest {
    private val packets = Packets()

    private fun hear(line: String, onAir: Boolean) = packets.add(Packet.parseTnc2(line.toByteArray())!!, 5, onAir)

    @Test
    fun `gives the new packets in order, repeated ones too`() {
        hear("N1CALL>APRS,TCPIP*:>Perché", false)
        hear("N2CALL>APRS:>Hello", true)
        hear("N2CALL>APRS:>Hello", true)
        val all = packets.after(0)
        assertEquals(listOf("N1CALL>APRS,TCPIP*:>Perché", "N2CALL>APRS:>Hello", "N2CALL>APRS:>Hello"), all.map { it.text })
        assertEquals(listOf(false, true, true), all.map { it.onAir })
        assertEquals(all.drop(1), packets.after(all[0].id))
        packets.clear()
        hear("N2CALL>APRS:>Hello", true)
        assertEquals(1, packets.after(all.last().id).size)
    }

    @Test
    fun `keeps what the radio heard while APRS-IS is busy`() {
        hear("N1CALL>APRS:>Radio", true)
        repeat(Packets.SIZE + 5) { hear("N2CALL>APRS:>$it", false) }
        val all = packets.after(0)
        assertEquals("N1CALL>APRS:>Radio", all[0].text)
        assertEquals("N2CALL>APRS:>5", all[1].text)
        assertEquals(Packets.SIZE + 1, all.size)
    }
}
