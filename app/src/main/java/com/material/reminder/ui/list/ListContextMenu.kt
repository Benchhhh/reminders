package com.material.reminder.ui.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.material.reminder.R
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.ExpressiveMenu
import com.material.reminder.ui.ExpressiveMenuDivider
import com.material.reminder.ui.ExpressiveMenuItem
import kotlin.math.max

/**
 * M3 Expressive vertical context menu for a long-pressed group row. The menu hangs from a
 * zero-size anchor placed at the press point, so its first item — Edit — lands right under
 * the finger. The anchor is clamped with the estimated menu box kept on screen.
 */
@Composable
fun ListContextMenu(
    list: ReminderList,
    press: IntOffset,
    container: IntSize,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onMove: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
) {
    val density = LocalDensity.current
    val menuW = with(density) { 232.dp.roundToPx() }
    // Five pill items + divider + padding; scaled by fontScale so large system
    // fonts (which make the pills taller) don't push Delete past the clamp.
    val menuH = with(density) { (322.dp.roundToPx() * fontScale).toInt() }
    val edge = with(density) { 8.dp.roundToPx() }
    val anchorX = press.x
        .let { it - with(density) { 24.dp.roundToPx() } }
        .coerceIn(edge, max(edge, container.width - menuW - edge))
    val anchorY = press.y
        .let { it - with(density) { 28.dp.roundToPx() } } // center the Edit pill on the press
        .coerceIn(edge, max(edge, container.height - menuH - edge))

    Box(
        Modifier
            .size(0.dp)
            .offset { IntOffset(anchorX, anchorY) },
    ) {
        ExpressiveMenu(
            expanded = true,
            onDismissRequest = onDismiss,
            modifier = Modifier.width(232.dp),
        ) {
            ExpressiveMenuItem(
                label = "Edit",
                leading = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = onEdit,
            )
            ExpressiveMenuItem(
                label = "Duplicate",
                leading = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
                onClick = onDuplicate,
            )
            ExpressiveMenuItem(
                label = "Move",
                leading = { Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null) },
                onClick = onMove,
            )
            ExpressiveMenuItem(
                label = if (list.pinned) "Unpin" else "Pin",
                leading = { Icon(painterResource(R.drawable.ic_push_pin), contentDescription = null) },
                selected = list.pinned,
                onClick = onPin,
            )
            ExpressiveMenuDivider()
            ExpressiveMenuItem(
                label = "Delete",
                leading = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                destructive = true,
                onClick = onDelete,
            )
        }
    }
}
