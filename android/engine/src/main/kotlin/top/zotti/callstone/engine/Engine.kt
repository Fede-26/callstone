package top.zotti.callstone.engine

import top.zotti.callstone.engine.connection.AprsIs
import top.zotti.callstone.engine.connection.Link
import top.zotti.callstone.engine.connection.Tnc
import top.zotti.callstone.engine.protocol.Packet

/**
 * Connections, stations and messages. This module does not depend on Android, so its tests run without a phone.
 *
 * [onMessages] runs after each change to the messages, with the new one if it just arrived. It runs before the
 * acknowledgement leaves, so what the sender believes delivered is already saved.
 */
class Engine(
    saved: List<Station> = emptyList(),
    savedMessages: List<Message> = emptyList(),
    private val now: () -> Long = System::currentTimeMillis,
    private val onMessages: (Message?) -> Unit = {},
) {
    val stations = Stations(saved)
    val packets = Packets()
    val log = Log(now)
    val messages = Messages(savedMessages)
    val beacons = Beacons()

    val internet = Line<AprsIs.Settings>("APRS-IS") { settings, onState, onPacket ->
        AprsIs(settings, log = log::add, onState = onState, onPacket = onPacket)
    }
    val tnc = Line<Tnc.Settings>("TNC") { settings, onState, onPacket ->
        Tnc(settings, log = log::add, onState = onState, onPacket = onPacket)
    }
    private val lines = listOf(internet, tnc)
    private val sending = Any()
    private val digipeater = Digipeater()
    private val gateway = Gateway()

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
        internal fun send(info: ByteArray): Packet? {
            val link = link ?: return null
            return Packet(link.callsign, TOCALL, link.path, info).takeIf(::pass)
        }

        /** Sends a packet that is already complete. False if this line cannot send now. */
        internal fun pass(packet: Packet): Boolean {
            if (link?.send(packet) != true) return false
            packets.add(packet, now(), onAir = this === tnc, sent = true)
            return true
        }
    }

    private fun hear(packet: Packet, line: Line<*>, me: String) {
        packets.add(packet, now(), onAir = line === tnc)
        stations.hear(packet, now(), onAir = line === tnc)
        relay(packet, line, me)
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

    /** Sends the messages and the position that are due. To call every few seconds, because it is also what repeats them. */
    fun transmit() {
        val before = messages.changes(Long.MAX_VALUE).revision
        // One thread at a time, or two could send the same message.
        synchronized(sending) {
            val plan = beacons.plan
            if (plan != null) beacons.due(now())?.let { if (locate(plan, it)) beacons.left(it, now()) }
            for (message in messages.due(now())) {
                val info = message(message.peer, "${message.text}{${message.number}")
                if (send(info).isNotEmpty()) messages.sent(message.id, now())
            }
        }
        if (messages.changes(Long.MAX_VALUE).revision != before) onMessages(null)
    }

    /** Sends the position once, whatever the plan is. False if no line accepts packets now. */
    fun locate(beacon: Beacon, place: Fix): Boolean {
        val packet = send(beacon.report(place)).firstOrNull() ?: return false
        // Nobody sends it back for sure, and the map shows what the others see.
        stations.hear(packet, now())
        // Without the place: the user can publish the log.
        log.add("Position sent")
        return true
    }

    /** Sends on every line that accepts packets, and returns those that left. */
    private fun send(info: ByteArray): List<Packet> = lines.mapNotNull { it.send(info) }

    private fun message(to: String, text: String) = ":${to.padEnd(9)}:$text".toByteArray()

    private companion object {
        /** Identifies the software. APZ is for experiments: see github.com/aprsorg/aprs-deviceid. */
        const val TOCALL = "APZCST"
    }
}
