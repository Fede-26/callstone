package top.zotti.callstone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import top.zotti.callstone.engine.Message

/** A notification for each conversation with a new message. A tap opens the conversation. */
class Notifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** While the app is on the screen, the interface shows the messages by itself. */
    @Volatile
    var quiet = false

    fun show(message: Message) {
        if (quiet) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH),
        )
        // The address makes the intents of two conversations different: Android ignores the extras when it compares them.
        val open = Intent(context, MainActivity::class.java)
            .setData(Uri.fromParts("callstone", message.peer, null))
            .putExtra(PEER, message.peer)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(message.peer)
            .setContentText(message.text)
            .setWhen(message.time)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build()
        manager.notify(message.peer, NOTIFICATION, notification)
    }

    fun clear(peer: String) = manager.cancel(peer, NOTIFICATION)

    companion object {
        /** The name of the conversation, in the intent that opens the app. */
        const val PEER = "peer"
        private const val CHANNEL = "messages"
        private const val NOTIFICATION = 2
    }
}
