package com.material.reminder.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ExperimentalComposeApi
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.material.reminder.RemindMeApplication
import com.material.reminder.data.Reminder
import com.material.reminder.ui.edit.ReminderEditor
import com.material.reminder.ui.list.HomeScreen
import com.material.reminder.ui.list.ListDetailScreen
import com.material.reminder.ui.settings.LocalAccessibility
import com.material.reminder.ui.settings.SettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Screen beneath the editor overlay: the home tab, or one group's detail. */
private sealed interface Dest {
    data object Home : Dest

    data class ListDetail(val listId: Long) : Dest

    data object Settings : Dest
}

/**
 * A notification tap: the group to open and the row to flash. [nonce] makes
 * repeated taps on the SAME reminder distinct for StateFlow emission (which
 * otherwise conflates equal values and would swallow the second tap).
 */
data class OpenReminder(val listId: Long, val reminderId: Long, val nonce: Long)

/**
 * App shell: permission gate, then home tab ⇄ group detail (horizontal push) with the
 * editor in an Expressive modal bottom sheet. Transitions use the Expressive motion scheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalComposeApi::class)
@Composable
fun RemindMeApp(app: RemindMeApplication, openTarget: StateFlow<OpenReminder?>) {
    val vm: RemindersViewModel = viewModel(factory = viewModelFactory {
        initializer {
            RemindersViewModel(
                app.repository,
                app.getSharedPreferences("settings", Context.MODE_PRIVATE),
            )
        }
    })
    val state by vm.state.collectAsStateWithLifecycle()
    val barStyle by vm.barStyle.collectAsStateWithLifecycle()
    val homeView by vm.homeView.collectAsStateWithLifecycle()
    val inlineBar by vm.inlineBar.collectAsStateWithLifecycle()
    val accessibility by vm.accessibility.collectAsStateWithLifecycle()
    val autoDelete by vm.autoDelete.collectAsStateWithLifecycle()
    val autoClearDeleted by vm.autoClearDeleted.collectAsStateWithLifecycle()

    RequestNotificationPermission()

    // — saveable navigation/editor state (rotation & process death) --------------
    // Dest itself is not Saveable-safe, so persist kind + id and rebuild. The
    // w==0 branch of the slide effect already handles a restored non-Home dest.
    var destKind by rememberSaveable { mutableIntStateOf(0) } // 0 Home, 1 ListDetail, 2 Settings
    var destListId by rememberSaveable { mutableLongStateOf(-1L) }
    fun setDest(d: Dest) {
        when (d) {
            Dest.Home -> { destKind = 0; destListId = -1L }
            is Dest.ListDetail -> { destKind = 1; destListId = d.listId }
            Dest.Settings -> { destKind = 2; destListId = -1L }
        }
    }
    val dest: Dest by remember(destKind, destListId) {
        mutableStateOf(
            when (destKind) {
                1 -> Dest.ListDetail(destListId)
                2 -> Dest.Settings
                else -> Dest.Home
            },
        )
    }
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var editingId by rememberSaveable { mutableLongStateOf(0L) } // 0 = new reminder
    var editorPresetListId by rememberSaveable { mutableLongStateOf(0L) } // 0 = unset
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var newGroupOpen by rememberSaveable { mutableStateOf(false) }
    // Rebind after recreation: the open editor comes back with its row refetched
    // (editTarget resolves Scheduled previews exactly like the tap path does).
    LaunchedEffect(editorOpen, editingId) {
        if (editorOpen && editing == null && editingId > 0L) editing = vm.editTarget(editingId)
    }

    // Notification tap-through: jump to the reminder's group and flash its row.
    var highlightId by remember { mutableStateOf<Long?>(null) }
    val openReq by openTarget.collectAsStateWithLifecycle()
    LaunchedEffect(openReq) {
        val t = openReq ?: return@LaunchedEffect
        // Cold start from the notification: the Room flow may not have emitted
        // its first list yet, so poll briefly until the group is known (a group
        // that stayed missing — deleted since the alarm — just navigates nowhere).
        repeat(30) {
            if (state.lists.any { it.id == t.listId }) {
                setDest(Dest.ListDetail(t.listId))
                highlightId = t.reminderId
                try {
                    delay(1_800)
                } finally {
                    // A second tap re-keys this effect and cancels the delay; without
                    // this the first target's highlight could linger forever (its row
                    // may not even be on the final screen).
                    highlightId = null
                }
                return@LaunchedEffect
            }
            delay(100)
        }
    }

    fun openEditor(reminder: Reminder?, presetListId: Long?) {
        editing = reminder
        editingId = reminder?.id ?: 0L
        editorPresetListId = presetListId ?: 0L
        editorOpen = true
    }

    // A "Scheduled" preview row opens the series it mirrors, so configuring from the
    // preview configures the real repeating reminder instead of promoting a copy.
    val editScope = rememberCoroutineScope()

    fun openEditFor(reminder: Reminder) {
        editScope.launch { openEditor(vm.editTarget(reminder.id) ?: reminder, null) }
    }

    // Predictive back for the non-home pages: the gesture drives the SAME two
    // Animatables the open/close animation uses — pageShift/homeShift are the
    // ONLY values the layer lambdas ever read (branching inside graphicsLayer
    // proved unreliable: the Home layer froze at its parked offset mid-gesture
    // while the override branch ran in logs). Every gesture event snaps both
    // to the finger (page p*w, home (p-1)*w — side by side). Commit just sets
    // dest=Home, so LaunchedEffect animates from the finger position the rest
    // of the way — IDENTICAL to the back-arrow close, by construction.
    // Releasing early eases both layers back to (0, -w). First, cancelled and
    // repeated gestures all share these same paths.
    val backScope = rememberCoroutineScope()
    var pageWidthPx by remember { mutableStateOf(0) }
    // Home is ONE permanent layer now — navigation never recomposes it, so its
    // internal animations (reminder rows growing in, bars) run once and simply
    // stay put when we come back, instead of replaying at the gesture handoff.
    // Its side-by-side resting offset lives here: 0 = visible, -pageWidth =
    // parked off-screen left while a page covers the screen.
    val homeShift = remember { Animatable(0f) }
    // True exactly when the covering page has FINISHED sliding over Home (both
    // slide layers at rest, Home fully off-screen). The adaptive home re-pick
    // waits on this event instead of a timer, so a covered Home never visibly
    // changes mid-slide.
    val homeCovered = remember { MutableStateFlow(false) }
    // The page layer is manual too (no AnimatedContent — its implicit transitions
    // proved uncontrollable here): it renders `shownPage` and slides between 0
    // (covering the screen) and pageWidthPx (parked off-screen right), Home's
    // resting offset in mirror image. One LaunchedEffect drives open and close;
    // the back gesture snaps these SAME two Animatables to the finger, so every
    // exit — arrow, gesture commit, gesture cancel — shares one set of paths.
    var shownPage by remember { mutableStateOf<Dest?>(null) }
    val pageShift = remember { Animatable(0f) }
    // Explicit 400ms easing — deliberately NOT the motion-scheme spring: measured,
    // the slowSpatial spring crosses ~95% of a full-width slide in under 100ms
    // (invisible pop), while 400ms matches the predictive-back fling duration the
    // gesture commit already uses, so button and gesture look like one motion.
    val shiftSpec = tween<Float>(400, easing = FastOutSlowInEasing)
    LaunchedEffect(dest) {
        val w = pageWidthPx.toFloat()
        when (dest) {
            Dest.Home -> {
                launch { homeShift.animateTo(0f, shiftSpec) }
                if (shownPage != null) {
                    pageShift.animateTo(w, shiftSpec)
                    shownPage = null
                }
                // Only now is Home truly uncovered again — flipping this at the
                // branch start would have the adaptive re-pick (if anything ever
                // waits on this event again) fire while the page still slides off.
                homeCovered.value = false
            }

            else -> {
                homeCovered.value = false
                if (shownPage == null) pageShift.snapTo(w)
                shownPage = dest
                // ListDetail's first composition+layout costs ~250ms on the main
                // thread. Starting the slide immediately let that stall swallow
                // ~90% of the animation clock, so the page appeared already at
                // rest (the "pop"). Wait two frames — the new layer composes,
                // measures and DRAWS (parked off-screen right) before either
                // layer starts moving, so both slide through their whole path.
                withFrameNanos { }
                withFrameNanos { }
                val homeJob = launch { homeShift.animateTo(-w, shiftSpec) }
                pageShift.animateTo(0f, shiftSpec)
                homeJob.join()
                // Both slide layers at rest: Home is fully off-screen now. The
                // adaptive home re-pick fires on this event (see HomeScreen),
                // tied to the animation's actual finish — not a timer.
                homeCovered.value = true
            }
        }
    }
    if (dest != Dest.Home) {
        PredictiveBackHandler { progress ->
            try {
                progress.collect { backEvent ->
                    val p = backEvent.progress
                    val w = pageWidthPx.toFloat()
                    pageShift.snapTo(p * w)
                    homeShift.snapTo((p - 1f) * w)
                }
                // Commit: do NOT animate here — setting dest=Home runs the exact
                // same close animation the back arrow runs, starting from the
                // layers' current (finger) positions. Arrow and gesture are
                // therefore one and the same motion, by construction.
                setDest(Dest.Home)
            } catch (cancelled: CancellationException) {
                backScope.launch {
                    launch { pageShift.animateTo(0f, shiftSpec) }
                    launch { homeShift.animateTo(-pageWidthPx.toFloat(), shiftSpec) }
                }
                throw cancelled
            }
        }
    }

    // Shape/position preferences reach every screen through one local — list badges
    // deep in the tree react without threading booleans everywhere.
    @Composable
    fun HomeDestination() {
        HomeScreen(
            state = state,
            onAdd = { openEditor(null, null) },
            onNewGroup = { newGroupOpen = true },
            onOpenList = { id ->
                setDest(Dest.ListDetail(id))
            },
            onEdit = { openEditFor(it) },
            onComplete = vm::complete,
            onUncheck = vm::uncheck,
            onDelete = vm::delete,
            onQuery = vm::setQuery,
            onToggleCompleted = vm::toggleCompleted,
            onToggleDeleted = vm::toggleDeleted,
            onToggleTag = vm::toggleTag,
            onUndelete = vm::undelete,
            onListRename = vm::editList,
            onListDuplicate = vm::duplicateList,
            onListPin = vm::togglePin,
            onListDelete = vm::deleteList,
            onListReorder = vm::reorderLists,
            onOpenSettings = {
                setDest(Dest.Settings)
            },
            barStyle = barStyle,
            homeView = homeView,
            inlineBar = inlineBar,
            // Adaptive may only re-pick in front of the user when Home is the
            // visible surface; a group page or Settings covers it (the page layer
            // slides over the permanent Home layer, so Home asks its caller).
            homeVisible = dest == Dest.Home,
            // Flips true the instant the page slide animation finishes (both
            // slide layers at rest) — the covered adaptive re-pick fires on this
            // event, never on a timer guess.
            homeCovered = homeCovered,
            leftHanded = accessibility.leftHanded,
        )
    }

    CompositionLocalProvider(LocalAccessibility provides accessibility) {
    // Paint the root with the scheme background: the window theme is Light (white),
    // and the slide transition between screens exposes whatever sits behind the
    // animated layers — without this, that gap flashes white on every navigation.
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .onSizeChanged { pageWidthPx = it.width }) {
        // Home: the single permanent layer beneath everything — never recomposed
        // by navigation, so its row grow-ins and bars animate once and hold.
        // homeShift (shared with the page layer) parks it off-screen left while a
        // page covers the screen and carries the side-by-side slide on open,
        // close AND the back gesture — one set of Animatables, so every exit is
        // the same motion by construction.
        // NOTE the graphicsLayer comes BEFORE background: in a Modifier chain the
        // layer only wraps what is drawn after it — putting background first left
        // the opaque fill painting unmoved at full width while content slid,
        // hiding the Home layer under a full-screen sheet of page background.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = homeShift.value },
        ) { HomeDestination() }
        // The page layer: manual, single, always the same composition — opening,
        // closing (back arrow) and the predictive gesture all move THIS layer,
        // so every exit looks identical by construction. It renders `shownPage`
        // (set the moment a page opens, cleared after the closing fling finishes)
        // and sits at pageShift.value — 0 covering, pageWidthPx off-screen right —
        // which the back gesture snaps to the finger, same as Home's shift.
        val page = shownPage
        if (page != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = pageShift.value }
                    // OPAQUE: the screens themselves paint no background, so a
                    // translucent page layer let the Home layer show through its
                    // gaps mid-slide — the "two screens merged" artifact.
                    .background(MaterialTheme.colorScheme.background),
            ) {
                when (page) {
                    Dest.Home -> Unit // Home is the permanent layer below

                    is Dest.ListDetail -> {
                        val list = state.lists.firstOrNull { it.id == page.listId }
                        if (list == null) {
                            // The group vanished (deleted elsewhere) while we were looking at it.
                            LaunchedEffect(page) { setDest(Dest.Home) }
                        } else {
                            ListDetailScreen(
                                list = list,
                                state = state,
                                highlightReminderId = highlightId,
                                leftHanded = accessibility.leftHanded,
                                inlineBar = inlineBar,
                                onBack = { setDest(Dest.Home) },
                                onAdd = { openEditor(null, page.listId) },
                                onEdit = { openEditFor(it) },
                                onComplete = vm::complete,
                                onUncheck = vm::uncheck,
                                onDelete = vm::delete,
                                onToggleCompleted = vm::toggleCompleted,
                                onToggleDeleted = vm::toggleDeleted,
                                onUndelete = vm::undelete,
                            )
                        }
                    }

                    Dest.Settings -> {
                        SettingsScreen(
                            onBack = { setDest(Dest.Home) },
                            barStyle = barStyle,
                            onBarStyle = vm::setBarStyle,
                            homeView = homeView,
                            onHomeView = vm::setHomeView,
                            inlineBar = inlineBar,
                            onInlineBar = vm::setInlineBar,
                            accessibility = accessibility,
                            onLeftHanded = vm::setLeftHanded,
                            onShapeIds = vm::setShapeIds,
                            autoDelete = autoDelete,
                            onAutoDelete = vm::setAutoDelete,
                            autoClearDeleted = autoClearDeleted,
                            onAutoClearDeleted = vm::setAutoClearDeleted,
                            onClearLists = vm::clearLists,
                        )
                    }
                }
            }
        }

        // Editor: Expressive modal bottom sheet — it slides up on open, and the drag
        // handle (swipe down), scrim tap, and back all close it through one path.
        if (editorOpen) {
            val sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
            val sheetScope = rememberCoroutineScope()
            // Animate the sheet down first; only unmount once it is fully hidden.
            val hideSheet: () -> Unit = {
                sheetScope.launch { sheetState.hide() }
                    .invokeOnCompletion { if (!sheetState.isVisible) editorOpen = false }
            }
            // System back on the sheet: ModalBottomSheet lives in its own ComponentDialog
            // window, and that window's dispatcher only ever holds M3's plain (no-animation)
            // back callback — a compose PredictiveBackHandler written in the sheet content
            // never receives the gesture (measured: zero events, sheet stays frozen while
            // the system chevron shows). Fix: register our OWN OnBackAnimationCallback with
            // a high priority on the DIALOG window's dispatcher (LocalView inside the sheet
            // content). The system dispatches the whole gesture stream to the single
            // highest-priority callback, so we get started/progressed/cancelled/invoked and
            // can pull the sheet straight down with the finger (no shrinking). Commit runs
            // the very same slide-down as drag-to-close; an early release eases back up.
            // Below API 33 the callback API is absent, so M3's plain back-to-dismiss stays.
            val backProgress = remember { Animatable(0f) }
            var sheetHeightPx by remember { mutableStateOf(0) }
            ModalBottomSheet(
                onDismissRequest = hideSheet,
                sheetState = sheetState,
                modifier = Modifier
                    .onSizeChanged { sheetHeightPx = it.height }
                    .graphicsLayer {
                        translationY = backProgress.value * sheetHeightPx
                    },
                // Slimmer bar than the stock handle (which carries 16dp of vertical
                // padding): the form starts higher up.
                dragHandle = { CompactDragHandle() },
            ) {
                SheetPredictiveBack(
                    onProgress = { p -> sheetScope.launch { backProgress.snapTo(p) } },
                    onCancel = { sheetScope.launch { backProgress.animateTo(0f, tween(200)) } },
                    onCommit = hideSheet,
                )
                ReminderEditor(
                    original = editing,
                    presetListId = editorPresetListId.takeIf { it > 0L },
                    lists = state.lists,
                    knownTags = state.liveTags,
                    onDismiss = hideSheet,
                    onSave = {
                        vm.save(it)
                        hideSheet()
                    },
                    onCreateList = { name, colorIndex, onCreated ->
                        // suspend createList returns the row id; navigate once it exists.
                        editScope.launch { onCreated(vm.createList(name, colorIndex)) }
                    },
                )
            }
        }

        if (newGroupOpen) {
            NewListDialog(
                onDismiss = { newGroupOpen = false },
                onConfirm = { name, colorIndex ->
                    newGroupOpen = false
                    editScope.launch {
                        setDest(Dest.ListDetail(vm.createList(name, colorIndex)))
                    }
                },
            )
        }
    }
    }
}

/**
 * Slim drag bar for the editor sheet: same look as [BottomSheetDefaults.DragHandle]
 * but without its 16dp vertical padding, so the form starts higher on screen.
 */
@Composable
private fun CompactDragHandle() {
    Surface(
        modifier = Modifier
            .padding(top = 6.dp, bottom = 2.dp)
            .semantics { contentDescription = "Drag handle" },
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Box(Modifier.size(width = 32.dp, height = 4.dp))
    }
}

/** One polite prompt on first launch; if denied, notifications just stay off. */
@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val alreadyGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* the OS surfaces the denial; nothing extra to do */ }

    LaunchedEffect(Unit) {
        if (!alreadyGranted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
