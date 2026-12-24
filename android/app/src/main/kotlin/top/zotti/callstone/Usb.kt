package top.zotti.callstone

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.PowerManager
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import top.zotti.callstone.engine.connection.Port
import top.zotti.callstone.engine.connection.SoundTnc
import java.io.IOException

/** TNCs that look like a serial port on USB, and serial ports that key the radio. */
class Usb(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    /** The first one, as phones have one port. An AIOC only [keys] the radio: as a TNC, opening it would transmit. */
    private fun find(keys: Boolean): UsbSerialDriver? = UsbSerialProber.getDefaultProber().findAllDrivers(manager)
        .firstOrNull { keys || it.device.vendorId != AIOC_VENDOR || it.device.productId != AIOC_PRODUCT }

    /** The name of the device, and its first port, open. */
    private fun connect(keys: Boolean): Pair<String, UsbSerialPort> {
        val driver = find(keys) ?: throw IOException("No serial port on USB")
        if (!manager.hasPermission(driver.device)) throw IOException("No permission for the serial port on USB")
        val connection = manager.openDevice(driver.device) ?: throw IOException("Android does not open the serial port on USB")
        val port = driver.ports.first()
        port.open(connection)
        return (driver.device.productName ?: "USB") to port
    }

    /** The wire of the serial port that keys the radio. The other one stays low. */
    enum class Line { RTS, DTR }

    fun key(line: Line): SoundTnc.Key = Button(line)

    private inner class Button(private val line: Line) : SoundTnc.Key {
        private var port: UsbSerialPort? = null
        private var closed = false

        @Synchronized
        override fun open() {
            if (closed) throw IOException("Closed")
            port = guard { connect(keys = true).second }
            press(false)
        }

        @Synchronized
        override fun press(down: Boolean) = guard {
            val port = port ?: throw IOException("Closed")
            if (line == Line.RTS) port.setRTS(down) else port.setDTR(down)
        }

        @Synchronized
        override fun close() {
            closed = true
            if (port == null) return
            try {
                press(false)
            } catch (_: IOException) {
                // The cable came out.
            }
            port?.shut()
            port = null
        }
    }

    /**
     * Asks the user for the permission to use the TNC, or with [keys] the port that keys the radio. Android forgets it when
     * the cable comes out. False if there is nothing to ask. The answer arrives as [ANSWER].
     */
    fun ask(keys: Boolean): Boolean {
        val device = find(keys)?.device ?: return false
        if (manager.hasPermission(device)) return false
        // Mutable, because Android adds the answer.
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val answer = Intent(ANSWER).setPackage(context.packageName)
        manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, answer, flags))
        return true
    }

    /** [baud] matters only to a TNC with a real serial port behind its USB chip. */
    data class Way(private val usb: Usb, private val baud: Int) : Port.Way {
        override fun port(): Port = usb.Cable(baud)
    }

    private inner class Cable(private val baud: Int) : Port {
        private val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callstone:usb").apply { setReferenceCounted(false) }
        private var closed = false

        /** Null until it is open. */
        @Volatile
        private var serial: UsbSerialPort? = null
        override var name = "USB"
            private set

        // Without a time limit: a packet can arrive at any moment, and a sleeping processor would miss it.
        @SuppressLint("WakelockTimeout")
        override fun open() = guard {
            val (device, port) = connect(keys = false)
            name = device
            synchronized(this) {
                serial = port
                awake.acquire()
                if (closed) {
                    close()
                    throw IOException("Closed")
                }
            }
            port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            // Some TNCs stay silent until a program raises DTR. RTS stays low: on many cables it keys the radio.
            if (UsbSerialPort.ControlLine.DTR in port.supportedControlLines) port.setDTR(true)
        }

        override fun read(buffer: ByteArray) = guard {
            val port = serial ?: throw IOException("Closed")
            // With a longer request, a full USB packet would wait for the next one.
            port.read(buffer, minOf(buffer.size, port.readEndpoint.maxPacketSize), 0)
        }

        private val writing = Any()

        override fun write(bytes: ByteArray) = guard {
            val port = serial ?: throw IOException("Closed")
            // The driver splits a frame into USB packets.
            synchronized(writing) { port.write(bytes, WRITE_MILLISECONDS) }
        }

        @Synchronized
        override fun close() {
            closed = true
            val port = serial ?: return
            serial = null
            awake.release()
            port.shut()
        }
    }

    private fun UsbSerialPort.shut() = try {
        close()
    } catch (_: IOException) {
        // It was closing already.
    }

    /** The driver throws other exceptions too when the cable comes out, or when another thread closes the port. */
    private fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: RuntimeException) {
        throw IOException(e)
    }

    companion object {
        const val ANSWER = "top.zotti.callstone.USB"
        private const val AIOC_VENDOR = 0x1209
        private const val AIOC_PRODUCT = 0x7388
        private const val WRITE_MILLISECONDS = 2000
    }
}
