package top.zotti.callstone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import top.zotti.callstone.engine.connection.AprsIs
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Keeps the app alive while it listens, with the notification that Android requires. */
class RadioService : Service() {
    private lateinit var radio: Radio
    private lateinit var worker: ScheduledExecutorService
    private val main = Handler(Looper.getMainLooper())
    private var shown = 0
    private var network: Network? = null

    private val networks = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // The first call only tells which network is in use, unless the engine is already waiting for one.
            val moved = this@RadioService.network.let { it != null && it != network }
            this@RadioService.network = network
            radio.engine.log.add(if (moved) "The phone moved to network $network" else "Network $network")
            if (moved || radio.engine.connection is AprsIs.State.Waiting) radio.engine.reconnect()
        }

        override fun onLost(network: Network) = radio.engine.log.add("Network $network lost")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        radio = Radio.get(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_connection), NotificationManager.IMPORTANCE_LOW),
        )
        worker = Executors.newSingleThreadScheduledExecutor()
        worker.scheduleWithFixedDelay({ radio.save() }, SAVE_SECONDS, SAVE_SECONDS, TimeUnit.SECONDS)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networks)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) radio.listening = false
        val feed = radio.feed()
        // Android wants the notification even from a service that is about to stop.
        if (!show(R.string.connecting) || feed == null || !radio.listening) {
            radio.engine.listen(null)
            stopSelf()
            return START_NOT_STICKY
        }
        radio.engine.listen(feed)
        main.removeCallbacksAndMessages(null)
        refresh()
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networks)
        radio.engine.listen(null)
        worker.execute { radio.save() }
        worker.shutdown()
    }

    /** Aligns the notification with the connection. */
    private fun refresh() {
        val text = when (radio.engine.connection) {
            is AprsIs.State.Connected -> R.string.listening
            is AprsIs.State.Waiting -> R.string.waiting
            else -> R.string.connecting
        }
        if (text != shown) show(text)
        main.postDelayed(::refresh, REFRESH_MILLISECONDS)
    }

    /** False if Android refuses, as it can when it restarts the service in the background. */
    private fun show(text: Int): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION, notification(text), type)
        shown = text
        true
    } catch (_: IllegalStateException) {
        false
    }

    private fun notification(text: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, RadioService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.stop), stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val STOP = "stop"
        private const val CHANNEL = "connection"
        private const val NOTIFICATION = 1
        private const val SAVE_SECONDS = 15L
        private const val REFRESH_MILLISECONDS = 3000L

        /** Starts listening, or applies new settings. Only while the app is on the screen. */
        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, RadioService::class.java))
    }
}
