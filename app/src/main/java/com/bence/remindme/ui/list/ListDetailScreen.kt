package com.bence.remindme.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.listColor

/** One group: its upcoming reminders, then completed under a toggle. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListDetailScreen(
    list: ReminderList,
    state: RemindersViewModel.UiState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Reminder) -> Unit,
    onComplete: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onToggleCompleted: () -> Unit,
) {
    val upcoming = state.upcoming.filter { it.listId == list.id }
    val completed = state.completed.filter { it.listId == list.id }
    val accent = listColor(list.colorIndex)

    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = { Text(list.name, color = accent, style = MaterialTheme.typography.headlineLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                TonalCard {
                    if (upcoming.isEmpty()) {
                        Text(
                            "Nothing in this group.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    upcoming.forEach { r ->
                        ReminderRow(
                            reminder = r,
                            listName = "",
                            onComplete = { onComplete(r.id) },
                            onEdit = { onEdit(r) },
                            onDelete = { onDelete(r.id) },
                        )
                    }
                }
            }
            if (completed.isNotEmpty()) {
                item {
                    TextButton(onClick = onToggleCompleted, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) {
                        Text(if (state.showCompleted) "Hide completed" else "Completed (${completed.size})")
                    }
                }
                if (state.showCompleted) {
                    item {
                        TonalCard {
                            completed.forEach { r ->
                                ReminderRow(
                                    reminder = r,
                                    listName = "",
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
}
