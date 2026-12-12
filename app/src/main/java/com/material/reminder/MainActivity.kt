package com.material.reminder

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.material.reminder.ui.AppBackNavigationOwner
import com.material.reminder.ui.RemindMeApp
import com.material.reminder.ui.RemindMeTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // On Android 16+ a plain OnBackInvokedCallback makes the SYSTEM animate the back gesture
        // (task window shrinks over the launcher = the black background we saw) and delivers only
        // a terminal onBackInvoked. Provide our own NavigationEventDispatcherOwner whose input
        // registers an OnBackAnimationCallback: the system then sends per-frame gesture events and
        // animates nothing itself, so the app's slide-over transition is the only animation.
        setContent {
            val backOwner = remember {
                if (Build.VERSION.SDK_INT >= 36) {
                    onBackInvokedDispatcher?.let(::AppBackNavigationOwner)
                } else {
                    null
                }
            }
            val app: @Composable () -> Unit = {
                RemindMeTheme {
                    RemindMeApp(app = application as RemindMeApplication)
                }
            }
            if (backOwner != null) {
                CompositionLocalProvider(
                    LocalNavigationEventDispatcherOwner provides backOwner,
                ) { app() }
            } else {
                app()
            }
        }
    }
}
