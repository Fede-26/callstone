package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.Report
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** A place that the user shows to everyone, as an APRS object. Times are in milliseconds since 1970. */
data class Point(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val symbol: String,
    val comment: String,
    val since: Long,
    val until: Long,
    /** When it left the last time, null if nobody received it yet. */
    val sent: Long? = null,
    /** When it must leave again. */
    val next: Long = since,
    /** Whether the user removed it before its end. */
    val removed: Boolean = false,
    /** How many times its removal left. */
    val removals: Int = 0,
    /** The station that took this name after us. Callstone then leaves the point to it. */
    val owner: String? = null,
) {
    init {
        require(name.length in 1..9 && name == name.trim() && name.all { it in ' '..'~' }) { "Name: $name" }
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Not a place" }
        require(symbol.length == 2) { "Symbol: $symbol" }
        require(comment.none(Char::isISOControl) && comment.toByteArray().size <= 43) { "Comment: $comment" }
        require(until - since in 1..DAY) { "It must end within a day" }
    }

    fun over(now: Long) = removed || now >= until

    fun report(now: Long): ByteArray {
        val place = Beacon(Beacon.Mode.WALK, 0, symbol, comment).report(Fix(latitude, longitude, 0)).drop(1).toByteArray()
        return ";${name.padEnd(9)}${if (over(now)) '_' else '*'}${time.format(Instant.ofEpochMilli(now))}".toByteArray() + place
    }

    private companion object {
        const val DAY = 24 * 60 * 60_000L
        val time: DateTimeFormatter = DateTimeFormatter.ofPattern("ddHHmm'z'").withZone(ZoneOffset.UTC)
    }
}

/** The points of the user, by name. It repeats them until their end, and then tells everyone to remove them. */
class Points(saved: List<Point> = emptyList()) {
    private val points = LinkedHashMap<String, Point>()

    init {
        for (point in saved) points[point.name] = point
    }

    @Synchronized
    fun all() = points.values.toList()

    /** One with the same name takes its place, as on the maps of the others. */
    @Synchronized
    fun put(point: Point) {
        // Without the time of the old one, a point that never leaves again would stay on the maps of the others.
        val sent = points.remove(point.name)?.takeIf { it.owner == null }?.sent
        points[point.name] = point.copy(sent = sent)
    }

    /** Stops a point. One that is already ending, or that nobody else received from us, just leaves the list. */
    @Synchronized
    fun remove(name: String, now: Long) {
        val point = points[name] ?: return
        if (point.sent == null || point.owner != null || point.over(now)) points.remove(name)
        else points[name] = point.copy(removed = true, next = now)
    }

    /** The points to send now. Those that ended without ever leaving are forgotten. True in [Due.changed] if there were any. */
    @Synchronized
    fun due(now: Long): Due {
        val changed = points.values.removeAll { it.sent == null && it.over(now) }
        return Due(
            points.values.filter { it.owner == null && (now >= it.next || it.removals == 0 && it.over(now)) },
            changed,
        )
    }

    class Due(val points: List<Point>, val changed: Boolean)

    /** [point] is as [due] gave it. If the user changed it meanwhile, the new one is still due. */
    @Synchronized
    fun left(point: Point, now: Long) {
        val current = points[point.name] ?: return
        if (current != point) {
            points[point.name] = current.copy(sent = now)
        } else if (!point.over(now)) {
            points[point.name] = point.copy(sent = now, next = now + if (now - point.since < HOUR) OFTEN else SELDOM)
        } else if (point.removals + 1 < REMOVALS) {
            points[point.name] = point.copy(sent = now, next = now + MINUTE, removals = point.removals + 1)
        } else {
            points.remove(point.name)
        }
    }

    /** Whoever sends a name after us becomes responsible for it: see chapter 11 of the specification. True if it was ours. */
    @Synchronized
    fun hear(received: Packet, me: String): Boolean {
        val packet = received.carried() ?: received
        val name = (Report.parse(packet) as? Report.Thing)?.name ?: return false
        val point = points[name] ?: return false
        // Before it leaves, the user can still be about to take the name from the other station.
        if (packet.source == me || point.owner != null || point.sent == null) return false
        points[name] = point.copy(owner = packet.source)
        return true
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE

        // The cycles of the specification, for local use and for every day.
        const val OFTEN = 10 * MINUTE
        const val SELDOM = 30 * MINUTE

        /** A radio channel loses packets, and nobody asks again for a removal. */
        const val REMOVALS = 3
    }
}
