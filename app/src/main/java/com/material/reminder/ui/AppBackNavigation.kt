package com.material.reminder.ui

import android.os.Build
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput

/**
 * Why this exists: on Android 16+ (API 36+), when the window's registered back callback is a PLAIN
 * [OnBackInvokedCallback] (isOnBackAnimationCallback == false), BackController runs the SYSTEM's
 * own back animation — it shrinks the whole task window and reveals the launcher behind it — and
 * only delivers a terminal onBackInvoked(). That is the "background goes black / wrong animation"
 * behavior we saw. Registering an [OnBackAnimationCallback] instead flips the system into
 * app-driven mode: it sends onBackStarted / onBackProgressed / onBackCancelled per gesture frame
 * and performs NO task animation itself, so our own slide-over transition is the only animation.
 *
 * This input feeds those events into a [NavigationEventDispatcher] so PredictiveBackHandler /
 * BackHandler (activity-compose 1.13) keep working unchanged: the app provides
 * [AppBackNavigationOwner] via LocalNavigationEventDispatcherOwner, which makes activity-compose
 * route through this dispatcher instead of the window-installed one.
 */
@RequiresApi(36)
class AppBackNavigationOwner(
    onBackInvokedDispatcher: OnBackInvokedDispatcher,
) : NavigationEventDispatcherOwner {

    override val navigationEventDispatcher: NavigationEventDispatcher =
        NavigationEventDispatcher().apply {
            addInput(AnimationBackInput(onBackInvokedDispatcher))
        }

    private class AnimationBackInput(
        private val onBackInvokedDispatcher: OnBackInvokedDispatcher,
    ) : NavigationEventInput() {

        private val callback = object : OnBackAnimationCallback {
            override fun onBackStarted(event: BackEvent) {
                dispatchOnBackStarted(event.toNavigationEvent())
            }

            override fun onBackProgressed(event: BackEvent) {
                dispatchOnBackProgressed(event.toNavigationEvent())
            }

            override fun onBackCancelled() {
                dispatchOnBackCancelled()
            }

            override fun onBackInvoked() {
                dispatchOnBackCompleted()
            }
        }

        private var registered = false

        override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
            updateRegistration(hasEnabledHandlers)
        }

        override fun onRemoved() {
            updateRegistration(false)
        }

        private fun updateRegistration(shouldBeRegistered: Boolean) {
            if (shouldBeRegistered && !registered) {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    callback as OnBackInvokedCallback,
                )
                registered = true
            } else if (!shouldBeRegistered && registered) {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
                registered = false
            }
        }
    }
}

private fun BackEvent.toNavigationEvent(): NavigationEvent = NavigationEvent(
    touchX = touchX,
    touchY = touchY,
    progress = progress,
    swipeEdge = swipeEdge,
    frameTimeMillis = if (Build.VERSION.SDK_INT >= 35) frameTimeMillis else 0L,
)
