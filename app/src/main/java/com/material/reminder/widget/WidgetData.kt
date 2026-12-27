package com.material.reminder.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.unit.DpSize
import com.material.reminder.RemindMeApplication
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import java.util.Calendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** Which collection a widget instance shows. */
enum class WidgetMode { TODAY, UPCOMING, TODO, LIST }

/** Row density: comfortable rows carry a second line; compact rows are single-line. */
enum class WidgetDensity { COMFORT, COMPACT }

/** Coarse widget tier derived from the instance's min/max size. */
enum class WidgetTier { SMALL, WIDE, BIG }

data class WidgetRowView(
    val id: Long,
    val title: String,
    /** The small line under the title in comfort mode ("" = no line). */
    val support: String,
)

data class WidgetView(
    val title: String,
    /** Total number of tasks under the title, whether shown or not. */
    val count: Int,
    val rows: List<WidgetRowView>,
    val tier: WidgetTier,
    val density: WidgetDensity,
    /** List accent index for the header badge; null = smart mode (neutral badge). */
    val colorIndex: Int? = null,
    /** Colorblind mode: shapes instead of colors for the badge, like the app's ListDot. */
    val shapeIds: Boolean = false,
)

/**
 * Pure sizing/policy logic + per-widget-instance preferences, kept apart from the Glance
 * composition so it can be unit-tested without the widget runtime.
 */
object WidgetData {
    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)

    private fun modeKey(id: Int) = "mode_$id"
    private fun densityKey(id: Int) = "density_$id"
    private fun listKey(id: Int) = "list_$id"

    fun modeOf(prefs: SharedPreferences, appWidgetId: Int): WidgetMode =
        runCatching { WidgetMode.valueOf(prefs.getString(modeKey(appWidgetId), null) ?: "") }
            .getOrDefault(WidgetMode.UPCOMING)

    fun densityOf(prefs: SharedPreferences, appWidgetId: Int): WidgetDensity =
        runCatching { WidgetDensity.valueOf(prefs.getString(densityKey(appWidgetId), null) ?: "") }
            .getOrDefault(WidgetDensity.COMFORT)

    fun listOf(prefs: SharedPreferences, appWidgetId: Int): Long =
        prefs.getLong(listKey(appWidgetId), -1L)

    fun save(prefs: SharedPreferences, appWidgetId: Int, mode: WidgetMode, density: WidgetDensity, listId: Long) {
        prefs.edit()
            .putString(modeKey(appWidgetId), mode.name)
            .putString(densityKey(appWidgetId), density.name)
            .putLong(listKey(appWidgetId), listId)
            .apply()
    }

    /**
     * Forget a removed instance's settings. Hosts hand appWidgetIds back out again, so a
     * leftover entry would silently pre-configure the next widget the user places.
     */
    fun forget(prefs: SharedPreferences, appWidgetIds: IntArray) {
        prefs.edit().apply {
            appWidgetIds.forEach { id ->
                remove(modeKey(id))
                remove(densityKey(id))
                remove(listKey(id))
            }
        }.apply()
    }

    /**
     * Picks the layout tier from the CURRENT footprint the host reports in the widget options
     * (OPTION_APPWIDGET_MIN_WIDTH/HEIGHT in dp — the size the widget occupies right now,
     * across every API level). Cell pitch varies per launcher: AOSP cells are ~70dp (2x2 ≈ 160dp)
     * while Pixel cells are ~100dp (2x2 ≈ 210dp, 4-wide ≈ 440dp) — so "4 cells wide" is decided
     * by a middle threshold (300dp), not by the 4x2 minimum itself. Unknown footprints -> SMALL.
     */
    fun tier(minWidthDp: Int, minHeightDp: Int): WidgetTier = when {
        minWidthDp <= 0 || minHeightDp <= 0 -> WidgetTier.SMALL
        minWidthDp >= 300 && minHeightDp >= 300 -> WidgetTier.BIG
        minWidthDp >= 300 -> WidgetTier.WIDE
        else -> WidgetTier.SMALL
    }

    fun tierOf(size: DpSize): WidgetTier = tier(size.width.value.toInt(), size.height.value.toInt())

    /** Rows shown (comfort, compact) and whether rows get a second line, per tier + density. */
    fun limits(tier: WidgetTier, density: WidgetDensity): Pair<Int, Int> = when (tier) {
        WidgetTier.SMALL -> if (density == WidgetDensity.COMFORT) 2 to 2 else 3 to 1
        WidgetTier.WIDE -> if (density == WidgetDensity.COMFORT) 4 to 2 else 6 to 1
        WidgetTier.BIG -> if (density == WidgetDensity.COMFORT) 8 to 2 else 12 to 1
    }

    /** A task is due today when its trigger falls inside today (overdue ones count as today's). */
    private fun todayWindow(now: Long): LongRange {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return start until cal.timeInMillis
    }

    /**
     * Loads the rows for one widget composition. Mirrors the app's own sections:
     * Upcoming hides today, To Do is the no-time bucket, a list keeps its schedule first.
     * One-shot snapshot — the widget's INITIAL state; live repaints come from [observe].
     */
    suspend fun load(
        context: Context,
        mode: WidgetMode,
        listId: Long,
        tier: WidgetTier,
        density: WidgetDensity,
        now: Long,
    ): WidgetView {
        val repo = (context.applicationContext as RemindMeApplication).repository
        val all = when (mode) {
            WidgetMode.LIST -> repo.activeInListSnapshot(listId)
            else -> repo.activeAllSnapshot()
        }
        val lists = if (mode == WidgetMode.LIST) repo.observeLists().first() else emptyList()
        return buildView(all, lists, mode, listId, tier, density, now, shapeIdsOf(context))
    }

    /**
     * The same view as [load], but OBSERVED: emits a fresh [WidgetView] whenever the
     * underlying rows change. Glance keeps a widget's composition alive between updates,
     * so [ReminderWidget] collects this INSIDE provideContent — a one-shot load captured
     * outside the composition freezes the widget until its session dies.
     */
    fun observe(
        context: Context,
        mode: WidgetMode,
        listId: Long,
        tier: WidgetTier,
        density: WidgetDensity,
    ): Flow<WidgetView> {
        val repo = (context.applicationContext as RemindMeApplication).repository
        val shapeIds = shapeIdsOf(context)
        val rows: Flow<List<Reminder>> =
            if (mode == WidgetMode.LIST) repo.observeActiveInList(listId)
            else repo.observeActiveAll()
        val lists: Flow<List<ReminderList>> =
            if (mode == WidgetMode.LIST) repo.observeLists() else flowOf(emptyList())
        return combine(rows, lists) { all, ls ->
            buildView(all, ls, mode, listId, tier, density, System.currentTimeMillis(), shapeIds)
        }
    }

    /** Same store the app's settings screen writes (RemindersViewModel KEY_SHAPE_IDS). */
    private fun shapeIdsOf(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getBoolean("shape_ids", false)

    /**
     * Pure mapping: active rows (+ list metadata in LIST mode) -> one widget view.
     * Shared by the snapshot [load] and the observed [observe] so the two never drift.
     */
    fun buildView(
        all: List<Reminder>,
        lists: List<ReminderList>,
        mode: WidgetMode,
        listId: Long,
        tier: WidgetTier,
        density: WidgetDensity,
        now: Long,
        shapeIds: Boolean,
    ): WidgetView {
        val (maxRows, _) = limits(tier, density)
        val win = todayWindow(now)
        val title: String
        val colorIndex: Int?
        val rows: List<Reminder>
        when (mode) {
            WidgetMode.LIST -> {
                val list = lists.firstOrNull { it.id == listId }
                title = list?.name ?: "Reminders"
                colorIndex = list?.colorIndex
                rows = all
            }

            WidgetMode.TODO -> {
                title = "To Do"
                colorIndex = null
                rows = all.filter { it.nextTriggerAt == null }
            }

            WidgetMode.TODAY -> {
                title = "Today"
                colorIndex = null
                rows = all
                    .filter { it.nextTriggerAt != null && it.nextTriggerAt in win }
                    .sortedBy { it.nextTriggerAt }
            }

            WidgetMode.UPCOMING -> {
                title = "Upcoming"
                colorIndex = null
                rows = all
                    .filter { it.nextTriggerAt != null && it.nextTriggerAt !in win }
                    .sortedBy { it.nextTriggerAt }
            }
        }
        return WidgetView(
            title = title,
            count = rows.size,
            rows = rows.take(maxRows).map { rowView(it, mode, now) },
            tier = tier,
            density = density,
            colorIndex = colorIndex,
            shapeIds = shapeIds,
        )
    }

    private fun rowView(r: Reminder, mode: WidgetMode, now: Long): WidgetRowView {
        val at = r.nextTriggerAt
        val support = when {
            at == null -> if (mode == WidgetMode.TODO) "No time" else ""
            at < now -> "Overdue"
            else -> com.material.reminder.ui.list.relWithWeekday(at, now)
        }
        return WidgetRowView(id = r.id, title = r.title, support = support)
    }

    /** Static sample rows for the picker previews. */
    fun previewSample(tier: WidgetTier, density: WidgetDensity): WidgetView {
        val (maxRows, _) = limits(tier, density)
        val sample = listOf(
            "Buy milk" to "",
            "Pay electricity bill" to "",
            "Call the dentist" to "",
            "Water the plants" to "",
            "Reply to Sam" to "",
            "Book train tickets" to "",
            "Stretch for 10 minutes" to "",
            "Take out recycling" to "",
            "Refill water bottle" to "",
            "Clean the coffee machine" to "",
            "Send the report" to "",
            "Pick up laundry" to "",
        )
        return WidgetView(
            title = "Upcoming",
            count = 12,
            rows = sample.take(maxRows).map { (t, _) -> WidgetRowView(id = 0L, title = t, support = "") },
            tier = tier,
            density = density,
        )
    }
}
