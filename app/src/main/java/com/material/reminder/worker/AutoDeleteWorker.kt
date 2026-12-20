package com.material.reminder.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.material.reminder.RemindMeApplication
import com.material.reminder.data.AutoDeleteWindow
import com.material.reminder.data.AutoClearDeletedWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Sweeps the two timed cleanups: auto-DELETES completed reminders whose allotted time
 * has elapsed (each row carries its own [com.material.reminder.data.Reminder.completedAt]
 * countdown start, so the sweep deletes individuals whose timestamp passed the window's
 * cutoff; an unchecked reminder has its timestamp cleared and stays exempt until
 * completed again — the countdown then restarts at the full window), and auto-CLEARS
 * the Deleted list by hard-purging tombstones past the [AutoClearDeletedWindow] cutoff.
 */
class AutoDeleteWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as RemindMeApplication
        val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val window = AutoDeleteWindow.fromName(
            prefs.getString(AutoDeleteWindow.PREF_KEY, null),
        )
        if (window.days > 0) {
            app.repository.pruneExpiredCompleted(window.cutoffMs(System.currentTimeMillis()))
        }
        val clearWindow = AutoClearDeletedWindow.fromName(
            prefs.getString(AutoClearDeletedWindow.PREF_KEY, null),
        )
        if (clearWindow.days > 0) {
            app.repository.pruneExpiredDeleted(clearWindow.cutoffMs(System.currentTimeMillis()))
        }
        Result.success()
    }

    companion object {
        private const val UNIQUE_PERIODIC = "auto-delete-completed"
        private const val UNIQUE_NOW = "auto-delete-now"

        /** Keeps a background sweep alive for the whole install; 6h is far finer than
         *  the smallest window (7 days) and idempotent. */
        fun ensureScheduled(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AutoDeleteWorker>(6, TimeUnit.HOURS).build(),
            )
        }

        /** Immediate sweep (app launch), so elapsed rows vanish without waiting for
         *  the periodic slot. KEEP, not REPLACE: a sweep already running is doing the
         *  same job — REPLACE would cancel it mid-flight and start over on every
         *  cold start, which also churns WorkManager's DB for nothing. */
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NOW,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AutoDeleteWorker>().build(),
            )
        }
    }
}
