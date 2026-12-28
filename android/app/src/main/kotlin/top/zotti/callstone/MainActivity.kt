package top.zotti.callstone

import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // super.onCreate starts the bridge, so the plugin must be registered before it.
        registerPlugin(EnginePlugin::class.java)
        super.onCreate(savedInstanceState)
        // Capacitor gives the size of the system bars to the page only this way.
        enableEdgeToEdge()
        // Capacitor alone would close the app from any page.
        onBackPressedDispatcher.addCallback(this) {
            val web = bridge.webView
            if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
        }
    }
}
