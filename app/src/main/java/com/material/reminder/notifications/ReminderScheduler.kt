package com.material.reminder.notifications

import android.app.AlarmManager
import android.app.AlarmManager.AlarmClockInfo
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.material.reminder.MainActivity
import com.material.reminder.data.Reminder

/**
 * Owns the AlarmManager side of "when does it fire". Room stays the source of truth;
 * these alarms are a cache that dies on reboot — see [BootReceiver] for the rebuild path.
 */
class ReminderScheduler(private val context: Context) {

    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun schedule(reminder: Reminder) {
        // Previews in the "Scheduled" group are inert by definition — this is the single
        // choke point that guarantees no code path can ever arm an alarm for one.
        if (reminder.mirrorOf != null) return
        val at = reminder.nextTriggerAt ?: return
        val pi = fireIntent(reminder.id)
        if (reminder.urgent) {
            // Urgent reminders are real OS alarms: setAlarmClock is the platform's
            // "this is an alarm" primitive — status-bar alarm icon, alarm-class
            // treatment by Do Not Disturb and the system. The show intent opens the
            // reminder's list when the user taps the alarm indicator.
            alarms.setAlarmClock(AlarmClockInfo(at, showIntent(reminder)), pi)
            return
        }
        // USE_EXACT_ALARM is declared in the manifest, so the exact call normally
        // succeeds. A canScheduleExactAlarms() pre-check is dead code while the
        // permission is held and still racy without it, so catch the throw instead
        // (exact scheduling raises SecurityException when access is missing).
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(reminderId: Long) = alarms.cancel(fireIntent(reminderId))

    private fun showIntent(reminder: Reminder) = PendingIntent.getActivity(
        context,
        Notifier.codeFor(reminder.id, 6_000_000),
        Intent(context, MainActivity::class.java)
            .putExtra(Notifier.EXTRA_OPEN_REMINDER, reminder.id)
            .putExtra(Notifier.EXTRA_OPEN_LIST, reminder.listId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun fireIntent(reminderId: Long) = PendingIntent.getBroadcast(
        context,
        // Same mapped code as Notifier's PendingIntents — a plain toInt() would
        // collide for ids ≥ 2^31 and cancel/overwrite another reminder's alarm.
        Notifier.codeFor(reminderId),
        Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_FIRE)
            .putExtra(ReminderReceiver.EXTRA_ID, reminderId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
