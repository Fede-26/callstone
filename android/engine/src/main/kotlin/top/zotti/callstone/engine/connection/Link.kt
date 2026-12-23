package top.zotti.callstone.engine.connection

import top.zotti.callstone.engine.protocol.Packet

/** A connection that carries packets and reconnects by itself, until [close]. */
interface Link : AutoCloseable {
    /** The station that uses this link. */
    val callsign: String

    /** The path for the packets that leave from here. */
    val path: List<String>

    /** Sends a packet. False if the link does not accept them now. True does not mean that it arrived. */
    fun send(packet: Packet): Boolean

    sealed interface State {
        data object Connecting : State

        /** [server] is the name of the other side. [verified] is true if it accepts packets from this callsign. */
        data class Connected(val server: String, val verified: Boolean) : State

        data class Waiting(val milliseconds: Long, val reason: Reason) : State

        data object Closed : State
    }

    enum class Reason {
        /** No network, or nobody answers. */
        UNREACHABLE,

        /** The other side closed the connection, or went silent. */
        LOST,

        /** The other side answered, and did not accept the login. */
        REFUSED,
    }
}
