package com.material.reminder.ui.list

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.material.reminder.data.Reminder
import com.material.reminder.ui.RemindersViewModel
import com.material.reminder.ui.SpeedDialFab
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.settings.BarStyle
import com.material.reminder.ui.ListEditorDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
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
    onListRename: (id: Long, name: String, colorIndex: Int) -> Unit,
    onListDuplicate: (Long) -> Unit,
    onListPin: (ReminderList) -> Unit,
    onListDelete: (ReminderList) -> Unit,
    onListReorder: (List<Long>) -> Unit,
    onOpenSettings: () -> Unit,
    barStyle: BarStyle,
    /** Mirror the bottom bar: speed dial on the left, search pill on the right. */
    leftHanded: Boolean,
) {
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val searching = state.query.isNotBlank()
    val motion = MaterialTheme.motionScheme
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchActive) { if (searchActive) searchFocus.requestFocus() }
    // Back (gesture, hardware key) collapses the pill instead of leaving the app —
    // inside the "home" destination this callback wins over the NavHost pop.
    BackHandler(enabled = searchActive) { searchActive = false }
    // While the keyboard is up the system spends the back gesture on hiding it and
    // never calls back into the app, so watch the keyboard: once it drops, collapse
    // the pill too — same as clicking outside it.
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    var imeWasUp by remember { mutableStateOf(false) }
    LaunchedEffect(imeBottom > 0) {
        if (imeWasUp && imeBottom == 0 && searchActive) searchActive = false
        imeWasUp = imeBottom > 0
    }
    // Long-press context menu over a group row + the dialogs/sheet it opens.
    var listMenu by remember { mutableStateOf<ListMenuAnchor?>(null) }
    var editTarget by remember { mutableStateOf<ReminderList?>(null) }
    var deleteTarget by remember { mutableStateOf<ReminderList?>(null) }
    var moveOpen by remember { mutableStateOf(false) }
    // Clearance kept on the side the dial occupies (left in left-handed mode).
    val pillClearance by animateDpAsState(
        if (searchActive) 16.dp else 132.dp, // 132 = Large FAB (96) + its margin (16) + gap (20)
        // Gentle spring: a small overshoot, then settles fast.
        spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "searchPillEnd",
    )

    // Overlay root for the context menu: origin at (0,0) of the window, so row
    // positionInRoot values double as offsets inside it.
    val containerSize = remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { containerSize.value = it.size }) {
    Scaffold(
        floatingActionButtonPosition =
            if (leftHanded) FabPosition.Start else FabPosition.End,
        floatingActionButton = {
            AnimatedVisibility(
                visible = !searchActive,
                enter = scaleIn(motion.fastEffectsSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                SpeedDialFab(
                    onNewGroup = onNewGroup,
                    onNewReminder = onAdd,
                    onSettings = onOpenSettings,
                    leftHanded = leftHanded,
                )
            }
        },
    ) { _ ->
        val endOfToday = remember {
            LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        val dateLabel = remember {
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
        }

        // True edge-to-edge scroll (like the system Settings): the list spans the
        // whole window and slides UNDER the transparent status/nav bars; insets only
        // shape its contentPadding. imePadding lifts the viewport above the keyboard
        // (the IME inset already spans the nav region, so no extra nav padding here).
        val barInsets = WindowInsets.statusBars.asPaddingValues()
        val navInsets = WindowInsets.navigationBars.asPaddingValues()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = barInsets.calculateTopPadding() + 12.dp,
                    bottom = navInsets.calculateBottomPadding() + 112.dp, // clears pill + dial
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

                if (!searching) {
                    // M3 Expressive wavy bar: how far the day has travelled toward the
                    // next due reminder (see [NextDueBar]).
                    item { NextDueBar(state.upcoming, barStyle) }
                }

                if (searching) {
                    // Previews ("Scheduled" mirrors) are filtered: the real instance is
                    // already matched under its own group — showing both reads as a dup.
                    val hits = state.upcoming.filter { it.mirrorOf == null }
                    if (hits.isEmpty()) {
                        item { SubduedNote("Nothing matches “${state.query}”.", start = 8.dp) }
                    }
                    itemsIndexed(hits, key = { _, x -> "r-${x.id}" }) { index, r ->
                        ReminderRow(
                            reminder = r,
                            listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
                            position = index,
                            sectionSize = hits.size,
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
                        // Skip "Scheduled" previews here: their live instance carries
                        // the same trigger, so the Today list would show the reminder
                        // twice. The preview stays on the Scheduled group's own page.
                        r.mirrorOf == null && run {
                            val at = r.nextTriggerAt
                            at != null && at < endOfToday // includes overdue — Apple folds them into Today
                        }
                    }

                    if (today.isEmpty()) {
                        item { SubduedNote("Nothing due today.", start = 8.dp) }
                    }
                    itemsIndexed(today, key = { _, x -> "r-${x.id}" }) { index, r ->
                        ReminderRow(
                            position = index,
                            sectionSize = today.size,
                            reminder = r,
                            listName = state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty(),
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
                        val rowRoot = remember { mutableStateOf(IntOffset.Zero) }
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
                                    listMenu = ListMenuAnchor(
                                        l,
                                        IntOffset(
                                            (root.x + p.x).roundToInt(),
                                            (root.y + p.y).roundToInt(),
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    completedSection(
                        completed = state.completed,
                        state = state,
                        listNameFor = { r ->
                            state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty()
                        },
                        onToggleCompleted = onToggleCompleted,
                        onUncheck = onUncheck,
                        onEdit = onEdit,
                        onDelete = onDelete,
                    )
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
                    .align(if (leftHanded) Alignment.BottomEnd else Alignment.BottomStart)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .imePadding()
                    .padding(
                        // The open/close spring overshoots: on its way to 16dp clearance
                        // dips ~20dp below zero, and negative padding is a hard crash.
                        // Clamp so the bounce just hugs the screen edge.
                        start = if (leftHanded) pillClearance.coerceAtLeast(0.dp) else 16.dp,
                        end = if (leftHanded) 16.dp else pillClearance.coerceAtLeast(0.dp),
                        bottom = 16.dp, // classic margin; the dial's y offset aligns to this line
                    ),
            )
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
                onPin = { onListPin(state.lists.first { it.id == m.list.id }); listMenu = null },
                onDelete = {
                    deleteTarget = state.lists.firstOrNull { it.id == m.list.id } ?: m.list
                    listMenu = null
                },
            )
        }
        editTarget?.let { t ->
            ListEditorDialog(
                title = "Edit group",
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
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete group?") },
                text = {
                    Text(
                        if (members > 0) {
                            "“${t.name}” and its $members reminder${if (members == 1) "" else "s"} " +
                                "will be deleted. This can’t be undone."
                        } else {
                            "“${t.name}” will be deleted. This can’t be undone."
                        },
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { onListDelete(t); deleteTarget = null },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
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

/** Long-press menu state: the group plus the press point, in window-root coordinates. */
private data class ListMenuAnchor(val list: ReminderList, val at: IntOffset)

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
        spring(dampingRatio = 0.65f, stiffness = 550f),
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
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        // Height grows smoothly when the query wraps to more lines.
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .animateContentSize(spring(dampingRatio = 0.7f, stiffness = 420f)),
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
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

/**
 * Bar under "Today": how close the next due reminder is. The day's travel from midnight
 * toward the next trigger (full once it is due/overdue). Hidden when nothing is pending
 * or when the user chose Off. The wavy variant animates its offset every frame (the
 * emulator pays for that; real GPUs barely notice), the line variant stays inert.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NextDueBar(upcoming: List<Reminder>, style: BarStyle) {
    if (style == BarStyle.Off) return
    val due = upcoming.mapNotNull { it.nextTriggerAt }.minOrNull() ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    val dayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val span = (due - dayStart).coerceAtLeast(60_000L)
    val frac = ((now - dayStart).toFloat() / span).coerceIn(0f, 1f)
    val barModifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, bottom = 8.dp)
    when (style) {
        // The system M3 Expressive wavy indicator. Amplitude is forced to full: the
        // component's DEFAULT indicatorAmplitude flattens the wave to 0 at progress <= 10%
        // and >= 95% (material3 1.5.0, WavyProgressIndicator.kt:490), and this day-progress
        // bar spends most of its life in exactly those zones — which is why Wavy looked
        // dead and static. Wavelength/speed keep the expressive defaults (1 wave/sec).
        BarStyle.Wavy -> LinearWavyProgressIndicator(
            progress = { frac },
            modifier = barModifier,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            amplitude = { 1f },
            stopSize = 0.dp, // no stop dot at the right end of the track
        )
        BarStyle.Line -> LinearProgressIndicator(
            progress = { frac },
            modifier = barModifier,
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {}, // no stop dot at the right end of the track
        )
        BarStyle.Off -> Unit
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
