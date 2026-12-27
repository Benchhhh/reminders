package com.material.reminder.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.glance.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.background
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.GlanceTheme
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.material.reminder.MainActivity
import com.material.reminder.R
import com.material.reminder.RemindMeApplication
import com.material.reminder.ui.listColor
import kotlin.math.abs

/**
 * The home-screen task widget. One class serves every variant: each instance stores its own
 * [WidgetMode] (Today / Upcoming / To Do / a chosen list) and [WidgetDensity] (comfort rows
 * with a time line, or compact single-line rows), and the layout tier — 2x2 stacked, 4x2
 * header-left, 4x4 stacked — is picked from the size the host reports for that instance.
 *
 * Tapping the checkbox on a row completes that reminder right there; tapping anything else
 * opens the app.
 */
class ReminderWidget : GlanceAppWidget() {

    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(310.dp, 310.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = WidgetData.prefs(context)
        val manager = GlanceAppWidgetManager(context)
        val awId = runCatching { manager.getAppWidgetId(id) }.getOrDefault(-1)
        val mode = WidgetData.modeOf(prefs, awId)
        val density = WidgetData.densityOf(prefs, awId)
        val listId = WidgetData.listOf(prefs, awId)
        // Current footprint (cells -> dp) from the host's live options; refreshed on every resize.
        val options = if (awId != -1)
            runCatching { AppWidgetManager.getInstance(context).getAppWidgetOptions(awId) }.getOrNull()
        else null
        val tier = WidgetData.tier(
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0,
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) ?: 0,
        )
        // Heavy work stays OUTSIDE provideContent (it times out right after); the snapshot
        // doubles as the observed flow's initial value.
        val initial = WidgetData.load(context, mode, listId, tier, density, System.currentTimeMillis())
        val observed = WidgetData.observe(context, mode, listId, tier, density)
        provideContent {
            // Glance keeps this composition alive between updates, so the data must be
            // OBSERVED inside it: a Room emission recomposes and repaints the widget —
            // including this widget's own Complete action, whose write lands in this very
            // process. A one-shot load() captured from outside freezes the view until the
            // session dies (~45s) — the stale-widget bug this replaces.
            val view by observed.collectAsState(initial)
            GlanceTheme { WidgetBody(view) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent {
            GlanceTheme {
                // The live preview composes once per responsive size; LocalSize carries it.
                val tier = WidgetData.tierOf(LocalSize.current)
                WidgetBody(WidgetData.previewSample(tier, WidgetDensity.COMFORT))
            }
        }
    }

}

private val ROW_KEY = ActionParameters.Key<Long>("remindme.widget.row")

/**
 * Completes the tapped row's reminder. The write fans out through WidgetRefresh (a
 * repaint even when no session is running), and the widget's in-composition observer
 * repaints a LIVE session straight from the Room emission — no second update call,
 * which hosts silently drop.
 */
class WidgetToggleCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val reminderId = parameters[ROW_KEY] ?: return
        val repository = (context.applicationContext as? RemindMeApplication)?.repository ?: return
        repository.complete(reminderId)
    }
}

@Composable
private fun WidgetBody(view: WidgetView) {
    val openApp = actionStartActivity<MainActivity>()
    // No click handler on the root: Glance drops one of two NESTED handlers, and the
    // row checkboxes need their own. The header and each row's text column open the app.
    val root = GlanceModifier
        .fillMaxSize()
        .background(GlanceTheme.colors.surface)

    when (view.tier) {
        WidgetTier.SMALL, WidgetTier.BIG -> Column(root.padding(14.dp)) {
            val big = view.tier == WidgetTier.BIG
            Row(GlanceModifier.fillMaxWidth().clickable(openApp), verticalAlignment = Alignment.CenterVertically) {
                WidgetBadge(view, if (big) 18.dp else 16.dp)
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    view.title,
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = if (big) 20.sp else 18.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Spacer(GlanceModifier.width(10.dp))
                Text(
                    view.count.toString(),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = if (big) 20.sp else 18.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
            Spacer(GlanceModifier.height(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                if (view.rows.isEmpty()) EmptyHint()
                view.rows.forEach { TaskRow(it, view, openApp) }
            }
        }

        WidgetTier.WIDE -> Row(root.padding(14.dp)) {
            Column(GlanceModifier.width(96.dp).clickable(openApp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WidgetBadge(view, 16.dp)
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        view.title,
                        maxLines = 2,
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    view.count.toString(),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 18.sp, fontWeight = FontWeight.Medium),
                )
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                if (view.rows.isEmpty()) EmptyHint()
                view.rows.forEach { TaskRow(it, view, openApp) }
            }
        }
    }
}

/**
 * Header badge mirroring the app's ListDot: the accent-colored circle, or the M3
 * expressive silhouette in a neutral tone when colorblind shapes are on. Smart modes
 * (Today/Upcoming/To Do) have no list identity, so they take a neutral circle.
 */
@Composable
private fun WidgetBadge(view: WidgetView, size: Dp) {
    val shapeRes = if (!view.shapeIds) {
        R.drawable.widget_dot_circle
    } else {
        when (abs(view.colorIndex ?: 0) % 8) {
            0 -> R.drawable.widget_dot_circle
            1 -> R.drawable.widget_shape_slanted
            2 -> R.drawable.widget_shape_sunny
            3 -> R.drawable.widget_shape_pentagon
            4 -> R.drawable.widget_shape_diamond
            5 -> R.drawable.widget_shape_arch
            6 -> R.drawable.widget_shape_clover
            else -> R.drawable.widget_shape_heart
        }
    }
    val tint: ColorProvider = view.colorIndex?.let { ColorProvider(listColor(it)) }
        ?: GlanceTheme.colors.onSurfaceVariant
    Image(
        provider = ImageProvider(shapeRes),
        contentDescription = null,
        // Text's line box sits a touch high against a centered square image; nudging the
        // badge down with bottom padding optically centers it against the title.
        modifier = GlanceModifier.padding(bottom = 3.dp).size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
private fun EmptyHint() {
    Text(
        "No tasks",
        maxLines = 1,
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
    )
}

@Composable
private fun TaskRow(row: WidgetRowView, view: WidgetView, openApp: androidx.glance.action.Action) {
    val comfort = view.density == WidgetDensity.COMFORT
    Row(
        modifier = GlanceModifier.padding(vertical = if (comfort) 5.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Checkbox and text column are SIBLING click areas — nested handlers lose to the
        // outer one in Glance, which is why ticks used to just open the app.
        Box(
            modifier = GlanceModifier.size(30.dp).clickable(
                actionRunCallback<WidgetToggleCallback>(actionParametersOf(ROW_KEY to row.id)),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.widget_checkbox),
                contentDescription = "Complete",
                modifier = GlanceModifier.size(24.dp),
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight().clickable(openApp)) {
            Text(
                row.title,
                maxLines = if (comfort) 2 else 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                ),
            )
            if (comfort && row.support.isNotEmpty()) {
                Text(
                    row.support,
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                )
            }
        }
    }
}

class ReminderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReminderWidget()

    // Hosts recycle appWidgetIds, so a removed instance's settings have to go with it.
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetData.forget(WidgetData.prefs(context), appWidgetIds)
    }
}
