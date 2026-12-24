package top.zotti.callstone.engine.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.protocol.Ax25
import top.zotti.callstone.engine.protocol.Kiss
import top.zotti.callstone.engine.protocol.Packet
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** With a port that is not a network, as a cable that the user plugs and unplugs. */
class TncTest {
    private inner class Cable : Port {
        /** An empty array stands for the cable that comes out. */
        val arriving = LinkedBlockingQueue<ByteArray>()
        val written = LinkedBlockingQueue<ByteArray>()
        override val name = "Cable"

        override fun open() {
            if (!plugged) throw IOException("No TNC")
            cables.add(this)
        }

        override fun read(buffer: ByteArray): Int {
            val bytes = arriving.take()
            if (bytes.isEmpty()) throw IOException("Unplugged")
            bytes.copyInto(buffer)
            return bytes.size
        }

        override fun write(bytes: ByteArray) {
            written.add(bytes)
        }

        override fun close() {
            arriving.add(ByteArray(0))
        }
    }

    @Volatile
    private var plugged = true
    private val cables = LinkedBlockingQueue<Cable>()
    private val states = LinkedBlockingQueue<Link.State>()
    private val packets = LinkedBlockingQueue<Packet>()
    private val way = object : Port.Way {
        override fun port() = Cable()
    }

    private fun tnc(transmit: Boolean = false) =
        Tnc(Tnc.Settings("N0CALL", way, transmit), Tnc.Timing(20, 40), onState = states::add, onPacket = packets::add)

    private fun <T> LinkedBlockingQueue<T>.next(): T = checkNotNull(poll(5, TimeUnit.SECONDS)) { "Nothing arrived" }

    private fun frame(line: String) = Kiss.encode(Ax25.encode(Packet.parseTnc2(line.toByteArray())!!)!!)

    @Test
    fun `joins a frame that arrives in pieces`() {
        tnc().use {
            val cable = cables.next()
            frame("N1CALL>APRS:>Hello").toList().chunked(7).forEach { cable.arriving.add(it.toByteArray()) }
            assertEquals("N1CALL>APRS:>Hello", String(packets.next().toTnc2()))
        }
    }

    @Test
    fun `waits for the cable, and starts again after it comes out`() {
        plugged = false
        tnc().use {
            assertEquals(Link.State.Connecting, states.next())
            assertEquals(Link.Reason.UNREACHABLE, (states.next() as Link.State.Waiting).reason)
            plugged = true
            val first = cables.next()
            while (states.next() != Link.State.Connected("Cable", false)) Unit
            first.arriving.add(ByteArray(0))
            assertEquals(Link.Reason.LOST, (states.next() as Link.State.Waiting).reason)
            cables.next()
        }
    }

    @Test
    fun `writes only if it may transmit`() {
        val packet = Packet.parseTnc2("N0CALL>APRS:>Hello".toByteArray())!!
        for (transmit in listOf(false, true)) {
            tnc(transmit).use {
                val cable = cables.next()
                while (states.next() != Link.State.Connected("Cable", transmit)) Unit
                assertEquals(transmit, it.send(packet))
                assertEquals(transmit, cable.written.isNotEmpty())
            }
            while (states.next() != Link.State.Closed) Unit
        }
    }

    @Test
    fun `sends nothing after it closes`() {
        val tnc = tnc(transmit = true)
        cables.next()
        tnc.close()
        while (states.next() != Link.State.Closed) Unit
        assertFalse(tnc.send(Packet.parseTnc2("N0CALL>APRS:>Hello".toByteArray())!!))
        assertTrue(cables.isEmpty())
    }
}
