package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.latin1

/**
 * Chooses which packets of the radio to repeat, as a fill-in digipeater: only those that ask for WIDE1-1 or for this station by
 * name. The high stations take care of WIDE2: from a phone it would only fill the channel.
 */
internal class Digipeater {
    /** When each packet was repeated, from the oldest. */
    private val repeated = LinkedHashMap<String, Long>()

    /** The packet to transmit, or null to stay silent. */
    @Synchronized
    fun repeat(packet: Packet, me: String, now: Long): Packet? {
        if (packet.source == me) return null
        val at = packet.path.indexOfLast { it.endsWith('*') } + 1
        val hop = packet.path.getOrNull(at) ?: return null
        if (hop != me && hop != "WIDE1-1") return null
        // Without the path, because the copies of the other digipeaters have another one.
        val key = "${packet.source}>${packet.destination}:${packet.info.latin1()}"
        repeated.values.removeAll { now - it >= COPY }
        if (repeated.putIfAbsent(key, now) != null) return null
        val path = packet.path.mapIndexed { i, name -> if (i == at) "$me*" else name.removeSuffix("*") }
        return Packet(packet.source, packet.destination, path, packet.info)
    }

    private companion object {
        /** The same as Direwolf, in digipeater.h. */
        const val COPY = 30_000L
    }
}
