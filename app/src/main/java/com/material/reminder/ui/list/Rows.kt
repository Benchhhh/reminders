package com.material.reminder.ui.list

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.material.reminder.R
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.RepeatPreset
import com.material.reminder.data.tagList
import com.material.reminder.domain.NextTrigger
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.RowCheckState
import com.material.reminder.ui.RoundCheckbox
import com.material.reminder.ui.repeatSuffix
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState

/**
 * One process-wide 30 s heartbeat shared by every row: rows used to run a delay
 * loop each (a dozen concurrent timers on the Today page for the exact same
 * flip). Relaxed wakeups are fine here; alignment to 30 s boundaries flips all
 * rows together.
 */
private val sharedNow = MutableStateFlow(System.currentTimeMillis())
private val clockScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private var clockStarted = false

@Composable
internal fun rememberNow(): Long {
    if (!clockStarted) {
        clockStarted = true
        clockScope.launch {
            while (true) {
                delay(30_000L - System.currentTimeMillis() % 30_000L)
                sharedNow.value = System.currentTimeMillis()
            }
        }
    }
    return sharedNow.collectAsState().value
}

/**
 * Overline label for [ReminderRow]: the group the reminder lives in, with a
 * "Preview" tag appended for Scheduled mirrors. Null when there is nothing to
 * show, so the row keeps its compact slot.
 */
private fun rowOverline(listName: String, isPreview: Boolean): String? = buildString {
    append(listName)
    if (isPreview) {
        if (isNotEmpty()) append(" · ")
        append("Preview")
    }
}.ifEmpty { null }

/** Stable, non-drifting schedule label for completed rows: "Sat, Dec 12 · 6:30 AM". */
private val ABS_SCHEDULE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.getDefault())

/** Weekday-bearing date label for far-off triggers: "Fri, Dec 11". */
private val DATED: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private fun absSchedule(at: Long): String =
    ABS_SCHEDULE.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

private fun absScheduleWall(wall: LocalDateTime): String = ABS_SCHEDULE.format(wall)

/**
 * Relative span ("in 2 hours", "2 minutes ago") while the trigger is close, then a
 * dated label that KEEPS the weekday — "Fri, Dec 11" — matching what the editor's
 * date pill shows. (Bare DateUtils output drops the weekday past ~a week; the
 * 6-day cutoff mirrors where DateUtils itself stops being relative.) Year is
 * appended only across a year boundary.
 */
internal fun relWithWeekday(at: Long, now: Long): String {
    if (abs(at - now) < 6L * 24 * 60 * 60 * 1000) {
        return DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    val z = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val dated = DATED.format(z)
    return if (z.year != Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).year) "$dated, ${z.year}" else dated
}

/** Section label above a run of rows, Apple-Reminders style. */
@Composable
fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 2.dp),
    )
}

/**
 * One reminder as a Material 3 Expressive segmented list item: hairline gaps between
 * rows, corners rounded only at a section's ends ([position]/[sectionSize] drive that).
 * Checkbox, title, relative time / overdue, delete; tapping the row edits it.
 * [checked] may lead the DB during the completion hold; [leaving] slides the row out
 * to the left, [growIn] slides it in from the left (when it lands in a section).
 * [enterDelayMs] holds that slide back — the completed section staggers its rows so
 * they fly out one after another instead of all at once.
 */
@Composable
fun ReminderRow(
    reminder: Reminder,
    listName: String,
    position: Int,
    sectionSize: Int,
    modifier: Modifier = Modifier,
    checked: Boolean = reminder.done,
    leaving: Boolean = false,
    growIn: Boolean = false,
    enterDelayMs: Int = 0,
    cascadeOnce: MutableSet<Long>? = null,
    cascadeFreshMs: Long? = null,
    highlight: Boolean = false,
    /** Deleted-section tombstone: never opens the editor, never deletes again;
     *  the checkbox and the trailing icon become the restore affordance, and the
     *  supporting line says when it was deleted instead of when it was due. */
    deleted: Boolean = false,
    onUndelete: () -> Unit = {},
    /** What the leading checkbox's tick means on this row (see [RowCheckState]):
     *  Completed-section rows pass MoveToDeleted, their tick drawing the filled
     *  square the Deleted section's checkbox shows, and the trailing icon becomes
     *  the archive box. Null (the default) keeps the plain completion row. */
    checkState: RowCheckState = RowCheckState.Complete,
    onComplete: () -> Unit,
    onUncheck: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    // Row clock, kept live on an aligned 30 s heartbeat (see rememberNow). A
    // one-shot remember froze the label at first composition, so an open Today
    // page kept claiming "In 0 minutes" after the trigger passed while the group
    // page (composed later) said "Overdue · 2 minutes ago" for the same reminder.
    val now = rememberNow()
    val at = reminder.nextTriggerAt
    val overdue = !checked && at != null && at < now
    // A one-shot whose moment passed while the app was away comes back with its
    // trigger cleared — its saved date is the only sign of when it was due, so
    // render it as overdue. (Repeating reminders with no next time are *ended*
    // series, not overdue; unset reminders have no date worth showing.)
    val deadOneShot =
        !checked && at == null && reminder.repeat == RepeatPreset.NONE && reminder.localTime != 0L

    // Slide in from the left when landing in a section: 0 = fully off the left edge,
    // 1 = parked. Mildly underdamped so it overshoots a hair and settles.
    // Keyed on growIn, not the Animatable: when a row's LazyColumn key moves it
    // between sections the composition (and remember) survives, so the remembered
    // Animatable(1f) would never replay the slide — snap back before animating.
    // [cascadeOnce] makes the slide a per-open one-shot: the row joins the section's
    // cascade set as it composes, and only a NEW member plays the fly-out. The set
    // outlives the composition, so remounts (page nav, background, re-scroll) render
    // the row settled; the section clears the set on re-open to play the cascade again.
    // [cascadeFreshMs] is that open's start time: a row that composes only after the
    // cascade has passed (being scrolled into view) settles where it is instead of
    // replaying — the cascade ran off-screen for it. null skips the freshness test
    // (a row that just completed: its slide is the tick's acknowledgement).
    val playsEnter = growIn && (cascadeOnce?.let { set ->
        remember {
            set.add(reminder.id) &&
                (cascadeFreshMs == null || System.currentTimeMillis() - cascadeFreshMs < 1200)
        }
    } ?: true)
    val enter = remember { Animatable(if (playsEnter) 0f else 1f) }
    LaunchedEffect(growIn) {
        if (playsEnter) {
            enter.snapTo(0f)
            if (enterDelayMs > 0) delay(enterDelayMs.toLong())
            // Completed fly-outs snap in harder than the upcoming-row settle:
            // the cascade reads as one quick burst, not a slow drift.
            enter.animateTo(
                1f,
                if (cascadeOnce != null) spring(dampingRatio = 0.9f, stiffness = 1200f)
                else spring(dampingRatio = 0.75f, stiffness = 420f),
            )
        }
    }

    // Notification tap-through: the row washes in a soft tonal fill (secondaryContainer)
    // while [highlight] is on, then fades back — quick in, gentle out. (Animated via a
    // float + lerp: this Compose build has no animateColorAsState core extension.)
    val highlightT by animateFloatAsState(
        targetValue = if (highlight) 1f else 0f,
        animationSpec = tween(350),
        label = "row-highlight",
    )
    val rowFill = lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.secondaryContainer,
        highlightT,
    )

    AnimatedVisibility(
        visible = !leaving,
        // Tick / untick: glide out to the left; animateItem closes the gap behind the
        // row once the write drops it from the section.
        exit = slideOutHorizontally(animationSpec = spring(dampingRatio = 1f, stiffness = 600f)) { -it } +
            fadeOut(animationSpec = tween(220)),
    ) {
        SegmentedListItem(
            onClick = { if (!deleted) onEdit() },
            shapes = ListItemDefaults.segmentedShapes(position, sectionSize),
            // Stock segmented fill is plain `surface` — invisible on this page; keep the
            // app's established tonal row fill under the segmented geometry.
            colors = ListItemDefaults.segmentedColors(
                containerColor = rowFill,
            ),
            // Rows with an overline (list name / "Preview") type as ThreeLine, whose
            // default anchors leading/main/trailing to the TOP — the checkbox sat high.
            // Anchor everything on the vertical center instead.
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = enter.value
                    translationX = -(1f - enter.value) * size.width
                },
            leadingContent = {
                RoundCheckbox(
                    checked = checked,
                    onCheckedChange = {
                        if (deleted) onUndelete() else if (checked) onUncheck() else onComplete()
                    },
                    state = checkState,
                )
            },
            overlineContent =
                // Pass null (not an empty lambda): M3 counts a non-null slot as an
                // overline line. Callers pass the row's group name where it adds
                // information (Today, search, Scheduled previews); group pages pass "".
                rowOverline(listName, reminder.mirrorOf != null)?.let { label ->
                    { Text(label, style = MaterialTheme.typography.labelSmall) }
                },
            supportingContent = {
                // Tags trail the schedule text in the user's format: "#a #b", no commas.
                val tags = reminder.tagList()
                Text(
                    text = when {
                        deleted -> {
                            // rememberNow is a minute-level shared clock and can lag a just-pressed
                            // delete; advance it to the delete time so the relative formatter never
                            // sees a "future" date ("Deleted In 0 minutes").
                            val whenDeleted = reminder.deletedAt ?: now
                            val clock = maxOf(now, whenDeleted)
                            "Deleted " + if (clock - whenDeleted < 45_000) "just now"
                            else relWithWeekday(whenDeleted, clock)
                        }
                        reminder.done && at != null ->
                            // In the Completed section (DB `done`, not the optimistic
                            // checkbox — the label flips exactly when the row lands in
                            // the section, not while it's still mid-slide in Upcoming):
                            // show the scheduled instant as an absolute
                            // "Sat, Dec 12 · 6:30 AM" that never drifts as it ages.
                            absSchedule(at)
                        reminder.done && reminder.repeat == RepeatPreset.NONE && reminder.localTime != 0L ->
                            // Completed one-shot whose trigger predates the keep-on-complete
                            // rule: rebuild the same absolute label from the user's entered
                            // wall-clock plan — a one-shot's schedule IS its wall clock.
                            absScheduleWall(NextTrigger.wallClock(reminder))
                        at == null && deadOneShot ->
                            // Missed while away: show the date it was actually set for.
                            NextTrigger.wallClock(reminder)
                                .toLocalDate()
                                .format(DATED) +
                                " • Overdue"
                        at == null -> "No scheduled time"
                        overdue -> "Overdue · ${relWithWeekday(at, now)}"
                        else -> relWithWeekday(at, now) +
                            repeatSuffix(reminder.repeat, reminder.repeatAnchor)
                    } + if (tags.isEmpty()) "" else " " + tags.joinToString(" ") { "#$it" },
                    color = if (overdue || deadOneShot) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            },
            trailingContent = {
                if (deleted) {
                    IconButton(onClick = onUndelete) {
                        // Refresh glyph: the core icon set (no extended dependency)
                        // has no restore arrow; the circular refresh reads the same.
                        Icon(Icons.Rounded.Refresh, contentDescription = "Restore")
                    }
                } else if (checkState == RowCheckState.MoveToDeleted) {
                    // Completed rows: the trailing icon mirrors what the tick does —
                    // the trash says "this goes to Deleted", and the tap is the same
                    // move the checkbox previews. (Core icon set only — no extended
                    // dependency, same rule as the Refresh glyph above.)
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Move to Deleted")
                    }
                } else {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                }
            },
        ) {
            Text(
                text = reminder.title,
                color = if (checked || deleted) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                textDecoration = if (checked) TextDecoration.LineThrough else null,
            )
        }
    }
}

/**
 * Compact group row — a segmented list item like the reminder rows, so home's
 * sections share one visual language. Dot, name, count, chevron.
 */
@Composable
fun ListRow(
    list: ReminderList,
    count: Int,
    position: Int,
    sectionSize: Int,
    onClick: () -> Unit,
    onLongPress: (Offset) -> Unit = {},
) {
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    // Press-position watchdog for the context menu anchor: it never consumes, so
    // SegmentedListItem's own combinedClickable still owns the tap and the long press.
    var press by remember { mutableStateOf(Offset.Zero) }
    SegmentedListItem(
        onClick = onClick,
        onLongClick = { onLongPress(press) },
        onLongClickLabel = "List options",
        shapes = ListItemDefaults.segmentedShapes(position, sectionSize),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        elevation = ListItemDefaults.elevation(),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(list.id) {
                awaitEachGesture {
                    press = awaitFirstDown(requireUnconsumed = false).position
                }
            },
        leadingContent = { ListDot(list.colorIndex) },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (list.pinned) {
                    Icon(
                        painterResource(R.drawable.ic_push_pin),
                        contentDescription = "Pinned",
                        modifier = Modifier.size(15.dp),
                        tint = onSurfaceVariant,
                    )
                }
                if (count > 0) {
                    Text(
                        "$count",
                        style = MaterialTheme.typography.labelLarge,
                        color = onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    null,
                    tint = onSurfaceVariant,
                )
            }
        },
    ) {
        Text(list.name)
    }
}
