package top.zotti.callstone

import android.os.Bundle
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // super.onCreate starts the bridge, so the plugin must be registered before it.
        registerPlugin(EnginePlugin::class.java)
        super.onCreate(savedInstanceState)
    }
}
