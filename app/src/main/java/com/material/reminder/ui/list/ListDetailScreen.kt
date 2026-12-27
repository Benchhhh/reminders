package com.material.reminder.ui.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
    highlightReminderId: Long? = null,
    leftHanded: Boolean = false,
    inlineBar: Boolean = false,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Reminder) -> Unit,
    onComplete: (Long) -> Unit,
    onUncheck: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onToggleCompleted: () -> Unit,
    onToggleDeleted: () -> Unit = {},
    onUndelete: (Long) -> Unit = {},
    /** The single move gesture: toDeleted picks down (tick) or up (uncheck). */
    onMove: (Reminder, Boolean) -> Unit,
) {
    val upcoming = state.upcoming.filter { it.listId == list.id }
    val completed = state.completed.filter { it.listId == list.id }
    val deleted = state.deleted.filter { it.listId == list.id }

    // On the system-hosted "Scheduled" page, preview rows belong to their series'
    // group: show that group's name above the row instead of repeating "Scheduled".
    val scheduledHost = list.isSystem
    // Owner lookup covers completed rows too: once a series is completed its
    // mirror's overline must still name the group, not go blank. O(1) map built
    // once per recomposition instead of scanning per row.
    val byId = (state.upcoming + state.completed).associateBy { it.id }
    fun ownerName(r: Reminder): String {
        val owner = r.mirrorOf?.let { mid -> byId[mid] }
        return state.lists.firstOrNull { it.id == owner?.listId }?.name.orEmpty()
    }

    Scaffold(
        // Same home-screen mirror: the dial side keeps the button, so the group
        // page's add button follows the left-handed preference too.
        floatingActionButtonPosition =
            if (leftHanded) FabPosition.Start else FabPosition.End,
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
            if (!list.isSystem) {
                if (inlineBar) {
                    // Inline preference: the home bar's + segment stands alone here —
                    // same 48 dp tonal circle and springy press as the inline add,
                    // no dial so no Add→Close morph.
                    AddSegment(open = false, onClick = onAdd, modifier = Modifier.size(48.dp))
                } else {
                    // Same press squash as the home SpeedDialFab (0.88 on a spring), without
                    // its shape morph or Add→Close glyph swap: this FAB acts immediately.
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed) 0.88f else 1f,
                        animationSpec = spring(dampingRatio = 0.6f),
                        label = "fab-press-scale",
                    )
                    LargeFloatingActionButton(
                        onClick = onAdd,
                        interactionSource = interactionSource,
                        modifier = Modifier.graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "New reminder")
                    }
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
                        "Nothing in this list.",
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
                    highlight = r.id == highlightReminderId,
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
                onToggleDeleted = onToggleDeleted,
                onUndelete = onUndelete,
                deleted = deleted,
                onEdit = onEdit,
                onDelete = onDelete,
                onMove = onMove,
            )
        }
    }
}
