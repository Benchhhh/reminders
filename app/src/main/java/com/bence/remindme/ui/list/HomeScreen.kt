package com.bence.remindme.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.SpeedDialFab
import java.time.LocalDate
import java.time.ZoneId

/**
 * Home tab: collapsing "Today" app bar, the day's reminders (overdue folded in,
 * Apple-style) first, then the groups. Every row is its own tonal card with gaps.
 * Search is a persistent pill docked along the bottom, from the screen edge up to
 * the speed dial — tapping it focuses the field in place; no popup.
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
    val searching = state.query.isNotBlank()

    Scaffold(
        topBar = {
            MediumTopAppBar(title = { Text("Today", style = MaterialTheme.typography.headlineLarge) })
        },
        floatingActionButton = { SpeedDialFab(onNewGroup = onNewGroup, onNewReminder = onAdd) },
    ) { padding ->
        val endOfToday = remember {
            LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    // clear the bottom search pill + the speed dial
                    bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (searching) {
                    if (state.upcoming.isEmpty()) {
                        item { SubduedNote("Nothing matches “${state.query}”.", start = 8.dp) }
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

                    if (today.isEmpty()) {
                        item { SubduedNote("Nothing due today.", start = 8.dp) }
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
                    items(state.lists, key = { "l-${it.id}" }) { l ->
                        ListRow(
                            list = l,
                            count = state.upcoming.count { it.listId == l.id },
                            onClick = { onOpenList(l.id) },
                        )
                    }

                    if (state.completed.isNotEmpty()) {
                        item {
                            TextButton(onClick = onToggleCompleted, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) {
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

            // Persistent search pill: edge-to-FAB, icon integrated, focus in place.
            SearchPill(
                query = state.query,
                onQuery = onQuery,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 132.dp, // Large FAB (96) + its margin (16) + gap (20)
                        bottom = padding.calculateBottomPadding() + 16.dp,
                    ),
            )
        }
    }
}

/** M3 search bar as a tonal pill: leading search icon, inline field, clear action. */
@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "Search",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
            }
        }
    }
}

@Composable
private fun SubduedNote(text: String, start: Dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = start, top = 4.dp, bottom = 4.dp),
    )
}
