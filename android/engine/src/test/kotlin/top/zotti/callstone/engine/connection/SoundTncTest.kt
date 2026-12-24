package top.zotti.callstone.engine.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.modem.Afsk
import top.zotti.callstone.engine.protocol.Ax25
import top.zotti.callstone.engine.protocol.Packet
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class SoundTncTest {
    private val events = LinkedBlockingQueue<String>()

    /** What the radio hears. An empty array stands for the cable that comes out. */
    private val air = LinkedBlockingQueue<ShortArray>()
    private val played = LinkedBlockingQueue<ShortArray>()

    @Volatile
    private var broken = false

    private inner class Card : SoundTnc.Sound {
        override val name = "Card"
        override val rate = 22050
        override fun open() = Unit

        override fun read(samples: ShortArray): Int {
            val some = air.poll(1, TimeUnit.MILLISECONDS) ?: return samples.size.also { samples.fill(0) }
            if (some.isEmpty()) throw IOException("Unplugged")
            some.copyInto(samples)
            return some.size
        }

        override fun play(samples: ShortArray) {
            events.add("play")
            if (broken) throw IOException("Unplugged")
            played.add(samples)
        }

        override fun close() {
            air.add(ShortArray(0))
        }
    }

    private inner class Button : SoundTnc.Key {
        override fun open() = Unit

        override fun press(down: Boolean) {
            events.add(if (down) "down" else "up")
        }

        override fun close() {
            events.add("released")
        }
    }

    private val packets = LinkedBlockingQueue<Packet>()
    private val way = object : Port.Way {
        override fun port() = SoundTnc(Card(), Button(), 300, 0.5, slot = 1)
    }

    private fun tnc(connected: LinkedBlockingQueue<Link.State>) =
        Tnc(Tnc.Settings("N0CALL", way, true), Tnc.Timing(20, 40), onState = { if (it is Link.State.Connected) connected.add(it) }, onPacket = packets::add)

    private fun <T> LinkedBlockingQueue<T>.next(): T = checkNotNull(poll(5, TimeUnit.SECONDS)) { "Nothing arrived" }

    private fun packet(line: String) = Packet.parseTnc2(line.toByteArray())!!

    private fun transmitted(line: String) =
        Afsk.modulate(Ax25.encode(packet(line))!!, 22050, 300, 0.5).toList().chunked(441).map { it.toShortArray() }

    @Test
    fun `turns packets into sound and back, with the radio keyed only in between`() {
        val states = LinkedBlockingQueue<Link.State>()
        tnc(states).use {
            assertEquals(Link.State.Connected("Card", true), states.next())
            air.addAll(transmitted("N1CALL>APRS:>Hello"))
            assertEquals("N1CALL>APRS:>Hello", String(packets.next().toTnc2()))
            assertTrue(it.send(packet("N0CALL>APRS:>Answer")))
            val frames = mutableListOf<ByteArray>()
            Afsk.Demodulator(22050, frames::add).feed(played.next() + ShortArray(2000))
            assertEquals("N0CALL>APRS:>Answer", String(Ax25.decode(frames.single())!!.toTnc2()))
            assertEquals(listOf("down", "play", "up"), List(3) { events.next() })
        }
    }

    @Test
    fun `waits for the end of another packet`() {
        val states = LinkedBlockingQueue<Link.State>()
        tnc(states).use {
            states.next()
            val sound = transmitted("N1CALL>APRS:>" + "Long ".repeat(40))
            air.addAll(sound.take(sound.size / 2))
            while (air.isNotEmpty()) Thread.sleep(1)
            // The packet goes on in the background, with no gap.
            val rest = sound.drop(sound.size / 2)
            it.send(packet("N0CALL>APRS:>Answer"))
            air.addAll(rest)
            events.next()
            assertTrue("It transmitted before the end", air.isEmpty())
            packets.next()
        }
    }

    @Test
    fun `releases the radio and starts again when the cable comes out during a transmission`() {
        val states = LinkedBlockingQueue<Link.State>()
        broken = true
        tnc(states).use {
            states.next()
            it.send(packet("N0CALL>APRS:>Hello"))
            assertEquals(listOf("down", "play", "up", "released"), List(4) { events.next() })
            states.next()
        }
    }

    @Test
    fun `refuses frames when too many wait`() {
        val port = SoundTnc(Card(), Button(), 300, 0.5, slot = 60_000)
        port.open()
        val frame = top.zotti.callstone.engine.protocol.Kiss.encode(Ax25.encode(packet("N0CALL>APRS:>Hello"))!!)
        assertThrows(IOException::class.java) { repeat(20) { port.write(frame) } }
        port.close()
        assertFalse(events.contains("down"))
    }

    @Test
    fun `measures the peak of each half second`() {
        val levels = mutableListOf<Int>()
        val port = SoundTnc(Card(), Button(), 300, 0.5, onLevel = levels::add)
        port.open()
        repeat(25) { i -> air.add(ShortArray(441).also { it[7] = if (i == 3) Short.MIN_VALUE else 100 }) }
        repeat(25) { air.add(ShortArray(441).also { it[7] = 16384 }) }
        air.add(ShortArray(0))
        assertThrows(IOException::class.java) { port.read(ByteArray(10)) }
        assertEquals(listOf(100, 50), levels)
        port.close()
    }
}
