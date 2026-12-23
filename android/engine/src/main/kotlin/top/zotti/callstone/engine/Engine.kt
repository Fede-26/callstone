package top.zotti.callstone.engine

import top.zotti.callstone.engine.connection.AprsIs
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
    val log = Log(now)
    val messages = Messages(savedMessages)
    val beacons = Beacons()

    /** Null while Callstone does not listen. */
    @Volatile
    var connection: AprsIs.State? = null
        private set

    /** When [connection] took its value, in milliseconds since 1970. */
    @Volatile
    var since = now()
        private set

    @Volatile
    private var settings: AprsIs.Settings? = null
    @Volatile
    private var client: AprsIs? = null
    private val sending = Any()

    /** Grows with each client, to ignore what an old one still says while it closes. */
    @Volatile
    private var current = 0

    /** Connects with these settings, or stops with null. Does nothing if they are already in use. */
    @Synchronized
    fun listen(wanted: AprsIs.Settings?) {
        if (wanted != settings) connect(wanted)
    }

    /** Drops the connection and opens a new one at once, for example when the phone moves to another network. */
    @Synchronized
    fun reconnect() = connect(settings)

    private fun connect(wanted: AprsIs.Settings?) {
        val mine = ++current
        client?.close()
        client = null
        settings = wanted
        become(if (wanted == null) null else AprsIs.State.Connecting)
        if (wanted == null) return
        client = AprsIs(
            wanted,
            log = log::add,
            onState = {
                if (mine == current) {
                    become(it)
                    if (it is AprsIs.State.Connected) transmit()
                }
            },
            onPacket = { if (mine == current) hear(it, wanted.callsign) },
        )
    }

    private fun hear(packet: Packet, me: String) {
        stations.hear(packet, now())
        val heard = messages.hear(packet, me, now()) ?: return
        onMessages(heard.message)
        heard.answer?.let { send(me, (packet.carried() ?: packet).source, it) }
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
            val me = settings?.callsign
            val plan = beacons.plan
            if (plan != null) beacons.due(now())?.let { if (locate(plan, it)) beacons.left(it, now()) }
            for (message in messages.due(now())) {
                if (me != null && send(me, message.peer, "${message.text}{${message.number}")) messages.sent(message.id, now())
            }
        }
        if (messages.changes(Long.MAX_VALUE).revision != before) onMessages(null)
    }

    /** Sends the position once, whatever the plan is. False if the server does not accept packets now. */
    fun locate(beacon: Beacon, place: Fix): Boolean {
        val me = settings?.callsign ?: return false
        val packet = Packet(me, TOCALL, listOf("TCPIP*"), beacon.report(place))
        if (client?.send(packet) != true) return false
        // The server does not send it back, and the map shows what the others see.
        stations.hear(packet, now())
        // Without the place: the user can publish the log.
        log.add("Position sent")
        return true
    }

    private fun send(me: String, to: String, text: String): Boolean =
        client?.send(Packet(me, TOCALL, listOf("TCPIP*"), ":${to.padEnd(9)}:$text".toByteArray())) ?: false

    private fun become(state: AprsIs.State?) {
        if (state is AprsIs.State.Connected) log.add("Connected to ${state.server}")
        if (state == null) log.add("Stopped")
        since = now()
        connection = state
    }

    private companion object {
        /** Identifies the software. APZ is for experiments: see github.com/aprsorg/aprs-deviceid. */
        const val TOCALL = "APZCST"
    }
}
