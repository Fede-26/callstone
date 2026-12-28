package top.zotti.callstone

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import top.zotti.callstone.engine.Beacon
import top.zotti.callstone.engine.Engine
import top.zotti.callstone.engine.Fix
import top.zotti.callstone.engine.Message
import top.zotti.callstone.engine.connection.AprsIs
import top.zotti.callstone.engine.connection.Tcp
import top.zotti.callstone.engine.connection.Tnc
import top.zotti.callstone.engine.protocol.MicE
import java.util.Locale

/** The engine with its settings and its database: one for the whole app, shared by the interface and the service. */
class Radio private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("callstone", Context.MODE_PRIVATE)
    private val store = Store(context)
    private var saved = 0L
    private var savedMessages = 0L

    val passcode = Passcode(preferences)
    val notifier = Notifier(context)
    val usb = Usb(context)
    val ble = Ble(context)

    val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    val engine: Engine = Engine(store.load(), store.loadMessages(), loadPoints(), onMessages = ::messagesChanged, onPoints = ::savePoints).also {
        saved = it.stations.changes(0).revision
        savedMessages = it.messages.changes(0).revision
    }

    /** Written by the interface, which describes each one in src/lib/settings.ts. The engine reads only some. */
    var settings: JSONObject
        get() = JSONObject(preferences.getString("settings", null) ?: "{}")
        set(value) = preferences.edit { putString("settings", value.toString()) }

    /** Whether the user wants to listen to APRS-IS. It survives a restart of the app. */
    var listening: Boolean
        get() = preferences.getBoolean("listening", false)
        set(value) = preferences.edit { putBoolean("listening", value) }

    /** The same for the radio. */
    var listeningTnc: Boolean
        get() = preferences.getBoolean("listeningTnc", false)
        set(value) = preferences.edit { putBoolean("listeningTnc", value) }

    val active get() = listening || listeningTnc

    /** Whether the radio is near the phone instead of on the network. */
    val wired get() = settings.optString("tncLink") in listOf("usb", "ble", "audio", "mic")

    val bluetooth get() = settings.optString("tncLink") == "ble"

    /** Whether the modem is the one in the phone. */
    val audio get() = settings.optString("tncLink") in listOf("audio", "mic")

    /** Whether it hears the radio through the air. It then only receives. */
    private val phone get() = settings.optString("tncLink") == "mic"

    /** The serial line that keys the radio, or null for VOX and while the radio only receives. */
    private val line
        get() = settings.run { Usb.Line.entries.find { it.name.lowercase() == optString("tncPtt") }.takeIf { !phone && optBoolean("tncTransmit", false) } }

    /** How loud the radio is in the modem of the phone, as a percentage. */
    @Volatile
    var level = 0
        private set

    // Always the same one, or equal settings would look different and connect again.
    private val onLevel = { percent: Int -> level = percent }

    /** Asks for the USB permission that the radio needs. False if there is nothing to ask. */
    fun askUsb() = wired && !bluetooth && (!audio || line != null) && usb.ask(keys = audio)

    /** Null if the user does not want the radio, or if the settings are not complete. */
    fun tnc(): Tnc.Settings? {
        val s = settings
        if (!listeningTnc) return null
        return try {
            Tnc.Settings(
                callsign = s.optString("callsign"),
                way = when {
                    audio -> SoundCard.Way(
                        context, usb, s.optInt("tncRate"), line,
                        // Also while it only receives: the VOX of the radio does not know.
                        alone = !phone && s.optString("tncPtt", "vox") == "vox",
                        phone = phone,
                        delay = s.optInt("tncDelay", 300),
                        level = s.optInt("tncLevel", 50),
                        check = s.optInt("tncFx25", 0),
                        onLevel = onLevel,
                    )
                    bluetooth -> Ble.Way(ble, s.optJSONObject("tncDevice")?.optString("address")?.ifEmpty { null })
                    wired -> Usb.Way(usb, s.optInt("tncBaud", 115200))
                    else -> Tcp(s.optString("tncHost"), s.optInt("tncPort", 8001))
                },
                // Off until the user turns it on: it needs a licence, and the channel is shared.
                transmit = !phone && s.optBoolean("tncTransmit", false),
                path = s.optString("tncPath").split(',').filter(String::isNotEmpty),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Null if the user does not want APRS-IS, or if the settings do not allow a connection yet. */
    fun feed(): AprsIs.Settings? {
        if (!listening) return null
        val s = settings
        val filter = s.optString("filter").ifBlank {
            if (!s.has("latitude") || !s.has("longitude")) return null
            // The locale would write a comma in Italy.
            String.format(Locale.ROOT, "r/%.3f/%.3f/%d", s.getDouble("latitude"), s.getDouble("longitude"), s.optInt("radius", 100))
        }
        // Without the passcode the server passes nothing on, so this is also the switch that stops every transmission to it.
        // The second filter is for the packets of the user that a gateway brings back from the radio, wherever they are.
        return aprsIs("$filter ${mine()}", if (s.optBoolean("transmit", true)) passcode.value else null)
    }

    private fun mine() = "b/${settings.optString("callsign")}"

    private fun aprsIs(filter: String, passcode: Int?): AprsIs.Settings? {
        val s = settings
        return try {
            AprsIs.Settings(
                // Without one this throws: many servers refuse placeholders such as N0CALL.
                callsign = s.optString("callsign"),
                passcode = passcode,
                filter = filter,
                version = version,
                host = s.optString("server").ifBlank { "rotate.aprs2.net" },
                port = s.optInt("port", 14580),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Whether the user allows the test of the gateways, which can connect to APRS-IS. */
    val tests get() = settings.optBoolean("tncTest", false)

    /** Asks whether a gateway hears the radio. */
    fun test(): Boolean {
        if (!tests) return false
        return engine.test(aprsIs(mine(), null) ?: return false, ::feed)
    }

    /** Whether to repeat the packets of others on the radio. It transmits, so it needs that switch too. */
    val repeats get() = settings.run { optBoolean("tncTransmit", false) && optBoolean("tncDigipeat", false) }

    /** Whether to pass packets between the radio and APRS-IS. */
    val gates get() = settings.optBoolean("tncGateway", false)

    /** How to send the position now and then, or null if the user did not turn it on. */
    fun beacon(): Beacon? {
        val internet = settings.optBoolean("transmit", true) && passcode.exists
        if (!internet && tnc()?.transmit != true) return null
        val saved = settings.optJSONObject("beacon") ?: return null
        val mode = Beacon.Mode.entries.find { it.name.lowercase() == saved.optString("mode") } ?: return null
        // The user chooses how much to hide, so nothing leaves without that choice.
        val hidden = saved.optJSONObject("hidden")?.optInt(saved.optString("mode"), -1) ?: -1
        return beacon(mode, hidden, saved.optDouble("latitude"), saved.optDouble("longitude"))
    }

    /** Null if something is missing. */
    fun beacon(mode: Beacon.Mode, hidden: Int, latitude: Double, longitude: Double): Beacon? {
        val fixed = mode == Beacon.Mode.FIXED
        if (hidden !in 0..3 || fixed && (latitude.isNaN() || longitude.isNaN())) return null
        val chosen = settings.optString("beaconSymbol", "auto")
        val symbol = if (chosen.length == 2) chosen else when (mode) {
            Beacon.Mode.FIXED -> "/-"
            Beacon.Mode.WALK -> "/["
            Beacon.Mode.CAR -> "/>"
        }
        return Beacon(
            mode, hidden, symbol, settings.optString("beaconComment"), if (fixed) Fix(latitude, longitude, 0) else null,
            micE = settings.optBoolean("beaconMicE", false),
            status = MicE.Status.valueOf(settings.optString("beaconStatus", "off_duty").uppercase(Locale.ROOT)),
        )
    }

    @Synchronized
    fun save() {
        val before = System.currentTimeMillis() - settings.optLong("keepDays", 7) * DAY
        engine.stations.forget(before)
        val changes = engine.stations.changes(saved)
        store.save(changes.stations, before)
        saved = changes.revision
    }

    /** Messages do not wait for [save]: the sender does not repeat one that we acknowledged. */
    private fun messagesChanged(arrived: Message?) {
        saveMessages()
        arrived?.let(notifier::show)
    }

    @Synchronized
    private fun saveMessages() {
        val changes = engine.messages.changes(savedMessages)
        store.saveMessages(changes.messages)
        savedMessages = changes.revision
    }

    private fun loadPoints() = JSONArray(preferences.getString("points", null) ?: "[]").run {
        List(length()) { pointFrom(getJSONObject(it)) }
    }

    /** Few and small, so they do not need the database. */
    @Synchronized
    private fun savePoints() = preferences.edit { putString("points", JSONArray(engine.points.all().map { it.toJson() }).toString()) }

    fun read(peer: String) {
        engine.messages.read(peer)
        saveMessages()
        notifier.clear(peer)
    }

    @Synchronized
    fun deleteConversation(peer: String) {
        engine.messages.delete(peer)
        store.deleteMessages(peer)
        notifier.clear(peer)
    }

    fun track(name: String) = store.track(name)

    @Synchronized
    fun clear() {
        engine.stations.forget(Long.MAX_VALUE)
        engine.packets.clear()
        store.clear()
    }

    companion object {
        private const val DAY = 24 * 60 * 60 * 1000L
        private var instance: Radio? = null

        @Synchronized
        fun get(context: Context) = instance ?: Radio(context.applicationContext).also { instance = it }
    }
}
