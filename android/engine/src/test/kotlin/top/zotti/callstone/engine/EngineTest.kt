package top.zotti.callstone.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import top.zotti.callstone.engine.connection.AprsIs
import top.zotti.callstone.engine.connection.Link
import top.zotti.callstone.engine.connection.Tcp
import top.zotti.callstone.engine.connection.Tnc
import top.zotti.callstone.engine.protocol.Ax25
import top.zotti.callstone.engine.protocol.Kiss
import top.zotti.callstone.engine.protocol.Packet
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
        engine.internet.listen(null)
        engine.tnc.listen(null)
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
    fun `is silent when the app starts`() = assertNull(engine.internet.state)

    @Test
    fun `listens and stops`() {
        engine.internet.listen(settings)
        // Closed at the end: without a reference Java closes it whenever it frees memory.
        val socket = accept()
        socket.send("N1CALL>APRS:>Hello")
        waitFor { engine.stations["N1CALL"] != null }
        assertEquals(Link.State.Connected("T2TEST", verified = false), engine.internet.state)
        engine.internet.listen(null)
        assertNull(engine.internet.state)
        // The old client closes later, and its last word must not count.
        Thread.sleep(100)
        assertNull(engine.internet.state)
        socket.close()
    }

    @Test
    fun `reconnects when asked, and keeps the connection for the same settings`() {
        engine.internet.listen(settings)
        accept()
        waitFor { engine.internet.state is Link.State.Connected }
        engine.internet.listen(settings.copy())
        assertEquals(Link.State.Connected("T2TEST", verified = false), engine.internet.state)
        engine.internet.reconnect()
        assertNotNull(accept())
    }

    @Test
    fun `sends a message and answers those that arrive`() {
        val arrived = LinkedBlockingQueue<Message>()
        val engine = Engine(onMessages = { it?.let(arrived::add) })
        engine.write("N1CALL", "Perché no")
        engine.internet.listen(settings.copy(passcode = 12345))
        val socket = server.accept().apply { soTimeout = 5000 }
        val lines = socket.getInputStream().bufferedReader()
        socket.send("# test 1.0")
        lines.readLine()
        socket.send("# logresp N0CALL verified, server T2TEST")
        val number = engine.messages.changes(0).messages.single().number
        waitFor { engine.internet.state is Link.State.Connected }
        engine.transmit()
        assertEquals("N0CALL>APZCST,TCPIP*::N1CALL   :Perché no{$number", lines.readLine())
        socket.send("N1CALL>APRS,TCPIP*,qAC,T2TEST::N0CALL   :ack$number")
        waitFor { engine.messages.changes(0).messages.single().state == Message.State.DELIVERED }
        socket.send("N1CALL>APRS,TCPIP*,qAC,T2TEST::N0CALL   :Hello{7")
        assertEquals("N0CALL>APZCST,TCPIP*::N1CALL   :ack7", lines.readLine())
        assertEquals("Hello", arrived.poll(5, TimeUnit.SECONDS)?.text)
        engine.internet.listen(null)
    }

    @Test
    fun `sends the position once when the connection returns`() {
        engine.beacons.plan = Beacon(Beacon.Mode.FIXED, 2, "/-", "Home", Fix(45.50255, 9.12345, 0))
        engine.transmit()
        assertNull(engine.beacons.sent)
        engine.internet.listen(settings.copy(passcode = 12345))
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
        engine.internet.listen(settings)
        val socket = accept().apply { soTimeout = 300 }
        waitFor { engine.internet.state is Link.State.Connected }
        engine.beacons.plan = Beacon(Beacon.Mode.FIXED, 0, "/-", "", Fix(45.0, 9.0, 0))
        engine.write("N1CALL", "Hello")
        socket.send("N1CALL>APRS::N0CALL   :Hello{7")
        waitFor { engine.messages.changes(0).messages.size == 2 }
        assertThrows(SocketTimeoutException::class.java) { socket.getInputStream().read() }
        assertEquals(setOf(Message.State.QUEUED, Message.State.UNREAD), engine.messages.changes(0).messages.map { it.state }.toSet())
    }

    private val radio = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).apply { soTimeout = 5000 }

    private fun tnc(transmit: Boolean, callsign: String = "N0CALL") =
        Tnc.Settings(callsign, Tcp(radio.inetAddress.hostAddress, radio.localPort), transmit, listOf("WIDE1-1"))

    private fun Socket.sendFrame(line: String) =
        getOutputStream().write(Kiss.encode(Ax25.encode(Packet.parseTnc2(line.toByteArray())!!)!!))

    /** Reads frames until one arrives. */
    private fun Socket.frame(): String {
        val decoder = Kiss.Decoder()
        while (true) {
            val byte = getInputStream().read()
            check(byte >= 0) { "Closed" }
            decoder.feed(byteArrayOf(byte.toByte())).firstOrNull()?.let { return String(Ax25.decode(it)!!.toTnc2()) }
        }
    }

    @Test
    fun `answers on the radio to a message from the radio`() {
        engine.tnc.listen(tnc(transmit = true))
        val socket = radio.accept().apply { soTimeout = 5000 }
        waitFor { engine.tnc.state is Link.State.Connected }
        socket.sendFrame("N1CALL>APRS,WIDE1-1::N0CALL   :Hello{7")
        assertEquals("N0CALL>APZCST,WIDE1-1::N1CALL   :ack7", socket.frame())
        assertNotNull(engine.stations["N1CALL"]?.onAir)
    }

    @Test
    fun `sends a message on every line that transmits`() {
        engine.internet.listen(settings.copy(passcode = 12345))
        val server = server.accept().apply { soTimeout = 5000 }
        val lines = server.getInputStream().bufferedReader()
        server.send("# test 1.0")
        lines.readLine()
        server.send("# logresp N0CALL verified, server T2TEST")
        engine.tnc.listen(tnc(transmit = true))
        val socket = radio.accept().apply { soTimeout = 5000 }
        waitFor { engine.tnc.state is Link.State.Connected && engine.internet.state is Link.State.Connected }
        engine.write("N1CALL", "Hello")
        val number = engine.messages.changes(0).messages.single().number
        assertEquals("N0CALL>APZCST,TCPIP*::N1CALL   :Hello{$number", lines.readLine())
        assertEquals("N0CALL>APZCST,WIDE1-1::N1CALL   :Hello{$number", socket.frame())
        assertEquals(1, engine.messages.changes(0).messages.single().attempts)
        // The gateway carries it, so the radio did not hear this station.
        socket.sendFrame("N2CALL>APRS:}N3CALL>APRS,TCPIP,N2CALL*:>Hello")
        waitFor { engine.stations["N3CALL"] != null }
        assertNull(engine.stations["N3CALL"]?.onAir)
        assertEquals("N2CALL>APRS:}N3CALL>APRS,TCPIP,N2CALL*:>Hello", engine.packets.after(0).last { it.onAir }.text)
    }

    @Test
    fun `passes packets on only after the user turns it on, and keeps what it sends`() {
        engine.internet.listen(settings.copy(passcode = 12345))
        val server = server.accept().apply { soTimeout = 5000 }
        val lines = server.getInputStream().bufferedReader()
        server.send("# test 1.0")
        lines.readLine()
        server.send("# logresp N0CALL verified, server T2TEST")
        engine.tnc.listen(tnc(transmit = true))
        val socket = radio.accept().apply { soTimeout = 5000 }
        waitFor { engine.tnc.state is Link.State.Connected && engine.internet.state is Link.State.Connected }
        // The answer leaves last, so nothing else left before it.
        socket.sendFrame("N1CALL>APRS,WIDE1-1::N0CALL   :Off{1")
        assertEquals("N0CALL>APZCST,WIDE1-1::N1CALL   :ack1", socket.frame())
        engine.repeats = true
        engine.gates = true
        socket.sendFrame("N1CALL>APRS,WIDE1-1:>On")
        assertEquals("N1CALL>APRS,N0CALL*:>On", socket.frame())
        assertEquals("N1CALL>APRS,WIDE1-1,qAR,N0CALL:>On", lines.readLine())
        server.send("N2CALL>APRS,TCPIP*,qAC,T2TEST::N1CALL   :Hello{1")
        assertEquals("N0CALL>APZCST,WIDE1-1:}N2CALL>APRS,TCPIP,N0CALL*::N1CALL   :Hello{1", socket.frame())
        waitFor { engine.packets.after(0).count { it.sent } == 4 }
        assertEquals(listOf(true, true, false, true), engine.packets.after(0).filter { it.sent }.map { it.onAir })
    }

    @Test
    fun `sends a waiting message as soon as the radio is ready`() {
        engine.write("N1CALL", "Hello")
        engine.tnc.listen(tnc(transmit = true))
        val socket = radio.accept().apply { soTimeout = 5000 }
        assertEquals("N0CALL>APZCST,WIDE1-1::N1CALL   :Hello", socket.frame().substringBefore('{'))
    }

    @Test
    fun `keeps the radio silent unless it may transmit`() {
        // With a callsign that does not fit in a frame, too.
        for (silent in listOf(tnc(transmit = false), tnc(transmit = true, callsign = "N0CALL-T"))) {
            engine.tnc.listen(silent)
            val socket = radio.accept().apply { soTimeout = 300 }
            waitFor { (engine.tnc.state as? Link.State.Connected)?.verified == false }
            engine.write("N1CALL", "Hello")
            engine.beacons.plan = Beacon(Beacon.Mode.FIXED, 0, "/-", "", Fix(45.0, 9.0, 0))
            engine.transmit()
            socket.sendFrame("N1CALL>APRS::${silent.callsign.padEnd(9)}:Hello{7")
            waitFor { engine.messages.changes(0).messages.any { it.state == Message.State.UNREAD } }
            assertThrows(SocketTimeoutException::class.java) { socket.getInputStream().read() }
        }
        assertNull(engine.beacons.sent)
    }

    @Test
    fun `connects to the radio again after it drops`() {
        engine.tnc.listen(tnc(transmit = false))
        val socket = radio.accept()
        waitFor { engine.tnc.state is Link.State.Connected }
        socket.close()
        waitFor { (engine.tnc.state as? Link.State.Waiting)?.reason == Link.Reason.LOST }
        assertNotNull(radio.accept())
    }
}
