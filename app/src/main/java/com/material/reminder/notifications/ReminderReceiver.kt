package com.material.reminder.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.material.reminder.RemindMeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Single receiver for alarm firing and the notification's action buttons. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0) return
        val repo = (context.applicationContext as RemindMeApplication).repository
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                when (intent.action) {
                    ACTION_FIRE -> repo.fire(id)
                    ACTION_DONE -> repo.complete(id)
                    ACTION_SNOOZE -> repo.snooze(id)
                    ACTION_URGENT_DISMISSED -> {
                        // Hand-dismissed urgent alarm: never completes the
                        // reminder — the persistent live notification takes over.
                        val r = repo.reminderById(id) ?: return@launch
                        if (r.urgent && !r.done) Notifier.startLive(context, r)
                    }
                    ACTION_URGENT_COMPLETE -> repo.complete(id)
                }
            } catch (t: Throwable) {
                // A Room/alarm failure inside a broadcast must not kill the app.
                android.util.Log.e("ReminderReceiver", "action ${intent.action} failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.material.reminder.action.FIRE"
        const val ACTION_DONE = "com.material.reminder.action.DONE"
        const val ACTION_SNOOZE = "com.material.reminder.action.SNOOZE"
        const val ACTION_URGENT_DISMISSED = "com.material.reminder.action.URGENT_DISMISSED"
        const val ACTION_URGENT_COMPLETE = "com.material.reminder.action.URGENT_COMPLETE"
        const val EXTRA_ID = "reminder_id"
    }
}
