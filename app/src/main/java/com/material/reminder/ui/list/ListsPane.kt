package com.material.reminder.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.ListEditorDialog
import com.material.reminder.ui.RemindersViewModel
import kotlin.math.roundToInt

/**
 * "My Lists" supporting pane — the left column of the wide (tablet/desktop)
 * layout. Home keeps its in-feed group section on phones; on wide screens the
 * groups live here permanently, always visible beside the content pane.
 * Same rows, long-press menu and dialogs as the home feed. While a group page
 * covers the content pane, a tap anywhere here that is not another group row
 * closes that page again ([onDismissPage]); tapping a different row just swaps
 * the page's content.
 */
@Composable
fun ListsPane(
    state: RemindersViewModel.UiState,
    /** True while a group page covers the content pane: blank taps close it. */
    pageOpen: Boolean,
    onDismissPage: () -> Unit,
    onOpenList: (Long) -> Unit,
    onNewGroup: () -> Unit,
    onOpenSettings: () -> Unit,
    onListRename: (id: Long, name: String, colorIndex: Int) -> Unit,
    onListDuplicate: (Long) -> Unit,
    onListPin: (ReminderList) -> Unit,
    onListDelete: (ReminderList) -> Unit,
    onListReorder: (List<Long>) -> Unit,
) {
    // Long-press context menu over a group row + the dialogs/sheet it opens —
    // the same local wiring the home feed runs, per-pane state.
    var listMenu by remember { mutableStateOf<PaneMenuAnchor?>(null) }
    var editTarget by remember { mutableStateOf<ReminderList?>(null) }
    var deleteTarget by remember { mutableStateOf<ReminderList?>(null) }
    var moveOpen by remember { mutableStateOf(false) }
    // Overlay root for the context menu (press point is in window-root coords;
    // the menu draws inside this Box, so it needs its own size).
    val containerSize = remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .onGloballyPositioned { containerSize.value = it.size }
            // Blank/header taps fall through to this layer and close the open
            // group page; the clickable rows consume their own taps first.
            .clickable(
                enabled = pageOpen,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismissPage,
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 100.dp)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "My Lists",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onNewGroup) {
                    Icon(Icons.Rounded.Add, contentDescription = "New list")
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
            state.lists.forEachIndexed { index, l ->
                val rowRoot = remember(l.id) { mutableStateOf(IntOffset.Zero) }
                Box(
                    Modifier.onGloballyPositioned { c ->
                        val o = c.localToRoot(Offset.Zero)
                        rowRoot.value = IntOffset(o.x.roundToInt(), o.y.roundToInt())
                    },
                ) {
                    ListRow(
                        list = l,
                        position = index,
                        sectionSize = state.lists.size,
                        count = state.upcoming.count { it.listId == l.id },
                        onClick = { onOpenList(l.id) },
                        onLongPress = { p ->
                            val root = rowRoot.value
                            listMenu = PaneMenuAnchor(
                                l,
                                IntOffset(
                                    (root.x + p.x).roundToInt(),
                                    (root.y + p.y).roundToInt(),
                                ),
                            )
                        },
                    )
                }
                if (index < state.lists.lastIndex) {
                    // Same gap the phone feed's LazyColumn puts between rows
                    // (verticalArrangement = spacedBy(ListItemDefaults.SegmentedGap)).
                    Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                }
            }
        }

        listMenu?.let { m ->
            ListContextMenu(
                list = state.lists.firstOrNull { it.id == m.list.id } ?: m.list,
                press = m.at,
                container = containerSize.value,
                onDismiss = { listMenu = null },
                onEdit = {
                    editTarget = state.lists.firstOrNull { it.id == m.list.id } ?: m.list
                    listMenu = null
                },
                onDuplicate = { onListDuplicate(m.list.id); listMenu = null },
                onMove = { moveOpen = true; listMenu = null },
                onPin = {
                    state.lists.firstOrNull { it.id == m.list.id }?.let(onListPin)
                    listMenu = null
                },
                onDelete = {
                    deleteTarget = state.lists.firstOrNull { it.id == m.list.id } ?: m.list
                    listMenu = null
                },
            )
        }
        editTarget?.let { t ->
            ListEditorDialog(
                title = "Edit list",
                initialName = t.name,
                initialColorIndex = t.colorIndex,
                confirmLabel = "Save",
                onDismiss = { editTarget = null },
                onConfirm = { n, c ->
                    onListRename(t.id, n, c)
                    editTarget = null
                },
            )
        }
        deleteTarget?.let { t ->
            val members = state.upcoming.count { it.listId == t.id } +
                state.completed.count { it.listId == t.id }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete list?") },
                text = {
                    Text(
                        if (members > 0) {
                            "\u201C${t.name}\u201D and its $members reminder${if (members == 1) "" else "s"} " +
                                "will be deleted. This can\u2019t be undone."
                        } else {
                            "\u201C${t.name}\u201D will be deleted. This can\u2019t be undone."
                        },
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { onListDelete(t); deleteTarget = null },
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) { Text("Delete") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
                },
            )
        }
        if (moveOpen) {
            MoveListsSheet(
                lists = state.lists,
                onDismiss = { moveOpen = false },
                onReorder = onListReorder,
            )
        }
    }
}

/** Long-press menu state for the pane: group + press point, window-root coords. */
private data class PaneMenuAnchor(val list: ReminderList, val at: IntOffset)
