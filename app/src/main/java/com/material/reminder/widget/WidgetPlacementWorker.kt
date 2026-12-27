package com.material.reminder.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Delayed repaint after a widget is placed or reconfigured.
 *
 * The configuring process is usually gone by the time the launcher settles the new
 * cell, so the repaint schedule must run outside it. Glance only accepts updates for
 * an id it already knows; the schedule covers the window in which the fresh instance
 * becomes updatable.
 */
class WidgetPlacementWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Glance composes and applies widget views on the main thread.
        withContext(Dispatchers.Main) {
            WidgetRefresh.repaintAllFor(applicationContext)
        }
        return Result.success()
    }
}
