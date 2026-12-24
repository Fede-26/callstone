package top.zotti.callstone.engine.modem

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.random.asJavaRandom

class AfskTest {
    /** Every byte is there, so also the runs of ones that need a zero in between. */
    private val frame = ByteArray(256) { it.toByte() } + ByteArray(20) { -1 }

    private fun decode(sound: ShortArray, rate: Int): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        val demodulator = Afsk.Demodulator(rate, frames::add)
        // The end of a packet leaves the filters only when more sound arrives.
        (sound + ShortArray(rate / 20)).toList().chunked(777).forEach { demodulator.feed(it.toShortArray()) }
        return frames
    }

    @Test
    fun `hears what it sends at every sample rate`() {
        for (rate in listOf(8000, 11025, 16000, 22050, 32000, 44100, 48000, 96000)) {
            for (level in listOf(0.01, 1.0)) {
                val frames = decode(Afsk.modulate(frame, rate, 300, level), rate)
                assertEquals("$rate Hz at level $level", 1, frames.size)
                assertArrayEquals(frame, frames.single())
            }
        }
    }

    @Test
    fun `hears through noise and with unbalanced tones`() {
        for (rate in listOf(8000, 11025, 22050, 48000)) {
            val random = Random(1).asJavaRandom()
            // The difference between samples makes the higher tone stronger, as many radios do.
            val clean = Afsk.modulate(frame, rate, 300, 0.3)
            val noisy = ShortArray(clean.size) {
                val sloped = clean[it] - 0.7 * clean[maxOf(it - 1, 0)]
                (sloped + random.nextGaussian() * 600).toInt().toShort()
            }
            assertArrayEquals("$rate Hz", frame, decode(noisy, rate).firstOrNull())
        }
    }

    @Test
    fun `finds nothing in noise, and a busy channel only during a packet`() {
        val rate = 22050
        val random = Random(2)
        val noise = ShortArray(rate) { random.nextInt(-8000, 8000).toShort() }
        val frames = mutableListOf<ByteArray>()
        val demodulator = Afsk.Demodulator(rate, frames::add)
        repeat(60) {
            demodulator.feed(noise.apply { shuffle(random) })
            assertFalse("Second $it", demodulator.busy)
        }
        assertTrue(frames.isEmpty())
        val sound = Afsk.modulate(frame, rate, 300, 0.5)
        demodulator.feed(sound.copyOf(sound.size / 2))
        assertTrue(demodulator.busy)
        demodulator.feed(sound.copyOfRange(sound.size / 2, sound.size))
        demodulator.feed(ShortArray(rate / 10))
        assertFalse(demodulator.busy)
        assertEquals(1, frames.size)
    }

    @Test
    fun `refuses a damaged frame`() {
        val tones = Hdlc.encode(frame, 4, 2)
        val frames = mutableListOf<ByteArray>()
        for (damaged in listOf(40, 500, 1500)) {
            val decoder = Hdlc.Decoder(frames::add)
            tones.forEachIndexed { i, tone -> decoder.tone(tone != (i == damaged)) }
        }
        assertTrue(frames.isEmpty())
    }
}
