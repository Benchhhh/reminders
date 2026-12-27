package com.material.reminder

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.material.reminder.widget.ReminderWidgetReceiver
import com.material.reminder.notifications.Notifier
import com.material.reminder.ui.AppBackNavigationOwner
import com.material.reminder.ui.OpenReminder
import com.material.reminder.ui.RemindMeApp
import com.material.reminder.ui.RemindMeTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    // Notification tap-through: the group to open and the row to flash. Published
    // here (onCreate cold start + onNewIntent warm tap, singleTask) and consumed
    // by RemindMeApp's page stack.
    private val openTarget = MutableStateFlow<OpenReminder?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        parseOpenIntent(intent)
        // Publish live Glance previews of the widget into the launcher's picker (API 35+).
        if (Build.VERSION.SDK_INT >= 35) {
            CoroutineScope(Dispatchers.Main.immediate).launch {
                runCatching { GlanceAppWidgetManager(this@MainActivity).setWidgetPreviews(ReminderWidgetReceiver::class) }
            }
        }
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
                    RemindMeApp(app = application as RemindMeApplication, openTarget = openTarget)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseOpenIntent(intent)
    }

    private fun parseOpenIntent(intent: Intent) {
        val id = intent.getLongExtra(Notifier.EXTRA_OPEN_REMINDER, -1L)
        val listId = intent.getLongExtra(Notifier.EXTRA_OPEN_LIST, -1L)
        if (id > 0 && listId > 0) {
            // nonce keeps repeated taps on the SAME reminder a fresh emission.
            openTarget.value = OpenReminder(listId, id, System.nanoTime())
            // Consume the extras: on recreation (rotation, process death) the SAME
            // intent is redelivered — without this the deep-link would replay and
            // force-navigate back to the tapped group.
            intent.removeExtra(Notifier.EXTRA_OPEN_REMINDER)
            intent.removeExtra(Notifier.EXTRA_OPEN_LIST)
        }
    }
}
