package com.bence.remindme.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.SpeedDialFab
import java.time.LocalDate
import java.time.ZoneId

/**
 * Home tab in Apple Reminders shape: search, a Today section (overdue folds into it),
 * then every group as a compact row. Searching replaces both sections with flat results.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: RemindersViewModel.UiState,
    onAdd: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenList: (Long) -> Unit,
    onEdit: (Reminder) -> Unit,
    onComplete: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onQuery: (String) -> Unit,
    onToggleCompleted: () -> Unit,
) {
    Scaffold(
        topBar = { MediumTopAppBar(title = { Text("RemindMe") }) },
        floatingActionButton = { SpeedDialFab(onNewGroup = onNewGroup, onNewReminder = onAdd) },
    ) { padding ->
        val now = remember { System.currentTimeMillis() }
        val endOfToday = remember {
            LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        val searching = state.query.isNotBlank()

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

            if (searching) {
                item { SectionHeader("Results") }
                if (state.upcoming.isEmpty()) {
                    item { SubduedNote("Nothing matches “${state.query}”.") }
                }
                items(state.upcoming, key = { "r-${it.id}" }) { r ->
                    ReminderRow(
                        reminder = r,
                        listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                        onComplete = { onComplete(r.id) },
                        onEdit = { onEdit(r) },
                        onDelete = { onDelete(r.id) },
                    )
                }
            } else {
                val today = state.upcoming.filter { r ->
                    val at = r.nextTriggerAt
                    at != null && at < endOfToday // includes overdue — Apple folds them into Today
                }
                item { SectionHeader("Today") }
                if (today.isEmpty()) {
                    item { SubduedNote("Nothing due today.") }
                }
                items(today, key = { "r-${it.id}" }) { r ->
                    ReminderRow(
                        reminder = r,
                        listName = "",
                        onComplete = { onComplete(r.id) },
                        onEdit = { onEdit(r) },
                        onDelete = { onDelete(r.id) },
                    )
                }

                item { SectionHeader("My Lists") }
                // Namespaced keys: list ids and reminder ids share one key space per
                // LazyColumn, and both start at 1 — "l-1" vs "r-1" keeps them apart.
                items(state.lists, key = { "l-${it.id}" }) { l ->
                    ListRow(
                        list = l,
                        count = state.upcoming.count { it.listId == l.id },
                        onClick = { onOpenList(l.id) },
                    )
                }

                if (state.completed.isNotEmpty()) {
                    item {
                        TextButton(onClick = onToggleCompleted, modifier = Modifier.padding(top = 20.dp, start = 4.dp)) {
                            Text(if (state.showCompleted) "Hide completed" else "Completed (${state.completed.size})")
                        }
                    }
                    if (state.showCompleted) {
                        items(state.completed, key = { "r-${it.id}" }) { r ->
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
}

@Composable
private fun SubduedNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp, start = 8.dp),
    )
}
