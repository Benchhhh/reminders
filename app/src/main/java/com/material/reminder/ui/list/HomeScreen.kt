package com.material.reminder.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.settings.BarStyle
import com.material.reminder.ui.settings.HomeView
import com.material.reminder.ui.settings.homeCandidate
import com.material.reminder.ui.ListEditorDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home tab. The dynamic section — adaptive Today / Upcoming / To Do (Settings ▸
 * General) — leads under a big scrolling "section + date" title; groups follow. In
 * adaptive mode whichever bucket holds most pending reminders is shown; while the
 * user watches Home the pick is locked and only switches (animated) once the shown
 * list empties — re-picks while covered by a page or Settings apply silently.
 * Every row is its own rounded card.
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
    onToggleDeleted: () -> Unit,
    /** Toggle one tag chip in the search-mode filter bar. */
    onToggleTag: (String) -> Unit,
    onUndelete: (Long) -> Unit,
    /** The single move gesture: toDeleted picks down (tick) or up (uncheck). */
    onMove: (Reminder, Boolean) -> Unit,
    onListRename: (id: Long, name: String, colorIndex: Int) -> Unit,
    onListDuplicate: (Long) -> Unit,
    onListPin: (ReminderList) -> Unit,
    onListDelete: (ReminderList) -> Unit,
    onListReorder: (List<Long>) -> Unit,
    onOpenSettings: () -> Unit,
    barStyle: BarStyle,
    /** Settings ▸ General: adaptive home section, or a pinned Today/Upcoming/To Do. */
    homeView: HomeView,
    /** Settings ▸ Appearance: search pill + FAB merge into one inline 75/25 group. */
    inlineBar: Boolean,
    /** True while Home is the visible surface; pages slide over the permanent layer. */
    homeVisible: Boolean,
    /** True from the instant a page has FULLY covered Home until Home is back
     * (event from the slide animations, not a timer): the covered re-pick
     * below fires on this, so Home never visibly changes mid-transition. */
    homeCovered: StateFlow<Boolean>,
    /** Mirror the bottom bar: speed dial on the left, search pill on the right. */
    leftHanded: Boolean,
    /** Wide (tablet/desktop) layout: groups live in the shell's supporting pane
     *  (this feed skips its My Lists section); the search control — circle
     *  beside the FAB that springs to the window's middle — is composed by
     *  the SHELL above the pane, not in this screen. */
    wideMode: Boolean = false,
    /** Hoisted in the shell: the wide bar composes there (it must paint over
     *  the pane's lower band), so its active/expand state and the field's
     *  focus live at shell level too. Phone Home receives the same holders —
     *  identical behavior, one code path. */
    wideSearchActive: MutableState<Boolean>,
    widePillExpanded: MutableState<Boolean>,
    wideSearchFocus: FocusRequester,
    /** Shell-held like the wide search holders: the wide "My Lists" pane runs
     *  its own tap-away catcher over itself while the dial is open, so the
     *  shell (which composes the pane) must own the open state. */
    dialOpenState: MutableState<Boolean>,
) {
    var searchActive by wideSearchActive
    // Hoisted from SpeedDialFab: inline mode's + segment toggles the same dial.
    var dialOpen by dialOpenState
    // Tapping the search bar while the dial is open closes the menu FIRST and
    // only then lets the button shrink into the pill: one recomposition that
    // flips both collapses menu and button together, which reads as the whole
    // control vanishing instead of the menu folding back into the button.
    // Two beats: dialOpen=false now (items retract, ~fast spring), searchActive
    // after the fold settles (button shrink-out + pill expansion).
    val uiScope = rememberCoroutineScope()
    fun activateSearch() {
        if (dialOpen) {
            dialOpen = false
            uiScope.launch {
                delay(220) // > fastEffects fold time; button stays until items land
                searchActive = true
            }
        } else {
            searchActive = true
        }
    }
    val searching = state.query.isNotBlank()
    val motion = MaterialTheme.motionScheme
    val searchFocus = wideSearchFocus
    LaunchedEffect(searchActive) {
        if (searchActive) {
            // The field is composed in the same recomposition this effect runs
            // from; requesting focus immediately can hit an uninitialized
            // FocusRequester (e.g. searchActive restored after process death).
            // Wait a frame, and never crash even if the field never lands.
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }
    // Back (gesture, hardware key) collapses the pill instead of leaving the app —
    // inside the "home" destination this callback wins over the NavHost pop.
    BackHandler(enabled = searchActive) { searchActive = false }
    // Second beat of the same gesture: with the bar already collapsed but the
    // query still filtering the list, back clears the search rather than
    // leaving the app. (setQuery("") also drops the tag-filter side of it.)
    BackHandler(enabled = !searchActive && state.query.isNotBlank()) { onQuery("") }
    // While the keyboard is up the system spends the back gesture on hiding it and
    // never calls back into the app, so watch the keyboard: once it drops, collapse
    // the pill too — same as clicking outside it.
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    var imeWasUp by remember { mutableStateOf(false) }
    var imePeak by remember { mutableIntStateOf(0) }
    LaunchedEffect(imeBottom > 0) {
        val imeUpNow = imeBottom > 0
        if (imeWasUp && !imeUpNow && searchActive) {
            // Jump-to-zero IMEs (and tap-away, which unfocuses before hiding):
            // fold the pill the moment the keyboard is gone.
            searchActive = false
        }
        imeWasUp = imeUpNow
    }
    LaunchedEffect(imeBottom) {
        if (imeBottom > imePeak) imePeak = imeBottom
        // Slide-out IMEs (back gesture / back key): the keyboard drops gradually,
        // so a clear drop from its peak means it is leaving — fold the pill right
        // then, while the keyboard is still sliding, exactly like tap-away. The
        // keyboard's own fall is system-driven and cannot be animated differently.
        if (searchActive && imeBottom in 1..<imePeak - 200) searchActive = false
        if (imeBottom == 0) imePeak = 0
    }
    // Long-press context menu over a group row + the dialogs/sheet it opens.
    var listMenu by remember { mutableStateOf<ListMenuAnchor?>(null) }
    var editTarget by remember { mutableStateOf<ReminderList?>(null) }
    var deleteTarget by remember { mutableStateOf<ReminderList?>(null) }
    var moveOpen by remember { mutableStateOf(false) }
    // Clearance kept on the side the dial occupies (left in left-handed mode).
    // Classic mode: the pill's expansion is held briefly behind the FAB's
    // shrink-out instead of starting at the same instant. Starting together,
    // the pill's edge slides into the still-diminishing button and they read
    // as clipping; a short hold lets the button clear its corner first and the
    // pill flows into the space it vacates — one coordinated move, as if the
    // expansion knows the button was there. The hold only needs to outpace the
    // pill edge, not the whole exit: 90 ms is enough that the button has
    // visibly narrowed before the edge arrives, still reading as one move. Inline mode
    // needs none: the + shares the Row, so layout frees the slot cooperatively.
    var pillExpanded by widePillExpanded
    LaunchedEffect(searchActive, searching, inlineBar, wideMode) {
        if (!searchActive && !searching) {
            pillExpanded = false
        } else if (inlineBar || wideMode) {
            pillExpanded = true
        } else if (searchActive) {
            delay(90)
            pillExpanded = true
        } else {
            // Results still live while the pill sits collapsed (tap-outside or IME
            // close kept the query): no FAB pops back, so the pill holds full width.
            pillExpanded = true
        }
    }
    // Same width spring as the inline bar's split (see InlineBottomBar): the
    // classic pill now eases open/closed with a matching light overshoot
    // instead of snapping, so both layouts share one feel. 120 = Large FAB
    // (96) + its margin (16) + gap (8).
    val pillClearance = animateDpAsState(
        targetValue = if (pillExpanded) 16.dp else 120.dp,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 300f),
        label = "classicPillClearance",
    ).value

    // Overlay root for the context menu: origin at (0,0) of the window, so row
    // positionInRoot values double as offsets inside it.
    val containerSize = remember { mutableStateOf(IntSize.Zero) }

    // Pivot for the FAB shrink/grow around search mode. Phone: the 96 dp button's
    // center inside the dial's 384x336 px layout box (uiautomator-measured) =
    // (0.625, 0.571) — the default container-center pivot drifts 48 px. Wide
    // uses the measured pivot: the dial box reports its real size and the
    // button center sits a known half-width (24 dp compact / 48 dp large) in
    // from the box's end+bottom edges. The corner fractions this replaced
    // drifted the shrink toward the box corner (user m07630).
    // Inline pairs the bar-sized circle (+ segment look); classic keeps the
    // large square FAB even on wide (user m07669).
    val compactFab = wideMode && inlineBar
    val dialBoxSize = remember { mutableStateOf(IntSize.Zero) }
    val fabDialPivot = if (wideMode) {
        val s = dialBoxSize.value
        if (s.width == 0 || s.height == 0) TransformOrigin(0.5f, 0.5f)
        else with(LocalDensity.current) {
            val inset = (if (compactFab) 24.dp else 48.dp).toPx()
            TransformOrigin(
                if (leftHanded) inset / s.width else 1f - inset / s.width,
                1f - inset / s.height,
            )
        }
    } else {
        TransformOrigin(if (leftHanded) 0.375f else 0.625f, 0.571f)
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { containerSize.value = it.size }) {
    Scaffold(
        floatingActionButtonPosition =
            if (leftHanded) FabPosition.Start else FabPosition.End,
        floatingActionButton = {
            AnimatedVisibility(
                // Search mode = the pill is focused OR a query is still filtering.
                // Until both let go the FAB stays away: tapping off the bar ends
                // focus but never re-arms adding mid-search.
                visible = !searchActive && !searching,
                // Enter grows from the same pinned pivot as the exit (see below):
                // with the default container-center pivot the button drifts while
                // growing, which reads as a slight angle.
                enter = scaleIn(
                    // Same spring family as the inline bar's width split and the
                    // classic pill clearance, so the button bouncing back in after
                    // search closes matches the pill's spring exactly.
                    spring(dampingRatio = 0.45f, stiffness = 300f),
                    initialScale = 0.8f,
                    transformOrigin = fabDialPivot,
                ) + fadeIn(motion.fastEffectsSpec()),
                // Close = pure shrink-out, mirroring the bar's + segment. The pivot
                // is pinned to the painted button's center: the dial's layout box
                // is 384x336 px with the 288 px button in its bottom-right corner
                // (uiautomator-measured), so the default center pivot sits 48 px
                // left of the button and the shrink visibly drifts toward the pill.
                // Fractions: button center at (0.625, 0.571) of the box.
                exit = scaleOut(
                    motion.fastEffectsSpec(),
                    transformOrigin = fabDialPivot,
                ),
            ) {
                // Reports the dial's real layout box so the compact pivot above
                // lands exactly on the 48 dp button's center.
                Box(Modifier.onSizeChanged { dialBoxSize.value = it }) {
                SpeedDialFab(
                    onNewGroup = onNewGroup,
                    onNewReminder = onAdd,
                    onSettings = onOpenSettings,
                    leftHanded = leftHanded,
                    expanded = dialOpen,
                    onExpandedChange = { dialOpen = it },
                    // Inline: the slot stays (menu anchors unchanged) but paints nothing;
                    // the bar's + segment is the visible control. Wide mode keeps the
                    // FAB even in inline mode: its search circle is a separate control
                    // and hosts no + segment, so hiding the FAB would leave no way to
                    // add anything.
                    buttonVisible = !inlineBar || wideMode,
                    // Wide layouts use the compact 48 dp circle as the dial trigger
                    // ONLY with the inline option on (matches the + segment the
                    // phone inline bar shows). Classic keeps the 96 dp large FAB
                    // everywhere (user m07669).
                    compactButton = compactFab,
                )
                }
            }
        },
    ) { _ ->
        // Shared 30s row clock (Rows.rememberNow — one timer for the whole app)
        // declared BEFORE dateLabel: the title is keyed by it so the weekday/date
        // re-forms at midnight instead of freezing until Home re-entry.
        val homeNow = rememberNow()
        val dateLabel = remember(homeNow) {
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
        }

        // — adaptive home section ------------------------------------------------
        // Buckets over the pending list (state.upcoming is already ordered soonest
        // first, nulls last — the filters keep that order). Recomputed on data
        // changes and on the shared heartbeat, so crossing midnight quietly moves
        // rows between Today and Upcoming without any edit.
        // "Scheduled" previews (mirrorOf) stay out everywhere: their live instance
        // already shows once, under its own group. Hoisted once per data change —
        // buckets, the due bar and the search hits all share it.
        val realUpcoming = remember(state.upcoming) {
            state.upcoming.filter { it.mirrorOf == null }
        }
        val buckets = remember(state.upcoming, homeNow) {
            val endOfToday = LocalDate.now().plusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            HomeBuckets(
                // Overdue are folded into Today (Apple-style), so Today = every
                // trigger before tomorrow's midnight; Upcoming = tomorrow onwards.
                today = realUpcoming.filter { run { val at = it.nextTriggerAt; at != null && at < endOfToday } },
                upcoming = realUpcoming.filter { run { val at = it.nextTriggerAt; at != null && at >= endOfToday } },
                todo = realUpcoming.filter { it.nextTriggerAt == null },
            )
        }
        // The adaptive pick. While the user is ON Home the pick is LOCKED: ticking
        // things off never retitles the section even if another bucket grows past
        // it — the switch in front of the viewer only fires when the shown bucket
        // empties out. Everything that happens while Home is covered by a group
        // page or Settings re-picks silently, so returning shows the fullest
        // section without a surprise animation.
        var adaptivePick by remember { mutableStateOf<HomeView?>(null) }
        LaunchedEffect(buckets, homeVisible, homeView, searching) {
            if (homeView != HomeView.Adaptive) return@LaunchedEffect
            val cand = homeCandidate(buckets.today.size, buckets.upcoming.size, buckets.todo.size)
            val cur = adaptivePick
            when {
                cur == null -> adaptivePick = cand
                // Search mode NEVER re-picks the section: the bar shows the hit count
                // while typing, and the search-filtered buckets must not silently
                // retitle Home — clearing the query must land back on the section
                // that was showing before (that retitle was the reported bug).
                searching -> Unit
                // Home visible (the watched screen): switch ONLY when the shown
                // bucket empties out — that is the intentional animated moment.
                homeVisible ->
                    if (sectionCount(cur, buckets) == 0) adaptivePick = cand
                // Home covered by a page: adopt the new pick on the slide's real
                // FINISH (homeCovered flips when both slide layers rest, Home
                // fully off-screen) — never on a timer guess, so Home cannot
                // visibly re-pick while the page is still sliding in. If Home is
                // uncovered before that, this effect restarts and the pending
                // adoption is cancelled — Home never moves mid-reveal either.
                else -> {
                    homeCovered.first { it }
                    adaptivePick = cand
                }
            }
        }
        val section = if (homeView != HomeView.Adaptive) {
            homeView
        } else {
            // First frame before the effect has run: the natural pick (no flash of
            // an empty Today list on a day whose action is all next week).
            adaptivePick ?: homeCandidate(buckets.today.size, buckets.upcoming.size, buckets.todo.size)
        }
        val sectionList = when (section) {
            HomeView.Upcoming -> buckets.upcoming
            HomeView.Todo -> buckets.todo
            else -> buckets.today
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
                    // Search mode retitles the whole header to the hit count — its own
                    // crossfade, with the date hidden for the duration. Leaving search
                    // brings the section title back exactly as it was.
                    AnimatedContent(
                        targetState = searching,
                        transitionSpec = {
                            (fadeIn(motion.fastEffectsSpec()) +
                                slideInVertically(motion.fastEffectsSpec()) { it / 3 }) togetherWith
                                fadeOut(motion.fastEffectsSpec())
                        },
                        label = "homeTitleMode",
                    ) { inSearch ->
                        if (inSearch) {
                            Row(
                                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // Only the number gets its own motion: the new count
                                // glides up in on a light spring as the old one glides
                                // up and out, so per-keystroke updates read as a roll,
                                // not a rebuild.
                                AnimatedContent(
                                    targetState = state.searchCount,
                                    transitionSpec = {
                                        val countSpec = spring<Float>(dampingRatio = 0.9f, stiffness = 800f)
                                        val offsetSpec = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 800f)
                                        (fadeIn(countSpec) +
                                            slideInVertically(offsetSpec) { it / 2 }) togetherWith
                                            (fadeOut(countSpec) + slideOutVertically(offsetSpec) { -it / 2 })
                                    },
                                    label = "resultCount",
                                ) { n ->
                                    Text("$n", style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp))
                                }
                                Text(
                                    if (state.searchCount == 1) "result" else "results",
                                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp),
                                )
                            }
                        } else {
                            // The section name crossfades when adaptive switching (or a
                            // static setting landing) retitles Home in front of the user.
                            AnimatedContent(
                                targetState = section,
                                transitionSpec = {
                                    (fadeIn(motion.fastEffectsSpec()) +
                                        slideInVertically(motion.fastEffectsSpec()) { it / 3 }) togetherWith
                                        fadeOut(motion.fastEffectsSpec())
                                },
                                label = "homeSectionTitle",
                            ) { sec ->
                                Row(
                                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        sec.label,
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
                        }
                    }
                }

                if (!searching) {
                    // M3 Expressive wavy bar: how far the day has travelled toward the
                    // next due reminder (see [NextDueBar]). Series PREVIEW mirrors are
                    // excluded — the bar marks the next REAL firing, not a mirror row.
                    item { NextDueBar(realUpcoming, barStyle) }
                }

                if (searching) {
                    // Tag chips: sideways scrollable, every tag anywhere in the feeds;
                    // hidden while no reminder carries one. Selection ANDs into the
                    // hit list (see RemindersViewModel.matches).
                    if (state.allTags.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(start = 2.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.allTags.forEach { tag ->
                                    FilterChip(
                                        selected = tag.lowercase() in state.selectedTags,
                                        onClick = { onToggleTag(tag) },
                                        shape = RoundedCornerShape(50),
                                        label = { Text("#$tag", maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                    // Previews ("Scheduled" mirrors) are filtered: the real instance is
                    // already matched under its own group — showing both reads as a dup.
                    val hits = realUpcoming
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

                    // Completed/Deleted join search: the pill pair appears only when a
                    // section holds a hit (completedSection bails when both lists are
                    // empty), and expanding shows exactly the matching rows.
                    completedSection(
                        completed = state.completedMatches,
                        deleted = state.deletedMatches,
                        state = state,
                        listNameFor = { r ->
                            state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty()
                        },
                        onToggleCompleted = onToggleCompleted,
                        onToggleDeleted = onToggleDeleted,
                        onUndelete = onUndelete,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onMove = onMove,
                    )
                } else {
                    if (sectionList.isEmpty()) {
                        item {
                            SubduedNote(
                                when (section) {
                                    HomeView.Todo -> "Nothing to do."
                                    HomeView.Upcoming -> "Nothing upcoming."
                                    else -> "Nothing due today."
                                },
                                start = 8.dp,
                            )
                        }
                    }
                    // A switch watched from Home always starts from an emptied
                    // bucket, so this reads as the new section's rows animating in
                    // under the crossfaded title.
                    itemsIndexed(sectionList, key = { _, x -> "r-${x.id}" }) { index, r ->
                        ReminderRow(
                            position = index,
                            sectionSize = sectionList.size,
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

                    // Wide: the My Lists section lives permanently in the shell's
                    // supporting pane instead of inside this feed.
                    if (!wideMode) {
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
                    }

                    completedSection(
                        completed = state.completed,
                        state = state,
                        listNameFor = { r ->
                            state.lists.firstOrNull { it.id == r.listId }?.name.orEmpty()
                        },
                        onToggleCompleted = onToggleCompleted,
                        onToggleDeleted = onToggleDeleted,
                        onUndelete = onUndelete,
                        deleted = state.deleted,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onMove = onMove,
                    )
                }
            }

            // Tap anywhere outside the open speed dial: a TRANSPARENT layer over the
            // list but UNDER the search pill / inline bar (they compose later, so
            // they paint above it) and under the FAB slot. That keeps the search
            // icon's own two-beat close (activateSearch) intact — the tap never
            // lands on this layer when it hits the pill, so the menu's fold and the
            // pill's expansion stay one coordinated move instead of two races.
            // No tint: users read the dim as a "tap here to close" spotlight and
            // asked for it gone (m07902); only the click-catcher remains.
            if (dialOpen) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { dialOpen = false },
                        ),
                )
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
            if (wideMode) {
                // Wide: the bar is composed by the shell (RemindMeApp) above
                // the pane — it never lands in this Box. Nothing to draw here.
                // The FAB still fades out with the search (AnimatedVisibility
                // above keys off the same hoisted searchActive).
            } else if (inlineBar) {
                InlineBottomBar(
                    query = state.query,
                    onQuery = onQuery,
                    active = searchActive,
                    searching = searching,
                    onActivate = { activateSearch() },
                    searchFocus = searchFocus,
                    dialOpen = dialOpen,
                    onDialToggle = { dialOpen = !dialOpen },
                    leftHanded = leftHanded,
                    modifier = Modifier
                        .align(if (leftHanded) Alignment.BottomEnd else Alignment.BottomStart)
                        .fillMaxWidth()
                        .safeDrawingPadding()
                        .imePadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                )
            } else {
                SearchPill(
                    query = state.query,
                    onQuery = onQuery,
                    active = searchActive,
                    onActivate = { activateSearch() },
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
                // firstOrNull like the sibling handlers: the list can vanish (sync/widget)
                // while its menu is open, and first{} would crash the row.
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
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete list?") },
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
 * Pending reminders partitioned for the adaptive home: due today (overdue folded
 * in), scheduled from tomorrow on, and no-time To Do. "Scheduled" previews are
 * excluded from every bucket — the live instance already counts once.
 */
private data class HomeBuckets(
    val today: List<Reminder>,
    val upcoming: List<Reminder>,
    val todo: List<Reminder>,
)

private fun sectionCount(view: HomeView, b: HomeBuckets): Int = when (view) {
    HomeView.Today -> b.today.size
    HomeView.Upcoming -> b.upcoming.size
    HomeView.Todo -> b.todo.size
    HomeView.Adaptive -> 0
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
    /** False in the wide bar: skip the inner content-size spring (see Row below). */
    morph: Boolean = true,
    /** Wide collapsed circle: paint only the dead-centered magnifier — the label
     *  has no room at 48 dp and a clipped glyph sliver shows at wider widths.
     *  The 24 dp icon + 12+12 vertical padding keeps the pill exactly 48 dp
     *  tall, so the 48 dp collapsed width lands it as a true circle. */
    iconOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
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
        if (iconOnly) {
            Box(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
        // Height grows smoothly when the query wraps to more lines.
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .then(
                    // The wide bar's OUTER width already animates; a second inner
                    // size animation on top re-triggers mid-flight and visibly
                    // bubbles (and the idle/active rows share one height anyway).
                    if (morph) Modifier.animateContentSize(spring(dampingRatio = 0.55f, stiffness = 420f))
                    else Modifier,
                ),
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
                    // The IME's action key is a magnifier, not "enter": tapping
                    // it ends typing — keyboard collapses, and the ime-gone
                    // watcher above folds the pill around the surviving query.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(force = true) }),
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
                                    // The wide bar springs open from a 56 dp circle, so the
                                    // field is briefly ~0 dp wide: unclamped, "Search" wraps
                                    // glyph-by-glyph and balloons the pill's height mid-flight.
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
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

/**
 * Inline bottom bar (Settings ▸ Appearance ▸ Inline search and add): the search pill
 * and the add button share the bottom bar as two independent capsules — 75/25
 * (weights 3:1) across the ButtonGroup's standard 4 dp gap. Behaviour is
 * identical to the classic pair:
 * tapping search expands it across the whole bar (the + scales away) and tapping the
 * + opens the same staggered speed dial, which still anchors above the now-invisible
 * FAB slot at the bar's edge. Left-handed mode swaps the two sides.
 * While results are still filtering (query non-blank) the + segment stays away even
 * if the pill collapsed — losing focus is not leaving search mode.
 */
@Composable
private fun InlineBottomBar(
    query: String,
    onQuery: (String) -> Unit,
    active: Boolean,
    searching: Boolean,
    onActivate: () -> Unit,
    searchFocus: FocusRequester,
    dialOpen: Boolean,
    onDialToggle: () -> Unit,
    leftHanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    // The width jump when the + slot leaves/returns is constraint-driven
    // (Row weights), and animateContentSize never animates those — it snaps.
    // Animate the split itself instead: pill keeps `split`, the + slot keeps
    // its complement so the total stays 4 and both segments travel together
    // through the bounce. 0.35 damping = a clearly visible overshoot.
    val split = animateFloatAsState(
        targetValue = if (active || searching) 4f else 3f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 300f),
        label = "inlineWidthSplit",
    )
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp), // ButtonGroup's between-space
        verticalAlignment = Alignment.CenterVertically,
    ) {
    val pill: @Composable RowScope.() -> Unit = {
        SearchPill(
            query = query,
            onQuery = onQuery,
            active = active,
            onActivate = onActivate,
            focusRequester = searchFocus,
            modifier = Modifier
                .weight(split.value),
            )
        }
    val plus: @Composable RowScope.() -> Unit = {
            AnimatedVisibility(
                visible = !active && !searching,
                // Not a 0→1 grow: the segment blooms in place (0.8→1) so its motion
                // runs INSIDE the pill's width spring instead of trailing it — the
                // same "already there, just scaling" read the large FAB's reveal has,
                // which on a small segment a full 0-scale entrance can never match.
                enter = scaleIn(motion.fastEffectsSpec(), initialScale = 0.8f) +
                    fadeIn(motion.fastEffectsSpec()),
                // A 0.8 target is too subtle to read as shrinking — the segment
                // visibly shrinks all the way to nothing, no fade anywhere.
                exit = scaleOut(motion.fastEffectsSpec()),
                // Weight must be STRICTLY positive and the split spring
                // overshoots past 4, so floor at a sliver, not 0 — the segment
                // is already scaled to nothing by scaleOut at that moment.
                modifier = Modifier.weight((4f - split.value).coerceAtLeast(0.01f)),
            ) {
                AddSegment(
                    open = dialOpen,
                    onClick = onDialToggle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (leftHanded) {
            plus()
            pill()
        } else {
            pill()
            plus()
        }
    }
}

/**
 * The inline group's add segment: carries the large FAB's identity — same
 * primaryContainer tonal pair and Add↔Close 90° morph — on the pill-sized line
 * it shares with the search segment, and keeps the springy press character.
 * Internal: the group page's compact add button reuses it (open=false there).
 */
@Composable
internal fun AddSegment(
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "inlineAddPress",
    )
    val rotation by animateFloatAsState(
        if (open) 90f else 0f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "inlineAddIcon",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.scale(pressScale),
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        interactionSource = source,
    ) {
        // Same content box as the idle pill (12 dp + 24 dp icon) so both segments
        // sit on one 48 dp line.
        Box(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (open) Icons.Rounded.Close else Icons.Rounded.Add,
                contentDescription = if (open) "Close" else "Add",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

/**
 * Wide-layout search control: idle it is a 56 dp circle parked beside the FAB;
 * activating springs it sideways toward the middle, growing to maxWidth (half
 * the window). Composed at SHELL level by RemindMeApp so an expanded bar paints
 * over the pane's empty lower band and its width settles against the FULL
 * window (no content-area clamp). The field itself is the classic [SearchPill]
 * — same colors, clear button, focus and scale behaviour.
 */
@Composable
internal fun WideSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    active: Boolean,
    onActivate: () -> Unit,
    focusRequester: FocusRequester,
    expanded: Boolean,
    maxWidth: Dp,
    leftHanded: Boolean,
    /** True when the wide home FAB is the compact 48 dp circle (inline on);
     *  false = the 96 dp large FAB. Collapsed clearance rides on this. */
    compactFab: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // Pad on the anchored side: collapsed it clears the dial button — gaps
    // halved per user m07871. Measured on the tablet: the compact 48 dp circle's
    // exposed left edge sits 78.5 dp from the screen edge (its 16 dp slot plus
    // the menu's own inset), the large FAB's at 112 dp — old clearances of 96
    // and 124 left 17.5 and 12 dp gaps; half = ~9 and 6, so 87 and 118.
    // Expanded it becomes half the free
    // space ((window - maxWidth) / 2 = maxWidth / 2, since maxWidth is half the
    // window), landing pad + bar + pad dead-center. Critically damped: the
    // bar glides to the middle and stops, no bounce past center.
    val clearance by animateDpAsState(
        targetValue = if (expanded) maxWidth / 2 else if (compactFab) 87.dp else 118.dp,
        animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
        label = "wideSearchClearance",
    )
    val width by animateDpAsState(
        // Collapsed = 48 dp square (the pill's own content height): the 56 dp
        // width read as a slight ellipse, user m07792.
        targetValue = if (expanded) maxWidth else 48.dp,
        // Critically damped so the bar travels to the middle and settles in one
        // smooth glide (matches wideSearchClearance above).
        animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
        label = "wideSearchWidth",
    )
    SearchPill(
        query = query,
        onQuery = onQuery,
        active = active,
        onActivate = onActivate,
        focusRequester = focusRequester,
        morph = false,
        iconOnly = !active,
        modifier = modifier
            .padding(
                start = if (leftHanded) clearance else 16.dp,
                end = if (leftHanded) 16.dp else clearance,
                bottom = 16.dp,
            )
            .width(width),
    )
}
