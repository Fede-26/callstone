package top.zotti.callstone.engine.connection

import top.zotti.callstone.engine.modem.Afsk
import top.zotti.callstone.engine.protocol.Kiss
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.random.Random

/**
 * A TNC inside the phone: it hears and makes the tones of the radio. Outside it speaks KISS like the others.
 *
 * [delay] is how long the radio needs before the data, in milliseconds. [level] goes from 0 to 1. [check] is how many
 * bytes of FX.25 to send with each frame, or 0: it receives them in any case.
 * Twice a second [onLevel] gets the peak of the sound that arrives, as a percentage of the loudest possible.
 */
class SoundTnc(
    private val sound: Sound,
    private val key: Key,
    private val delay: Int,
    private val level: Double,
    private val slot: Long = 100,
    private val check: Int = 0,
    private val onLevel: (Int) -> Unit = {},
) : Port {
    /** What connects the phone to the radio. */
    interface Sound : Closeable {
        val name: String

        /** Samples per second. Known after [open]. */
        val rate: Int

        fun open()

        /** Waits for samples and returns how many arrived. */
        fun read(samples: ShortArray): Int

        /** Returns when the last sample has left, or throws an IOException, also if it takes too long. */
        fun play(samples: ShortArray)

        /** Also ends a [read] or a [play] in progress on another thread. */
        override fun close()
    }

    /** What puts the radio in transmission. [close] also releases it. */
    interface Key : Closeable {
        fun open()

        fun press(down: Boolean)

        override fun close()
    }

    override val name get() = sound.name
    private lateinit var demodulator: Afsk.Demodulator
    private val heard = ArrayDeque<Byte>()
    private var peak = 0
    private var measured = 0
    private val written = Kiss.Decoder()
    private val waiting = ArrayBlockingQueue<ByteArray>(QUEUE)

    @Volatile
    private var closed = false

    /** The radio does not receive while it transmits, and some cables return its own sound. */
    @Volatile
    private var transmitting = false
    private var sender: Thread? = null

    override fun open() {
        key.open()
        sound.open()
        demodulator = Afsk.Demodulator(sound.rate) { frame -> heard += Kiss.encode(frame).asList() }
        synchronized(this) {
            if (closed) throw IOException("Closed")
            sender = thread(name = "modem", isDaemon = true) { send() }
        }
    }

    override fun read(buffer: ByteArray): Int {
        val samples = ShortArray(sound.rate / 50)
        while (heard.isEmpty()) {
            val size = sound.read(samples)
            if (transmitting) samples.fill(0) else measure(samples, size)
            demodulator.feed(samples, size)
        }
        val size = minOf(buffer.size, heard.size)
        repeat(size) { buffer[it] = heard.removeFirst() }
        return size
    }

    private fun measure(samples: ShortArray, size: Int) {
        for (i in 0 until size) peak = maxOf(peak, abs(samples[i].toInt()))
        measured += size
        if (measured < sound.rate / 2) return
        onLevel(peak * 100 / Short.MAX_VALUE)
        peak = 0
        measured = 0
    }

    override fun write(bytes: ByteArray) = synchronized(written) {
        for (frame in written.feed(bytes)) if (!waiting.offer(frame)) throw IOException("Too many frames wait for the channel")
    }

    private fun send() {
        try {
            while (!closed) {
                val frame = waiting.take()
                if (!free()) continue
                val samples = Afsk.modulate(frame, sound.rate, delay, level, check)
                transmitting = true
                try {
                    key.press(true)
                    sound.play(samples)
                } finally {
                    key.press(false)
                    transmitting = false
                }
            }
        } catch (_: InterruptedException) {
            // The port is closing.
        } catch (_: IOException) {
            // The cable came out. This also ends the read, so that the connection starts again.
            close()
        }
    }

    /**
     * Waits until nobody transmits, then a random time, because others wait for the same moment. False if the channel
     * stays busy for too long: what the frame says would be old.
     */
    private fun free(): Boolean {
        val end = System.nanoTime() + PATIENCE_SECONDS * 1_000_000_000
        while (System.nanoTime() < end) {
            Thread.sleep(slot)
            if (!demodulator.busy && Random.nextInt(4) == 0) return true
        }
        return false
    }

    override fun close() {
        synchronized(this) {
            closed = true
            sender?.interrupt()
        }
        // First of all, the radio must stop transmitting.
        key.close()
        sound.close()
    }

    private companion object {
        const val QUEUE = 16
        const val PATIENCE_SECONDS = 30L
    }
}
