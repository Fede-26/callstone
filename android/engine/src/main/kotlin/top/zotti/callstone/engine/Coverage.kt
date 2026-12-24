package top.zotti.callstone.engine

import top.zotti.callstone.engine.protocol.Packet

/**
 * Whether what the radio sends arrives on APRS-IS through the gateway of someone else.
 *
 * A server drops these packets while their station is connected to it with a valid passcode, so they show up only on a
 * connection that just receives. [begin] starts a test, and [testing] tells the connection to be one of those.
 * Times are in milliseconds since 1970.
 */
class Coverage {
    /** The last gateway that passed on one of our packets, and when. */
    class Heard(val gateway: String, val time: Long)

    @Volatile
    var heard: Heard? = null
        private set

    /** When the last test ended without an answer. */
    @Volatile
    var silent: Long? = null
        private set

    /** When the test in progress began, or sent its packet. */
    private var since = 0L
    private var sent = false

    @Volatile
    var testing = false
        private set

    @Synchronized
    fun begin(now: Long) {
        testing = true
        sent = false
        since = now
    }

    /** Whether the packet of the test must still leave. */
    @Synchronized
    fun waits() = testing && !sent

    @Synchronized
    fun left(now: Long) {
        sent = true
        since = now
    }

    /** Ends a test that lasts for too long. True if it did. */
    @Synchronized
    fun expire(now: Long): Boolean {
        if (!testing || now - since < PATIENCE) return false
        testing = false
        // Without its packet the test says nothing about the gateways.
        if (sent) silent = now
        return true
    }

    /** Ends a test that says nothing. True if there was one. */
    @Synchronized
    fun cancel() = testing.also { testing = false }

    /** Takes a packet of APRS-IS. True if it ends a test. */
    @Synchronized
    fun hear(packet: Packet, me: String, now: Long): Boolean {
        heard = Heard(gateway(packet, me) ?: return false, now)
        if (!testing || !sent) return false
        testing = false
        return true
    }

    companion object {
        private const val PATIENCE = 60_000L

        /** The gateway that brought one of our packets from the radio, or null. See aprs-is.net/q.aspx. */
        fun gateway(packet: Packet, me: String): String? {
            if (packet.source != me) return null
            val q = packet.path.indexOfFirst { it.equals("qAR", ignoreCase = true) || it.equals("qAO", ignoreCase = true) }
            return if (q < 0) null else packet.path.getOrNull(q + 1)?.takeIf { it != me }
        }
    }
}
