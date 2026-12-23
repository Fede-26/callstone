package top.zotti.callstone.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import top.zotti.callstone.engine.connection.AprsIs
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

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

    @Test
    fun `sends a message and answers those that arrive`() {
        val arrived = LinkedBlockingQueue<Message>()
        val engine = Engine(onMessages = { it?.let(arrived::add) })
        engine.write("N1CALL", "Perché no")
        engine.listen(settings.copy(passcode = 12345))
        val socket = server.accept().apply { soTimeout = 5000 }
        val lines = socket.getInputStream().bufferedReader()
        socket.send("# test 1.0")
        lines.readLine()
        socket.send("# logresp N0CALL verified, server T2TEST")
        val number = engine.messages.changes(0).messages.single().number
        waitFor { engine.connection is AprsIs.State.Connected }
        engine.transmit()
        assertEquals("N0CALL>APZCST,TCPIP*::N1CALL   :Perché no{$number", lines.readLine())
        socket.send("N1CALL>APRS,TCPIP*,qAC,T2TEST::N0CALL   :ack$number")
        waitFor { engine.messages.changes(0).messages.single().state == Message.State.DELIVERED }
        socket.send("N1CALL>APRS,TCPIP*,qAC,T2TEST::N0CALL   :Hello{7")
        assertEquals("N0CALL>APZCST,TCPIP*::N1CALL   :ack7", lines.readLine())
        assertEquals("Hello", arrived.poll(5, TimeUnit.SECONDS)?.text)
        engine.listen(null)
    }

    @Test
    fun `sends the position once when the connection returns`() {
        engine.beacons.plan = Beacon(Beacon.Mode.FIXED, 2, "/-", "Home", Fix(45.50255, 9.12345, 0))
        engine.transmit()
        assertNull(engine.beacons.sent)
        engine.listen(settings.copy(passcode = 12345))
        val socket = server.accept().apply { soTimeout = 300 }
        val lines = socket.getInputStream().bufferedReader()
        socket.send("# test 1.0")
        lines.readLine()
        socket.send("# logresp N0CALL verified, server T2TEST")
        assertEquals("N0CALL>APZCST,TCPIP*:=4530.  N/00907.  E-Home", lines.readLine())
        waitFor { engine.beacons.sent != null }
        engine.transmit()
        assertThrows(SocketTimeoutException::class.java) { lines.readLine() }
        assertEquals(2, engine.stations["N0CALL"]?.position?.ambiguity)
        // The log can end up in a public report.
        assertEquals(emptyList<String>(), engine.log.lines().map { it.text }.filter { "4530" in it || "45.5" in it })
    }

    @Test
    fun `sends nothing without a valid passcode`() {
        engine.listen(settings)
        val socket = accept().apply { soTimeout = 300 }
        waitFor { engine.connection is AprsIs.State.Connected }
        engine.beacons.plan = Beacon(Beacon.Mode.FIXED, 0, "/-", "", Fix(45.0, 9.0, 0))
        engine.write("N1CALL", "Hello")
        socket.send("N1CALL>APRS::N0CALL   :Hello{7")
        waitFor { engine.messages.changes(0).messages.size == 2 }
        assertThrows(SocketTimeoutException::class.java) { socket.getInputStream().read() }
        assertEquals(setOf(Message.State.QUEUED, Message.State.UNREAD), engine.messages.changes(0).messages.map { it.state }.toSet())
    }
}
