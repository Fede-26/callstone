package top.zotti.callstone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import top.zotti.callstone.engine.connection.Port
import top.zotti.callstone.engine.connection.SoundTnc
import java.io.IOException

/**
 * The sound of the radio, from a sound card on USB or a cable in the headset socket, or with [phone] from the microphone
 * of the phone, only to receive. With [wanted] 0 it chooses the rate.
 */
class SoundCard(private val context: Context, private val wanted: Int, private val alone: Boolean, private val phone: Boolean) : SoundTnc.Sound {
    /**
     * The modem in the phone. Without [line] nothing keys the radio, except its own VOX. With VOX the sound card must be
     * for Callstone [alone], as the radio transmits every sound.
     */
    data class Way(
        private val context: Context,
        private val usb: Usb,
        private val rate: Int,
        private val line: Usb.Line?,
        private val alone: Boolean,
        private val phone: Boolean,
        private val delay: Int,
        private val level: Int,
        private val check: Int,
        private val onLevel: (Int) -> Unit,
    ) : Port.Way {
        override fun port(): Port =
            SoundTnc(SoundCard(context, rate, alone, phone), line?.let(usb::key) ?: NoKey, delay, level / 100.0, check = check, onLevel = onLevel)
    }

    private object NoKey : SoundTnc.Key {
        override fun open() = Unit
        override fun press(down: Boolean) = Unit
        override fun close() = Unit
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val awake = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callstone:sound").apply { setReferenceCounted(false) }

    /** Android then stops the other apps and, while this one records, the sounds of the notifications. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(ATTRIBUTES)
        .setOnAudioFocusChangeListener({ focused = it == AudioManager.AUDIOFOCUS_GAIN }, Handler(Looper.getMainLooper()))
        .build()

    @Volatile
    private var focused = false
    private var input: AudioDeviceInfo? = null
    private var checked = 0L

    @Volatile
    private var record: AudioRecord? = null

    @Volatile
    private var closed = false
    override var name = "Audio"
        private set
    override var rate = 0
        private set

    // The caller sees the lack of the permission as an error. The lock has no limit because a packet can arrive at any moment.
    @SuppressLint("MissingPermission", "WakelockTimeout")
    override fun open() = guard {
        if (!allowed(context)) throw IOException("No permission for the microphone")
        val device = find(AudioManager.GET_DEVICES_INPUTS, if (phone) MICROPHONE else CABLES) ?: throw IOException("No sound input")
        input = device
        name = device.productName.toString()
        // An empty list means any rate. More than 48000 only costs work.
        rate = if (wanted > 0) wanted else device.sampleRates.filter { it in 8000..48000 }.maxOrNull() ?: 48000
        val format = format(AudioFormat.CHANNEL_IN_MONO)
        val least = AudioRecord.getMinBufferSize(rate, format.channelMask, format.encoding)
        // The other sources adjust the volume and remove noise, which damages the tones. From the air the raw sound is too weak.
        val raw = !phone && audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val made = AudioRecord.Builder()
            .setAudioSource(if (raw) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(format)
            // Half a second, in case the phone is busy.
            .setBufferSizeInBytes(maxOf(least, rate))
            .build()
        synchronized(this) {
            record = made
            awake.acquire()
            if (closed) {
                close()
                throw IOException("Closed")
            }
        }
        made.preferredDevice = device
        made.startRecording()
        if (made.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException("Another app uses the sound card")
        checked = SystemClock.elapsedRealtime()
        silence()
    }

    override fun read(samples: ShortArray): Int = guard {
        val size = record?.read(samples, 0, samples.size) ?: -1
        if (closed || size < 0) throw IOException("The sound stopped ($size)")
        val now = SystemClock.elapsedRealtime()
        if (now - checked > CHECK_MILLISECONDS) {
            checked = now
            // Without the cable Android goes on with the microphone of the phone, and the other way round.
            val there = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.id == input?.id }
            val used = record?.routedDevice?.type
            if (!there || used != null && used != input?.type) throw IOException("The sound card is no longer in use")
            silence()
        }
        size
    }

    /** Takes the sound back also from an app that started later. Android refuses during a call. */
    @Synchronized
    private fun silence() {
        if (!alone || focused || closed) return
        focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    override fun play(samples: ShortArray) = guard {
        val device = find(AudioManager.GET_DEVICES_OUTPUTS, CABLES) ?: throw IOException("No sound output to the radio")
        val format = format(AudioFormat.CHANNEL_OUT_MONO)
        val least = AudioTrack.getMinBufferSize(rate, format.channelMask, format.encoding)
        val track = AudioTrack.Builder()
            .setAudioAttributes(ATTRIBUTES)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(least, rate / 2))
            .build()
        try {
            track.preferredDevice = device
            // Android starts only with a full buffer, and the silence fills it also for a short packet.
            val all = samples + ShortArray(track.bufferSizeInFrames)
            // The radio must not stay in transmission if the sound stops.
            val end = SystemClock.elapsedRealtime() + samples.size * 1000L / rate + LATE_MILLISECONDS
            var written = 0
            track.play()
            while (track.playbackHeadPosition < samples.size) {
                if (closed) throw IOException("Closed")
                if (SystemClock.elapsedRealtime() > end) throw IOException("The sound does not leave")
                if (written < all.size) {
                    val size = track.write(all, written, all.size - written, AudioTrack.WRITE_NON_BLOCKING)
                    if (size < 0) throw IOException("The sound output failed ($size)")
                    written += size
                }
                Thread.sleep(5)
            }
            // What Android has played is still on its way through the sound card.
            Thread.sleep(TAIL_MILLISECONDS)
        } finally {
            track.release()
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        val open = record ?: return
        record = null
        audio.abandonAudioFocusRequest(focus)
        awake.release()
        open.release()
    }

    private fun format(channels: Int) =
        AudioFormat.Builder().setSampleRate(rate).setChannelMask(channels).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()

    private fun find(direction: Int, types: List<Int>) =
        audio.getDevices(direction).filter { it.type in types }.minByOrNull { types.indexOf(it.type) }

    private fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: RuntimeException) {
        throw IOException(e)
    }

    companion object {
        /** From the most to the least likely to be the radio. */
        private val CABLES = listOf(
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
        private val ATTRIBUTES: AudioAttributes =
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        private val MICROPHONE = listOf(AudioDeviceInfo.TYPE_BUILTIN_MIC)
        private const val CHECK_MILLISECONDS = 1000L
        private const val LATE_MILLISECONDS = 3000L
        private const val TAIL_MILLISECONDS = 60L

        fun allowed(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}
