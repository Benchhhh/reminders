package com.material.reminder.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.material.reminder.RemindMeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Single receiver for alarm firing and the notification's Done / Snooze actions. */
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
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.material.reminder.action.FIRE"
        const val ACTION_DONE = "com.material.reminder.action.DONE"
        const val ACTION_SNOOZE = "com.material.reminder.action.SNOOZE"
        const val EXTRA_ID = "reminder_id"
    }
}
