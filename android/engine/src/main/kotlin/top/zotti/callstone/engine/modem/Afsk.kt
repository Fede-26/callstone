package top.zotti.callstone.engine.modem

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The tones of packet radio on VHF, Bell 202: 1200 baud, 1200 Hz for mark and 2200 Hz for space. At any sample rate. */
object Afsk {
    const val BAUD = 1200
    private const val MARK = 1200.0
    private const val SPACE = 2200.0

    /** The sound of a frame, after [delay] milliseconds of flags. [level] goes from 0 to 1. For [check] see [Hdlc.encode]. */
    fun modulate(frame: ByteArray, rate: Int, delay: Int, level: Double, check: Int = 0): ShortArray {
        val before = ceil(delay * BAUD / 8000.0).toInt().coerceAtLeast(1)
        val tones = Hdlc.encode(frame, before, FLAGS_AFTER, check)
        val sound = ShortArray((tones.size.toLong() * rate / BAUD).toInt())
        var symbol = 0
        // The phase at the start of the symbol, in turns. Each tone starts where the one before ended.
        var phase = 0.0
        for (i in sound.indices) {
            val time = i.toDouble() / rate
            while (symbol + 1 < tones.size && (symbol + 1).toDouble() / BAUD <= time) {
                phase = (phase + frequency(tones[symbol]) / BAUD) % 1.0
                symbol++
            }
            val turns = phase + frequency(tones[symbol]) * (time - symbol.toDouble() / BAUD)
            sound[i] = (sin(2 * PI * turns) * level * Short.MAX_VALUE).roundToInt().toShort()
        }
        return sound
    }

    private fun frequency(mark: Boolean) = if (mark) MARK else SPACE

    private const val FLAGS_AFTER = 3

    /** Finds frames in the sound. Not for more than one thread, except [busy]. */
    class Demodulator(private val rate: Int, private val onFrame: (ByteArray) -> Unit) {
        init {
            require(rate >= 8000) { "Sample rate $rate" }
        }

        private val input = Filter(band(rate))
        private val wave = FloatArray(4)
        private val tones = low(rate).let { taps -> Array(4) { Filter(taps) } }

        /** The turn of each reference tone, from 0 to 1. */
        private var mark = 0.0
        private var space = 0.0

        /** Radios change the balance of the two tones in many ways. Each slicer expects another one. */
        private val slicers = Array(SLICERS) { Slicer(LEAST_GAIN * (MOST_GAIN / LEAST_GAIN).pow(it / (SLICERS - 1f))) }
        private var clock = 0L
        private var latest: ByteArray? = null
        private var latestAt = 0L

        /** Whether someone is transmitting data. */
        @Volatile
        var busy = false
            private set

        fun feed(sound: ShortArray, size: Int = sound.size) {
            for (i in 0 until size) sample(sound[i] / 32768f)
            busy = slicers.any { it.locked }
        }

        private fun sample(value: Float) {
            clock++
            val clean = input.next(value)
            mark = (mark + MARK / rate) % 1.0
            space = (space + SPACE / rate) % 1.0
            wave[0] = tones[0].next(clean * cos(2 * PI * mark).toFloat())
            wave[1] = tones[1].next(clean * sin(2 * PI * mark).toFloat())
            wave[2] = tones[2].next(clean * cos(2 * PI * space).toFloat())
            wave[3] = tones[3].next(clean * sin(2 * PI * space).toFloat())
            val marks = sqrt(wave[0] * wave[0] + wave[1] * wave[1])
            val spaces = sqrt(wave[2] * wave[2] + wave[3] * wave[3])
            for (slicer in slicers) slicer.next(marks - spaces * slicer.gain)
        }

        /** Several slicers find the same frame at about the same moment, and those of FX.25 again after the longest block. */
        private fun found(frame: ByteArray, repaired: Boolean) {
            if (latest?.contentEquals(frame) == true && clock - latestAt < (if (repaired) rate * 2 else rate / 10)) return
            latest = frame
            latestAt = clock
            onFrame(frame)
        }

        /** Decides between mark and space, and follows the clock of the sender. */
        private inner class Slicer(val gain: Float) {
            private val hdlc = Hdlc.Decoder({ found(it, false) }, { found(it, true) })
            private val step = BAUD.toDouble() / rate

            /** From -0.5 to 0.5, in symbols: the tones change around 0, and the middle of a symbol is where it wraps. */
            private var phase = 0.0
            private var before = 0f

            /** One bit for each of the last changes of tone, set if it came when expected. */
            private var punctual = 0
            private var quiet = 0
            var locked = false
                private set

            fun next(value: Float) {
                phase += step
                if (phase >= 0.5) {
                    phase -= 1
                    hdlc.tone(value > 0)
                    // Data never keeps a tone for longer than a flag does.
                    if (++quiet > 10) {
                        punctual = 0
                        locked = false
                    }
                }
                if (value > 0 != before > 0) {
                    // How long ago the line between the two samples crossed zero.
                    val late = value / (value - before) * step
                    val error = phase - late
                    punctual = punctual shl 1 and 0xFFFF or (if (abs(error) < 0.125) 1 else 0)
                    val good = Integer.bitCount(punctual)
                    locked = good >= (if (locked) 9 else 13)
                    phase = late + error * (if (locked) 0.74 else 0.5)
                    quiet = 0
                }
                before = value
            }
        }
    }

    private const val SLICERS = 8
    private const val LEAST_GAIN = 0.4f
    private const val MOST_GAIN = 4f

    /** A filter with a finite memory. The buffer holds everything twice, to read it without wrapping. */
    private class Filter(private val taps: FloatArray) {
        private val memory = FloatArray(taps.size * 2)
        private var at = 0

        fun next(value: Float): Float {
            at = if (at == 0) taps.size - 1 else at - 1
            memory[at] = value
            memory[at + taps.size] = value
            var sum = 0f
            for (i in taps.indices) sum += taps[i] * memory[at + i]
            return sum
        }
    }

    /** Keeps what a frame needs around the two tones. */
    private fun band(rate: Int) = taps(rate, 3.0) { sinc(it, 2700.0 / rate) - sinc(it, 700.0 / rate) }

    /** Smooths each tone. Shorter ones decode fewer packets in noise. */
    private fun low(rate: Int) = taps(rate, 2.8) { sinc(it, 660.0 / rate) }

    /** A window over [symbols] symbols. [ideal] takes the distance from the centre, in samples. */
    private fun taps(rate: Int, symbols: Double, ideal: (Double) -> Double): FloatArray {
        val size = (symbols * rate / BAUD).toInt() or 1
        return FloatArray(size) {
            val window = 0.54 - 0.46 * cos(2 * PI * it / (size - 1))
            (ideal(it - (size - 1) / 2.0) * window).toFloat()
        }
    }

    private fun sinc(distance: Double, cut: Double) =
        if (distance == 0.0) 2 * cut else sin(2 * PI * cut * distance) / (PI * distance)
}
