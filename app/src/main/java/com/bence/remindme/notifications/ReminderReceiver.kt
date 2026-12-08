package com.bence.remindme.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bence.remindme.RemindMeApplication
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
        const val ACTION_FIRE = "com.bence.remindme.action.FIRE"
        const val ACTION_DONE = "com.bence.remindme.action.DONE"
        const val ACTION_SNOOZE = "com.bence.remindme.action.SNOOZE"
        const val EXTRA_ID = "reminder_id"
    }
}
