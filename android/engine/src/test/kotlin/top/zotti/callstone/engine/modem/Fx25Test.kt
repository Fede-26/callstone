package top.zotti.callstone.engine.modem

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Fx25Test {
    private val random = Random(1)
    private val frame = ByteArray(60) { (it * 37 + if (it > 40) 255 else 0).toByte() }.also { it.fill(-1, 50, 52) }

    @Test
    fun `repairs up to half of the check bytes, and refuses more`() {
        for (mode in Fx25.modes) {
            assertSame(mode, Fx25.choose(mode.data, mode.check))
            assertSame(mode, Fx25.match(mode.tag xor (0x81L shl 40)))
            repeat(70) { n ->
                val good = random.nextBytes(mode.size)
                Fx25.encode(mode, good)
                val errors = n % (mode.check / 2 + 1)
                val block = good.copyOf()
                for (i in (0 until mode.size).shuffled(random).take(errors)) block[i] = (block[i].toInt() xor random.nextInt(1, 256)).toByte()
                assertEquals(errors, Fx25.correct(mode, block))
                assertArrayEquals(good, block)
            }
            assertTrue((0 until 60).count { Fx25.correct(mode, random.nextBytes(mode.size)) != null } <= 1)
        }
    }

    /** The bytes that esp32c3-tnc sends for the same frame. */
    @Test
    fun `sends the same as another implementation`() {
        val expected = mapOf(
            16 to
                "de8fcc00a660ff267e00254a6f94b9de03284d7297bce1062b50759a6fc9135ca6f03a858f33c458ed8116ab6fa0c9f2358acc1e61b305" +
                "58aa7c9de2fbbe83a8cdf22d78c20cc394fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfc" +
                "fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcad2234ead9b7acb56f8777d0def11ef17e",
            32 to
                "4eff1c4f63dc94ff7e00254a6f94b9de03284d7297bce1062b50759a6fc9135ca6f03a858f33c458ed8116ab6fa0c9f2358acc1e61b305" +
                "58aa7c9de2fbbe83a8cdf22d78c20cc394fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfc" +
                "fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfc9a745cfbcb25c90f03ad58b584d562c95db2407f8f440e7cf467875ec9" +
                "547d997e",
            64 to
                "d68831546adb69ab7e00254a6f94b9de03284d7297bce1062b50759a6fc9135ca6f03a858f33c458ed8116ab6fa0c9f2358acc1e61b305" +
                "58aa7c9de2fbbe83a8cdf22d78c20cc394fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfc" +
                "fcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfcfc333f9b2b1d3ee7fbe626b2213fd8b85c126babc1c66e7551c545fb3f27" +
                "de2fca2285f4f26c1763d8f96ed477e56e73103058450e6524ae7a2b4db9c1930770677e",
        )
        for ((check, hex) in expected) {
            var last = true
            val bits = Hdlc.encode(frame, 0, 1, check).map { tone -> (tone == last).also { last = tone } }
            val bytes = bits.chunked(8) { byte -> byte.foldIndexed(0) { i, sum, one -> if (one) sum or (1 shl i) else sum } }
            assertEquals(hex, bytes.joinToString("") { "%02x".format(it) })
        }
    }

    private fun decode(sound: ShortArray, rate: Int): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        Afsk.Demodulator(rate, frames::add).feed(sound + ShortArray(rate / 20))
        return frames
    }

    @Test
    fun `hears a frame once, also when a part of it is missing`() {
        for (rate in listOf(8000, 22050, 48000)) for (check in listOf(16, 32, 64)) {
            val sound = Afsk.modulate(frame, rate, 300, 0.5, check)
            assertArrayEquals(frame, decode(sound, rate).single())
            // Three bytes in the middle of the frame disappear.
            val from = rate * 300 / 1000 + rate * (8 + 30) * 8 / 1200
            sound.fill(0, from, from + rate * 3 * 8 / 1200)
            assertArrayEquals("$rate Hz, $check", frame, decode(sound, rate).single())
        }
    }

    @Test
    fun `sends a long frame without it`() {
        val long = random.nextBytes(300)
        assertArrayEquals(Hdlc.encode(long, 3, 3), Hdlc.encode(long, 3, 3, 16))
    }
}
