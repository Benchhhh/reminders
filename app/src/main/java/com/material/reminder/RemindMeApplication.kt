package com.material.reminder

import android.app.Application
import com.material.reminder.data.CalendarEvents
import com.material.reminder.data.RemindMeDatabase
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.notifications.Notifier
import com.material.reminder.notifications.ReminderScheduler
import com.material.reminder.worker.AutoDeleteWorker
import com.material.reminder.worker.RescheduleWorker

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
        // Calendar account rename ("RemindMe" → "Reminders"): provider-bound and
        // idempotent, so it runs off the main thread on every process start.
        Thread { CalendarEvents(this).migrateAccount() }.start()
        // Auto-delete completed reminders: periodic backstop + immediate pass so
        // rows already past their window vanish as soon as the app process starts.
        AutoDeleteWorker.ensureScheduled(this)
        AutoDeleteWorker.runNow(this)
        // AlarmManager alarms die on force-stop and app update; rescheduleAll is
        // idempotent, so every process start re-arms whatever the DB says.
        RescheduleWorker.enqueue(this)
    }
}
