package com.bence.remindme.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.RemindersViewModel
import com.bence.remindme.ui.SpeedDialFab
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home tab. The day's reminders (overdue folded in, Apple-style) lead under a big
 * scrolling "Today + date" title; groups follow. Every row is its own rounded card.
 * The search pill is docked at the bottom edge-to-FAB; tapping it expands the pill
 * across the full width (covering the speed dial, which scales away) and focuses the
 * field in place — a tap anywhere outside pops it back. imePadding keeps the pill
 * above the on-screen keyboard.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: RemindersViewModel.UiState,
    onAdd: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenList: (Long) -> Unit,
    onEdit: (Reminder) -> Unit,
    onComplete: (Long) -> Unit,
    onUncheck: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onQuery: (String) -> Unit,
    onToggleCompleted: () -> Unit,
) {
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val searching = state.query.isNotBlank()
    val motion = MaterialTheme.motionScheme
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchActive) { if (searchActive) searchFocus.requestFocus() }
    val pillEnd by animateDpAsState(
        if (searchActive) 16.dp else 132.dp, // 132 = Large FAB (96) + its margin (16) + gap (20)
        // Underdamped spring: the pill overshoots a touch and settles.
        spring(dampingRatio = 0.35f, stiffness = 240f),
        label = "searchPillEnd",
    )

    Scaffold(
        floatingActionButton = {
            AnimatedVisibility(
                visible = !searchActive,
                enter = scaleIn(motion.fastEffectsSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                SpeedDialFab(onNewGroup = onNewGroup, onNewReminder = onAdd)
            }
        },
    ) { _ ->
        val endOfToday = remember {
            LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        val dateLabel = remember {
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
        }

        // safeDrawingPadding consumes status/nav bars first so imePadding adds only
        // the keyboard height on top — without this the pill double-counts the nav
        // bar and floats a bar's-height too high above the keyboard.
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 12.dp,
                    bottom = 96.dp, // clear pill + dial
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                item {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Today",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp),
                        )
                        Text(
                            dateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                }

                if (searching) {
                    if (state.upcoming.isEmpty()) {
                        item {
                            SubduedNote(
                                if (state.query.isBlank()) "Nothing to search through."
                                else "Nothing matches “${state.query}”.",
                                start = 8.dp,
                            )
                        }
                    }
                    itemsIndexed(state.upcoming, key = { _, x -> "r-${x.id}" }) { index, r ->
                        ReminderRow(
                            reminder = r,
                            listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                            position = index,
                            sectionSize = state.upcoming.size,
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
                } else {
                    val today = state.upcoming.filter { r ->
                        val at = r.nextTriggerAt
                        at != null && at < endOfToday // includes overdue — Apple folds them into Today
                    }

                    if (today.isEmpty()) {
                        item { SubduedNote("Nothing due today.", start = 8.dp) }
                    }
                    itemsIndexed(today, key = { _, x -> "r-${x.id}" }) { index, r ->
                        ReminderRow(
                            position = index,
                            sectionSize = today.size,
                            reminder = r,
                            listName = "",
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

                    item { SectionHeader("My Lists") }
                    itemsIndexed(state.lists, key = { _, x -> "l-${x.id}" }) { index, l ->
                        ListRow(
                            list = l,
                            position = index,
                            sectionSize = state.lists.size,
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
                            itemsIndexed(state.completed, key = { _, x -> "r-${x.id}" }) { index, r ->
                                ReminderRow(
                                    reminder = r,
                                    listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                                    position = index,
                                    sectionSize = state.completed.size,
                                    modifier = Modifier.animateItem(),
                                    leaving = r.id in state.exiting,
                                    growIn = r.id in state.justCompleted,
                                    onComplete = {},
                                    onUncheck = { onUncheck(r.id) },
                                    onEdit = { onEdit(r) },
                                    onDelete = { onDelete(r.id) },
                                )
                            }
                        }
                    }
                }
            }

            if (searchActive) {
                // Tap anywhere outside the pill: end the search, pill pops back into
                // place. The query survives, so the results stay readable/tappable.
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { searchActive = false },
                        ),
                )
            }
            SearchPill(
                query = state.query,
                onQuery = onQuery,
                active = searchActive,
                onActivate = { searchActive = true },
                focusRequester = searchFocus,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        // The open/close spring overshoots: on its way to 16dp pillEnd
                        // dips ~20dp below zero, and negative padding is a hard crash.
                        // Clamp so the bounce just hugs the screen edge.
                        end = pillEnd.coerceAtLeast(0.dp),
                        bottom = 16.dp, // Box already consumed the nav bar
                    ),
            )
        }
    }
}

/**
 * M3 search bar as a round tonal pill. Idle: icon + label, sized edge-to-FAB.
 * Active: full-width field with focus and a clear action (caller animates the width).
 */
@Composable
private fun SearchPill(
    query: String,
    onQuery: (String) -> Unit,
    active: Boolean,
    onActivate: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    // Springy press: the pill dips while your finger is down, springs back on release.
    val pillSource = remember { MutableInteractionSource() }
    val pressed by pillSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 0.4f, stiffness = 400f),
        label = "searchPillPress",
    )
    Surface(
        modifier = modifier
            .scale(pressScale)
            .clickable(
                interactionSource = pillSource,
                indication = null,
                enabled = !active,
                onClick = onActivate,
            ),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        // Height grows smoothly when the query wraps to more lines.
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .animateContentSize(spring(dampingRatio = 0.45f, stiffness = 300f)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (active) {
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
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
            } else {
                Text(
                    query.ifEmpty { "Search" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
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
