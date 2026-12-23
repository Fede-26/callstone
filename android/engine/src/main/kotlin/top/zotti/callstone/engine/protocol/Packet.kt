package top.zotti.callstone.engine.protocol

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * One APRS packet, received from APRS-IS or from a TNC.
 *
 * [info] stays in bytes: Mic-E uses unprintable ones, and comments arrive in UTF-8 as well as in older encodings.
 * In [path], a `*` follows the last station that repeated the packet.
 */
class Packet(
    val source: String,
    val destination: String,
    val path: List<String>,
    val info: ByteArray,
) {
    /** The line for APRS-IS, without its line ending. */
    fun toTnc2(): ByteArray =
        (listOf("$source>$destination") + path).joinToString(",", postfix = ":").toByteArray(Charsets.ISO_8859_1) + info

    /**
     * The packet inside a third-party packet, or null. Gateways send Internet traffic on the radio in this form,
     * so the station to show is the inner one.
     */
    fun carried(): Packet? =
        if (info.firstOrNull() == '}'.code.toByte()) parseTnc2(info.copyOfRange(1, info.size)) else null

    companion object {
        // Longer than an AX.25 address: APRS-IS adds server names, and q constructs with an IPv6 address in hexadecimal.
        private val station = Regex("[A-Za-z0-9-]{1,9}")
        private val hop = Regex("[A-Za-z0-9-]{1,32}\\*?")

        /** Reads a line of APRS-IS. Null for server comments, which start with `#`, and for malformed lines. */
        fun parseTnc2(line: ByteArray): Packet? {
            val text = line.latin1().trimEnd('\r', '\n')
            val colon = text.indexOf(':')
            if (colon < 0 || colon == text.length - 1) return null
            val source = text.substring(0, colon).substringBefore('>', "")
            val hops = text.substring(0, colon).substringAfter('>').split(',')
            val valid = station.matches(source) && station.matches(hops[0]) && hops.drop(1).all(hop::matches)
            return if (valid) Packet(source, hops[0], hops.drop(1), text.substring(colon + 1).bytes()) else null
        }
    }
}

/** One character for each byte, so positions in the text and in the packet are the same. */
internal fun ByteArray.latin1() = String(this, Charsets.ISO_8859_1)

internal fun String.bytes() = toByteArray(Charsets.ISO_8859_1)

/** What a person wrote, from the text returned by [latin1]: UTF-8 if it is valid, otherwise Latin-1. */
internal fun String.readable(): String =
    try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes())).toString()
    } catch (_: CharacterCodingException) {
        this
    }.trim()
