package top.zotti.callstone.engine.modem

import java.io.ByteArrayOutputStream

/** How a frame becomes tones: flags at both ends, a checksum, and a change of tone for each zero. */
object Hdlc {
    private const val FLAG = 0x7E

    /**
     * The tones of a frame, true for mark, with [before] and [after] flags around it. [check] is how many bytes of FX.25
     * to add: 16, 32, 64, or 0 for none. A frame that is too long for a block leaves without them.
     */
    fun encode(frame: ByteArray, before: Int, after: Int, check: Int = 0): BooleanArray {
        val bits = ArrayList<Boolean>((frame.size + before + after + 4) * 9)
        repeat(before) { bits.flag() }
        bits += (if (check == 0) null else block(frame, check)) ?: content(frame)
        repeat(after) { bits.flag() }
        var tone = true
        return BooleanArray(bits.size) {
            if (!bits[it]) tone = !tone
            tone
        }
    }

    private fun MutableList<Boolean>.flag() = repeat(8) { add(FLAG shr it and 1 == 1) }

    /** The tag of FX.25 and its block, with the frame and its flags inside. Null if there is no room. */
    private fun block(frame: ByteArray, check: Int): List<Boolean>? {
        val inside = ArrayList<Boolean>()
        inside.flag()
        inside += content(frame)
        inside.flag()
        val mode = Fx25.choose((inside.size + 7) / 8, check) ?: return null
        while (inside.size < mode.data * 8) inside.flag()
        val block = ByteArray(mode.size)
        for (i in 0 until mode.data * 8) if (inside[i]) block[i / 8] = (block[i / 8].toInt() or (1 shl i % 8)).toByte()
        Fx25.encode(mode, block)
        return List(64) { mode.tag shr it and 1L == 1L } + List(mode.size * 8) { block[it / 8].toInt() shr it % 8 and 1 == 1 }
    }

    /** The bits of a frame and of its checksum, without flags. */
    private fun content(frame: ByteArray): List<Boolean> {
        val bits = ArrayList<Boolean>((frame.size + 2) * 9)
        var ones = 0
        val sum = checksum(frame, frame.size)
        for (byte in frame + sum.toByte() + (sum shr 8).toByte()) repeat(8) {
            val one = byte.toInt() shr it and 1 == 1
            bits += one
            ones = if (one) ones + 1 else 0
            // Only a flag has six in a row.
            if (ones == 5) {
                bits += false
                ones = 0
            }
        }
        return bits
    }

    /** The CRC-16 of X.25. */
    private fun checksum(bytes: ByteArray, size: Int): Int {
        var sum = 0xFFFF
        for (i in 0 until size) {
            sum = sum xor (bytes[i].toInt() and 0xFF)
            repeat(8) { sum = if (sum and 1 == 1) sum shr 1 xor 0x8408 else sum shr 1 }
        }
        return sum xor 0xFFFF
    }

    /**
     * Finds the frames in a stream of tones, and passes on those with the right checksum. A frame inside FX.25 can arrive
     * twice: at its end, and to [onRepaired] at the end of its block.
     */
    class Decoder(private val onFrame: (ByteArray) -> Unit, private val onRepaired: ((ByteArray) -> Unit)? = null) {
        private var recent = 0L
        private var mode: Fx25.Mode? = null
        private val block = ByteArray(255)
        private var got = 0

        /** Collects the block that follows a tag of FX.25, and reads it again once repaired. */
        private fun correct(one: Boolean) {
            recent = recent ushr 1 or (if (one) Long.MIN_VALUE else 0)
            val current = mode
            if (current == null) {
                mode = Fx25.match(recent)
                got = 0
                return
            }
            block[got / 8] = ((block[got / 8].toInt() and 0xFF) shr 1 or (if (one) 0x80 else 0)).toByte()
            if (++got < current.size * 8) return
            mode = null
            if (Fx25.correct(current, block) == null) return
            val inner = Decoder({ onRepaired?.invoke(it) })
            // It thinks in tones: the first one, of any kind, comes before the block.
            var tone = true
            inner.tone(tone)
            for (i in 0 until current.data * 8) {
                if (block[i / 8].toInt() shr i % 8 and 1 == 0) tone = !tone
                inner.tone(tone)
            }
        }

        private val content = ByteArrayOutputStream()
        private var last = false
        private var pattern = 0
        private var byte = 0
        private var bits = 0
        private var inside = false

        fun tone(mark: Boolean) {
            val one = if (mark == last) 0x80 else 0
            last = mark
            if (onRepaired != null) correct(one != 0)
            pattern = pattern shr 1 or one
            if (pattern == FLAG) {
                // The first seven bits of the flag looked like content.
                if (inside && bits == 7) finish()
                content.reset()
                bits = 0
                inside = true
                return
            }
            // Seven in a row: the sender gave up, or there is no sender.
            if (pattern and 0xFE == 0xFE) inside = false
            // A zero after five ones is not content.
            if (!inside || pattern and 0xFC == 0x7C) return
            byte = byte shr 1 or one
            if (++bits == 8) {
                bits = 0
                content.write(byte)
                if (content.size() > MAX_FRAME) inside = false
            }
        }

        private fun finish() {
            val all = content.toByteArray()
            val size = all.size - 2
            if (size < MIN_FRAME) return
            val sum = (all[size].toInt() and 0xFF) or (all[size + 1].toInt() and 0xFF shl 8)
            if (sum == checksum(all, size)) onFrame(all.copyOf(size))
        }

        private companion object {
            /** Two addresses and the type. */
            const val MIN_FRAME = 15
            const val MAX_FRAME = 1024
        }
    }
}
