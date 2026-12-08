package com.bence.remindme.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.bence.remindme.MainActivity
import com.bence.remindme.R
import com.bence.remindme.data.Reminder

object Notifier {

    const val CHANNEL = "reminders"

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_reminders),
                NotificationManager.IMPORTANCE_HIGH,
            )
        )
    }

    fun showReminder(context: Context, reminder: Reminder) {
        val tap = PendingIntent.getActivity(
            context, reminder.id.toInt(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

        fun action(label: Int, intentAction: String, codeOffset: Int) = PendingIntent.getBroadcast(
            context, reminder.id.toInt() + codeOffset,
            Intent(context, ReminderReceiver::class.java)
                .setAction(intentAction)
                .putExtra(ReminderReceiver.EXTRA_ID, reminder.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(reminder.title)
            .setContentText(reminder.notes.ifBlank { null })
            .setWhen(reminder.nextTriggerAt ?: System.currentTimeMillis())
            .setContentIntent(tap)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.action_done),
                action(R.string.action_done, ReminderReceiver.ACTION_DONE, 1_000_000))
            .addAction(0, context.getString(R.string.action_snooze),
                action(R.string.action_snooze, ReminderReceiver.ACTION_SNOOZE, 2_000_000))
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(reminder.id.toInt(), notification)
    }

    fun dismiss(context: Context, reminderId: Long) =
        context.getSystemService(NotificationManager::class.java).cancel(reminderId.toInt())
}
