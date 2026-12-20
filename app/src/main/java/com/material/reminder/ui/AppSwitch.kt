package com.material.reminder.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.material.reminder.ui.settings.LocalAccessibility

/**
 * The app-wide switch wrapper (https://developer.android.com/develop/ui/compose/components/switch).
 * Colorblind mode puts a little check on the thumb of every ENABLED switch:
 * a switch otherwise states itself by color alone, which that mode exists to
 * replace with shape. M3's [Switch] thumbContent slot rides the thumb slide
 * animation for free, so the check travels with the thumb instead of overlaying
 * a guessed thumb position.
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked && LocalAccessibility.current.shapeIds) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        } else {
            null
        },
    )
}
