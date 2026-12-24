package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.latin1
import top.zotti.callstone.engine.protocol.readable

/** The last packets that arrived or left, as they were, repeated ones too. They stay in memory. */
class Packets {
    /**
     * [time] is in milliseconds since 1970. [onAir] is false for APRS-IS. [sent] is whether it left from here. [gateway]
     * brought this packet of ours back from the radio.
     */
    class Entry(val id: Long, val time: Long, val onAir: Boolean, val sent: Boolean, val text: String, val gateway: String? = null)

    // Two lists, or a busy APRS-IS would soon push out what the radio heard.
    private val radio = ArrayDeque<Entry>()
    private val internet = ArrayDeque<Entry>()
    private var last = 0L

    @Synchronized
    internal fun add(packet: Packet, now: Long, onAir: Boolean, sent: Boolean = false, gateway: String? = null) {
        val kept = if (onAir) radio else internet
        if (kept.size == SIZE) kept.removeFirst()
        kept += Entry(++last, now, onAir, sent, packet.toTnc2().latin1().readable(), gateway)
    }

    /** Those after the one with this [id], from the oldest. */
    @Synchronized
    fun after(id: Long): List<Entry> = (radio + internet).filter { it.id > id }.sortedBy { it.id }

    @Synchronized
    fun clear() {
        radio.clear()
        internet.clear()
    }

    internal companion object {
        /** For each way. */
        const val SIZE = 1000
    }
}
