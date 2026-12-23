package top.zotti.callstone

import android.content.Context
import androidx.core.content.edit
import org.json.JSONObject
import top.zotti.callstone.engine.Engine
import top.zotti.callstone.engine.connection.AprsIs
import java.util.Locale

/** The engine with its settings and its database: one for the whole app, shared by the interface and the service. */
class Radio private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("callstone", Context.MODE_PRIVATE)
    private val store = Store(context)
    private var saved = 0L

    val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    val engine = Engine(store.load()).also { saved = it.stations.changes(0).revision }

    /** Written by the interface, which describes each one in src/lib/settings.ts. The engine reads only some. */
    var settings: JSONObject
        get() = JSONObject(preferences.getString("settings", null) ?: "{}")
        set(value) = preferences.edit { putString("settings", value.toString()) }

    /** Whether the user wants to listen. It survives a restart of the app. */
    var listening: Boolean
        get() = preferences.getBoolean("listening", false)
        set(value) = preferences.edit { putBoolean("listening", value) }

    /**
     * The name for listening without a callsign: N0CALL is the usual placeholder. The number tells two phones apart,
     * and stays the same on this one.
     */
    private val guest: String
        get() = preferences.getString("guest", null)
            ?: "N0CALL-${(16..99).random()}".also { preferences.edit { putString("guest", it) } }

    /** Null if the settings do not allow a connection yet. */
    fun feed(): AprsIs.Settings? {
        val s = settings
        val filter = s.optString("filter").ifBlank {
            if (!s.has("latitude") || !s.has("longitude")) return null
            // The locale would write a comma in Italy.
            String.format(Locale.ROOT, "r/%.3f/%.3f/%d", s.getDouble("latitude"), s.getDouble("longitude"), s.optInt("radius", 100))
        }
        return try {
            AprsIs.Settings(
                callsign = s.optString("callsign").ifBlank { guest },
                passcode = null,
                filter = filter,
                version = version,
                host = s.optString("server").ifBlank { "rotate.aprs2.net" },
                port = s.optInt("port", 14580),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @Synchronized
    fun save() {
        val before = System.currentTimeMillis() - settings.optLong("keepDays", 7) * DAY
        engine.stations.forget(before)
        val changes = engine.stations.changes(saved)
        store.save(changes.stations, before)
        saved = changes.revision
    }

    fun track(name: String) = store.track(name)

    @Synchronized
    fun clear() {
        engine.stations.forget(Long.MAX_VALUE)
        store.clear()
    }

    companion object {
        private const val DAY = 24 * 60 * 60 * 1000L
        private var instance: Radio? = null

        @Synchronized
        fun get(context: Context) = instance ?: Radio(context.applicationContext).also { instance = it }
    }
}
