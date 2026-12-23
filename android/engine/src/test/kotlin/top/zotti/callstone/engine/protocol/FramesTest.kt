package top.zotti.callstone.engine.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FramesTest {
    private fun packet(line: String) = Packet.parseTnc2(line.bytes())

    @Test
    fun `reads a line of APRS-IS`() {
        val packet = packet("N0CALL-7>APRS,WIDE1-1*,WIDE2-1,qAR,N1CALL-10:!4903.50N/07201.75W-: text\r\n")!!
        assertEquals("N0CALL-7", packet.source)
        assertEquals("APRS", packet.destination)
        assertEquals(listOf("WIDE1-1*", "WIDE2-1", "qAR", "N1CALL-10"), packet.path)
        assertEquals("!4903.50N/07201.75W-: text", packet.info.latin1())
    }

    @Test
    fun `writes the line it read, with every byte`() {
        val line = "N0CALL>S32UVT,qAC,T2TEST:`(_f\u001c\u00ff\"Oj/".bytes()
        assertArrayEquals(line, Packet.parseTnc2(line)!!.toTnc2())
    }

    @Test
    fun `refuses comments and malformed lines`() {
        for (line in listOf("", "# server 1.0", "# time 10:00", "N0CALL", "N0CALL>APRS", "N0CALL>APRS:", ">APRS:x", "N0CALL:x", "N0 CALL>APRS:x")) {
            assertNull(line, packet(line))
        }
    }

    @Test
    fun `opens third-party packets`() {
        val carried = packet("N1CALL-10>APRS,WIDE1-1:}N0CALL>APRS,TCPIP,N1CALL-10*:>Hello")!!.carried()!!
        assertEquals("N0CALL", carried.source)
        assertEquals(Report.Status("Hello"), Report.parse(carried))
        assertNull(carried.carried())
    }

    @Test
    fun `AX25 frame, byte by byte`() {
        val frame = Ax25.encode(packet("N0CALL-7>APRS,WIDE1-1*,WIDE2-1:>Hi")!!)!!
        val expected = listOf(
            "82a0a4a64040e0", // APRS, padded to six characters, marked as a command
            "9c60868298986e", // N0CALL-7
            "ae92888a6240e2", // WIDE1-1, already used
            "ae92888a644063", // WIDE2-1, the last address
            "03f0", // UI frame, no layer 3
            "3e4869", // >Hi
        )
        assertEquals(expected.joinToString(""), frame.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun `AX25 returns the packet it encoded`() {
        for (line in listOf(
            "N0CALL>APRS:x",
            "N0CALL-15>S32UVT-1,N1CALL*,WIDE2-2:`(_fl\"Oj/",
            "N0CALL>APRS,A1A,B1B,C1C,D1D,E1E,F1F,G1G,H1H*:\u00c0\u00db\u0000",
        )) assertArrayEquals(line, line.bytes(), Ax25.decode(Ax25.encode(packet(line)!!)!!)!!.toTnc2())
    }

    @Test
    fun `AX25 refuses what does not fit`() {
        for (line in listOf("N0CALL>APRS,qAR,T2SERVER:x", "N0CALL-16>APRS:x", "n0call>APRS:x", "N0CALL>APRS,A,B,C,D,E,F,G,H,I:x")) {
            assertNull(line, Ax25.encode(packet(line)!!))
        }
        val frame = Ax25.encode(packet("N0CALL>APRS:x")!!)!!
        for (size in 0 until frame.size) assertNull("$size", Ax25.decode(frame.copyOf(size)))
    }

    @Test
    fun `KISS escapes its control bytes`() {
        assertArrayEquals(
            byteArrayOf(0xC0.toByte(), 0, 1, 0xDB.toByte(), 0xDC.toByte(), 0xDB.toByte(), 0xDD.toByte(), 0xC0.toByte()),
            Kiss.encode(byteArrayOf(1, 0xC0.toByte(), 0xDB.toByte())),
        )
    }

    @Test
    fun `KISS rebuilds frames from pieces of any size`() {
        val random = Random(1)
        val frames = List(200) { random.nextBytes(random.nextInt(1, 300)) }
        val stream = frames.map { Kiss.encode(it, port = random.nextInt(16)) }.reduce(ByteArray::plus)
        val decoder = Kiss.Decoder()
        val received = mutableListOf<ByteArray>()
        var at = 0
        while (at < stream.size) {
            val end = minOf(stream.size, at + random.nextInt(1, 40))
            received += decoder.feed(stream.copyOfRange(at, end))
            at = end
        }
        assertEquals(frames.map { it.toList() }, received.map { it.toList() })
    }

    @Test
    fun `KISS recovers after noise`() {
        val good = Kiss.encode(byteArrayOf(1, 2, 3))
        val end = byteArrayOf(0xC0.toByte())
        val noises = mapOf(
            "text before the first frame" to "TNC ready\r\n".bytes(),
            "a frame cut by a bad escape" to end + byteArrayOf(0, 9, 0xDB.toByte(), 9, 9),
            "a command, which carries no data" to end + byteArrayOf(6, 1) + end,
            "a device that speaks something else" to end + ByteArray(5000) { 0 },
        )
        for ((name, noise) in noises) {
            val received = Kiss.Decoder().feed(noise + good)
            assertEquals(name, listOf(listOf<Byte>(1, 2, 3)), received.map { it.toList() })
        }
    }

    @Test
    fun `random bytes never stop the engine`() {
        val random = Random(2)
        val frame = Ax25.encode(packet("N0CALL-7>APRS,WIDE1-1*,WIDE2-1:!4903.50N/07201.75W-")!!)!!
        var decoded = 0
        repeat(100_000) {
            val damaged = frame.copyOf()
            damaged[random.nextInt(damaged.size)] = random.nextInt(256).toByte()
            Ax25.decode(damaged)?.let { decoded++; Report.parse(it) }
            Ax25.decode(random.nextBytes(random.nextInt(60)))
            Packet.parseTnc2(random.nextBytes(random.nextInt(60)))
        }
        assertTrue(decoded > 0)
        assertNotNull(Ax25.decode(frame))
    }
}
