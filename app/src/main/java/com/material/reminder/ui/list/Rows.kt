package com.material.reminder.ui.list

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.material.reminder.R
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.RepeatPreset
import com.material.reminder.domain.NextTrigger
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.RoundCheckbox
import com.material.reminder.ui.repeatSuffix
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    onComplete: () -> Unit,
    onUncheck: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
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
    val enter = remember { Animatable(if (growIn) 0f else 1f) }
    LaunchedEffect(enter) {
        if (growIn) enter.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 420f))
    }

    AnimatedVisibility(
        visible = !leaving,
        // Tick / untick: glide out to the left; animateItem closes the gap behind the
        // row once the write drops it from the section.
        exit = slideOutHorizontally(animationSpec = spring(dampingRatio = 1f, stiffness = 600f)) { -it } +
            fadeOut(animationSpec = tween(220)),
    ) {
        SegmentedListItem(
            onClick = onEdit,
            shapes = ListItemDefaults.segmentedShapes(position, sectionSize),
            // Stock segmented fill is plain `surface` — invisible on this page; keep the
            // app's established tonal row fill under the segmented geometry.
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                    onCheckedChange = { if (checked) onUncheck() else onComplete() },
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
                Text(
                    text = when {
                        at == null && deadOneShot ->
                            // Missed while away: show the date it was actually set for.
                            NextTrigger.wallClock(reminder)
                                .toLocalDate()
                                .format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())) +
                                " • Overdue"
                        at == null -> "No scheduled time"
                        overdue -> "Overdue · ${DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)}"
                        else -> DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)
                            .toString() + repeatSuffix(reminder.repeat, reminder.repeatAnchor)
                    },
                    color = if (overdue || deadOneShot) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            },
            trailingContent = {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                }
            },
        ) {
            Text(
                text = reminder.title,
                color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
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
        onLongClickLabel = "Group options",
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
