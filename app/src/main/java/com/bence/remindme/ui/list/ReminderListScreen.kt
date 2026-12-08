package com.bence.remindme.ui.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import android.text.format.DateUtils
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.repeatSuffix

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReminderListScreen(
    state: RemindersViewModel.UiState,
    onAdd: () -> Unit,
    onEdit: (Reminder) -> Unit,
    onComplete: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onQuery: (String) -> Unit,
    onListFilter: (Long?) -> Unit,
    onToggleCompleted: () -> Unit,
) {
    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = { Text("RemindMe") },
                actions = { ListFilterMenu(state.lists, state.listFilter, onListFilter) },
            )
        },
        floatingActionButton = {
            LargeFloatingActionButton(onClick = onAdd) {
                Icon(Icons.Rounded.Add, contentDescription = "New reminder")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQuery,
                    placeholder = { Text("Search") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            if (state.upcoming.isEmpty()) {
                item {
                    Text(
                        "Nothing coming up.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 48.dp, bottom = 24.dp),
                    )
                }
            }
            items(state.upcoming, key = { it.id }) { r ->
                ReminderRow(
                    reminder = r,
                    listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                    onComplete = { onComplete(r.id) },
                    onEdit = { onEdit(r) },
                    onDelete = { onDelete(r.id) },
                )
            }
            if (state.completed.isNotEmpty()) {
                item {
                    TextButton(onClick = onToggleCompleted, modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            if (state.showCompleted) "Hide completed"
                            else "Completed (${state.completed.size})"
                        )
                    }
                }
                if (state.showCompleted) {
                    items(state.completed, key = { it.id }) { r ->
                        ReminderRow(
                            reminder = r,
                            listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                            onComplete = {},
                            onEdit = { onEdit(r) },
                            onDelete = { onDelete(r.id) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderRow(
    reminder: Reminder,
    listName: String,
    onComplete: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    val at = reminder.nextTriggerAt
    val overdue = !reminder.done && at != null && at < now

    ListItem(
        modifier = Modifier.clickable(onClick = onEdit),
        leadingContent = {
            Checkbox(
                checked = reminder.done,
                onCheckedChange = { if (!reminder.done) onComplete() },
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
    ) {
        Text(
            text = reminder.title,
            color = if (reminder.done) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            textDecoration = if (reminder.done) TextDecoration.LineThrough else null,
        )
    }
}

@Composable
private fun ListFilterMenu(
    lists: List<ReminderList>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Filter by list")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("All lists") },
            leadingIcon = if (selected == null) {
                { Icon(Icons.Rounded.Check, contentDescription = null) }
            } else {
                null
            },
            onClick = {
                onSelect(null)
                expanded = false
            },
        )
        lists.forEach { l ->
            DropdownMenuItem(
                text = { Text(l.name) },
                leadingIcon = if (selected == l.id) {
                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                } else {
                    null
                },
                onClick = {
                    onSelect(l.id)
                    expanded = false
                },
            )
        }
    }
}
