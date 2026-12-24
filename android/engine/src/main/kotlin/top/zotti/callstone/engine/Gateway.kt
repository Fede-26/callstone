package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.Report
import top.zotti.callstone.engine.protocol.latin1

/**
 * Chooses what passes between the radio and APRS-IS. Almost everything goes to the Internet. On the radio go only the messages for
 * the stations nearby, or the channel would fill up. The rules are those of https://www.aprs-is.net/IGateDetails.aspx.
 */
internal class Gateway {
    /** When the radio heard each station nearby, and when each one came from the Internet. */
    private val near = Recent()
    private val online = Recent()

    /** Who wrote the messages that went on the radio: their next position follows, to show where they are. */
    private val writers = Recent()
    private val transmitted = ArrayDeque<Long>()

    /** What to send to APRS-IS for a packet of the radio, or null. [answers] is whether messages can go the other way. */
    @Synchronized
    fun toInternet(received: Packet, me: String, answers: Boolean, now: Long): Packet? {
        val inside = received.carried()
        if (inside != null && inside.fromInternet) online.add(inside.source, now)
        if (inside == null && received.hops <= NEAR_HOPS) near.add(received.source, now)
        val packet = if (received.info.firstOrNull() == '}'.code.toByte()) inside ?: return null else received
        if (packet.source == me || packet.fromInternet || packet.private) return null
        // A line ending in the data would start a new packet.
        val info = packet.info.latin1().substringBefore('\r').substringBefore('\n')
        // Queries are only for who hears them.
        if (info.isEmpty() || info.startsWith('?')) return null
        val path = packet.path + listOf(if (answers) "qAR" else "qAO", me)
        return Packet(packet.source, packet.destination, path, info.toByteArray(Charsets.ISO_8859_1)).takeIf { it.toTnc2().size <= MAX_LINE }
    }

    /** What to transmit for a packet of APRS-IS, or null. [path] and [destination] are those of the packets of this station. */
    @Synchronized
    fun toRadio(packet: Packet, me: String, destination: String, path: List<String>, now: Long): Packet? {
        if (packet.fromInternet) online.add(packet.source, now)
        if (packet.source == me || packet.private || near.has(packet.source, now)) return null
        val report = Report.parse(packet)
        val to = when (report) {
            is Report.Message -> report.to
            is Report.Ack -> report.to
            is Report.Reject -> report.to
            else -> null
        }
        val wanted = when {
            to != null -> to != me && near.has(to, now) && !online.has(to, now)
            else -> report is Report.Location && writers.has(packet.source, now)
        }
        // The path of APRS-IS must never appear on the radio.
        val info = "}${packet.source}>${packet.destination},TCPIP,$me*:".toByteArray() + packet.info
        if (!wanted || info.size > MAX_INFO || !free(now)) return null
        if (to != null) writers.add(packet.source, now) else writers.remove(packet.source)
        return Packet(me, destination, path, info)
    }

    /** Whether the channel can take another packet. */
    private fun free(now: Long): Boolean {
        while (transmitted.isNotEmpty() && now - transmitted.first() >= 5 * MINUTE) transmitted.removeFirst()
        if (transmitted.size >= IN_FIVE_MINUTES || transmitted.count { now - it < MINUTE } >= IN_ONE_MINUTE) return false
        transmitted += now
        return true
    }

    /** Stations with the last time of each one. Forgets them after an hour. */
    private class Recent {
        private val times = LinkedHashMap<String, Long>()

        fun add(name: String, now: Long) {
            // Removed first, so that the oldest stay in front.
            times.remove(name)
            times[name] = now
            while (now - times.values.first() >= HOUR) times.remove(times.keys.first())
        }

        fun has(name: String, now: Long) = times[name]?.let { now - it < HOUR } == true

        fun remove(name: String) {
            times.remove(name)
        }
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE

        /** A station that needs more digipeaters than this is too far to answer. */
        const val NEAR_HOPS = 2

        /** The limits of Direwolf, in igate.h. */
        const val IN_ONE_MINUTE = 6
        const val IN_FIVE_MINUTES = 20

        /** The longest data of an AX.25 frame, and the longest line of APRS-IS without its ending. */
        const val MAX_INFO = 256
        const val MAX_LINE = 510

        fun Packet.asks(vararg names: String) = path.any { it.removeSuffix("*") in names }

        val Packet.fromInternet get() = asks("TCPIP", "TCPXX")

        /** Whether the sender does not want a gateway, or did not prove who they are. */
        val Packet.private get() = asks("NOGATE", "RFONLY", "TCPXX")

        /** How many digipeaters repeated it. */
        val Packet.hops get() = path.indexOfLast { it.endsWith('*') } + 1
    }
}
