package top.zotti.callstone.engine

import top.zotti.callstone.engine.connection.AprsIs
import top.zotti.callstone.engine.connection.Link
import top.zotti.callstone.engine.connection.Tnc
import top.zotti.callstone.engine.protocol.Packet
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Connections, stations and messages. This module does not depend on Android, so its tests run without a phone.
 *
 * [onMessages] runs after each change to the messages, with the new one if it just arrived. It runs before the
 * acknowledgement leaves, so what the sender believes delivered is already saved. [onPoints] runs after each change to the points.
 */
class Engine(
    saved: List<Station> = emptyList(),
    savedMessages: List<Message> = emptyList(),
    savedPoints: List<Point> = emptyList(),
    private val now: () -> Long = System::currentTimeMillis,
    private val onMessages: (Message?) -> Unit = {},
    private val onPoints: () -> Unit = {},
) {
    val stations = Stations(saved)
    val packets = Packets()
    val log = Log(now)
    val messages = Messages(savedMessages)
    val beacons = Beacons()
    val points = Points(savedPoints)
    val coverage = Coverage()

    val internet = Line<AprsIs.Settings>("APRS-IS") { wanted, onState, onPacket ->
        val settings = if (coverage.testing) wanted.copy(passcode = null) else wanted
        AprsIs(settings, log = log::add, onState = onState, onPacket = onPacket)
    }
    val tnc = Line<Tnc.Settings>("TNC") { settings, onState, onPacket ->
        Tnc(settings, log = log::add, onState = onState, onPacket = onPacket)
    }
    private val lines = listOf(internet, tnc)
    private val sending = Any()
    private val digipeater = Digipeater()
    private val gateway = Gateway()

    @Volatile
    private var afterTest: () -> AprsIs.Settings? = { null }

    /** Whether to repeat packets of the radio for others. See [Digipeater]. */
    @Volatile
    var repeats = false

    /** Whether to pass packets between the radio and APRS-IS. See [Gateway]. */
    @Volatile
    var gates = false

    /** One of the ways to the other stations, with the link in use now. [start] opens a link. */
    inner class Line<S : Any> internal constructor(
        private val name: String,
        private val start: (S, (Link.State) -> Unit, (Packet) -> Unit) -> Link,
    ) {
        /** Null while Callstone does not use it. */
        @Volatile
        var state: Link.State? = null
            private set

        /** When [state] took its value, in milliseconds since 1970. */
        @Volatile
        var since = now()
            private set

        /** Whether what this line sends goes further. */
        internal val transmits get() = (state as? Link.State.Connected)?.verified == true
        internal val path get() = link?.path.orEmpty()

        private var settings: S? = null

        @Volatile
        private var link: Link? = null

        /** Grows with each link, to ignore what an old one still says while it closes. */
        @Volatile
        private var current = 0

        /** Connects with these settings, or stops with null. Does nothing if they are already in use. */
        @Synchronized
        fun listen(wanted: S?) {
            if (wanted != settings) connect(wanted)
        }

        /** The same for these settings, or stops with null. */
        @Synchronized
        internal fun restart(wanted: S?) = connect(wanted)

        /** Drops the connection and opens a new one at once, for example when the phone moves to another network. */
        @Synchronized
        fun reconnect() {
            settings?.let(::connect)
        }

        private fun connect(wanted: S?) {
            val mine = ++current
            link?.close()
            link = null
            settings = wanted
            become(if (wanted == null) null else Link.State.Connecting)
            if (wanted == null) return
            link = start(
                wanted,
                { if (accept(mine, it) && it is Link.State.Connected) transmit() },
                { packet -> if (mine == current) link?.let { hear(packet, this, it.callsign) } },
            )
        }

        /** Waits for [connect] to finish: a TNC can be ready before [link] has its value. */
        @Synchronized
        private fun accept(mine: Int, state: Link.State): Boolean {
            if (mine != current) return false
            become(state)
            return true
        }

        private fun become(state: Link.State?) {
            if (state is Link.State.Connected) log.add("$name: connected to ${state.server}")
            if (state == null) log.add("$name: stopped")
            since = now()
            this.state = state
        }

        /** The packet that left, or null if this line cannot send now. */
        internal fun send(info: ByteArray, destination: String = TOCALL): Packet? {
            val link = link ?: return null
            return Packet(link.callsign, destination, link.path, info).takeIf(::pass)
        }

        /** Sends a packet that is already complete. False if this line cannot send now. */
        internal fun pass(packet: Packet): Boolean {
            if (link?.send(packet) != true) return false
            packets.add(packet, now(), onAir = this === tnc, sent = true)
            return true
        }
    }

    private fun hear(packet: Packet, line: Line<*>, me: String) {
        val gateway = if (line === internet) Coverage.gateway(packet, me) else null
        packets.add(packet, now(), onAir = line === tnc, gateway = gateway)
        if (line === internet && coverage.hear(packet, me, now())) endTest()
        stations.hear(packet, now(), onAir = line === tnc)
        relay(packet, line, me)
        if (points.hear(packet, me)) onPoints()
        val heard = messages.hear(packet, me, now()) ?: return
        onMessages(heard.message)
        val info = message((packet.carried() ?: packet).source, heard.answer ?: return)
        // The way the message came is the one that reaches its sender. The other is for a line that only receives.
        line.send(info) ?: lines.firstNotNullOfOrNull { it.send(info) }
    }

    /** Passes on what others need, if the user wants it. */
    private fun relay(packet: Packet, line: Line<*>, me: String) {
        if (line === tnc) {
            if (repeats) digipeater.repeat(packet, me, now())?.let(tnc::pass)
            if (gates) gateway.toInternet(packet, me, answers = tnc.transmits, now())?.let(internet::pass)
        } else if (gates && tnc.transmits) {
            gateway.toRadio(packet, me, TOCALL, tnc.path, now())?.let(tnc::pass)
        }
    }

    /** Queues a message and sends it at once if possible. */
    fun write(to: String, text: String) {
        messages.write(to, text, now())
        onMessages(null)
        transmit()
    }

    fun retry(id: Long) {
        messages.retry(id, now())
        onMessages(null)
        transmit()
    }

    /** Shows a point to everyone, from now for this [time] in milliseconds. */
    fun mark(name: String, latitude: Double, longitude: Double, symbol: String, comment: String, time: Long) {
        val now = now()
        val point = Point(name, latitude, longitude, symbol, comment, now, now + time)
        synchronized(sending) { points.put(point) }
        onPoints()
        transmit()
    }

    fun unmark(name: String) {
        // Not while the point leaves for the first time: it would stay on the maps of the others.
        synchronized(sending) { points.remove(name, now()) }
        onPoints()
        transmit()
    }

    /**
     * Sends a short status only on the radio, to learn whether a gateway passes it on: see [Coverage]. Until the end
     * APRS-IS only receives, with the settings in [during] if it is off. [after] says what the user wants from it then.
     * False if the radio cannot transmit.
     */
    fun test(during: AprsIs.Settings, after: () -> AprsIs.Settings?): Boolean {
        if (!tnc.transmits) return false
        if (coverage.testing) return true
        afterTest = after
        coverage.begin(now())
        log.add("Test of the gateways")
        if (internet.state == null) internet.listen(during) else if (internet.transmits) internet.reconnect() else transmit()
        return true
    }

    /** APRS-IS returns to the settings of the user. */
    private fun endTest() {
        log.add("The test of the gateways ended")
        internet.restart(afterTest())
    }

    private fun continueTest() {
        if (coverage.expire(now())) return endTest()
        val receives = (internet.state as? Link.State.Connected)?.verified == false
        // The time makes it different from the test before, or a server would take it for a copy.
        val text = ">Radio test ${Instant.ofEpochMilli(now()).truncatedTo(ChronoUnit.SECONDS)}"
        if (coverage.waits() && receives && tnc.send(text.toByteArray()) != null) coverage.left(now())
    }

    /** Sends the messages, the position and the points that are due. To call every few seconds, because it is also what repeats them. */
    fun transmit() {
        synchronized(sending) { continueTest() }
        val before = messages.changes(Long.MAX_VALUE).revision
        var moved = false
        // One thread at a time, or two could send the same message.
        synchronized(sending) {
            val plan = beacons.plan
            if (plan != null) beacons.due(now())?.let { if (locate(plan, it)) beacons.left(it, now()) }
            for (message in messages.due(now())) {
                val info = message(message.peer, "${message.text}{${message.number}")
                if (send(info).isNotEmpty()) messages.sent(message.id, now())
            }
            val due = points.due(now())
            moved = due.changed
            for (point in due.points) {
                val time = now()
                val packet = send(point.report(time)).firstOrNull() ?: break
                points.left(point, time)
                // As for the position: the map shows what the others see.
                stations.hear(packet, time)
                moved = true
            }
        }
        if (messages.changes(Long.MAX_VALUE).revision != before) onMessages(null)
        if (moved) onPoints()
    }

    /** Sends the position once, whatever the plan is. False if no line accepts packets now. */
    fun locate(beacon: Beacon, place: Fix): Boolean {
        val (destination, info) = if (beacon.micE) beacon.shortReport(place) else TOCALL to beacon.report(place)
        val packet = send(info, destination).firstOrNull() ?: return false
        // Nobody sends it back for sure, and the map shows what the others see.
        stations.hear(packet, now())
        // Without the place: the user can publish the log.
        log.add("Position sent")
        return true
    }

    /** Sends on every line that accepts packets, and returns those that left. */
    private fun send(info: ByteArray, destination: String = TOCALL): List<Packet> = lines.mapNotNull { it.send(info, destination) }

    private fun message(to: String, text: String) = ":${to.padEnd(9)}:$text".toByteArray()

    private companion object {
        /** Identifies the software. APZ is for experiments: see github.com/aprsorg/aprs-deviceid. */
        const val TOCALL = "APZCST"
    }
}
