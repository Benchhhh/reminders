package com.bence.remindme.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bence.remindme.RemindMeApplication
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.edit.ReminderEditor
import com.bence.remindme.ui.list.HomeScreen
import com.bence.remindme.ui.list.ListDetailScreen

/** Screen beneath the editor overlay: the home tab, or one group's detail. */
private sealed interface Dest {
    data object Home : Dest
    data class ListDetail(val listId: Long) : Dest
}

/**
 * App shell: permission gate, then home tab ⇄ group detail (horizontal push) with the
 * editor sliding up over both. All transitions come from the Expressive motion scheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RemindMeApp(app: RemindMeApplication) {
    val vm: RemindersViewModel = viewModel(factory = viewModelFactory {
        initializer { RemindersViewModel(app.repository) }
    })
    val state by vm.state.collectAsStateWithLifecycle()

    RequestNotificationPermission()

    var dest by remember { mutableStateOf<Dest>(Dest.Home) }
    var forward by remember { mutableStateOf(true) } // drives push/pop slide direction
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var editorPresetListId by remember { mutableStateOf<Long?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var newGroupOpen by remember { mutableStateOf(false) }

    fun openEditor(reminder: Reminder?, presetListId: Long?) {
        editing = reminder
        editorPresetListId = presetListId
        editorOpen = true
    }

    Box(Modifier.fillMaxSize()) {
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = dest,
            label = "destination",
            transitionSpec = {
                val dir = if (forward) 1 else -1
                (slideInHorizontally(motion.slowSpatialSpec<IntOffset>()) { it * dir / 2 } +
                    fadeIn(motion.fastEffectsSpec())) togetherWith
                    (slideOutHorizontally(motion.slowSpatialSpec<IntOffset>()) { -it * dir / 2 } +
                        fadeOut(motion.fastEffectsSpec()))
            },
        ) { target ->
            when (target) {
                Dest.Home -> HomeScreen(
                    state = state,
                    onAdd = { openEditor(null, null) },
                    onNewGroup = { newGroupOpen = true },
                    onOpenList = { id ->
                        forward = true
                        dest = Dest.ListDetail(id)
                    },
                    onEdit = { openEditor(it, null) },
                    onComplete = vm::complete,
                    onUncheck = vm::uncheck,
                    onDelete = vm::delete,
                    onQuery = vm::setQuery,
                    onToggleCompleted = vm::toggleCompleted,
                )
                is Dest.ListDetail -> {
                    val list = state.lists.firstOrNull { it.id == target.listId }
                    if (list == null) {
                        // The group vanished (deleted elsewhere) while we were looking at it.
                        LaunchedEffect(target) {
                            forward = false
                            dest = Dest.Home
                        }
                    } else {
                        ListDetailScreen(
                            list = list,
                            state = state,
                            onBack = {
                                forward = false
                                dest = Dest.Home
                            },
                            onAdd = { openEditor(null, target.listId) },
                            onEdit = { openEditor(it, null) },
                            onComplete = vm::complete,
                            onUncheck = vm::uncheck,
                            onDelete = vm::delete,
                            onToggleCompleted = vm::toggleCompleted,
                        )
                    }
                }
            }
        }

        // Editor: card sliding up over a dim scrim; tapping the scrim dismisses it.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                visible = editorOpen,
                label = "editor-scrim",
                enter = fadeIn(motion.fastEffectsSpec()),
                exit = fadeOut(motion.fastEffectsSpec()),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { editorOpen = false },
                        ),
                )
            }
            AnimatedVisibility(
                visible = editorOpen,
                label = "editor",
                enter = slideInVertically(motion.slowSpatialSpec<IntOffset>()) { it },
                exit = slideOutVertically(motion.fastSpatialSpec<IntOffset>()) { it } +
                    fadeOut(motion.fastEffectsSpec()),
            ) {
                ReminderEditor(
                    original = editing,
                    presetListId = editorPresetListId,
                    lists = state.lists,
                    onDismiss = { editorOpen = false },
                    onSave = {
                        vm.save(it)
                        editorOpen = false
                    },
                    onCreateList = { name, colorIndex, onCreated ->
                        vm.createList(name, colorIndex, onCreated)
                    },
                )
            }
        }

        if (newGroupOpen) {
            NewListDialog(
                onDismiss = { newGroupOpen = false },
                onConfirm = { name, colorIndex ->
                    newGroupOpen = false
                    vm.createList(name, colorIndex) { id ->
                        forward = true
                        dest = Dest.ListDetail(id)
                    }
                },
            )
        }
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
