package com.material.reminder.ui

import android.os.Build
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext

/**
 * The app's single theme entry point: Material 3 **Expressive** (shape morphing, expressive
 * motion + spacing tokens) layered on the device's dynamic color palette, with a static
 * fallback for pre-Android-12 devices.
 */
@Composable
fun RemindMeTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context)
    } else {
        if (isSystemInDarkTheme()) darkColorScheme()
        else lightColorScheme()
    }
    MaterialExpressiveTheme(colorScheme = colorScheme, content = content)
}
