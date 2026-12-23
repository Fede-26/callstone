package top.zotti.callstone.engine.connection

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.connection.AprsIs.Reason
import top.zotti.callstone.engine.connection.AprsIs.State
import top.zotti.callstone.engine.protocol.Packet
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Talks to a server on this computer that follows a script. */
class AprsIsTest {
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val states = LinkedBlockingQueue<State>()
    private val packets = LinkedBlockingQueue<Packet>()
    private var client: AprsIs? = null

    @After
    fun stop() {
        client?.close()
        server.close()
    }

    private fun connect(
        passcode: Int? = null,
        timing: AprsIs.Timing = AprsIs.Timing(connect = 2000, silence = 5000, firstRetry = 20, longestRetry = 80),
    ) {
        client = AprsIs(settings(passcode), timing, onState = states::add, onPacket = packets::add)
    }

    private fun settings(passcode: Int? = null, callsign: String = "N0CALL", filter: String = "r/45/9/50") =
        AprsIs.Settings(callsign, passcode, filter, "1.2.3", server.inetAddress.hostAddress, server.localPort)

    private fun <T> LinkedBlockingQueue<T>.next(): T = poll(5, TimeUnit.SECONDS) ?: error("Nothing arrived")

    /** Waits for the client, greets it, and returns the login line. */
    private fun accept(answer: String? = "# logresp N0CALL unverified, server T2TEST"): Pair<Socket, String> {
        val socket = server.accept()
        socket.send("# test 1.0")
        val login = socket.getInputStream().bufferedReader().readLine()
        answer?.let { socket.send(it) }
        return socket to login
    }

    private fun Socket.send(line: String) = getOutputStream().write("$line\r\n".toByteArray(Charsets.ISO_8859_1))

    @Test
    fun `logs in and delivers packets`() {
        connect()
        val (socket, login) = accept()
        assertEquals("user N0CALL pass -1 vers Callstone 1.2.3 filter r/45/9/50", login)
        assertEquals(State.Connecting, states.next())
        assertEquals(State.Connected("T2TEST", verified = false), states.next())
        socket.send("# keepalive")
        socket.send("damaged line")
        socket.send("N1CALL>APRS,qAC,T2TEST:>Hello")
        assertEquals("N1CALL", packets.next().source)
        assertTrue(packets.isEmpty())
    }

    @Test
    fun `says when the passcode is valid`() {
        connect(passcode = 12345)
        val (_, login) = accept("# logresp N0CALL verified, server T2TEST")
        assertTrue(login, "pass 12345 " in login)
        states.next()
        assertEquals(State.Connected("T2TEST", verified = true), states.next())
    }

    @Test
    fun `reconnects when the server closes`() {
        connect()
        accept().first.close()
        accept().first.send("N1CALL>APRS:>Back")
        assertEquals("N1CALL", packets.next().source)
        val seen = List(5) { states.next() }
        assertEquals(State.Waiting(20, Reason.LOST), seen[2])
        assertTrue("$seen", seen[4] is State.Connected)
    }

    @Test
    fun `reconnects when the server goes silent`() {
        connect(timing = AprsIs.Timing(connect = 2000, silence = 100, firstRetry = 20, longestRetry = 80))
        accept()
        accept()
        assertTrue(State.Waiting(20, Reason.LOST) in List(5) { states.next() })
    }

    @Test
    fun `waits longer after each failure, up to a limit`() {
        server.close()
        connect()
        val waits = generateSequence { states.next() }.filterIsInstance<State.Waiting>().take(4).toList()
        assertEquals(listOf(20L, 40L, 80L, 80L), waits.map { it.milliseconds })
        assertTrue(waits.all { it.reason == Reason.UNREACHABLE })
    }

    @Test
    fun `tries the next address after a failure`() {
        // Nothing listens on the first one. The system keeps the order of the addresses while it caches them.
        val addresses = arrayOf(InetAddress.getByName("127.0.0.2"), server.inetAddress)
        client = AprsIs(
            settings(), AprsIs.Timing(connect = 2000, silence = 5000, firstRetry = 20, longestRetry = 80),
            resolve = { addresses }, onState = states::add, onPacket = packets::add,
        )
        server.soTimeout = 3000
        accept()
        val seen = List(4) { states.next() }
        assertEquals(State.Waiting(20, Reason.UNREACHABLE), seen[1])
        assertTrue("$seen", seen[3] is State.Connected)
    }

    @Test
    fun `tells a refused login from a lost connection`() {
        connect()
        accept(answer = "# server full").first.close()
        states.next()
        assertEquals(State.Waiting(20, Reason.REFUSED), states.next())
    }

    @Test
    fun `leaves at once a server that does not allow the callsign`() {
        // As aprsc does: it says so, then keeps the connection open in silence.
        connect(timing = AprsIs.Timing(connect = 60_000, silence = 60_000, firstRetry = 20, longestRetry = 80))
        accept(answer = "# Login by user not allowed")
        states.next()
        assertEquals(State.Waiting(20, Reason.REFUSED), states.next())
        accept()
        assertEquals(State.Connecting, states.next())
        assertTrue(states.next() is State.Connected)
    }

    @Test
    fun `leaves a server that never answers the login`() {
        connect(timing = AprsIs.Timing(connect = 200, silence = 60_000, firstRetry = 20, longestRetry = 80))
        accept(answer = null)
        states.next()
        assertEquals(State.Waiting(20, Reason.REFUSED), states.next())
    }

    @Test
    fun `tries every server before it waits longer`() {
        server.close()
        client = AprsIs(
            settings(), AprsIs.Timing(connect = 2000, silence = 5000, firstRetry = 20, longestRetry = 80),
            resolve = { Array(3) { server.inetAddress } }, onState = states::add, onPacket = packets::add,
        )
        val waits = generateSequence { states.next() }.filterIsInstance<State.Waiting>().take(7).toList()
        assertEquals(listOf(20L, 20L, 20L, 40L, 40L, 40L, 80L), waits.map { it.milliseconds })
    }

    @Test
    fun `the log tells the story without the passcode`() {
        val log = LinkedBlockingQueue<String>()
        client = AprsIs(settings(passcode = 12345), log = log::add, onState = states::add, onPacket = packets::add)
        accept("# logresp N0CALL verified, server T2TEST")
        while (states.next() !is State.Connected) Unit
        assertTrue("$log", log.any { "logresp" in it })
        assertTrue("$log", log.none { "12345" in it })
    }

    @Test
    fun `closes while it reads and while it waits`() {
        connect()
        accept()
        client!!.close()
        while (states.next() != State.Closed) Unit

        states.clear()
        connect(timing = AprsIs.Timing(connect = 2000, silence = 5000, firstRetry = 60_000, longestRetry = 60_000))
        accept().first.close()
        while (states.next() !is State.Waiting) Unit
        client!!.close()
        assertEquals(State.Closed, states.next())
    }

    @Test
    fun `refuses settings that would change the login line`() {
        for (callsign in listOf("", "n0call", "N0CALL pass 1", "N0CALL\r\n")) {
            assertThrows(callsign, IllegalArgumentException::class.java) { settings(callsign = callsign) }
        }
        assertThrows(IllegalArgumentException::class.java) { settings(filter = "r/1/2/3\r\nN0CALL>APRS:x") }
    }
}
