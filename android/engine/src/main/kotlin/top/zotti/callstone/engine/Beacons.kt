package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.MicE
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Where the phone is, from its GPS. [course] is in degrees, null if unknown. */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    val time: Long,
    val accuracyM: Double = 0.0,
    val speedKmh: Double = 0.0,
    val course: Int? = null,
)

/**
 * How the user wants to send the position. [hidden] is the number of digits to hide, from 0 to 3: each one makes the
 * area ten times wider. [fixed] is the place to send without the GPS, only for [Mode.FIXED]. [micE] chooses the short format,
 * the only one with a [status].
 */
data class Beacon(
    val mode: Mode,
    val hidden: Int,
    val symbol: String,
    val comment: String,
    val fixed: Fix? = null,
    val micE: Boolean = false,
    val status: MicE.Status = MicE.Status.OFF_DUTY,
) {
    enum class Mode { FIXED, WALK, CAR }

    init {
        require(hidden in 0..3) { "Digits to hide: $hidden" }
        require(symbol.length == 2) { "Symbol: $symbol" }
        require((mode == Mode.FIXED) == (fixed != null)) { "Only a fixed station has a place" }
    }

    /** The report to send. The digits to hide leave the phone as spaces. */
    fun report(fix: Fix): ByteArray {
        val latitude = angle(fix.latitude, 2) + if (fix.latitude < 0) "S" else "N"
        val longitude = angle(fix.longitude, 3) + if (fix.longitude < 0) "W" else "E"
        // Course and speed would tell more than a station that hides its position wants.
        val motion = motion(fix)?.let { (course, knots) -> String.format(Locale.ROOT, "%03d/%03d", course, knots) }.orEmpty()
        // The equals sign says that this station reads messages.
        return "=$latitude${symbol[0]}$longitude${symbol[1]}$motion$comment".toByteArray()
    }

    /** The same in Mic-E, which puts the latitude in the destination: that address, then the report. */
    fun shortReport(fix: Fix): Pair<String, ByteArray> {
        val (course, knots) = motion(fix) ?: (0 to 0)
        return MicE.encode(angle(fix.latitude, 2), fix.latitude < 0, angle(fix.longitude, 3), fix.longitude < 0, course, knots, symbol, comment, status)
    }

    /** Degrees and knots, or null. */
    private fun motion(fix: Fix): Pair<Int, Int>? {
        if (hidden != 0 || fix.course == null || fix.speedKmh < SLOW_KMH) return null
        // North is 360, because 0 means unknown.
        return (fix.course + 359) % 360 + 1 to (fix.speedKmh / 1.852).roundToInt()
    }

    /** Degrees and minutes, such as 4530.15. */
    private fun angle(degrees: Double, width: Int): String {
        val exact = abs(degrees) * 6000
        // With hidden digits the area is the one that contains the place, so nothing is rounded.
        val hundredths = if (hidden == 0) exact.roundToInt() else exact.toInt()
        val minutes = String.format(Locale.ROOT, "%02d.%02d", hundredths % 6000 / 100, hundredths % 100)
        val shown = intArrayOf(5, 4, 3, 1)[hidden]
        val text = minutes.mapIndexed { i, c -> if (i < shown || c == '.') c else ' ' }.joinToString("")
        return (hundredths / 6000).toString().padStart(width, '0') + text
    }

    companion object {
        const val SLOW_KMH = 5.0
    }
}

/** Decides when the position leaves. It never decides whether: without a [plan] nothing is due. */
class Beacons {
    /** What the user wants, null for nothing. A new plan is due at once. */
    var plan: Beacon? = null
        @Synchronized get
        @Synchronized set(value) {
            if (value == field) return
            field = value
            last = null
            fix = null
        }

    /** The last position from the GPS. */
    var fix: Fix? = null
        @Synchronized get
        @Synchronized set

    /** What left for the current plan, with the time when it left. */
    private var last: Fix? = null

    /** When any position left, in milliseconds since 1970. */
    @Volatile
    var sent: Long? = null
        private set

    /** The position to send now, or null. */
    @Synchronized
    fun due(now: Long): Fix? {
        val plan = plan ?: return null
        val place = plan.fixed ?: fix?.takeIf { now - it.time < FRESH && it.accuracyM <= WORST_ACCURACY_M } ?: return null
        val last = last ?: return place
        val age = now - last.time
        val due = when (plan.mode) {
            Beacon.Mode.FIXED -> age >= STILL
            Beacon.Mode.WALK -> age >= STILL || age >= WALKING && distance(last, place) > max(MOVED_M, place.accuracyM)
            Beacon.Mode.CAR -> age >= interval(place.speedKmh) || age >= TURN && turned(last, place)
        }
        return place.takeIf { due }
    }

    @Synchronized
    fun left(place: Fix, now: Long) {
        last = place.copy(time = now)
        sent = now
    }

    /** SmartBeaconing: the faster, the more often. */
    private fun interval(speedKmh: Double) = when {
        speedKmh <= Beacon.SLOW_KMH -> PARKED
        else -> (FAST * FAST_KMH / speedKmh).toLong().coerceIn(FAST, PARKED)
    }

    /** SmartBeaconing: after a bend, so the track follows the road. A slow car must turn more. */
    private fun turned(last: Fix, place: Fix): Boolean {
        if (place.course == null || place.speedKmh <= Beacon.SLOW_KMH) return false
        if (last.course == null) return true
        val angle = abs(place.course - last.course) % 360
        return minOf(angle, 360 - angle) > TURN_DEGREES + TURN_SLOPE / (place.speedKmh / 1.609)
    }

    private companion object {
        const val SECOND = 1000L
        const val MINUTE = 60 * SECOND

        /** An older position could be of another place. */
        const val FRESH = 3 * MINUTE
        const val WORST_ACCURACY_M = 500.0

        const val STILL = 30 * MINUTE
        const val WALKING = 10 * MINUTE
        const val MOVED_M = 100.0

        // The defaults of APRSdroid for SmartBeaconing.
        const val FAST_KMH = 100.0
        const val FAST = 60 * SECOND
        const val PARKED = 20 * MINUTE
        const val TURN = 15 * SECOND
        const val TURN_DEGREES = 10
        const val TURN_SLOPE = 240

        /** In metres, on a flat Earth: good for the short distances of a walk. */
        fun distance(a: Fix, b: Fix): Double {
            val east = (b.longitude - a.longitude) * cos(a.latitude * PI / 180)
            return hypot(b.latitude - a.latitude, east) * 111_320
        }
    }
}
