package com.material.reminder.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.material.reminder.data.Reminder
import com.material.reminder.ui.RowCheckState
import com.material.reminder.ui.RemindersViewModel
import kotlin.math.min

/** The one move gesture of the v16 sections: [toDeleted] true is the Completed
 *  row's tick (down to Deleted), false is a Completed-origin tombstone's uncheck
 *  (back up to Completed). A named type so call sites may use `toDeleted = …`. */
typealias OnMove = (reminder: Reminder, toDeleted: Boolean) -> Unit

/**
 * The collapsed Completed and Deleted sections and their rows: ONE button group —
 * the two pill toggles side by side in a single row (same total width as the
 * reminder rows above) — expanding rows in place. At most one of the two is open
 * ([RemindersViewModel] enforces the exclusion, so opening one closes the other).
 * Rows reuse the home row so both sections keep the segmented look. Internal:
 * shared with the group pages.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun LazyListScope.completedSection(
    completed: List<Reminder>,
    state: RemindersViewModel.UiState,
    listNameFor: (Reminder) -> String,
    onToggleCompleted: () -> Unit,
    onEdit: (Reminder) -> Unit,
    onDelete: (Long) -> Unit,
    deleted: List<Reminder> = emptyList(),
    onToggleDeleted: () -> Unit = {},
    onUndelete: (Long) -> Unit = {},
    /** Tapping a Completed row's checkbox (or its trailing archive box) moves the
     *  row to Deleted instead of unchecking it — the v16 tombstone tick. Uncheck on
     *  a Completed-origin tombstone is the mirror: back up to Completed, snack offered.
     *  Named type: Kotlin forbids named arguments on unnamed function-type parameters,
     *  and the call sites read best as onMove(r, toDeleted = …). */
    onMove: OnMove,
) {
    if (completed.isEmpty() && deleted.isEmpty()) return
    item {
        // The inline bar's trick, applied to the pill pair: Row weights snap when
        // a slot appears/disappears, so animate the split itself instead. The
        // surviving pill springs into the departing one's space (0.45 damping =
        // the same visible overshoot as the search bar), and the departing pill
        // blooms out in place (scaleOut) rather than sliding.
        val motion = MaterialTheme.motionScheme
        val split = animateFloatAsState(
            targetValue = when {
                completed.isEmpty() -> 0f
                deleted.isEmpty() -> 2f
                else -> 1f
            },
            animationSpec = spring(dampingRatio = 0.45f, stiffness = 300f),
            label = "pillSplit",
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).animateItem(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedVisibility(
                visible = completed.isNotEmpty(),
                enter = scaleIn(motion.fastEffectsSpec(), initialScale = 0.8f) +
                    fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastEffectsSpec()),
                // Weight must stay strictly positive and the split spring overshoots,
                // so floor at a sliver — the pill is already scaled to nothing by then.
                modifier = Modifier.weight(split.value.coerceAtLeast(0.01f)),
            ) {
                SectionToggleButton(
                    label = if (state.showCompleted) "Hide completed"
                    else "Completed (${completed.size})",
                    onClick = onToggleCompleted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AnimatedVisibility(
                visible = deleted.isNotEmpty(),
                enter = scaleIn(motion.fastEffectsSpec(), initialScale = 0.8f) +
                    fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastEffectsSpec()),
                modifier = Modifier.weight((2f - split.value).coerceAtLeast(0.01f)),
            ) {
                SectionToggleButton(
                    label = if (state.showDeleted) "Hide deleted"
                    else "Deleted (${deleted.size})",
                    onClick = onToggleDeleted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    if (state.showCompleted && completed.isNotEmpty()) {
        itemsIndexed(completed, key = { _, r -> "c-${r.id}" }) { index, r ->
            ReminderRow(
                reminder = r,
                listName = listNameFor(r),
                position = index,
                sectionSize = completed.size,
                modifier = Modifier.animateItem(),
                checked = true,
                leaving = false,
                // Expand: every row flies in from the left, 45 ms after the one
                // above it — the FAB menu's one-after-another cadence, no fold.
                // A row that just completed lands immediately: its slide is the
                // acknowledgement of the tick, not part of the section's cascade.
                growIn = true,
                enterDelayMs = if (r.id in state.justCompleted) 0 else min(index, 14) * 45,
                cascadeOnce = state.completedCascade,
                // Only rows composed while the cascade runs fly out; one scrolled
                // into view later renders settled (a fresh-completing row skips this).
                cascadeFreshMs = if (r.id in state.justCompleted) null else state.completedOpenedAtMs,
                // The tick means "move to Deleted": filled-square check, archive box.
                checkState = RowCheckState.MoveToDeleted,
                onComplete = {},
                onUncheck = { onMove(r, true) },
                onEdit = { onEdit(r) },
                onDelete = { onDelete(r.id) },
            )
        }
    }
    if (state.showDeleted && deleted.isNotEmpty()) {
        itemsIndexed(deleted, key = { _, r -> "d-${r.id}" }) { index, r ->
            ReminderRow(
                reminder = r,
                // The overline names the list a restore returns the row to.
                listName = listNameFor(r),
                position = index,
                sectionSize = deleted.size,
                modifier = Modifier.animateItem(),
                checked = r.done,
                leaving = r.id in state.exiting,
                // Same one-shot cascade as Completed, its own set and timestamp.
                growIn = true,
                enterDelayMs = min(index, 14) * 45,
                cascadeOnce = state.deletedCascade,
                cascadeFreshMs = state.deletedOpenedAtMs,
                deleted = true,
                // A tombstone whose series was checked off shows the filled-square
                // check; the restore tap un-deletes it either way.
                checkState = if (r.done) RowCheckState.MoveToDeleted else RowCheckState.Complete,
                onComplete = {},
                // "Unmark as complete" is the restore gesture on a tombstone.
                // A tombstone that came from Completed (its stamp equals completedAt)
                // moves back up with the move-back snack; any other deletes through
                // the ordinary undelete path.
                onUncheck = {
                    if (r.deletedAt != null && r.deletedAt == r.completedAt) {
                        onMove(r, false)
                    } else {
                        onUndelete(r.id)
                    }
                },
                onEdit = {},
                onDelete = {},
                onUndelete = { onUndelete(r.id) },
            )
        }
    }
}

/** One half of the Completed/Deleted button group: a tonal pill matching the
 *  rows' fill, corners fully rounded so two side by side read as one segmented pair. */
@Composable
private fun SectionToggleButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        // Single unwrapping line: while the split spring widens the surviving
        // pill, a soft-wrapping label reflows to two lines at the narrow mid
        // widths — the letters must stay on one line through the whole motion.
        Text(
            label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}
