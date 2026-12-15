package com.material.reminder.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.material.reminder.data.Reminder
import com.material.reminder.ui.RemindersViewModel

/**
 * The bottom toggle group and its rows. Completed and Deleted share ONE button
 * group: the two halves touch with straight vertical sides (fully rounded outer
 * ends — the chip pair from the inline search/add bar), each half weight 1, the
 * pair spanning the same width as the reminder rows above. When only one kind of
 * row exists it gets the full-width pill alone. Only one section expands at a
 * time — the view-model collapses the other when one opens. Rows reuse the home
 * row so both sections keep the segmented look; in the Deleted section the
 * checkbox is inert (un-deleting is not a thing yet) and the trash icon removes
 * the row for good.
 * Internal: shared with the group pages.
 */
fun LazyListScope.completedSection(
    completed: List<Reminder>,
    deleted: List<Reminder>,
    state: RemindersViewModel.UiState,
    listNameFor: (Reminder) -> String,
    onToggleCompleted: () -> Unit,
    onToggleDeleted: () -> Unit,
    onUncheck: (Long) -> Unit,
    onEdit: (Reminder) -> Unit,
    onDelete: (Long) -> Unit,
) {
    if (completed.isEmpty() && deleted.isEmpty()) return
    item {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), // same slit as the inline bar
        ) {
            val both = completed.isNotEmpty() && deleted.isNotEmpty()
            val colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (completed.isNotEmpty()) {
                FilledTonalButton(
                    onClick = onToggleCompleted,
                    colors = colors,
                    // Straight vertical sides where the pair touches (RoundedCornerShape
                    // percents: topStart, topEnd, bottomStart, bottomEnd).
                    shape = if (both) RoundedCornerShape(50, 0, 50, 0) else RoundedCornerShape(50),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (state.showCompleted) "Hide completed"
                        else "Completed (${completed.size})",
                    )
                }
            }
            if (deleted.isNotEmpty()) {
                FilledTonalButton(
                    onClick = onToggleDeleted,
                    colors = colors,
                    shape = if (both) RoundedCornerShape(0, 50, 0, 50) else RoundedCornerShape(50),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (state.showDeleted) "Hide deleted"
                        else "Deleted (${deleted.size})",
                    )
                }
            }
        }
    }
    if (state.showCompleted) {
        itemsIndexed(completed, key = { _, r -> "c-${r.id}" }) { index, r ->
            ReminderRow(
                reminder = r,
                listName = listNameFor(r),
                position = index,
                sectionSize = completed.size,
                modifier = Modifier.animateItem(),
                checked = true,
                leaving = false,
                growIn = r.id in state.justCompleted,
                onComplete = {},
                onUncheck = { onUncheck(r.id) },
                onEdit = { onEdit(r) },
                onDelete = { onDelete(r.id) },
            )
        }
    }
    if (state.showDeleted) {
        itemsIndexed(deleted, key = { _, r -> "d-${r.id}" }) { index, r ->
            ReminderRow(
                reminder = r,
                listName = listNameFor(r),
                position = index,
                sectionSize = deleted.size,
                modifier = Modifier.animateItem(),
                checked = true,
                leaving = false,
                growIn = false,
                // Inert checkbox: a deleted row cannot be un-ticked back to life here.
                onComplete = {},
                onUncheck = {},
                onEdit = { onEdit(r) },
                onDelete = { onDelete(r.id) },
            )
        }
    }
}
