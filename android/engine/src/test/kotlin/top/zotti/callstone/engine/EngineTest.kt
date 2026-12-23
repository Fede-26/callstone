package top.zotti.callstone.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import top.zotti.callstone.engine.connection.AprsIs
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class EngineTest {
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).apply { soTimeout = 5000 }
    private val engine = Engine()
    private val settings = AprsIs.Settings("N0CALL", null, "r/45/9/50", "1.2.3", server.inetAddress.hostAddress, server.localPort)

    @After
    fun stop() {
        engine.listen(null)
        server.close()
    }

    private fun Socket.send(line: String) = getOutputStream().write("$line\r\n".toByteArray())

    private fun accept() = server.accept().apply {
        send("# test 1.0")
        getInputStream().bufferedReader().readLine()
        send("# logresp N0CALL unverified, server T2TEST")
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) check(System.nanoTime() < end) { "Too late" }.also { Thread.sleep(5) }
    }

    @Test
    fun `is silent when the app starts`() = assertNull(engine.connection)

    @Test
    fun `listens and stops`() {
        engine.listen(settings)
        accept().send("N1CALL>APRS:>Hello")
        waitFor { engine.stations["N1CALL"] != null }
        assertEquals(AprsIs.State.Connected("T2TEST", verified = false), engine.connection)
        engine.listen(null)
        assertNull(engine.connection)
        // The old client closes later, and its last word must not count.
        Thread.sleep(100)
        assertNull(engine.connection)
    }

    @Test
    fun `reconnects when asked, and keeps the connection for the same settings`() {
        engine.listen(settings)
        accept()
        waitFor { engine.connection is AprsIs.State.Connected }
        engine.listen(settings.copy())
        assertEquals(AprsIs.State.Connected("T2TEST", verified = false), engine.connection)
        engine.reconnect()
        assertNotNull(accept())
    }
}
