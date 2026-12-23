package top.zotti.callstone.engine.protocol

import top.zotti.callstone.engine.protocol.Position.Companion.finished

/** The short position format of many Kenwood and Yaesu radios. It hides the latitude in the destination address. */
object MicE {
    /** The standard status of the operator. The order is that of the three bits in the address, from 111 to 000. */
    enum class Status { OFF_DUTY, EN_ROUTE, IN_SERVICE, RETURNING, COMMITTED, SPECIAL, PRIORITY, EMERGENCY }

    private const val HIDDEN = ' '
    private const val KMH_PER_KNOT = 1.852

    // Radio model, then altitude: both optional.
    private val statusText = Regex("^[>\\]`']?(?:([!-{]{3})\\})?")

    internal fun parse(destination: String, info: String): Position? {
        val address = destination.substringBefore('-')
        if (address.length != 6 || info.length < 9) return null
        // The first three characters also carry the status, the others the hemispheres.
        if (address.take(3).any { it !in '0'..'9' && it !in 'A'..'L' && it !in 'P'..'Z' }) return null
        if (address.drop(3).any { it !in '0'..'9' && it != 'L' && it !in 'P'..'Z' }) return null

        val digits = address.map(::digit).joinToString("")
        val ambiguity = digits.length - digits.trimEnd(HIDDEN).length
        if (ambiguity > 4 || HIDDEN in digits.trimEnd(HIDDEN)) return null
        val latitude = Position.degrees(digits.take(2).toInt(), "${digits.substring(2, 4)}.${digits.substring(4)}", ambiguity)
            ?: return null

        // From here every byte has 28 added, to keep it printable.
        val values = info.substring(1, 7).map { it.code - 28 }
        if (values.any { it !in 0..99 }) return null
        var lonDegrees = values[0] + if (address[4] >= 'P') 100 else 0
        if (lonDegrees in 180..189) lonDegrees -= 80
        if (lonDegrees in 190..199) lonDegrees -= 190
        val lonMinutes = "%02d.%02d".format(java.util.Locale.ROOT, values[1] % 60, values[2])
        val longitude = Position.degrees(lonDegrees, lonMinutes, ambiguity) ?: return null

        val speed = (values[3] * 10 + values[4] / 10).let { if (it >= 800) it - 800 else it }
        val course = (values[4] % 10 * 100 + values[5]).let { if (it >= 400) it - 400 else it }

        val text = info.substring(9)
        val prefix = statusText.find(text)
        return Position(
            latitude = if (address[3] >= 'P') latitude else -latitude,
            longitude = if (address[5] >= 'P') -longitude else longitude,
            symbol = "${info[8]}${info[7]}",
            comment = if (prefix == null) text else text.substring(prefix.value.length),
            ambiguity = ambiguity,
            course = course.takeIf { it in 1..360 },
            speedKmh = speed * KMH_PER_KNOT,
            // Metres above a point 10 km below the sea.
            altitudeM = prefix?.groupValues?.get(1)?.ifEmpty { null }?.let { Position.base91(it) - 10_000.0 },
            status = status(address.take(3)),
        ).finished()
    }

    private fun digit(char: Char): Char = when (char) {
        in 'A'..'J' -> '0' + (char - 'A')
        in 'P'..'Y' -> '0' + (char - 'P')
        'K', 'L', 'Z' -> HIDDEN
        else -> char
    }

    /** Null for the custom statuses, whose meaning each group decides. */
    private fun status(chars: String): Status? {
        val set = chars.map { it in 'A'..'K' || it >= 'P' }
        if (chars.any { it in 'A'..'K' }) return null
        return Status.entries[7 - set.fold(0) { bits, bit -> bits * 2 + if (bit) 1 else 0 }]
    }
}
