package com.material.reminder.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import com.material.reminder.R
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.SheetPredictiveBack

private val MoveRowHeight = 64.dp
private val MoveRowGap = 4.dp

/**
 * Move sheet for "My Lists": press a row and drag straight away (no long-press) to a new
 * slot. The draft order commits when the sheet closes (swipe, scrim tap, or back).
 *
 * Reorder fires when the dragged row's center passes the neighbor's center; the layout
 * slot jump is cancelled out by adjusting [dragShift] by exactly one pitch (row height +
 * gap), so the row under the finger never twitches. The dragged row also opts out of
 * [animateItem] — animating the slot move on top of that compensation is what made the
 * old version jitter. (Row drags consume the pointer, so with many groups the sheet's
 * own scroll is only reachable from the title area; fine for personal list counts.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveListsSheet(
    lists: List<ReminderList>,
    onDismiss: () -> Unit,
    onReorder: (List<Long>) -> Unit,
) {
    val order = remember { mutableStateListOf<ReminderList>().apply { addAll(lists) } }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragShift by remember { mutableFloatStateOf(0f) }
    val pitch = with(LocalDensity.current) { (MoveRowHeight + MoveRowGap).toPx() }
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    // Commit the draft on EVERY exit, not only the sheet's own onDismissRequest:
    // parent-side removal (back handling, process death) disposed the sheet with
    // the reorder silently dropped. Idempotent — the dismiss path re-committing
    // the same order is a no-op.
    DisposableEffect(Unit) {
        onDispose { onReorder(order.map { it.id }) }
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val sheetScope = rememberCoroutineScope()
    // Animate the sheet down first; only unmount once it is fully hidden. The
    // draft commit already lives in the DisposableEffect above (fires on dispose).
    val closeSheet: () -> Unit = {
        sheetScope.launch { sheetState.hide() }
            .invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }
    // Predictive back, same treatment as the editor sheet: the gesture pulls the
    // sheet straight down with the finger (translationY = progress × sheet height),
    // an early release eases it back up, and a commit runs the very same
    // slide-down close as drag-to-dismiss. See [SheetPredictiveBack].
    val backProgress = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableStateOf(0) }
    ModalBottomSheet(
        onDismissRequest = closeSheet,
        sheetState = sheetState,
        modifier = Modifier
            .onSizeChanged { sheetHeightPx = it.height }
            .graphicsLayer { translationY = backProgress.value * sheetHeightPx },
    ) {
        SheetPredictiveBack(
            onProgress = { p -> sheetScope.launch { backProgress.snapTo(p) } },
            onCancel = { sheetScope.launch { backProgress.animateTo(0f, tween(200)) } },
            onCommit = closeSheet,
        )
        Text(
            "Move lists",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp),
        )
        Text(
            "Drag a list to a new spot.",
            style = MaterialTheme.typography.bodyMedium,
            color = onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(MoveRowGap),
        ) {
            items(order, key = { it.id }) { l ->
                val dragged = l.id == draggingId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(MoveRowHeight)
                        .zIndex(if (dragged) 1f else 0f)
                        .then(if (dragged) Modifier else Modifier.animateItem())
                        .graphicsLayer { translationY = if (dragged) dragShift else 0f }
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (dragged) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                        .padding(horizontal = 12.dp)
                        .pointerInput(l.id) {
                            detectDragGestures(
                                onDragStart = { draggingId = l.id; dragShift = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragShift += amount.y
                                    val i = order.indexOfFirst { it.id == l.id }
                                    if (dragShift > pitch / 2f && i < order.lastIndex) {
                                        order.add(i + 1, order.removeAt(i))
                                        dragShift -= pitch
                                    } else if (dragShift < -pitch / 2f && i > 0) {
                                        order.add(i - 1, order.removeAt(i))
                                        dragShift += pitch
                                    }
                                },
                                onDragEnd = { draggingId = null },
                                onDragCancel = { draggingId = null },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_drag_handle),
                        contentDescription = null,
                        tint = onSurfaceVariant,
                    )
                    ListDot(l.colorIndex)
                    Text(
                        l.name,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (l.pinned) {
                        Icon(
                            painterResource(R.drawable.ic_push_pin),
                            contentDescription = "Pinned",
                            modifier = Modifier.size(16.dp),
                            tint = onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
