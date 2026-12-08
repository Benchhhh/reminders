package com.bence.remindme.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bence.remindme.worker.RescheduleWorker

/** Alarms die on reboot; kick off the (idempotent) rebuild-from-Room pass. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            RescheduleWorker.enqueue(context)
        }
    }
}
