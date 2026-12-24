package top.zotti.callstone.engine.connection

import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** One connection to a TNC, as plain bytes. It is used once: after [close] it cannot open again. */
interface Port : Closeable {
    /** How the user recognizes the other side. */
    val name: String

    /** Returns when it is ready, or throws an IOException. */
    fun open()

    /** Waits for bytes and returns how many arrived. Negative at the end. */
    fun read(buffer: ByteArray): Int

    /** Writes everything. Two threads can call it, and their bytes must not mix. */
    fun write(bytes: ByteArray)

    /** Also ends an [open] or a [read] in progress on another thread. */
    override fun close()

    /** Makes a port for each attempt. Equal ways lead to the same TNC. */
    interface Way {
        fun port(): Port
    }
}

/** A TNC on the network, such as Direwolf. */
data class Tcp(val host: String, val port: Int = 8001) : Port.Way {
    init {
        require(host.isNotBlank()) { "Host" }
        require(port in 1..65535) { "Port" }
    }

    override fun port(): Port = object : Port {
        private val socket = Socket()
        override val name = "$host:$port"

        override fun open() {
            socket.connect(InetSocketAddress(host, port), CONNECT_MILLISECONDS)
            socket.tcpNoDelay = true
            // A quiet channel is normal, so silence does not mean a dead connection. The system checks it.
            socket.keepAlive = true
        }

        override fun read(buffer: ByteArray) = socket.getInputStream().read(buffer)

        override fun write(bytes: ByteArray) = socket.getOutputStream().write(bytes)

        override fun close() = try {
            socket.close()
        } catch (_: IOException) {
            // It was closing already.
        }
    }

    private companion object {
        const val CONNECT_MILLISECONDS = 8_000
    }
}
