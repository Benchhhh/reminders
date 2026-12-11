package com.material.reminder.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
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
        // USE_EXACT_ALARM is declared in the manifest, so this normally passes;
        // degrade gracefully if the user ever revokes the special alarm access.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(reminderId: Long) = alarms.cancel(fireIntent(reminderId))

    private fun fireIntent(reminderId: Long) = PendingIntent.getBroadcast(
        context,
        reminderId.toInt(),
        Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_FIRE)
            .putExtra(ReminderReceiver.EXTRA_ID, reminderId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
