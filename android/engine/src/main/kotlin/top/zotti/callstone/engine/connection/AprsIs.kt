package top.zotti.callstone.engine.connection

import top.zotti.callstone.engine.protocol.Packet
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A connection to APRS-IS that reconnects by itself, until [close].
 *
 * [onState] and [onPacket] run on the thread of the connection. See https://www.aprs-is.net/Connecting.aspx.
 */
class AprsIs(
    private val settings: Settings,
    private val timing: Timing = Timing(),
    private val resolve: (String) -> Array<InetAddress> = InetAddress::getAllByName,
    private val onState: (State) -> Unit,
    private val onPacket: (Packet) -> Unit,
) : AutoCloseable {
    /**
     * Without a [passcode] the server only sends. [filter] chooses the packets to receive, in the syntax of
     * https://www.aprs-is.net/javAPRSFilter.aspx. [version] is that of the app, without spaces.
     */
    data class Settings(
        val callsign: String,
        val passcode: Int?,
        val filter: String,
        val version: String,
        val host: String = "rotate.aprs2.net",
        val port: Int = 14580,
    ) {
        init {
            // Everything goes on one line: a space or a line ending would change its meaning.
            require(Regex("[A-Z0-9]{1,6}(-[A-Z0-9]{1,2})?").matches(callsign)) { "Callsign" }
            require(filter.none { it.isISOControl() }) { "Filter" }
            require(port in 1..65535) { "Port" }
            require(version.none { it.isWhitespace() }) { "Version" }
        }
    }

    /** Milliseconds. Servers send a comment about every 20 seconds, so a longer [silence] means a dead connection. */
    data class Timing(
        val connect: Int = 8_000,
        val silence: Int = 60_000,
        val firstRetry: Long = 2_000,
        val longestRetry: Long = 60_000,
    )

    sealed interface State {
        data object Connecting : State

        /** [verified] is true if the server accepts packets from this callsign. */
        data class Connected(val server: String, val verified: Boolean) : State

        data class Waiting(val milliseconds: Long, val reason: Reason) : State

        data object Closed : State
    }

    enum class Reason {
        /** No network, or a server that does not answer. */
        UNREACHABLE,

        /** The server closed the connection, or went silent. */
        LOST,

        /** The server answered, and did not accept the login. */
        REFUSED,
    }

    private val lock = Object()
    private var closed = false
    private var socket: Socket? = null

    init {
        thread(name = "aprs-is", isDaemon = true) { run() }
    }

    override fun close() {
        val open = synchronized(lock) {
            closed = true
            lock.notifyAll()
            socket
        }
        // Closing the socket is what ends a blocked read.
        open?.closeQuietly()
    }

    private fun run() {
        var wait = timing.firstRetry
        var attempt = 0
        while (!isClosed()) {
            onState(State.Connecting)
            var loggedIn = false
            var reason = Reason.UNREACHABLE
            try {
                Socket().use { socket ->
                    synchronized(lock) {
                        if (closed) return@use
                        this.socket = socket
                    }
                    // The name stands for many servers, and the system returns them in the same order while it caches
                    // them: without a step to the next one, a single dead server would block every attempt.
                    val addresses = resolve(settings.host)
                    socket.connect(InetSocketAddress(addresses[attempt++ % addresses.size], settings.port), timing.connect)
                    socket.tcpNoDelay = true
                    socket.soTimeout = timing.silence
                    reason = Reason.REFUSED
                    session(socket) {
                        loggedIn = true
                        reason = Reason.LOST
                    }
                }
            } catch (_: IOException) {
                // The reason already says how far the attempt went.
            }
            if (loggedIn) wait = timing.firstRetry
            if (!isClosed()) {
                pause(wait, reason)
                wait = minOf(wait * 2, timing.longestRetry)
            }
        }
        onState(State.Closed)
    }

    private fun session(socket: Socket, onLogin: () -> Unit) {
        val input = BufferedInputStream(socket.getInputStream())
        val pass = settings.passcode ?: -1
        // The server introduces itself first.
        input.line() ?: return
        val login = "user ${settings.callsign} pass $pass vers Callstone ${settings.version} filter ${settings.filter}\r\n"
        socket.getOutputStream().write(login.toByteArray())
        while (true) {
            val line = input.line() ?: return
            val answer = if (line.firstOrNull() == '#'.code.toByte()) loginAnswer.find(String(line)) else null
            if (answer != null) {
                onLogin()
                onState(State.Connected(server = answer.groupValues[2], verified = answer.groupValues[1] == "verified"))
            } else {
                Packet.parseTnc2(line)?.let(onPacket)
            }
        }
    }

    private fun pause(milliseconds: Long, reason: Reason) {
        onState(State.Waiting(milliseconds, reason))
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

    private companion object {
        private val loginAnswer = Regex("^# logresp \\S+ (verified|unverified)\\b,?(?: *server (\\S+))?")

        /** Lines have at most 512 bytes. The rest of a longer one is dropped. */
        private const val MAX_LINE = 512

        /** Null at the end of the stream. */
        private fun InputStream.line(): ByteArray? {
            val line = ByteArrayOutputStream()
            while (true) {
                val byte = read()
                if (byte < 0) return null
                if (byte == '\n'.code) return line.toByteArray()
                if (line.size() < MAX_LINE) line.write(byte)
            }
        }
    }
}
