package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet
import top.zotti.callstone.engine.protocol.Report

/**
 * A message received from [peer] or written to it.
 *
 * [time] is when it arrived, or when the user wrote it, in milliseconds since 1970. [next] is when to send it again.
 */
data class Message(
    val id: Long,
    val peer: String,
    val text: String,
    val number: String?,
    val time: Long,
    val state: State,
    val attempts: Int = 0,
    val next: Long = 0,
) {
    enum class State {
        /** Received, and not read yet. */
        UNREAD,
        READ,

        /** Written, and waiting for a connection. */
        QUEUED,

        /** Sent at least once, and waiting for the acknowledgement. */
        SENT,
        DELIVERED,
        REJECTED,

        /** Sent several times without an acknowledgement. */
        UNANSWERED,

        /** Never sent, because no connection came in time. */
        EXPIRED,
    }
}

/** The conversations of the user. Safe to use from many threads. */
class Messages(saved: List<Message> = emptyList()) {
    private class Entry(val message: Message, val revision: Long)

    private val entries = LinkedHashMap<Long, Entry>()
    private var revision = 0L
    private var lastId = 0L
    private var lastNumber = 0L

    init {
        saved.sortedBy { it.id }.forEach(::put)
        lastId = saved.maxOfOrNull { it.id } ?: 0
    }

    class Changes(val revision: Long, val messages: List<Message>)

    /** [message] is null for a copy already received. [answer] is what to send back, if the sender asked for it. */
    class Heard(val message: Message?, val answer: String?)

    /** The messages that changed after a [revision], or all of them from 0. */
    @Synchronized
    fun changes(after: Long) = Changes(revision, entries.values.filter { it.revision > after }.map { it.message })

    /** Adds a message to send. */
    @Synchronized
    fun write(to: String, text: String, now: Long): Message {
        require(addressee.matches(to)) { "Addressee" }
        require(text.isNotBlank() && text.toByteArray().size <= MAX_BYTES && text.none { it.isISOControl() || it in "|~{" }) { "Text" }
        // Five digits from the clock: a counter would start again after a new installation, and the receiver would
        // take the new messages for copies of the old ones.
        lastNumber = maxOf(now / 1000, lastNumber + 1)
        val number = (10_000 + lastNumber % 90_000).toString()
        return Message(++lastId, to, text, number, now, Message.State.QUEUED).also(::put)
    }

    /** Takes what a packet says to [me]. Null if it is not for this station. */
    @Synchronized
    fun hear(received: Packet, me: String, now: Long): Heard? {
        val packet = received.carried() ?: received
        val peer = packet.source
        when (val report = Report.parse(packet)) {
            is Report.Ack -> if (report.to == me) return settle(peer, report.number, Message.State.DELIVERED)
            is Report.Reject -> if (report.to == me) return settle(peer, report.number, Message.State.REJECTED)
            is Report.Message -> if (report.to == me && peer != me) {
                // The sender repeats the message until our acknowledgement arrives, so each copy needs one.
                val answer = report.id?.let { "ack$it" }
                if (isCopy(peer, report, now)) return Heard(null, answer)
                val message = Message(++lastId, peer, report.text, report.number, now, Message.State.UNREAD)
                put(message)
                return Heard(message, answer)
            }
            else -> Unit
        }
        return null
    }

    private fun isCopy(peer: String, report: Report.Message, now: Long): Boolean {
        // Without a number, only the time tells a copy from the same words said twice.
        val window = if (report.number == null) UNNUMBERED_COPY else NUMBERED_COPY
        return entries.values.any { (m) ->
            m.received && m.peer == peer && m.number == report.number && m.text == report.text && now - m.time < window
        }
    }

    private fun settle(peer: String, number: String, state: Message.State): Heard? {
        val message = entries.values.map { it.message }
            .lastOrNull { !it.received && it.attempts > 0 && it.peer == peer && it.number == number } ?: return null
        if (message.state == Message.State.DELIVERED) return null
        put(message.copy(state = state))
        return Heard(null, null)
    }

    /** The messages to send now. Closes those that waited too long. */
    @Synchronized
    fun due(now: Long): List<Message> {
        val open = entries.values.map { it.message }.filter { it.open && it.next <= now }
        val (late, due) = open.partition { if (it.attempts == 0) now - it.time >= QUEUE_LIFE else it.attempts > RETRIES.size }
        for (m in late) put(m.copy(state = if (m.attempts == 0) Message.State.EXPIRED else Message.State.UNANSWERED))
        return due
    }

    @Synchronized
    fun sent(id: Long, now: Long) {
        val message = entries[id]?.message?.takeIf { it.open } ?: return
        val wait = RETRIES.getOrElse(message.attempts) { RETRIES.last() }
        put(message.copy(state = Message.State.SENT, attempts = message.attempts + 1, next = now + wait))
    }

    /** Sends again a message that failed. The number stays, so a receiver that already has it sees a copy. */
    @Synchronized
    fun retry(id: Long, now: Long) {
        val message = entries[id]?.message?.takeIf { it.failed } ?: return
        put(message.copy(state = Message.State.QUEUED, attempts = 0, next = 0, time = now))
    }

    @Synchronized
    fun read(peer: String) {
        entries.values.map { it.message }
            .filter { it.peer == peer && it.state == Message.State.UNREAD }
            .forEach { put(it.copy(state = Message.State.READ)) }
    }

    @Synchronized
    fun delete(peer: String) {
        entries.values.removeAll { it.message.peer == peer }
    }

    private fun put(message: Message) {
        entries[message.id] = Entry(message, ++revision)
    }

    private operator fun Entry.component1() = message

    private val Message.received get() = state == Message.State.UNREAD || state == Message.State.READ
    private val Message.open get() = state == Message.State.QUEUED || state == Message.State.SENT
    private val Message.failed
        get() = state == Message.State.UNANSWERED || state == Message.State.EXPIRED || state == Message.State.REJECTED

    companion object {
        /** The limit of the specification, which counts characters of one byte. */
        const val MAX_BYTES = 67
        private const val MINUTE = 60_000L

        /** Waits between one attempt and the next. APRS-IS drops a copy sent within 30 seconds. */
        private val RETRIES = listOf(MINUTE / 2, MINUTE, 2 * MINUTE, 4 * MINUTE, 8 * MINUTE)
        private const val QUEUE_LIFE = 60 * MINUTE
        private const val NUMBERED_COPY = 60 * MINUTE
        private const val UNNUMBERED_COPY = MINUTE
        private val addressee = Regex("[A-Z0-9][A-Z0-9-]{0,8}")
    }
}
