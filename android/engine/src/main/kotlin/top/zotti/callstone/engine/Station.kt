package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.Position
import top.zotti.callstone.engine.protocol.Report
import top.zotti.callstone.engine.protocol.latin1
import top.zotti.callstone.engine.protocol.readable

/**
 * What Callstone knows about a station, or about an object that a station describes.
 *
 * [heard] is the time of the last packet and [located] that of the last position, in milliseconds since 1970.
 * [onAir] is when the radio heard it, null if it never did, and [sender] is the station that describes an object, null for a station.
 */
data class Station(
    val name: String,
    val sender: String?,
    val heard: Long,
    val packets: Int,
    val raw: String,
    val position: Position? = null,
    val located: Long? = null,
    val status: String? = null,
    /** False when the sender removed the object. */
    val live: Boolean = true,
    val onAir: Long? = null,
)

/** The stations heard, by name. Safe to use from many threads. */
class Stations(saved: List<Station> = emptyList()) {
    private class Entry(val station: Station, val revision: Long)

    private val entries = HashMap<String, Entry>()
    private var revision = 0L

    init {
        saved.forEach(::put)
    }

    class Changes(val revision: Long, val stations: List<Station>)

    /** The stations that changed after a [revision], or all of them from 0. */
    @Synchronized
    fun changes(after: Long) = Changes(revision, entries.values.filter { it.revision > after }.map { it.station })

    @Synchronized
    operator fun get(name: String) = entries[name]?.station

    @Synchronized
    fun forget(before: Long) {
        entries.values.removeAll { it.station.heard < before }
    }

    @Synchronized
    fun hear(received: Packet, now: Long, onAir: Boolean = false) {
        // The gateway that carries a packet is not the station that speaks.
        val packet = received.carried() ?: received
        // Then the radio heard the gateway, which is not in the list for this.
        val direct = onAir && packet === received
        val raw = received.toTnc2().latin1().readable()
        val report = Report.parse(packet)
        val known = entries[packet.source]?.station
        val heard = Station(
            packet.source, null, now, (known?.packets ?: 0) + 1, raw, known?.position, known?.located, known?.status,
            onAir = if (direct) now else known?.onAir,
        )
        put(
            when (report) {
                is Report.Location -> heard.copy(position = report.position, located = now)
                is Report.Status -> heard.copy(status = report.text)
                else -> heard
            },
        )
        if (report is Report.Thing) {
            val old = entries[report.name]?.station
            val heardOnAir = if (direct) now else old?.onAir
            put(Station(report.name, packet.source, now, (old?.packets ?: 0) + 1, raw, report.position, now, live = report.live, onAir = heardOnAir))
        }
    }

    private fun put(station: Station) {
        entries[station.name] = Entry(station, ++revision)
    }
}
