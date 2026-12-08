package com.bence.remindme.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bence.remindme.RemindMeApplication
import com.bence.remindme.data.Reminder
import com.bence.remindme.ui.edit.ReminderEditor
import com.bence.remindme.ui.list.ReminderListScreen

/** App shell: permission gate, then list ↔ editor swap (whole app is 2 screens). */
@Composable
fun RemindMeApp(app: RemindMeApplication) {
    val vm: RemindersViewModel = viewModel(factory = viewModelFactory {
        initializer { RemindersViewModel(app.repository) }
    })
    val state by vm.state.collectAsStateWithLifecycle()

    RequestNotificationPermission()

    var editing by remember { mutableStateOf<Reminder?>(null) }
    var creating by remember { mutableStateOf(false) }

    fun closeEditor() {
        editing = null
        creating = false
    }

    if (creating || editing != null) {
        ReminderEditor(
            original = editing,
            lists = state.lists,
            onDismiss = ::closeEditor,
            onSave = {
                vm.save(it)
                closeEditor()
            },
            onCreateList = vm::createList,
        )
    } else {
        ReminderListScreen(
            state = state,
            onAdd = { editing = null; creating = true },
            onEdit = { editing = it },
            onComplete = vm::complete,
            onDelete = vm::delete,
            onQuery = vm::setQuery,
            onListFilter = vm::setListFilter,
            onToggleCompleted = vm::toggleCompleted,
        )
    }
}

/** One polite prompt on first launch; if denied, notifications just stay off. */
@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val alreadyGranted = androidx.core.content.ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* the OS surfaces the denial; nothing extra to do */ }

    LaunchedEffect(Unit) {
        if (!alreadyGranted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
