package com.material.reminder.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.RemindersViewModel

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
    onUncheck: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onToggleCompleted: () -> Unit,
) {
    // Hardware/gesture back returns Home instead of exiting the app.
    BackHandler(onBack = onBack)

    val upcoming = state.upcoming.filter { it.listId == list.id }
    val completed = state.completed.filter { it.listId == list.id }

    // On the system-hosted "Scheduled" page, preview rows belong to their series'
    // group: show that group's name above the row instead of repeating "Scheduled".
    val scheduledHost = list.name == RemindMeRepository.SCHEDULED_LIST
    fun ownerName(r: Reminder): String {
        val owner = r.mirrorOf?.let { mid -> state.upcoming.firstOrNull { it.id == mid } }
        return state.lists.firstOrNull { it.id == owner?.listId }?.name.orEmpty()
    }

    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = {
                    // Identity badge always next to the name; the name itself stays neutral.
                    // ListDot renders the accent dot or the shape per the accessibility flag.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ListDot(list.colorIndex)
                        Spacer(Modifier.width(10.dp))
                        Text(list.name, style = MaterialTheme.typography.headlineLarge)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            // The system-hosted "Scheduled" group fills itself with previews of the
            // repeating groups; adding directly there would duplicate them.
            if (list.name != RemindMeRepository.SCHEDULED_LIST) {
                LargeFloatingActionButton(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, contentDescription = "New reminder")
                }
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
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (upcoming.isEmpty()) {
                item {
                    Text(
                        "Nothing in this group.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp, start = 8.dp),
                    )
                }
            }
            itemsIndexed(upcoming, key = { _, x -> "r-${x.id}" }) { index, r ->
                ReminderRow(
                    reminder = r,
                    listName = if (scheduledHost) ownerName(r) else "",
                    position = index,
                    sectionSize = upcoming.size,
                    modifier = Modifier.animateItem(),
                    checked = r.done || r.id in state.pendingDone,
                    leaving = r.id in state.exiting,
                    growIn = r.id in state.justCompleted,
                    onComplete = { onComplete(r.id) },
                    onUncheck = { onUncheck(r.id) },
                    onEdit = { onEdit(r) },
                    onDelete = { onDelete(r.id) },
                )
            }
            completedSection(
                completed = completed,
                state = state,
                listNameFor = { r -> if (scheduledHost) ownerName(r) else "" },
                onToggleCompleted = onToggleCompleted,
                onUncheck = onUncheck,
                onEdit = onEdit,
                onDelete = onDelete,
            )
        }
    }
}
