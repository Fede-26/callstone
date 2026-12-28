package top.zotti.callstone.engine.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Examples marked "spec" come from APRS Protocol Reference 1.0.1, with invented callsigns. */
class ReportTest {
    private fun parse(info: String, destination: String = "APRS", source: String = "N0CALL") =
        Report.parse(Packet(source, destination, emptyList(), info.bytes()))

    private fun location(info: String, destination: String = "APRS") = (parse(info, destination) as Report.Location).position

    private fun at(latitude: Double, longitude: Double, position: Position) {
        assertEquals(latitude, position.latitude, 0.0001)
        assertEquals(longitude, position.longitude, 0.0001)
    }

    @Test
    fun `plain position with altitude (spec)`() {
        val position = location("!4903.50N/07201.75W-Test /A=001234")
        at(49.05833, -72.02917, position)
        assertEquals("/-", position.symbol)
        assertEquals("Test", position.comment)
        assertEquals(376.12, position.altitudeM!!, 0.01)
        assertEquals(0, position.ambiguity)
    }

    @Test
    fun `plain position with time, course and speed (spec)`() {
        val position = location("@092345z4903.50N/07201.75W>088/036")
        at(49.05833, -72.02917, position)
        assertEquals(88, position.course)
        assertEquals(66.67, position.speedKmh!!, 0.01)
        assertEquals("", position.comment)
    }

    @Test
    fun `southern and eastern hemispheres`() = at(-33.5, 151.25, location("=3330.00S/15115.00E-"))

    @Test
    fun `hidden digits give the centre of the area`() {
        at(49 + 3.55 / 60, -(72 + 1.75 / 60), location("!4903.5 N/07201.7 W-"))
        at(49 + 3.5 / 60, -(72 + 1.5 / 60), location("!4903.  N/07201.  W-"))
        at(49 + 5.0 / 60, -(72 + 5.0 / 60), location("!490 .  N/0720 .  W-"))
        val widest = location("!49  .  N/072  .  W-")
        at(49.5, -72.5, widest)
        assertEquals(4, widest.ambiguity)
    }

    @Test
    fun `the latitude decides how many digits are hidden`() =
        at(49 + 3.5 / 60, -(72 + 1.5 / 60), location("!4903.  N/07201.75W-"))

    @Test
    fun `compressed position with course and speed (spec)`() {
        val position = location("=/5L!!<*e7>7P[")
        at(49.5, -72.75, position)
        assertEquals("/>", position.symbol)
        assertEquals(88, position.course)
        assertEquals(36.2 * 1.852, position.speedKmh!!, 0.1)
    }

    @Test
    fun `compressed position with altitude, range or nothing (spec)`() {
        val altitude = location("=/5L!!<*e7OS]S")
        assertEquals(10004 * 0.3048, altitude.altitudeM!!, 1.0)
        assertNull(altitude.speedKmh)

        val range = location("@092345z/5L!!<*e7>{?!")
        at(49.5, -72.75, range)
        assertNull(range.course)

        val bare = location("=/5L!!<*e7> sTComment")
        assertEquals("Comment", bare.comment)
        assertNull(bare.course)
    }

    @Test
    fun `compressed position with a numeric overlay`() = assertEquals("3>", location("!d5L!!<*e7>7P[").symbol)

    @Test
    fun `the wind of a weather station is not a movement`() {
        val position = location("!4903.50N/07201.75W_220/004g005t077")
        assertNull(position.course)
        assertEquals("220/004g005t077", position.comment)
        assertNull(location("=/5L!!<*e7_7P[g005t077").speedKmh)
    }

    @Test
    fun `Mic-E (spec)`() {
        val position = location("`(_fl\"Oj/Monitoring", destination = "S32UVT")
        at(33 + 25.64 / 60, -(112 + 7.74 / 60), position)
        assertEquals("/j", position.symbol)
        assertEquals(251, position.course)
        assertEquals(0.0, position.speedKmh!!, 0.0)
        assertEquals(MicE.Status.RETURNING, position.status)
        assertEquals("Monitoring", position.comment)
    }

    @Test
    fun `Mic-E speed (spec)`() {
        val position = location("`(_fn\"Oj/", destination = "S32UVT")
        assertEquals(20 * 1.852, position.speedKmh!!, 0.001)
        assertEquals(251, position.course)
    }

    @Test
    fun `Mic-E altitude, with and without the radio model (spec)`() {
        for (text in listOf("\"4T}", ">\"4T}", "]\"4T} My house")) {
            val position = location("`(_fl\"Oj/$text", destination = "S32UVT")
            assertEquals(text, 61.0, position.altitudeM!!, 0.0)
        }
    }

    @Test
    fun `Mic-E status, hemispheres and hidden digits`() {
        assertEquals(MicE.Status.EMERGENCY, location("`(_fl\"Oj/", destination = "332UVT").status)
        assertEquals(MicE.Status.OFF_DUTY, location("`(_fl\"Oj/", destination = "SSRUVT").status)
        assertNull(location("`(_fl\"Oj/", destination = "D32UVT").status)

        // Digits instead of letters: south, no longitude offset, east.
        at(-(33 + 25.64 / 60), 12 + 7.74 / 60, location("`(_fl\"Oj/", destination = "S32564"))
        val hidden = location("`(_fl\"Oj/", destination = "S32UZZ")
        assertEquals(2, hidden.ambiguity)
        at(33 + 25.5 / 60, -(112 + 7.5 / 60), hidden)
    }

    @Test
    fun `Mic-E with a symbol that nobody can draw`() {
        for (info in listOf("`(_fl\"O /", "`(_fl\"Oj ", "`(_fl\"O\u0001/")) {
            assertTrue(info, Report.parse(Packet("N0CALL", "S32U6T", emptyList(), info.bytes())) is Report.Other)
        }
    }

    @Test
    fun `Mic-E longitudes near zero and above 100`() {
        // The sender adds 190 below 10 degrees, and 80 between 100 and 109.
        fun longitude(first: Int) = location("`${(first + 28).toChar()}Xfl\"Oj/", destination = "S32UV4").longitude
        assertEquals(5.0 + 0.74 / 60, longitude(95), 0.0001)
        assertEquals(105.0 + 0.74 / 60, longitude(85), 0.0001)
    }

    @Test
    fun `objects and items (spec)`() {
        val leader = parse(";LEADER   *092345z4903.50N/07201.75W>088/036") as Report.Thing
        assertEquals("LEADER", leader.name)
        assertTrue(leader.live)
        assertEquals(88, leader.position.course)
        assertEquals(false, (parse(";LEADER   _092345z4903.50N/07201.75W>088/036") as Report.Thing).live)
        assertEquals("AID #2", (parse(")AID #2!4903.50N/07201.75WA") as Report.Thing).name)
    }

    @Test
    fun `messages (spec)`() {
        assertEquals(Report.Message("N1CALL", "Testing", null), parse(":N1CALL   :Testing"))
        val numbered = parse(":N1CALL   :Testing{003") as Report.Message
        assertEquals("Testing", numbered.text)
        assertEquals("003", numbered.number)
        assertNull(numbered.replyAck)
        assertEquals(Report.Ack("N1CALL-14", "003"), parse(":N1CALL-14:ack003"))
        assertEquals(Report.Reject("N1CALL-14", "003"), parse(":N1CALL-14:rej003"))
        assertEquals(Report.Bulletin("3", "Snow expected"), parse(":BLN3     :Snow expected"))
    }

    @Test
    fun `replies that also acknowledge`() {
        val reply = parse(":N1CALL   :Fine{MM}AA") as Report.Message
        assertEquals("Fine", reply.text)
        assertEquals("MM}AA", reply.id)
        assertEquals("MM", reply.number)
        assertEquals("AA", reply.replyAck)
        assertNull((parse(":N1CALL   :Fine{MM}") as Report.Message).replyAck)
        assertEquals(Report.Ack("N1CALL", "MM"), parse(":N1CALL   :ackMM}AA"))
    }

    @Test
    fun `text that looks like an acknowledgement or a number`() {
        assertEquals(Report.Message("N1CALL", "ack, see you later", null), parse(":N1CALL   :ack, see you later"))
        assertEquals(Report.Message("N1CALL", "a set {1, 2}", null), parse(":N1CALL   :a set {1, 2}"))
    }

    @Test
    fun `telemetry definitions stay out of the messages`() =
        assertTrue(parse(":N0CALL   :PARM.Battery,Temp") is Report.Other)

    @Test
    fun `comments in UTF-8 and Latin-1`() {
        val utf8 = Packet("N0CALL", "APRS", emptyList(), "!4903.50N/07201.75W-Caffè".toByteArray())
        assertEquals("Caffè", (Report.parse(utf8) as Report.Location).position.comment)
        assertEquals("Caffè", location("!4903.50N/07201.75W-Caffè").comment)
    }

    @Test
    fun `status, and positions after fixed text`() {
        assertEquals(Report.Status("Net Control Center"), parse(">092345zNet Control Center"))
        at(49.05833, -72.02917, location("Digipeater!4903.50N/07201.75W#"))
    }

    @Test
    fun `positions that cannot be real become raw text`() {
        for (info in listOf(
            "!0000.00N\\00000.00W.No fix",
            "!9930.00N/07201.75W-",
            "!4960.00N/07201.75W-",
            "!4903.50N/19901.75W-",
            "!49 3.50N/07201.75W-",
            "!",
            "`(_",
        )) assertEquals(info, Report.Other(info), parse(info))
        assertTrue(parse("`(_fl\"Oj/", destination = "APRS") is Report.Other)
    }

    @Test
    fun `random damage never stops the engine`() {
        val random = Random(1)
        val samples = listOf(
            "!4903.50N/07201.75W-Test /A=001234", "@092345z4903.50N/07201.75W>088/036", "=/5L!!<*e7>7P[text",
            "`(_fl\"Oj/>\"4T}", ";LEADER   *092345z4903.50N/07201.75W>", ")AID #2!4903.50N/07201.75WA",
            ":N1CALL   :Fine{MM}AA", ":N1CALL   :ackMM}AA", ">092345zStatus", "}N1CALL>APRS,TCPIP*:!4903.50N/07201.75W-",
        ).map { it.bytes() }
        repeat(100_000) {
            var info = samples.random(random).copyOf()
            repeat(random.nextInt(1, 5)) { info[random.nextInt(info.size)] = random.nextInt(256).toByte() }
            if (random.nextInt(4) == 0) info = info.copyOf(random.nextInt(info.size + 1))
            val destination = String(CharArray(6) { "0123456789ABKLPQZ".random(random) })
            val packet = Packet("N0CALL", destination, emptyList(), info)
            val position = when (val report = Report.parse(packet)) {
                is Report.Location -> report.position
                is Report.Thing -> report.position
                else -> null
            }
            if (position != null) {
                assertTrue("$position", position.latitude in -90.0..90.0 && position.longitude in -180.0..180.0)
            }
            packet.carried()?.let(Report::parse)
        }
    }
}
