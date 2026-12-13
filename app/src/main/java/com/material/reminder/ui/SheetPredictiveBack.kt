package com.material.reminder.ui

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Predictive back for modal bottom sheets (editor, move lists). ModalBottomSheet
 * renders in its own ComponentDialog window with its own OnBackPressedDispatcher,
 * so the app-root PredictiveBackHandler never sees gestures while the sheet is
 * open (measured: zero events, sheet stays frozen while the system chevron shows).
 * Registering inside the sheet content targets that dispatcher; being registered
 * after the sheet's built-in plain handler makes ours the one that wins (last
 * added is checked first). The compat animation methods (activity 1.8+) get the
 * gesture stream on API 34+; below that, plain [OnBackPressedCallback.handleOnBackPressed]
 * still dismisses.
 */
@Composable
internal fun SheetPredictiveBack(
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
) {
    // Inside the sheet content, LocalView is under the ComponentDialog's decorView,
    // so the view-tree owner resolves to the DIALOG's dispatcher (not the activity's).
    val dispatcher = LocalView.current.findViewTreeOnBackPressedDispatcherOwner()?.onBackPressedDispatcher
        ?: return
    DisposableEffect(Unit) {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onCommit()
            override fun handleOnBackStarted(event: BackEventCompat) = onProgress(0f)
            override fun handleOnBackProgressed(event: BackEventCompat) = onProgress(event.progress)
            override fun handleOnBackCancelled() = onCancel()
        }
        dispatcher.addCallback(callback)
        onDispose { callback.remove() }
    }
}
