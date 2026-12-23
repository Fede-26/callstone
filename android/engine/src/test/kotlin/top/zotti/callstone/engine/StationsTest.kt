package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import top.zotti.callstone.engine.protocol.Packet

class StationsTest {
    private val stations = Stations()

    private fun hear(line: String, now: Long) = stations.hear(Packet.parseTnc2(line.toByteArray())!!, now)

    @Test
    fun `keeps the last position and status`() {
        hear("N0CALL-9>APRS,qAR,N1CALL:!4903.50N/07201.75W>Mobile", 1000)
        hear("N0CALL-9>APRS,qAR,N1CALL:>On the air", 2000)
        hear("N0CALL-9>APRS,qAR,N1CALL:T#001,1,2,3", 3000)
        val station = stations["N0CALL-9"]!!
        assertEquals("/>", station.position!!.symbol)
        assertEquals(1000L, station.located)
        assertEquals(3000L, station.heard)
        assertEquals("On the air", station.status)
        assertEquals(3, station.packets)
        assertEquals("N0CALL-9>APRS,qAR,N1CALL:T#001,1,2,3", station.raw)
    }

    @Test
    fun `an object has its own entry`() {
        hear("N0CALL>APRS:;LEADER   *092345z4903.50N/07201.75W>", 1000)
        assertEquals("N0CALL", stations["LEADER"]!!.sender)
        assertNull(stations["N0CALL"]!!.position)
        hear("N0CALL>APRS:;LEADER   _092345z4903.50N/07201.75W>", 2000)
        assertFalse(stations["LEADER"]!!.live)
    }

    @Test
    fun `a carried packet belongs to its sender`() {
        hear("N1CALL-10>APRS:}N0CALL>APRS,TCPIP,N1CALL-10*:!4903.50N/07201.75W>", 1000)
        assertNull(stations["N1CALL-10"])
        assertEquals(1000L, stations["N0CALL"]!!.located)
    }

    @Test
    fun `reports only what changed`() {
        hear("N0CALL>APRS:>One", 1000)
        hear("N1CALL>APRS:>Two", 2000)
        val first = stations.changes(0)
        assertEquals(2, first.stations.size)
        hear("N0CALL>APRS:>Three", 3000)
        assertEquals(listOf("N0CALL"), stations.changes(first.revision).stations.map { it.name })
        assertEquals(0, stations.changes(stations.changes(0).revision).stations.size)
    }

    @Test
    fun `starts from saved stations and forgets the old ones`() {
        hear("N0CALL>APRS:>One", 1000)
        hear("N1CALL>APRS:>Two", 2000)
        val restarted = Stations(stations.changes(0).stations)
        restarted.forget(before = 2000)
        assertEquals(listOf("N1CALL"), restarted.changes(0).stations.map { it.name })
    }
}
