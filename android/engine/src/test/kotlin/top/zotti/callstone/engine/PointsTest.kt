package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.protocol.Packet

class PointsTest {
    private val minute = 60_000L
    private val points = Points()
    private val water = Point("WATER 1", 45.5025, -9.1235, "/w", "Cold", 0, 120 * minute)

    private fun packet(line: String) = Packet.parseTnc2(line.toByteArray())!!

    /** What leaves in each minute, from [from] to [to]. */
    private fun run(from: Long, to: Long) = (from..to).flatMap { m ->
        points.due(m * minute).points.map { point ->
            points.left(point, m * minute)
            m to String(point.report(m * minute)).substring(1, 11)
        }
    }

    @Test
    fun `writes an object with its time`() {
        assertEquals(";WATER 1  *010000z4530.15N/00907.41WwCold", String(water.report(0)))
        assertEquals(";WATER 1  _010200z4530.15N/00907.41WwCold", String(water.report(120 * minute)))
    }

    @Test
    fun `refuses what does not fit in a packet`() {
        for (name in listOf("", "TEN LETTER", " A", "ACQUÀ", "A\n")) assertThrows(name, IllegalArgumentException::class.java) { water.copy(name = name) }
        assertThrows(IllegalArgumentException::class.java) { water.copy(comment = "a".repeat(44)) }
        assertThrows(IllegalArgumentException::class.java) { water.copy(comment = "a\nb") }
        assertThrows(IllegalArgumentException::class.java) { water.copy(until = 1441 * minute) }
        assertThrows(IllegalArgumentException::class.java) { water.copy(until = 0) }
    }

    @Test
    fun `repeats a point, then removes it at its end`() {
        points.put(water)
        val live = (0L..60 step 10).toList() + 90
        assertEquals(live.map { it to "WATER 1  *" } + listOf(120L, 121L, 122L).map { it to "WATER 1  _" }, run(0, 200))
        assertEquals(emptyList<Point>(), points.all())
    }

    @Test
    fun `removes a point when the user asks, also after a long time without a connection`() {
        points.put(water)
        run(0, 0)
        points.remove("WATER 1", 5 * minute)
        assertEquals(listOf(5L, 6L, 7L).map { it to "WATER 1  _" }, run(5, 30))
        points.put(water)
        run(0, 0)
        assertEquals(listOf(5000L, 5001L, 5002L).map { it to "WATER 1  _" }, run(5000, 5010))
    }

    @Test
    fun `forgets at once a point that nobody received`() {
        points.put(water)
        points.remove("WATER 1", 0)
        assertEquals(emptyList<Point>(), points.all())
        points.put(water)
        assertTrue(points.due(120 * minute).changed)
        assertEquals(emptyList<Point>(), points.all())
    }

    @Test
    fun `the user can give up a removal that cannot leave`() {
        points.put(water)
        run(0, 0)
        points.remove("WATER 1", minute)
        points.remove("WATER 1", minute)
        assertEquals(emptyList<Point>(), points.all())
    }

    @Test
    fun `a new point takes the place of the old one`() {
        points.put(water)
        run(0, 0)
        points.put(water.copy(latitude = 46.0, since = minute, next = minute))
        assertEquals(46.0, points.all().single().latitude, 0.0)
        // Others have it, so its removal must leave even if the new place never did.
        points.remove("WATER 1", minute)
        assertEquals(3, run(1, 9).count { it.second.endsWith("_") })
    }

    @Test
    fun `a removal is not lost while a report leaves`() {
        points.put(water)
        val point = points.due(0).points.single()
        points.put(water.copy(comment = "Warm"))
        points.left(point, 0)
        assertEquals("Warm", points.due(0).points.single().comment)
    }

    @Test
    fun `leaves a name to the station that takes it`() {
        points.put(water)
        val other = packet("N1CALL>APRS:;WATER 1  *010000z4530.15N/00907.41Ew")
        // It was there before: the user took its name knowingly.
        assertFalse(points.hear(other, "N0CALL"))
        run(0, 0)
        assertFalse(points.hear(packet("N0CALL>APZCST,N2CALL*:;WATER 1  *010000z4530.15N/00907.41Ew"), "N0CALL"))
        assertFalse(points.hear(packet("N1CALL>APRS:;water 1  *010000z4530.15N/00907.41Ew"), "N0CALL"))
        assertTrue(points.hear(packet("N3CALL>APRS:}N1CALL>APRS,TCPIP,N3CALL*:;WATER 1  *010000z4530.15N/00907.41Ew"), "N0CALL"))
        assertEquals("N1CALL", points.all().single().owner)
        assertEquals(emptyList<Any>(), run(1, 300))
        points.remove("WATER 1", 0)
        assertEquals(emptyList<Point>(), points.all())
    }
}
