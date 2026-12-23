package top.zotti.callstone.engine.protocol

import kotlin.math.pow

/**
 * Where a station or an object is, and how it moves.
 *
 * [ambiguity] is the number of digits the sender hid, from 0 to 4. The coordinates are then the centre of the area.
 * [course] is in degrees, from 1 to 360. [comment] still holds the extensions that Callstone does not read.
 */
data class Position(
    val latitude: Double,
    val longitude: Double,
    val symbol: String,
    val comment: String,
    val ambiguity: Int = 0,
    val course: Int? = null,
    val speedKmh: Double? = null,
    val altitudeM: Double? = null,
    val status: MicE.Status? = null,
) {
    companion object {
        private val plain = Regex(
            "(\\d{2})([\\d ]{2}\\.[\\d ]{2})([NSns])([/\\\\0-9A-Z])(\\d{3})([\\d ]{2}\\.[\\d ]{2})([EWew])([!-~])(.*)",
            RegexOption.DOT_MATCHES_ALL,
        )
        private val compressed = Regex(
            "([/\\\\A-Za-j])([!-{]{4})([!-{]{4})([!-~])(?: ..|([!-{])([!-{])([!-~]))(.*)",
            RegexOption.DOT_MATCHES_ALL,
        )
        private val motion = Regex("^(?:(\\d{3})/(\\d{3})|[ .]{3}/[ .]{3})")
        private val altitude = Regex("/A=(-\\d{5}|\\d{6})")

        /** Minutes to add to reach the centre of the area, by number of hidden digits. */
        private val halfHidden = doubleArrayOf(0.0, 0.05, 0.5, 5.0, 30.0)
        private val hidden = listOf(Regex("\\d\\d\\.\\d\\d"), Regex("\\d\\d\\.\\d "), Regex("\\d\\d\\. {2}"), Regex("\\d \\. {2}"), Regex(" {2}\\. {2}"))

        private const val KMH_PER_KNOT = 1.852
        private const val M_PER_FOOT = 0.3048

        /** Reads the part of a report that starts with the coordinates, in either format. */
        internal fun parse(text: String): Position? = if (text.firstOrNull()?.isDigit() == true) plain(text) else compressed(text)

        private fun plain(text: String): Position? {
            val (latDegrees, latMinutes, ns, table, lonDegrees, lonMinutes, ew, code, rest) =
                plain.matchEntire(text)?.destructured ?: return null
            val ambiguity = hidden.indexOfFirst { it.matches(latMinutes) }
            if (ambiguity < 0) return null
            // The latitude decides how many digits are hidden in both.
            val latitude = degrees(latDegrees.toInt(), latMinutes, ambiguity) ?: return null
            val longitude = degrees(lonDegrees.toInt(), lonMinutes, ambiguity) ?: return null
            // For a weather station these digits are the wind.
            val moving = if (code == "_") null else motion.find(rest)
            val course = moving?.groupValues?.get(1)?.toIntOrNull()
            val speed = moving?.groupValues?.get(2)?.toIntOrNull()
            return Position(
                latitude = if (ns.uppercase() == "S") -latitude else latitude,
                longitude = if (ew.uppercase() == "W") -longitude else longitude,
                symbol = table + code,
                comment = if (moving == null) rest else rest.substring(moving.range.last + 1),
                ambiguity = ambiguity,
                course = course?.takeIf { it in 1..360 },
                speedKmh = speed?.times(KMH_PER_KNOT),
            ).finished()
        }

        private fun compressed(text: String): Position? {
            val (table, y, x, code, c, s, type, rest) = compressed.matchEntire(text)?.destructured ?: return null
            var position = Position(
                latitude = 90 - base91(y) / 380926.0,
                longitude = -180 + base91(x) / 190463.0,
                // Letters stand for the overlays 0 to 9: a digit would look like the plain format.
                symbol = (if (table[0] in 'a'..'j') "${table[0] - 'a'}" else table) + code,
                comment = rest,
            )
            // For a weather station these bytes are the wind. An empty type means that the sender left them blank.
            if (type.isNotEmpty() && code != "_") {
                position = when {
                    (type[0] - '!') and 0x18 == 0x10 -> position.copy(altitudeM = 1.002.pow(base91(c + s)) * M_PER_FOOT)
                    // A radio range, which Callstone does not use.
                    c == "{" -> position
                    else -> position.copy(
                        course = (base91(c) * 4).let { if (it == 0) 360 else it },
                        speedKmh = (1.08.pow(base91(s)) - 1) * KMH_PER_KNOT,
                    )
                }
            }
            return position.finished()
        }

        /** Degrees from whole degrees and minutes such as "03.5 ". Null if the minutes reach 60. */
        internal fun degrees(whole: Int, minutes: String, ambiguity: Int): Double? {
            // Hidden digits count as zero, whatever the sender left there: 5 characters, with the dot in the middle.
            val visible = if (ambiguity == 0) 5 else intArrayOf(4, 3, 1, 0)[ambiguity - 1]
            val value = (minutes.take(visible) + "00.00".drop(visible)).replace(' ', '0').toDouble()
            return if (value < 60) whole + (value + halfHidden[ambiguity]) / 60 else null
        }

        internal fun base91(text: String) = text.fold(0) { value, char -> value * 91 + (char - '!') }

        /** Takes the altitude out of the comment. Null for impossible coordinates, and for 0° 0', sent without a GPS fix. */
        internal fun Position.finished(): Position? {
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            if (latitude == 0.0 && longitude == 0.0) return null
            val found = altitude.find(comment)
            return copy(
                comment = (if (found == null) comment else comment.removeRange(found.range)).readable(),
                altitudeM = found?.groupValues?.get(1)?.toInt()?.times(M_PER_FOOT) ?: altitudeM,
            )
        }
    }
}
