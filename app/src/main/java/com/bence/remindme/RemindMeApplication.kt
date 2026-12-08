package com.bence.remindme

import android.app.Application
import com.bence.remindme.data.RemindMeDatabase
import com.bence.remindme.data.RemindMeRepository
import com.bence.remindme.notifications.Notifier
import com.bence.remindme.notifications.ReminderScheduler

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
    }
}
