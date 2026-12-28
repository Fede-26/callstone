package top.zotti.callstone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.result.ActivityResult
import androidx.appcompat.app.AppCompatDelegate
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import org.json.JSONArray
import org.json.JSONException
import top.zotti.callstone.engine.Beacon
import top.zotti.callstone.engine.Fix
import java.io.IOException
import kotlin.concurrent.thread

/** The only way between the interface and the radio engine: its TypeScript side is src/lib/engine.ts. */
@CapacitorPlugin(
    name = "Engine",
    permissions = [
        Permission(strings = [Manifest.permission.POST_NOTIFICATIONS], alias = "notifications"),
        Permission(strings = [Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION], alias = "location"),
        Permission(strings = [Manifest.permission.RECORD_AUDIO], alias = "microphone"),
        // Only from Android 12. Before it, "location" takes its place.
        Permission(strings = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT], alias = "bluetooth"),
    ],
)
class EnginePlugin : Plugin() {
    private lateinit var radio: Radio

    override fun load() {
        radio = Radio.get(context)
        applyTheme()
        if (radio.active) RadioService.start(context)
        open(activity.intent)
    }

    /** Android, too, must know the theme the user chose: with older WebViews it draws what is behind the system bars. */
    private fun applyTheme() = AppCompatDelegate.setDefaultNightMode(
        when (radio.settings.optString("theme")) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        },
    )

    override fun handleOnNewIntent(intent: Intent) = open(intent)

    override fun handleOnResume() {
        radio.notifier.quiet = true
    }

    override fun handleOnPause() {
        radio.notifier.quiet = false
    }

    /** After a tap on the notification of a message. The event waits for the interface, which may still be starting. */
    private fun open(intent: Intent) {
        val peer = intent.getStringExtra(Notifier.PEER) ?: return
        // Android gives the same intent again when it recreates the activity.
        intent.removeExtra(Notifier.PEER)
        notifyListeners("conversation", JSObject().put("peer", peer), true)
    }

    @PluginMethod
    fun load(call: PluginCall) = call.resolve(
        JSObject().put("version", radio.version).put("settings", radio.settings).put("passcode", radio.passcode.exists),
    )

    /** Without a value, forgets the passcode. */
    @PluginMethod
    fun passcode(call: PluginCall) {
        radio.passcode.value = call.getInt("value")
        if (radio.active) RadioService.start(context)
        call.resolve()
    }

    @PluginMethod
    fun write(call: PluginCall) = try {
        radio.engine.write(call.getString("to").orEmpty(), call.getString("text").orEmpty())
        call.resolve()
    } catch (e: IllegalArgumentException) {
        call.reject(e.message)
    }

    @PluginMethod
    fun retry(call: PluginCall) {
        radio.engine.retry(call.data.optLong("id"))
        call.resolve()
    }

    @PluginMethod
    fun read(call: PluginCall) {
        radio.read(call.getString("peer").orEmpty())
        call.resolve()
    }

    @PluginMethod
    fun deleteConversation(call: PluginCall) {
        radio.deleteConversation(call.getString("peer").orEmpty())
        call.resolve()
    }

    @PluginMethod
    fun save(call: PluginCall) {
        radio.settings = call.getObject("settings")
        activity.runOnUiThread { applyTheme() }
        if (radio.active) RadioService.start(context)
        call.resolve()
    }

    @PluginMethod
    fun listen(call: PluginCall) {
        if (call.getBoolean("on") != true) {
            want(call, false)
            // With the other line in use the service goes on.
            if (radio.active) RadioService.start(context) else RadioService.stop(context)
            call.resolve()
        } else if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "startListening")
        } else {
            startListening(call)
        }
    }

    /** Callstone listens also without the permission: Android then hides the notification. */
    @PermissionCallback
    private fun startListening(call: PluginCall) {
        val missing = missing(call)
        if (missing != null) requestPermissionForAlias(missing, call, "begin") else begin(call)
    }

    /** The permission to find devices on Bluetooth. */
    private val nearby = if (Build.VERSION.SDK_INT >= 31) "bluetooth" else "location"

    /** The TNCs on Bluetooth near the phone, for the user to choose one. */
    @PluginMethod
    fun search(call: PluginCall) =
        if (getPermissionState(nearby) == PermissionState.GRANTED) searchNow(call) else requestPermissionForAlias(nearby, call, "searchNow")

    @PermissionCallback
    private fun searchNow(call: PluginCall) {
        // Apart, because it takes seconds and the other calls would wait.
        thread(name = "search") {
            val answer = JSObject()
            val found = when {
                !Ble.allowed(context) -> emptyList<Ble.Found>().also { answer.put("problem", "permission") }
                !radio.ble.on -> emptyList<Ble.Found>().also { answer.put("problem", "off") }
                else -> try {
                    radio.ble.search()
                } catch (e: IOException) {
                    radio.engine.log.add("Search of the TNCs: $e")
                    emptyList<Ble.Found>().also { answer.put("problem", "failed") }
                }
            }
            call.resolve(
                answer.put(
                    "tncs",
                    JSONArray(found.map { JSObject().put("address", it.address).put("name", it.name).put("signal", it.signal).put("paired", it.paired) }),
                ),
            )
        }
    }

    /** The permission to ask for before the radio works. Android treats any sound that comes in as a microphone. */
    private fun missing(call: PluginCall): String? {
        val needed = when {
            call.getString("line") != "tnc" -> null
            radio.audio -> "microphone"
            radio.bluetooth -> nearby
            else -> null
        }
        return needed?.takeIf { getPermissionState(it) != PermissionState.GRANTED }
    }

    /** Without the permission too: the interface then explains why nothing arrives. */
    @PermissionCallback
    private fun begin(call: PluginCall) {
        want(call, true)
        RadioService.start(context)
        if (call.getString("line") == "tnc") radio.askUsb()
        call.resolve()
    }

    private fun want(call: PluginCall, on: Boolean) {
        if (call.getString("line") == "tnc") radio.listeningTnc = on else radio.listening = on
    }

    /** Asks for the exact position, which walking and driving need. */
    @PluginMethod
    fun allowLocation(call: PluginCall) =
        if (getPermissionState("location") == PermissionState.GRANTED) locationAnswer(call)
        else requestPermissionForAlias("location", call, "locationAnswer")

    @PermissionCallback
    private fun locationAnswer(call: PluginCall) =
        call.resolve(JSObject().put("allowed", getPermissionState("location") == PermissionState.GRANTED))

    /** Whether Android lets Callstone work with the screen off. With [ask], it first asks the user. */
    @SuppressLint("BatteryLife") // The app works in the background only because the user turned the position on.
    @PluginMethod
    fun battery(call: PluginCall) {
        if (call.getBoolean("ask") != true || unrestricted()) return batteryAnswer(call, null)
        val question = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        startActivityForResult(call, question, "batteryAnswer")
    }

    @ActivityCallback
    private fun batteryAnswer(call: PluginCall?, @Suppress("UNUSED_PARAMETER") result: ActivityResult?) {
        call?.resolve(JSObject().put("unrestricted", unrestricted()))
    }

    private fun unrestricted() =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Sends the position once, now. */
    @PluginMethod
    fun locate(call: PluginCall) {
        val latitude = call.data.optDouble("latitude")
        val longitude = call.data.optDouble("longitude")
        val mode = Beacon.Mode.entries.find { it.name.lowercase() == call.getString("mode") }
        val beacon = if (mode == null) null else radio.beacon(mode, call.getInt("hidden") ?: -1, latitude, longitude)
        if (beacon == null || latitude.isNaN() || longitude.isNaN()) return call.reject("Incomplete position")
        call.resolve(JSObject().put("sent", radio.engine.locate(beacon, Fix(latitude, longitude, System.currentTimeMillis()))))
    }

    /** Shows a point to everyone, for a [time] in milliseconds. */
    @PluginMethod
    fun mark(call: PluginCall) = try {
        val data = call.data
        radio.engine.mark(
            data.getString("name").orEmpty(), data.getDouble("latitude"), data.getDouble("longitude"),
            data.getString("symbol").orEmpty(), data.getString("comment").orEmpty(), data.getLong("time"),
        )
        call.resolve()
    } catch (e: IllegalArgumentException) {
        call.reject(e.message)
    } catch (e: JSONException) {
        call.reject(e.message)
    }

    /** Asks whether a gateway hears the radio. */
    @PluginMethod
    fun test(call: PluginCall) = call.resolve(JSObject().put("started", radio.test()))

    @PluginMethod
    fun unmark(call: PluginCall) {
        radio.engine.unmark(call.getString("name").orEmpty())
        call.resolve()
    }

    @PluginMethod
    fun reconnect(call: PluginCall) {
        val missing = missing(call)
        if (missing != null) requestPermissionForAlias(missing, call, "reconnectNow") else reconnectNow(call)
    }

    @PermissionCallback
    private fun reconnectNow(call: PluginCall) {
        val engine = radio.engine
        val tnc = call.getString("line") == "tnc"
        // The service needs to know that it may use the microphone.
        if (tnc && radio.audio) RadioService.start(context)
        // After the answer about USB the service connects.
        if (!tnc || !radio.askUsb()) (if (tnc) engine.tnc else engine.internet).reconnect()
        call.resolve()
    }

    @PluginMethod
    fun changes(call: PluginCall) {
        // Not call.getLong: it ignores the numbers that fit in an Int.
        val changes = radio.engine.stations.changes(call.data.optLong("after"))
        val messages = radio.engine.messages.changes(call.data.optLong("afterMessages"))
        call.resolve(
            JSObject()
                .put("revision", changes.revision)
                .put("internet", radio.engine.internet.run { state.toJson(since) })
                .put("tnc", radio.engine.tnc.run { state.toJson(since) })
                .put("stations", JSONArray(changes.stations.map { it.toJson() }))
                .put("messageRevision", messages.revision)
                .put("messages", JSONArray(messages.messages.map { it.toJson() }))
                .put("points", JSONArray(radio.engine.points.all().map { it.toJson() }))
                .put("coverage", radio.engine.coverage.toJson())
                // Left out until the first position leaves.
                .apply { putOpt("beaconSent", radio.engine.beacons.sent) },
        )
    }

    @PluginMethod
    fun track(call: PluginCall) = call.resolve(JSObject().put("points", radio.track(call.getString("name").orEmpty())))

    @PluginMethod
    fun packets(call: PluginCall) {
        val packets = radio.engine.packets.after(call.data.optLong("after"))
        call.resolve(
            JSObject().put(
                "packets",
                JSONArray(packets.map { JSObject().put("id", it.id).put("time", it.time).put("onAir", it.onAir).put("sent", it.sent).put("text", it.text).putOpt("gateway", it.gateway) }),
            ),
        )
    }

    @PluginMethod
    fun level(call: PluginCall) = call.resolve(JSObject().put("level", radio.level))

    @PluginMethod
    fun log(call: PluginCall) = call.resolve(
        JSObject().put("lines", JSONArray(radio.engine.log.lines().map { JSObject().put("time", it.time).put("text", it.text) })),
    )

    @PluginMethod
    fun clear(call: PluginCall) {
        radio.clear()
        call.resolve()
    }
}
