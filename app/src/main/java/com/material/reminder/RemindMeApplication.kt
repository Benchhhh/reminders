package com.material.reminder

import android.app.Application
import com.material.reminder.data.RemindMeDatabase
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.notifications.Notifier
import com.material.reminder.notifications.ReminderScheduler
import com.material.reminder.worker.AutoDeleteWorker

/**
 * Composition root. Deliberately manual: one repository, one database, one scheduler —
 * a DI framework would be ceremony at this size.
 */
class RemindMeApplication : Application() {

    val repository: RemindMeRepository by lazy {
        RemindMeRepository(this, RemindMeDatabase.build(this), ReminderScheduler(this))
    }

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannel(this)
        // Auto-delete completed reminders: periodic backstop + immediate pass so
        // rows already past their window vanish as soon as the app process starts.
        AutoDeleteWorker.ensureScheduled(this)
        AutoDeleteWorker.runNow(this)
    }
}
