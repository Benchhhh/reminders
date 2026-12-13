package com.material.reminder.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.material.reminder.worker.RescheduleWorker

/** Alarms die on reboot; kick off the (idempotent) rebuild-from-Room pass. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Both manifest actions must be handled: after an APP UPDATE the system
        // sends MY_PACKAGE_REPLACED, not BOOT_COMPLETED — alarms otherwise die
        // silently until the next reboot.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            RescheduleWorker.enqueue(context)
        }
    }
}
