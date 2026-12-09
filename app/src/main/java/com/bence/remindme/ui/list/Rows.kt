package com.bence.remindme.ui.list

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import com.bence.remindme.ui.ListDot
import com.bence.remindme.ui.RoundCheckbox
import com.bence.remindme.ui.repeatSuffix

/** Section label above a run of rows, Apple-Reminders style. */
@Composable
fun SectionHeader(title: String, tint: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = tint,
        modifier = modifier.padding(start = 8.dp, top = 16.dp, bottom = 2.dp),
    )
}

/**
 * One reminder as its own tappable card (M3 tonal elevation, no shadow): checkbox,
 * title, relative time / overdue, delete. The card IS the click target.
 * [checked] may lead the DB during the completion hold; [leaving] plays shrink-out,
 * [growIn] scale-grows the card in (used when it lands in the completed section).
 */
@Composable
fun ReminderRow(
    reminder: Reminder,
    listName: String,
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

    val enter = remember { Animatable(if (growIn) 0f else 1f) }
    LaunchedEffect(enter) {
        if (growIn) enter.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f))
    }

    AnimatedVisibility(
        visible = !leaving,
        exit = shrinkOut(animationSpec = tween(380)) + fadeOut(animationSpec = tween(260)),
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = enter.value
                    scaleY = enter.value
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onEdit),
                // Express ListItem paints its own tonal container by default — flatten it
                // so the parent Surface's fill is what shows.
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                headlineContent = {
                    Text(
                        text = reminder.title,
                        color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                        textDecoration = if (checked) TextDecoration.LineThrough else null,
                    )
                },
                leadingContent = {
                    RoundCheckbox(
                        checked = checked,
                        onCheckedChange = { if (checked) onUncheck() else onComplete() },
                    )
                },
                overlineContent = {
                    if (listName.isNotEmpty()) Text(listName, style = MaterialTheme.typography.labelSmall)
                },
                supportingContent = {
                    Text(
                        text = when {
                            at == null -> "No scheduled time"
                            overdue -> "Overdue · ${DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)}"
                            else -> DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)
                                .toString() + repeatSuffix(reminder.repeat, reminder.repeatAnchor)
                        },
                        color = if (overdue) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                },
                trailingContent = {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                },
            )
        }
    }
}

/**
 * Compact group row — same surface tone as the speed-dial chips so the home list
 * and the + menu read as one family. Dot, name, count, chevron.
 */
@Composable
fun ListRow(list: ReminderList, count: Int, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            headlineContent = { Text(list.name) },
            leadingContent = { ListDot(list.colorIndex) },
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (count > 0) {
                        Text(
                            "$count",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}
