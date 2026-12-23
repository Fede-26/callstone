package top.zotti.callstone.engine.protocol

/** What a packet says. */
sealed interface Report {
    data class Location(val position: Position) : Report

    /** An object or item: something on the map that a station describes. [live] is false when the station removes it. */
    data class Thing(val name: String, val live: Boolean, val position: Position) : Report

    /** [id] is exactly as received, because an acknowledgement repeats it. */
    data class Message(val to: String, val text: String, val id: String?) : Report {
        val number get() = id?.substringBefore('}')

        /** The number of one of our messages, which this reply also acknowledges: see aprs.org/aprs11/replyacks.txt. */
        val replyAck get() = id?.substringAfter('}', "")?.ifEmpty { null }
    }

    data class Ack(val to: String, val number: String) : Report

    data class Reject(val to: String, val number: String) : Report

    data class Bulletin(val id: String, val text: String) : Report

    data class Status(val text: String) : Report

    /** Weather without a position, telemetry, raw NMEA, and everything that does not follow the specification. */
    data class Other(val text: String) : Report

    companion object {
        // The number is "12345", or "MM}AA" from stations that also acknowledge with their replies.
        private const val ID = "[A-Za-z0-9]{1,5}|[A-Za-z0-9]{1,2}\\}[A-Za-z0-9]{0,2}"
        private val message = Regex("(?s):(.{9}):(.*)")
        private val answer = Regex("(ack|rej)($ID)\\s*")
        private val messageId = Regex("\\{($ID)\\s*$")
        private val telemetryDefinition = Regex("(PARM|UNIT|EQNS|BITS)\\..*", RegexOption.DOT_MATCHES_ALL)
        private val item = Regex("(?s)\\)([^!_]{3,9})([!_])(.*)")
        private val statusTime = Regex("^\\d{6}z")
        private const val TIME_LENGTH = 7

        fun parse(packet: Packet): Report {
            val info = packet.info.latin1()
            return known(packet, info) ?: Other(info.readable())
        }

        private fun known(packet: Packet, info: String): Report? = when (info.firstOrNull()) {
            '!', '=' -> Position.parse(info.drop(1))?.let(::Location)
            // The time is often wrong or ambiguous. Callstone uses the moment of reception.
            '/', '@' -> Position.parse(info.drop(1 + TIME_LENGTH))?.let(::Location)
            '`', '\'', '\u001c', '\u001d' -> MicE.parse(packet.destination, info)?.let(::Location)
            ';' -> objectReport(info)
            ')' -> item.matchEntire(info)?.destructured?.let { (name, state, rest) ->
                Position.parse(rest)?.let { Thing(name.readable(), state == "!", it) }
            }
            ':' -> message.matchEntire(info)?.destructured?.let { (to, text) -> message(packet.source, to.trim(), text) }
            '>' -> Status(info.drop(1).replace(statusTime, "").readable())
            '_', '$', 'T', '}' -> null
            // Some digipeaters put fixed text first: the specification allows the "!" within 40 characters.
            else -> info.indexOf('!').takeIf { it in 1..39 }?.let { Position.parse(info.drop(it + 1)) }?.let(::Location)
        }

        private fun objectReport(info: String): Report? {
            val state = info.getOrNull(10)
            if (state != '*' && state != '_') return null
            val position = Position.parse(info.drop(11 + TIME_LENGTH)) ?: return null
            return Thing(info.substring(1, 10).readable(), state == '*', position)
        }

        private fun message(from: String, to: String, text: String): Report? {
            if (to.isEmpty()) return null
            if (to.startsWith("BLN")) return Bulletin(to.drop(3), text.readable())
            // A station describes its own telemetry in messages to itself.
            if (to == from && telemetryDefinition.matches(text)) return null
            answer.matchEntire(text)?.destructured?.let { (kind, id) ->
                val number = id.substringBefore('}')
                return if (kind == "ack") Ack(to, number) else Reject(to, number)
            }
            val id = messageId.find(text)
            return Message(to, (if (id == null) text else text.substring(0, id.range.first)).readable(), id?.groupValues?.get(1))
        }
    }
}
