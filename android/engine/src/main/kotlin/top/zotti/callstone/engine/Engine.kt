package top.zotti.callstone.engine

import top.zotti.callstone.engine.connection.AprsIs

/**
 * Connections and stations. This module does not depend on Android, so its tests run without a phone.
 */
class Engine(saved: List<Station> = emptyList(), private val now: () -> Long = System::currentTimeMillis) {
    val stations = Stations(saved)
    val log = Log(now)

    /** Null while Callstone does not listen. */
    @Volatile
    var connection: AprsIs.State? = null
        private set

    /** When [connection] took its value, in milliseconds since 1970. */
    @Volatile
    var since = now()
        private set

    private var settings: AprsIs.Settings? = null
    private var client: AprsIs? = null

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
            onState = { if (mine == current) become(it) },
            onPacket = { if (mine == current) stations.hear(it, now()) },
        )
    }

    private fun become(state: AprsIs.State?) {
        if (state is AprsIs.State.Connected) log.add("Connected to ${state.server}")
        if (state == null) log.add("Stopped")
        since = now()
        connection = state
    }
}
