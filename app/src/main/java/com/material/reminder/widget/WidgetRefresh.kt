package com.material.reminder.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The one entry point for repainting the home-screen widgets.
 *
 * Two facts from on-device behaviour drive this design:
 * 1. Glance silently drops an update that overlaps an update already being applied to
 *    the same widget session, and one update call can also stall inside Glance's
 *    session machinery and never return — a shared worker queue used to freeze on it.
 *    Every repaint therefore gives each widget its own time-boxed update.
 * 2. Calling Glance's update from an app process in which the widget RECEIVER has
 *    never been constructed composes and returns but never reaches the host ("Closing
 *    session appWidget-N wasOpen=false events=[]", device-verified). Only the process
 *    that owns the receiver sees Glance's full state. A data change made anywhere in
 *    the app must therefore go through the ordinary update broadcast, which the system
 *    delivers to the receiver process; that is what [request] does.
 */
object WidgetRefresh {

    private const val TAG = "WidgetRefresh"

    /** Ceiling for one per-widget Glance update before it is abandoned (and logged). */
    private const val PER_WIDGET_TIMEOUT_MS = 5_000L

    /** Ask every placed widget instance to repaint as soon as possible. */
    fun request(context: Context) {
        val app = context.applicationContext
        val ids = runCatching {
            AppWidgetManager.getInstance(app)
                .getAppWidgetIds(ComponentName(app, ReminderWidgetReceiver::class.java))
        }.getOrElse {
            Log.w(TAG, "widget id lookup for fanout failed", it)
            return
        }
        if (ids.isEmpty()) return
        val intent = Intent(app, ReminderWidgetReceiver::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        runCatching { app.sendBroadcast(intent) }
            .onFailure { Log.w(TAG, "fanout broadcast failed", it) }
    }

    /**
     * Make a just-placed instance show the settings chosen on the configuration screen.
     *
     * The system first paints a fresh instance with default settings; the repaint
     * schedule runs through WorkManager so it survives the configuring process, and
     * each attempt repaints every registered instance via the per-widget timebox.
     */
    fun requestPlacement(context: Context, appWidgetId: Int) {
        val app = context.applicationContext
        val wm = WorkManager.getInstance(app)
        for ((n, delaySec) in longArrayOf(10L, 60L, 180L, 600L).withIndex()) {
            val request = OneTimeWorkRequestBuilder<WidgetPlacementWorker>()
                .setInitialDelay(delaySec, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniqueWork(
                "widget-placement-$appWidgetId-$n", ExistingWorkPolicy.REPLACE, request
            )
        }
    }

    /**
     * Repaint every registered instance, one time-boxed Glance update each. This is
     * [WidgetPlacementWorker]'s body — the placement flow, where the receiver process
     * context is the one that owns the fresh instance.
     */
    internal suspend fun repaintAllFor(ctx: Context) {
        val widget = ReminderWidget()
        val ids = runCatching {
            GlanceAppWidgetManager(ctx).getGlanceIds(ReminderWidget::class.java)
        }.getOrElse {
            Log.w(TAG, "widget id lookup failed", it)
            return
        }
        for (id in ids) {
            val outcome = withTimeoutOrNull(PER_WIDGET_TIMEOUT_MS) {
                runCatching { widget.update(ctx, id) }
            }
            when {
                outcome == null ->
                    Log.w(TAG, "widget update stalled past ${PER_WIDGET_TIMEOUT_MS}ms for $id")
                outcome.isFailure ->
                    Log.w(TAG, "widget update failed for $id", outcome.exceptionOrNull())
            }
        }
    }
}
