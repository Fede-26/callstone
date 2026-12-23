package top.zotti.callstone.engine.protocol

/** The frames that a TNC sends and receives, without the checksum, which the TNC handles. */
object Ax25 {
    private const val ADDRESS_LENGTH = 7
    private const val MAX_REPEATERS = 8
    private const val UI_FRAME = 0x03
    private const val POLL_BIT = 0x10
    private const val NO_LAYER_3 = 0xF0
    private const val REPEATED = 0x80
    private const val LAST = 0x01
    private val callsign = Regex("([A-Z0-9]{1,6})(?:-(\\d|1[0-5]))?")

    /** Null for damaged frames and for those that APRS does not use. */
    fun decode(frame: ByteArray): Packet? {
        val addresses = mutableListOf<String>()
        var repeated = 0
        var at = 0
        do {
            if (at + ADDRESS_LENGTH > frame.size || addresses.size == MAX_REPEATERS + 2) return null
            addresses += address(frame, at) ?: return null
            val flags = frame[at + ADDRESS_LENGTH - 1].toInt()
            if (addresses.size > 2 && flags and REPEATED != 0) repeated = addresses.size - 2
            at += ADDRESS_LENGTH
        } while (flags and LAST == 0)
        if (addresses.size < 2 || at + 2 >= frame.size) return null
        val control = frame[at].toInt() and 0xFF and POLL_BIT.inv()
        if (control != UI_FRAME || frame[at + 1].toInt() and 0xFF != NO_LAYER_3) return null
        val path = addresses.drop(2).mapIndexed { i, hop -> if (i + 1 == repeated) "$hop*" else hop }
        return Packet(addresses[1], addresses[0], path, frame.copyOfRange(at + 2, frame.size))
    }

    /** Null if an address does not fit in a frame, as happens with the names of APRS-IS servers. */
    fun encode(packet: Packet): ByteArray? {
        if (packet.path.size > MAX_REPEATERS || packet.info.isEmpty()) return null
        val repeated = packet.path.indexOfLast { it.endsWith('*') }
        val hops = packet.path.mapIndexed { i, hop -> hop.removeSuffix("*") to if (i <= repeated) REPEATED else 0 }
        // The first bit marks a command: set for the destination, clear for the source.
        val addresses = listOf(packet.destination to REPEATED, packet.source to 0) + hops
        var frame = ByteArray(0)
        addresses.forEachIndexed { i, (name, flag) ->
            val (call, ssid) = callsign.matchEntire(name)?.destructured ?: return null
            val last = if (i == addresses.lastIndex) LAST else 0
            // The two bits in 0x60 are reserved, and always set.
            val end = flag or 0x60 or ((ssid.ifEmpty { "0" }.toInt()) shl 1) or last
            frame += call.padEnd(6).map { (it.code shl 1).toByte() }.toByteArray() + end.toByte()
        }
        return frame + UI_FRAME.toByte() + NO_LAYER_3.toByte() + packet.info
    }

    private fun address(frame: ByteArray, at: Int): String? {
        // Characters are shifted by one bit, which leaves the lowest free to mark the last address.
        if ((at until at + 6).any { frame[it].toInt() and LAST != 0 }) return null
        val call = String(CharArray(6) { ((frame[at + it].toInt() and 0xFF) shr 1).toChar() }).trimEnd()
        val ssid = (frame[at + 6].toInt() shr 1) and 0x0F
        val name = if (ssid == 0) call else "$call-$ssid"
        return name.takeIf(callsign::matches)
    }
}
