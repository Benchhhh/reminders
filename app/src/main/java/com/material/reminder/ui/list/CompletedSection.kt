package com.material.reminder.ui.list

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.material.reminder.data.Reminder
import com.material.reminder.ui.RemindersViewModel

/** Collapsed completed-reminders section, shared by home and the group detail screen. */
fun LazyListScope.completedSection(
    completed: List<Reminder>,
    state: RemindersViewModel.UiState,
    listNameFor: (Reminder) -> String,
    onToggleCompleted: () -> Unit,
    onUncheck: (Long) -> Unit,
    onEdit: (Reminder) -> Unit,
    onDelete: (Long) -> Unit,
) {
    if (completed.isEmpty()) return
    item {
        // Filled tonal with a surface-container plate: the subtle M3 tonal-elevation
        // tint (not the saturated secondaryContainer default) — reads as a control
        // without pulling focus from the live reminders.
        FilledTonalButton(
            onClick = onToggleCompleted,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            modifier = Modifier.padding(top = 8.dp, start = 4.dp),
        ) {
            Text(if (state.showCompleted) "Hide completed" else "Completed (${completed.size})")
        }
    }
    if (state.showCompleted) {
        // "c-" prefix: completed + pending come from SEPARATE combined flows, so
        // during complete/uncheck an id can transiently appear in both; sharing
        // the "r-" key would crash LazyColumn with a duplicate key.
        itemsIndexed(completed, key = { _, x -> "c-${x.id}" }) { index, r ->
            ReminderRow(
                reminder = r,
                listName = listNameFor(r),
                position = index,
                sectionSize = completed.size,
                modifier = Modifier.animateItem(),
                leaving = r.id in state.exiting,
                growIn = r.id in state.justCompleted,
                onComplete = {},
                onUncheck = { onUncheck(r.id) },
                onEdit = { onEdit(r) },
                onDelete = { onDelete(r.id) },
            )
        }
    }
}
