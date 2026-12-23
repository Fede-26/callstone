package top.zotti.callstone.engine.connection

import top.zotti.callstone.engine.protocol.Ax25
import top.zotti.callstone.engine.protocol.Kiss
import top.zotti.callstone.engine.protocol.Packet
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * The radio, through a TNC that speaks KISS over TCP, such as Direwolf.
 *
 * [onState], [onPacket] and [log] run on the thread of the connection.
 */
class Tnc(
    private val settings: Settings,
    private val timing: Timing = Timing(),
    private val log: (String) -> Unit = {},
    private val onState: (Link.State) -> Unit,
    private val onPacket: (Packet) -> Unit,
) : Link {
    /** With [transmit] off the radio only receives. [path] lists the digipeaters to ask for, such as WIDE1-1. */
    data class Settings(
        val callsign: String,
        val host: String,
        val port: Int = 8001,
        val transmit: Boolean = false,
        val path: List<String> = emptyList(),
    ) {
        init {
            require(callsign.isNotBlank()) { "Callsign" }
            require(host.isNotBlank()) { "Host" }
            require(port in 1..65535) { "Port" }
        }
    }

    /** Milliseconds. */
    data class Timing(val connect: Int = 8_000, val firstRetry: Long = 2_000, val longestRetry: Long = 60_000)

    override val callsign get() = settings.callsign
    override val path get() = settings.path

    /** An AX.25 frame has room only for an SSID from 0 to 15, while APRS-IS also accepts letters. */
    private val transmits =
        settings.transmit && Ax25.encode(Packet(callsign, "APRS", path, byteArrayOf('>'.code.toByte()))) != null

    private val lock = Object()
    private var closed = false
    private var attempt: Socket? = null

    /** Null until it is connected. */
    private var socket: Socket? = null

    init {
        thread(name = "tnc", isDaemon = true) { run() }
    }

    override fun close() {
        val open = synchronized(lock) {
            closed = true
            lock.notifyAll()
            attempt
        }
        // Closing the socket is what ends a blocked read.
        open?.closeQuietly()
    }

    override fun send(packet: Packet): Boolean {
        if (!transmits) return false
        val open = synchronized(lock) { socket } ?: return false
        val frame = Ax25.encode(packet) ?: return false
        return try {
            // One write for the whole frame, so two threads cannot mix theirs.
            open.getOutputStream().write(Kiss.encode(frame))
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun run() {
        var wait = timing.firstRetry
        while (!isClosed()) {
            onState(Link.State.Connecting)
            var reason = Link.Reason.UNREACHABLE
            try {
                Socket().use { socket ->
                    // Registered before it connects, so that close() can interrupt the attempt.
                    val going = synchronized(lock) {
                        if (!closed) attempt = socket
                        !closed
                    }
                    if (!going) return@use
                    log("Connecting to the TNC")
                    socket.connect(InetSocketAddress(settings.host, settings.port), timing.connect)
                    socket.tcpNoDelay = true
                    // A quiet channel is normal, so silence does not mean a dead connection. The system checks it.
                    socket.keepAlive = true
                    synchronized(lock) { this.socket = socket }
                    reason = Link.Reason.LOST
                    wait = timing.firstRetry
                    onState(Link.State.Connected("${settings.host}:${settings.port}", transmits))
                    receive(socket)
                }
                if (!isClosed()) log("The TNC closed the connection")
            } catch (e: IOException) {
                if (!isClosed()) log("TNC: $e")
            }
            synchronized(lock) { socket = null }
            if (!isClosed()) {
                pause(wait, reason)
                wait = minOf(wait * 2, timing.longestRetry)
            }
        }
        onState(Link.State.Closed)
    }

    private fun receive(socket: Socket) {
        val input = socket.getInputStream()
        val decoder = Kiss.Decoder()
        val buffer = ByteArray(1024)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) return
            decoder.feed(buffer.copyOf(size)).mapNotNull(Ax25::decode).forEach(onPacket)
        }
    }

    private fun pause(milliseconds: Long, reason: Link.Reason) {
        onState(Link.State.Waiting(milliseconds, reason))
        val end = System.nanoTime() + milliseconds * 1_000_000
        synchronized(lock) {
            while (!closed) {
                val left = (end - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                lock.wait(left)
            }
        }
    }

    private fun isClosed() = synchronized(lock) { closed }

    private fun Socket.closeQuietly() = try {
        close()
    } catch (_: IOException) {
        // It was closing already.
    }
}
