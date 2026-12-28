package top.zotti.callstone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.os.PowerManager
import androidx.core.content.ContextCompat
import top.zotti.callstone.engine.connection.Port
import java.io.IOException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * TNCs on Bluetooth Low Energy that follow the KISS profile of
 * https://github.com/hessu/aprs-specs/blob/master/BLE-KISS-API.md
 */
@SuppressLint("MissingPermission") // [allowed] checks it, and [guard] catches a permission that the user takes back.
class Ble(private val context: Context) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    /** [address] is that of the TNC to use, or null for any that is paired. */
    data class Way(private val ble: Ble, private val address: String?) : Port.Way {
        override fun port(): Port = ble.Air(address)
    }

    /** A TNC near the phone. [signal] is in dBm. */
    class Found(val address: String, val name: String, val signal: Int, val paired: Boolean)

    val on get() = manager?.adapter?.isEnabled == true

    /** The TNCs near the phone, from the strongest. It takes some seconds. One in use by a phone does not answer. */
    fun search(): List<Found> = guard {
        val found = HashMap<String, Found>()
        scan(SEARCH_MILLISECONDS, { false }) { result ->
            val device = result.device
            val name = result.scanRecord?.deviceName ?: device.name ?: found[device.address]?.name ?: device.address
            found[device.address] = Found(device.address, name, result.rssi, device.bondState == BluetoothDevice.BOND_BONDED)
            false
        }
        found.values.sortedByDescending { it.signal }
    }

    /** Gives the TNCs that answer to [take], until it returns true, or [stopped] does, or the time ends. */
    private fun scan(milliseconds: Long, stopped: () -> Boolean, take: (ScanResult) -> Boolean) {
        val found = LinkedBlockingQueue<ScanResult>()
        val failure = AtomicInteger()
        val listener = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                found.add(result)
            }

            // For example after too many searches in a short time.
            override fun onScanFailed(error: Int) = failure.set(error)
        }
        val scanner = manager?.adapter?.bluetoothLeScanner ?: throw IOException("Bluetooth is off")
        // Android gives no results to an unfiltered scan while the screen is off.
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, listener)
        try {
            val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milliseconds)
            while (!stopped() && System.nanoTime() < end) {
                if (failure.get() != 0) throw IOException("Android refuses the search: ${failure.get()}")
                val result = found.poll(SLICE_NANOSECONDS, TimeUnit.NANOSECONDS) ?: continue
                if (take(result)) return
            }
        } finally {
            scanner.stopScan(listener)
        }
    }

    private inner class Air(private val address: String?) : Port {
        private val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callstone:ble").apply { setReferenceCounted(false) }

        /** What the callbacks of [BluetoothGatt] answer to the one request in progress. */
        private val answers = LinkedBlockingQueue<Answer>()

        /** From the TNC. An empty one means the end. */
        private val arrived = LinkedBlockingQueue<ByteArray>()
        private var rest = ByteArray(0)

        @Volatile
        private var closed = false

        @Volatile
        private var gatt: BluetoothGatt? = null
        private var input: BluetoothGattCharacteristic? = null
        private var room = SMALLEST_MTU - HEADER

        override var name = "Bluetooth"
            private set

        override fun open() = guard {
            if (!allowed(context)) throw IOException("No permission for Bluetooth")
            if (!on) throw IOException("Bluetooth is off")
            val device = find()
            name = device.name ?: name
            synchronized(this) {
                if (closed) throw IOException("Closed")
                gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            }
            val gatt = gatt ?: throw IOException("Android does not open the Bluetooth connection")
            wait(Kind.CONNECTION, CONNECT_MILLISECONDS)
            // The TNC may ask for the code right after the connection. Android can hold these answers back until the user has entered it.
            // Without a larger packet a frame takes many small ones. A TNC that refuses keeps the smallest.
            if (gatt.requestMtu(LARGEST_MTU)) {
                val mtu = wait(Kind.MTU, PAIR_MILLISECONDS)
                if (mtu.status == BluetoothGatt.GATT_SUCCESS) room = mtu.value - HEADER
            }
            if (!gatt.discoverServices()) throw IOException("Android does not ask for the services")
            wait(Kind.SERVICES, PAIR_MILLISECONDS).check()
            val service = gatt.getService(SERVICE) ?: throw IOException("The device is not a KISS TNC")
            val output = service.getCharacteristic(FROM_TNC) ?: throw IOException("The TNC cannot send")
            input = service.getCharacteristic(TO_TNC) ?: throw IOException("The TNC cannot receive")
            subscribe(gatt, output)
        }

        /** Turns the notifications on. Here a TNC that wants a code refuses, until the user has entered it. */
        private fun subscribe(gatt: BluetoothGatt, output: BluetoothGattCharacteristic) {
            val switch = output.getDescriptor(NOTIFICATIONS) ?: throw IOException("The TNC does not notify")
            if (!gatt.setCharacteristicNotification(output, true)) throw IOException("Android does not listen to the TNC")
            // Android itself may ask for the code and answer only after it, so this can take as long as the user does.
            val first = turnOn(gatt, switch)
            if (first.status == BluetoothGatt.GATT_SUCCESS) return
            if (!pair(gatt.device)) first.check()
            turnOn(gatt, switch).check()
        }

        @Suppress("DEPRECATION") // The new method needs Android 13. This one still works there.
        private fun turnOn(gatt: BluetoothGatt, switch: BluetoothGattDescriptor): Answer {
            switch.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (!gatt.writeDescriptor(switch)) throw IOException("Android does not write to the TNC")
            return wait(Kind.DESCRIPTOR, PAIR_MILLISECONDS)
        }

        /** Waits until the user has entered the code. False if the device was paired already, or if the user did not. */
        private fun pair(device: BluetoothDevice): Boolean {
            if (device.bondState == BluetoothDevice.BOND_BONDED) return false
            if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) return false
            val start = System.nanoTime()
            val end = start + TimeUnit.MILLISECONDS.toNanos(PAIR_MILLISECONDS)
            // Android needs a moment before it says that the pairing has begun.
            val begun = start + TimeUnit.MILLISECONDS.toNanos(PAIR_START_MILLISECONDS)
            while (!closed && System.nanoTime() < end) {
                Thread.sleep(PAIR_CHECK_MILLISECONDS)
                if (device.bondState == BluetoothDevice.BOND_BONDED) return true
                if (device.bondState == BluetoothDevice.BOND_NONE && System.nanoTime() > begun) return false
            }
            return false
        }

        /** The TNC that the user chose. Without a choice only a paired one: the nearest could be of someone else. */
        private fun find(): BluetoothDevice {
            var found: BluetoothDevice? = null
            scan(SCAN_MILLISECONDS, { closed }) { result ->
                val device = result.device
                val wanted = if (address == null) device.bondState == BluetoothDevice.BOND_BONDED else device.address == address
                if (wanted) found = device
                wanted
            }
            return found ?: throw IOException(if (address == null) "No paired TNC on Bluetooth" else "The chosen TNC does not answer")
        }

        override fun read(buffer: ByteArray): Int {
            if (rest.isEmpty()) rest = arrived.take()
            if (rest.isEmpty()) {
                arrived.add(rest) // for another read after the end
                throw IOException("The TNC went away")
            }
            val size = minOf(rest.size, buffer.size)
            rest.copyInto(buffer, 0, 0, size)
            rest = rest.copyOfRange(size, rest.size)
            return size
        }

        private val writing = Any()

        @Suppress("DEPRECATION") // As in [turnOn].
        override fun write(bytes: ByteArray) = guard {
            val gatt = gatt ?: throw IOException("Closed")
            val input = input ?: throw IOException("Closed")
            synchronized(writing) {
                for (start in bytes.indices step room) {
                    if (closed) throw IOException("Closed")
                    input.value = bytes.copyOfRange(start, minOf(start + room, bytes.size))
                    // With an answer to each part, so that a slow TNC loses none.
                    input.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    if (!gatt.writeCharacteristic(input)) throw IOException("Android does not write to the TNC")
                    wait(Kind.WRITE, WRITE_MILLISECONDS).check()
                }
            }
        }

        override fun close() {
            val gatt = synchronized(this) {
                closed = true
                gatt.also { gatt = null }
            }
            end()
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: SecurityException) {
                // Without the permission Android has closed it already.
            }
        }

        /** Wakes up whoever waits. */
        private fun end() {
            answers.add(Answer(Kind.END))
            arrived.add(ByteArray(0))
        }

        private fun wait(kind: Kind, milliseconds: Long): Answer {
            val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milliseconds)
            while (true) {
                val answer = answers.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS) ?: throw IOException("The TNC does not answer: $kind")
                if (answer.kind == Kind.END) {
                    answers.add(answer)
                    throw IOException("The TNC went away, status ${answer.status}")
                }
                // Another one is late, or nobody asked for it: the TNC too can change the size of the packets.
                if (answer.kind == kind) return answer
            }
        }

        private val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    answers.add(Answer(Kind.CONNECTION))
                } else {
                    answers.add(Answer(Kind.END, status))
                    arrived.add(ByteArray(0))
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                answers.add(Answer(Kind.MTU, status, mtu))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                answers.add(Answer(Kind.SERVICES, status))
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                answers.add(Answer(Kind.DESCRIPTOR, status))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                answers.add(Answer(Kind.WRITE, status))
            }

            /** From Android 13. */
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) = take(value)

            @Deprecated("Before Android 13")
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) = take(characteristic.value.copyOf())

            private fun take(bytes: ByteArray) {
                if (bytes.isEmpty()) return
                // Android stays awake only during this call, and the other thread needs some time for the packet.
                awake.acquire(AWAKE_MILLISECONDS)
                arrived.add(bytes)
            }
        }
    }

    private enum class Kind { CONNECTION, MTU, SERVICES, DESCRIPTOR, WRITE, END }

    private class Answer(val kind: Kind, val status: Int = BluetoothGatt.GATT_SUCCESS, val value: Int = 0) {
        fun check() {
            if (status != BluetoothGatt.GATT_SUCCESS) throw IOException("The TNC refuses: $kind, status $status")
        }
    }

    /** The user can take the permission back, or turn Bluetooth off, at any moment. */
    private fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: RuntimeException) {
        throw IOException(e)
    } catch (e: InterruptedException) {
        throw IOException(e)
    }

    companion object {
        private val SERVICE = UUID.fromString("00000001-ba2a-46c9-ae49-01b0961f68bb")
        private val TO_TNC = UUID.fromString("00000002-ba2a-46c9-ae49-01b0961f68bb")
        private val FROM_TNC = UUID.fromString("00000003-ba2a-46c9-ae49-01b0961f68bb")
        private val NOTIFICATIONS = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val SMALLEST_MTU = 23
        private const val LARGEST_MTU = 247

        /** Bytes of each packet that do not carry data. */
        private const val HEADER = 3
        private const val SCAN_MILLISECONDS = 10_000L

        /** Android allows five searches in thirty seconds. */
        private const val SEARCH_MILLISECONDS = 6_000L
        private const val SLICE_NANOSECONDS = 200_000_000L
        private const val CONNECT_MILLISECONDS = 15_000L
        private const val PAIR_MILLISECONDS = 60_000L
        private const val PAIR_START_MILLISECONDS = 3_000L
        private const val PAIR_CHECK_MILLISECONDS = 200L
        private const val WRITE_MILLISECONDS = 5_000L
        private const val AWAKE_MILLISECONDS = 5_000L

        /** What a scan needs. Before Android 12 it counts as a way to find the position. */
        val permissions =
            if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

        fun allowed(context: Context) =
            permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
}
