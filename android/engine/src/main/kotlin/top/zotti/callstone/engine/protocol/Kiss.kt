package top.zotti.callstone.engine.protocol

/** The protocol between a TNC and its computer: frames separated by [END], see http://www.ka9q.net/papers/kiss.html. */
object Kiss {
    private const val END = 0xC0.toByte()
    private const val ESCAPE = 0xDB.toByte()
    private const val ESCAPED_END = 0xDC.toByte()
    private const val ESCAPED_ESCAPE = 0xDD.toByte()

    /** Far more than an AX.25 frame: beyond it, the device is not speaking KISS. */
    private const val MAX_FRAME = 2048

    /** A frame to transmit. [port] is the radio, on a TNC that has more than one. */
    fun encode(frame: ByteArray, port: Int = 0): ByteArray {
        require(port in 0..15) { "KISS port $port" }
        // A port can look like a control character too, so it goes through the same escapes.
        val escaped = (byteArrayOf((port shl 4).toByte()) + frame).flatMap {
            when (it) {
                END -> listOf(ESCAPE, ESCAPED_END)
                ESCAPE -> listOf(ESCAPE, ESCAPED_ESCAPE)
                else -> listOf(it)
            }
        }
        return byteArrayOf(END) + escaped + END
    }

    /** Rebuilds frames from a stream that arrives in pieces of any size. One for each connection. */
    class Decoder {
        private val frame = java.io.ByteArrayOutputStream()
        private var escaping = false

        /** False until the first [END], and after a damaged frame until the next one. */
        private var valid = false

        fun feed(bytes: ByteArray): List<ByteArray> = bytes.toList().mapNotNull(::feed)

        private fun feed(byte: Byte): ByteArray? {
            if (byte == END) {
                val content = frame.toByteArray()
                val complete = valid && !escaping && content.size > 1
                frame.reset()
                escaping = false
                valid = true
                // The low half of the first byte is the command, and zero means data.
                return if (complete && content[0].toInt() and 0x0F == 0) content.copyOfRange(1, content.size) else null
            }
            if (!valid) return null
            if (escaping) {
                escaping = false
                when (byte) {
                    ESCAPED_END -> frame.write(END.toInt())
                    ESCAPED_ESCAPE -> frame.write(ESCAPE.toInt())
                    else -> valid = false
                }
            } else if (byte == ESCAPE) {
                escaping = true
            } else {
                frame.write(byte.toInt())
            }
            if (frame.size() > MAX_FRAME) valid = false
            return null
        }
    }
}
