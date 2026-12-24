package top.zotti.callstone.engine.modem

import java.io.ByteArrayOutputStream

/** How a frame becomes tones: flags at both ends, a checksum, and a change of tone for each zero. */
object Hdlc {
    private const val FLAG = 0x7E

    /** The tones of a frame, true for mark, with [before] and [after] flags around it. */
    fun encode(frame: ByteArray, before: Int, after: Int): BooleanArray {
        val tones = ArrayList<Boolean>((frame.size + before + after + 4) * 9)
        var tone = true
        var ones = 0
        fun bit(one: Boolean) {
            if (!one) tone = !tone
            tones += tone
        }
        fun flag() = repeat(8) { bit(FLAG shr it and 1 == 1) }
        repeat(before) { flag() }
        val sum = checksum(frame, frame.size)
        for (byte in frame + sum.toByte() + (sum shr 8).toByte()) repeat(8) {
            val one = byte.toInt() shr it and 1 == 1
            bit(one)
            ones = if (one) ones + 1 else 0
            // Only a flag has six in a row.
            if (ones == 5) {
                bit(false)
                ones = 0
            }
        }
        repeat(after) { flag() }
        return tones.toBooleanArray()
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

    /** Finds the frames in a stream of tones, and passes on those with the right checksum. */
    class Decoder(private val onFrame: (ByteArray) -> Unit) {
        private val content = ByteArrayOutputStream()
        private var last = false
        private var pattern = 0
        private var byte = 0
        private var bits = 0
        private var inside = false

        fun tone(mark: Boolean) {
            val one = if (mark == last) 0x80 else 0
            last = mark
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
