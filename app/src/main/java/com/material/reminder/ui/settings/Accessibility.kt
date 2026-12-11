package com.material.reminder.ui.settings

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Persisted accessibility switches. Provided app-wide through [LocalAccessibility] so
 * even leaf composables (list badges, dialogs) react without parameter plumbing.
 */
data class AccessibilityPrefs(
    /** Mirrors the home screen: speed dial on the left, search pill on the right. */
    val leftHanded: Boolean = false,
    /** Lists are identified by Material 3 Expressive shapes instead of accent colors. */
    val shapeIds: Boolean = false,
)

val LocalAccessibility = staticCompositionLocalOf { AccessibilityPrefs() }
