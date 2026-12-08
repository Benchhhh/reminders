package com.bence.remindme.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.SpeedDialFab
import java.time.LocalDate
import java.time.ZoneId

/**
 * Home tab: the collapsing app bar says "Today", and the day's reminders (overdue
 * included, Apple-style) sit right under it in a tonal card. Groups follow as compact
 * rows in their own card. Search lives behind an app-bar icon and flattens the list.
 * Cards use surfaceContainer tones per M3 elevation (tonal, not shadowed).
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
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searching = searchOpen || state.query.isNotBlank()
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchOpen) { if (searchOpen) searchFocus.requestFocus() }

    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = { Text("Today", style = MaterialTheme.typography.headlineLarge) },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) onQuery("")
                    }) {
                        Icon(
                            if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search",
                        )
                    }
                },
            )
        },
        floatingActionButton = { SpeedDialFab(onNewGroup = onNewGroup, onNewReminder = onAdd) },
    ) { padding ->
        val now = remember { System.currentTimeMillis() }
        val endOfToday = remember {
            LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }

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
            if (searching) {
                item {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQuery,
                        placeholder = { Text("Search reminders") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                    )
                }
                if (state.upcoming.isEmpty()) {
                    item {
                        SubduedNote(
                            if (state.query.isBlank()) "Start typing to search."
                            else "Nothing matches “${state.query}”.",
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                items(state.upcoming, key = { "r-${it.id}" }) { r ->
                    TonalCard {
                        ReminderRow(
                            reminder = r,
                            listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                            onComplete = { onComplete(r.id) },
                            onEdit = { onEdit(r) },
                            onDelete = { onDelete(r.id) },
                        )
                    }
                }
            } else {
                val today = state.upcoming.filter { r ->
                    val at = r.nextTriggerAt
                    at != null && at < endOfToday // includes overdue — Apple folds them into Today
                }

                // Today sits at the very top, under the app-bar title.
                item {
                    TonalCard {
                        if (today.isEmpty()) {
                            SubduedNote("Nothing due today.", modifier = Modifier.padding(16.dp))
                        } else {
                            today.forEach { r ->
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
                }

                item { SectionHeader("My Lists", modifier = Modifier.padding(top = 8.dp)) }
                item {
                    TonalCard {
                        state.lists.forEach { l ->
                            ListRow(
                                list = l,
                                count = state.upcoming.count { it.listId == l.id },
                                onClick = { onOpenList(l.id) },
                            )
                        }
                    }
                }

                if (state.completed.isNotEmpty()) {
                    item {
                        TextButton(onClick = onToggleCompleted, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) {
                            Text(if (state.showCompleted) "Hide completed" else "Completed (${state.completed.size})")
                        }
                    }
                    if (state.showCompleted) {
                        item {
                            TonalCard {
                                state.completed.forEach { r ->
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
    }
}

/** M3 elevated surface: tonal container + rounded shape, no drop shadow. */
@Composable
fun TonalCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column { content() }
    }
}

@Composable
private fun SubduedNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
