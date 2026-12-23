package top.zotti.callstone

import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import top.zotti.callstone.engine.Engine

/** The only way between the interface and the radio engine: its TypeScript side is src/lib/engine.ts. */
@CapacitorPlugin(name = "Engine")
class EnginePlugin : Plugin() {
    private val engine = Engine()

    @PluginMethod
    fun status(call: PluginCall) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        call.resolve(
            JSObject()
                .put("state", engine.state.name.lowercase())
                .put("version", version),
        )
    }
}
