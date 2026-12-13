@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.material.reminder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.material.reminder.data.ReminderList
import com.material.reminder.ui.settings.LocalAccessibility
import kotlin.math.abs

/**
 * Apple-Reminders-style accents. [ReminderList.colorIndex] is the index into this
 * list, so groups stay colorful without a per-list custom color in v1.
 */
private val ListAccents = listOf(
    Color(0xFFD24B3E), // red
    Color(0xFFE0842E), // orange
    Color(0xFFD9A62A), // yellow
    Color(0xFF6FA84E), // green
    Color(0xFF3BA3A0), // teal
    Color(0xFF4F7FD9), // blue
    Color(0xFF8D66C7), // purple
    Color(0xFFCB5F92), // pink
)

fun listColor(index: Int): Color = ListAccents[abs(index % ListAccents.size)]

/**
 * Material 3 Expressive silhouettes paired with the accent indices: each shape is
 * distinguishable at badge size without relying on hue (colorblind identification).
 */
private val ListShapes = listOf(
    MaterialShapes.Circle,
    MaterialShapes.Slanted,
    MaterialShapes.Sunny,
    MaterialShapes.Pentagon,
    MaterialShapes.Diamond,
    MaterialShapes.Arch,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Heart,
)

@Composable
fun listShape(index: Int): Shape = ListShapes[abs(index % ListShapes.size)].toShape()

/**
 * A group's identifier badge: the accent dot, or — in "Shape list identifiers" mode —
 * an M3 Expressive shape in a neutral tone, so identification never depends on color.
 */
@Composable
fun ListDot(colorIndex: Int) {
    if (LocalAccessibility.current.shapeIds) {
        Box(
            Modifier
                .size(20.dp)
                .clip(listShape(colorIndex))
                .background(MaterialTheme.colorScheme.onSurfaceVariant),
        )
    } else {
        Box(Modifier.size(20.dp).background(listColor(colorIndex), CircleShape))
    }
}

/** Create-group dialog shared by the home speed dial and the editor's list picker. */
@Composable
fun NewListDialog(onDismiss: () -> Unit, onConfirm: (name: String, colorIndex: Int) -> Unit) {
    ListEditorDialog("New list", "", 0, "Create", onDismiss, onConfirm)
}

/** The same name + accent dialog for creating and editing a group. */
@Composable
fun ListEditorDialog(
    title: String,
    initialName: String,
    initialColorIndex: Int,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, colorIndex: Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var color by rememberSaveable { mutableStateOf(initialColorIndex) }
    // If this dialog slot is reused for a different target (edit A → B without
    // unmounting), the saved name/color are stale — re-seed when the inputs
    // change, but never clobber a restored draft after rotation.
    var lastInitial by rememberSaveable { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(initialName, initialColorIndex) {
        if (lastInitial != null && lastInitial != (initialName to initialColorIndex)) {
            name = initialName
            color = initialColorIndex
        }
        lastInitial = initialName to initialColorIndex
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val shapes = LocalAccessibility.current.shapeIds
                    (0 until ListAccents.size).forEach { i ->
                        Box(
                            modifier = Modifier
                                .size(27.dp)
                                .clip(if (shapes) listShape(i) else CircleShape)
                                .background(
                                    if (shapes) MaterialTheme.colorScheme.onSurfaceVariant
                                    else listColor(i),
                                )
                                .clickable { color = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (color == i) {
                                // Tick cut out in the dialog's own surface color, so it reads as
                                // negative space in the swatch rather than a painted-on glyph.
                                Icon(
                                    Icons.Rounded.Check,
                                    null,
                                    Modifier.size(15.dp),
                                    tint = AlertDialogDefaults.containerColor,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            // A blank name reads as a broken Create button when the click silently
            // no-ops — disable the button instead.
            TextButton(
                onClick = { onConfirm(name.trim(), color) },
                enabled = name.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
