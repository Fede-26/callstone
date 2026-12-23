package top.zotti.callstone

import android.Manifest
import android.os.Build
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import org.json.JSONArray

/** The only way between the interface and the radio engine: its TypeScript side is src/lib/engine.ts. */
@CapacitorPlugin(
    name = "Engine",
    permissions = [Permission(strings = [Manifest.permission.POST_NOTIFICATIONS], alias = "notifications")],
)
class EnginePlugin : Plugin() {
    private lateinit var radio: Radio

    override fun load() {
        radio = Radio.get(context)
        if (radio.listening) RadioService.start(context)
    }

    @PluginMethod
    fun load(call: PluginCall) = call.resolve(JSObject().put("version", radio.version).put("settings", radio.settings))

    @PluginMethod
    fun save(call: PluginCall) {
        radio.settings = call.getObject("settings")
        if (radio.listening) RadioService.start(context)
        call.resolve()
    }

    @PluginMethod
    fun listen(call: PluginCall) {
        if (call.getBoolean("on") != true) {
            radio.listening = false
            RadioService.stop(context)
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
        radio.listening = true
        RadioService.start(context)
        call.resolve()
    }

    @PluginMethod
    fun reconnect(call: PluginCall) {
        radio.engine.reconnect()
        call.resolve()
    }

    @PluginMethod
    fun changes(call: PluginCall) {
        // Not call.getLong: it ignores the numbers that fit in an Int.
        val changes = radio.engine.stations.changes(call.data.optLong("after"))
        call.resolve(
            JSObject()
                .put("revision", changes.revision)
                .put("connection", radio.engine.connection.toJson(radio.engine.since))
                .put("stations", JSONArray(changes.stations.map { it.toJson() })),
        )
    }

    @PluginMethod
    fun track(call: PluginCall) = call.resolve(JSObject().put("points", radio.track(call.getString("name").orEmpty())))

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
