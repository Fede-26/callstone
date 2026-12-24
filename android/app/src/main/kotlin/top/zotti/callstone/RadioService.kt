package top.zotti.callstone

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import top.zotti.callstone.engine.Beacon
import top.zotti.callstone.engine.Fix
import top.zotti.callstone.engine.connection.Link
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Keeps the app alive while it listens, with the notification that Android requires. */
class RadioService : Service() {
    private lateinit var radio: Radio
    private lateinit var worker: ScheduledExecutorService
    private val main = Handler(Looper.getMainLooper())
    private var shown: Pair<Int, String?>? = null
    private var network: Network? = null

    private val networks = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // The first call only tells which network is in use, unless the engine is already waiting for one.
            val moved = this@RadioService.network.let { it != null && it != network }
            this@RadioService.network = network
            radio.engine.log.add(if (moved) "The phone moved to network $network" else "Network $network")
            // A cable and Bluetooth do not depend on the network.
            for (line in listOfNotNull(radio.engine.internet, radio.engine.tnc.takeUnless { radio.wired })) {
                if (moved || line.state is Link.State.Waiting) line.reconnect()
            }
        }

        override fun onLost(network: Network) = radio.engine.log.add("Network $network lost")
    }

    /** The user plugged something in, answered the question of [Radio.askUsb], or turned Bluetooth on. */
    private val cables = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val tnc = radio.engine.tnc
            if (!radio.wired || tnc.state == null) return
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED &&
                intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) != BluetoothAdapter.STATE_ON
            ) return
            if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED && radio.askUsb()) return
            if (tnc.state is Link.State.Waiting) tnc.reconnect()
        }
    }

    private lateinit var locations: LocationManager
    private lateinit var awake: PowerManager.WakeLock

    /** How often the GPS works, in milliseconds. Null while it is off. */
    private var pace: Long? = null

    /** Whether the service may use the GPS with the app in the background. */
    private var located = false

    /** Whether the service may use the sound card with the app in the background. */
    private var hearing = false

    /** Whether Android refused the sound card, until the user opens the app. */
    private var deaf = false

    private val listener = LocationListenerCompat { location ->
        radio.engine.beacons.fix = Fix(
            location.latitude,
            location.longitude,
            // Not the time of the satellites: the engine compares it with the clock of the phone.
            System.currentTimeMillis(),
            if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
            location.speed * 3.6,
            if (location.hasBearing()) location.bearing.toInt() else null,
        )
        // With the screen off the processor stops again after this call, before the other thread sends the position.
        awake.acquire(AWAKE_MILLISECONDS)
        worker.execute { radio.engine.transmit() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        radio = Radio.get(this)
        locations = getSystemService(LocationManager::class.java)
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callstone:position")
        awake.setReferenceCounted(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_connection), NotificationManager.IMPORTANCE_LOW),
        )
        worker = Executors.newSingleThreadScheduledExecutor()
        worker.scheduleWithFixedDelay({ radio.save() }, SAVE_SECONDS, SAVE_SECONDS, TimeUnit.SECONDS)
        worker.scheduleWithFixedDelay({ radio.engine.transmit() }, SEND_SECONDS, SEND_SECONDS, TimeUnit.SECONDS)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networks)
        val plugged = IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED).apply {
            addAction(Usb.ANSWER)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(this, cables, plugged, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            radio.listening = false
            radio.listeningTnc = false
        }
        val feed = radio.feed()
        val tnc = radio.tnc()
        val active = feed != null || tnc != null
        val beacon = radio.beacon()
        located = beacon != null && beacon.mode != Beacon.Mode.FIXED && allowed()
        hearing = tnc != null && radio.audio && SoundCard.allowed(this)
        deaf = false
        // Android wants the notification even from a service that is about to stop.
        radio.engine.beacons.plan = beacon.takeIf { active }
        if (!show() || !active) {
            radio.engine.beacons.plan = null
            silence()
            stopSelf()
            return START_NOT_STICKY
        }
        follow(beacon)
        radio.engine.repeats = radio.repeats
        radio.engine.gates = radio.gates
        // Without its permission the test of the gateways stops at once, and so does the connection it uses.
        if (!radio.tests && radio.engine.coverage.cancel()) radio.engine.internet.listen(null)
        // At its end the test reads the settings again.
        if (!radio.engine.coverage.testing) radio.engine.internet.listen(feed)
        // Without the permission Android gives only silence, so it is better to say it.
        radio.engine.tnc.listen(tnc.takeUnless { deaf })
        main.removeCallbacksAndMessages(null)
        refresh()
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networks)
        unregisterReceiver(cables)
        follow(null)
        radio.engine.beacons.plan = null
        silence()
        worker.execute { radio.save() }
        worker.shutdown()
    }

    private fun silence() {
        radio.engine.coverage.cancel()
        radio.engine.internet.listen(null)
        radio.engine.tnc.listen(null)
    }

    private fun allowed() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Turns the GPS on or off, as the beacon needs. */
    private fun follow(beacon: Beacon?) {
        val wanted = when (beacon?.mode) {
            Beacon.Mode.WALK -> WALK_MILLISECONDS
            Beacon.Mode.CAR -> CAR_MILLISECONDS
            else -> null
        }.takeIf { located }
        if (wanted == pace) return
        locations.removeUpdates(listener)
        pace = null
        if (wanted == null) return
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, wanted, 0f, listener, Looper.getMainLooper())
            pace = wanted
        } catch (e: SecurityException) {
            radio.engine.log.add("No access to the GPS: $e")
        } catch (e: IllegalArgumentException) {
            radio.engine.log.add("No GPS: $e")
        }
    }

    /** Aligns the notification with the connection and the position. */
    private fun refresh() {
        if (texts() != shown) show()
        main.postDelayed(::refresh, REFRESH_MILLISECONDS)
    }

    private fun texts(): Pair<Int, String?> {
        val states = listOf(radio.engine.internet.state, radio.engine.tnc.state)
        val title = when {
            states.any { it is Link.State.Connected } -> R.string.listening
            states.any { it is Link.State.Waiting } -> R.string.waiting
            else -> R.string.connecting
        }
        if (deaf) return title to getString(R.string.radio_paused)
        val beacon = radio.engine.beacons.plan ?: return title to null
        val sent = radio.engine.beacons.sent
        val text = when {
            beacon.mode != Beacon.Mode.FIXED && pace == null && shown != null -> getString(R.string.position_paused)
            sent == null -> getString(R.string.position_on)
            else -> getString(R.string.position_sent, DateFormat.getTimeFormat(this).format(Date(sent)))
        }
        return title to text
    }

    /** False if Android refuses, as it can when it restarts the service in the background. */
    private fun show(): Boolean {
        val radioType = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val gpsType = if (located && Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        val soundType = if (hearing && Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val start = { type: Int -> ServiceCompat.startForeground(this, NOTIFICATION, notification(texts()), type) }
        try {
            try {
                start(radioType or gpsType or soundType)
            } catch (e: SecurityException) {
                // Only an app on the screen may start to use the GPS or the sound card. The connection can still go on.
                radio.engine.log.add("Android does not allow the GPS or the sound card now: $e")
                located = false
                deaf = hearing
                hearing = false
                start(radioType)
            }
        } catch (_: IllegalStateException) {
            return false
        }
        shown = texts()
        return true
    }

    private fun notification(texts: Pair<Int, String?>): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, RadioService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(texts.first))
            .setContentText(texts.second)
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
        private const val SEND_SECONDS = 5L
        private const val REFRESH_MILLISECONDS = 3000L
        private const val WALK_MILLISECONDS = 60_000L
        private const val CAR_MILLISECONDS = 3000L
        private const val AWAKE_MILLISECONDS = 10_000L

        /** Starts listening, or applies new settings. Only while the app is on the screen. */
        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, RadioService::class.java))
    }
}
