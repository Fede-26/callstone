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
    fun `sends a point, shows it, and leaves it to the station that takes it`() {
        var saved = 0
        val engine = Engine(onPoints = { saved++ })
        engine.mark("WATER 1", 45.5025, 9.1235, "/w", "Cold", 3_600_000)
        assertNull(engine.stations["WATER 1"])
        engine.internet.listen(settings.copy(passcode = 12345))
        val socket = server.accept().apply { soTimeout = 5000 }
        val lines = socket.getInputStream().bufferedReader()
        socket.send("# test 1.0")
        lines.readLine()
        socket.send("# logresp N0CALL verified, server T2TEST")
        val report = Regex("N0CALL>APZCST,TCPIP\\*:;WATER 1  ([*_])\\d{6}z4530.15N/00907.41EwCold")
        assertEquals("*", report.matchEntire(lines.readLine())?.groupValues?.get(1))
        waitFor { engine.stations["WATER 1"]?.live == true && saved == 2 }
        engine.unmark("WATER 1")
        assertEquals("_", report.matchEntire(lines.readLine())?.groupValues?.get(1))
        assertEquals(false, engine.stations["WATER 1"]?.live)
        socket.send("N1CALL>APRS,TCPIP*,qAC,T2TEST:;WATER 1  *010000z4530.15N/00907.41Ew")
        waitFor { engine.points.all().single().owner == "N1CALL" }
        engine.internet.listen(null)
        socket.close()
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

    @Test
    fun `finds out whether a gateway hears the radio, without a passcode in the meantime`() {
        val verified = settings.copy(passcode = 12345)
        assertEquals(false, engine.test(settings) { verified })
        engine.tnc.listen(tnc(transmit = true))
        val air = radio.accept().apply { soTimeout = 5000 }
        waitFor { engine.tnc.state is Link.State.Connected }
        engine.internet.listen(verified)
        fun login(answer: String): Pair<Socket, String> {
            val socket = server.accept().apply { soTimeout = 5000 }
            socket.send("# test 1.0")
            val login = socket.getInputStream().bufferedReader().readLine()
            socket.send("# logresp N0CALL $answer, server T2TEST")
            return socket to login
        }
        val (first, before) = login("verified")
        waitFor { engine.internet.transmits }
        assertEquals(true, engine.test(settings) { verified })
        val (second, during) = login("unverified")
        assertEquals(listOf(true, true), listOf("pass 12345" in before, "pass -1" in during))
        val decoder = Kiss.Decoder()
        val buffer = ByteArray(1024)
        val sent = String(Ax25.decode(decoder.feed(buffer.copyOf(air.getInputStream().read(buffer))).single())!!.toTnc2())
        assertEquals("N0CALL>APZCST,WIDE1-1:>Radio test ", sent.substringBefore("20"))
        waitFor { !engine.coverage.waits() }
        second.send(sent.replace(",WIDE1-1:", ",N2CALL*,qAR,N1CALL:"))
        val (third, after) = login("verified")
        assertEquals(true, "pass 12345" in after)
        assertEquals("N1CALL", engine.coverage.heard?.gateway)
        assertEquals(false, engine.coverage.testing)
        assertEquals("N1CALL", engine.packets.after(0).last { !it.onAir }.gateway)
        // With APRS-IS off the test opens a connection, and then closes it.
        engine.internet.listen(null)
        assertEquals(true, engine.test(settings) { null })
        val (fourth, alone) = login("unverified")
        assertEquals(true, "pass -1" in alone)
        waitFor { !engine.coverage.waits() }
        fourth.send("N0CALL>APZCST,qAR,N2CALL:>Radio test")
        waitFor { engine.internet.state == null }
        assertEquals("N2CALL", engine.coverage.heard?.gateway)
        for (socket in listOf(first, second, third, fourth, air)) socket.close()
    }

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
        // A packet leaves before the engine keeps it: without this wait the next one could come first.
        waitFor { engine.packets.after(0).count { it.sent } == 3 }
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
