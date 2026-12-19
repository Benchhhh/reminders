package com.material.reminder.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import com.material.reminder.MainActivity
import com.material.reminder.R
import com.material.reminder.alarm.AlarmActivity
import com.material.reminder.data.Reminder

object Notifier {

    const val CHANNEL = "reminders"
    const val URGENT_CHANNEL = "reminders_urgent"
    const val URGENT_LIVE_CHANNEL = "reminders_urgent_live"
    /** Event reminders fire silently: the calendar app owns the audible alert. */
    const val SILENT_CHANNEL = "reminders_silent"

    /** Tapping the notification opens the group holding the reminder and flashes its row. */
    const val EXTRA_OPEN_REMINDER = "open_reminder_id"
    const val EXTRA_OPEN_LIST = "open_list_id"

    /**
     * Single Long→Int mapping for every notification id and PendingIntent request
     * code (base + 1M…7M action/full-screen offsets stay inside Int). Plain id.toInt()
     * folded ids ≥ 2^31 — a restored backup's id could overwrite another reminder's
     * notification and buttons. Collision now needs ids exactly 1e9 apart.
     */
    fun codeFor(id: Long, offset: Int = 0): Int =
        (Math.floorMod(id, 1_000_000_000L) + offset).toInt()

    /** Stable id of the persistent live-update notification of one reminder. */
    fun liveCode(id: Long): Int = codeFor(id, 3_000_000)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_reminders),
                NotificationManager.IMPORTANCE_HIGH,
            )
        )
        // Silent companion of CHANNEL for reminders that mirror a calendar Event —
        // same card and actions, no sound, no heads-up.
        manager.createNotificationChannel(
            NotificationChannel(
                SILENT_CHANNEL,
                context.getString(R.string.channel_reminders_silent),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        // Urgent fires are alarm-style: same ring class as the clock app.
        manager.createNotificationChannel(
            NotificationChannel(
                URGENT_CHANNEL,
                context.getString(R.string.channel_reminders_urgent),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                // Alarm ring class, same audio usage as the clock app.
                setSound(
                    android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        )
        // The persistent follow-up must never ring again when it is re-posted.
        manager.createNotificationChannel(
            NotificationChannel(
                URGENT_LIVE_CHANNEL,
                context.getString(R.string.channel_reminders_urgent_live),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    fun showReminder(context: Context, reminder: Reminder) {
        val tap = PendingIntent.getActivity(
            context, codeFor(reminder.id),
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_REMINDER, reminder.id)
                .putExtra(EXTRA_OPEN_LIST, reminder.listId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun action(intentAction: String, codeOffset: Int) = PendingIntent.getBroadcast(
            context, codeFor(reminder.id, codeOffset),
            Intent(context, ReminderReceiver::class.java)
                .setAction(intentAction)
                .putExtra(ReminderReceiver.EXTRA_ID, reminder.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(
            context,
            when {
                reminder.urgent -> URGENT_CHANNEL
                // Event mirror present: the calendar rings for it, so this card is
                // silent — unless Urgent is on, which always wins.
                (reminder.calendarEventId ?: 0L) > 0L -> SILENT_CHANNEL
                else -> CHANNEL
            },
        )
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(reminder.title)
            .setContentText(reminder.notes.ifBlank { null })
            .setWhen(reminder.nextTriggerAt ?: System.currentTimeMillis())
            .setContentIntent(tap)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.action_done),
                action(ReminderReceiver.ACTION_DONE, 1_000_000))
            .addAction(0, context.getString(R.string.action_snooze),
                action(ReminderReceiver.ACTION_SNOOZE, 2_000_000))
        if (reminder.urgent) {
            // Hand-dismissing an urgent alarm (instead of Done/Snooze/tap) must NOT
            // complete the reminder: it starts the persistent live notification.
            val fullScreen = PendingIntent.getActivity(
                context, codeFor(reminder.id, 7_000_000),
                Intent(context, AlarmActivity::class.java)
                    .putExtra(ReminderReceiver.EXTRA_ID, reminder.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setCategory(Notification.CATEGORY_ALARM)
                .setDeleteIntent(action(ReminderReceiver.ACTION_URGENT_DISMISSED, 4_000_000))
                // With the alarm-clock role granted the system rings this full-screen
                // (screen on, over the keyguard) instead of a heads-up card; without
                // the role the call is ignored and the heads-up path remains.
                .setFullScreenIntent(fullScreen, true)
        }

        context.getSystemService(NotificationManager::class.java)
            .notify(codeFor(reminder.id), builder.build())
    }

    /**
     * Persistent live-update notification for a dismissed urgent alarm. Shows the
     * reminder name as the short critical text and, when the reminder has notes, the
     * notes as the body instead of a live progress bar. Ongoing — it survives until
     * the reminder is completed in the app or through its "Mark as complete" action.
     */
    fun startLive(context: Context, reminder: Reminder) {
        val tap = PendingIntent.getActivity(
            context, liveCode(reminder.id),
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_REMINDER, reminder.id)
                .putExtra(EXTRA_OPEN_LIST, reminder.listId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val complete = PendingIntent.getBroadcast(
            context, codeFor(reminder.id, 5_000_000),
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_URGENT_COMPLETE)
                .putExtra(ReminderReceiver.EXTRA_ID, reminder.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, URGENT_LIVE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(reminder.title)
            .setContentText(reminder.notes.ifBlank { null })
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(reminder.notes.ifBlank { reminder.title })
            )
            .setContentIntent(tap)
            .setOngoing(true)
            // Ask the system to PROMOTE this ongoing notification: on 16+ that
            // makes it a Live Update — pinned expanded card on the shade/lock
            // screen and the status-bar chip driven by setShortCriticalText.
            .setRequestPromotedOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_ALARM)
            .setShortCriticalText(reminder.title)
            .addAction(0, context.getString(R.string.action_mark_complete), complete)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(liveCode(reminder.id), notification)
    }

    /** Cancels the fire notification AND any live-update notification for the reminder. */
    fun dismiss(context: Context, reminderId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(codeFor(reminderId))
        manager.cancel(liveCode(reminderId))
    }
}
