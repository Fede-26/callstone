package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.latin1
import top.zotti.callstone.engine.protocol.readable

/** The last packets that arrived, as they were, repeated ones too. They stay in memory. */
class Packets {
    /** [time] is in milliseconds since 1970. [onAir] is false for APRS-IS. */
    class Heard(val id: Long, val time: Long, val onAir: Boolean, val text: String)

    // Two lists, or a busy APRS-IS would soon push out what the radio heard.
    private val radio = ArrayDeque<Heard>()
    private val internet = ArrayDeque<Heard>()
    private var last = 0L

    @Synchronized
    internal fun add(packet: Packet, now: Long, onAir: Boolean) {
        val kept = if (onAir) radio else internet
        if (kept.size == SIZE) kept.removeFirst()
        kept += Heard(++last, now, onAir, packet.toTnc2().latin1().readable())
    }

    /** Those that arrived after the one with this [id], from the oldest. */
    @Synchronized
    fun after(id: Long): List<Heard> = (radio + internet).filter { it.id > id }.sortedBy { it.id }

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
