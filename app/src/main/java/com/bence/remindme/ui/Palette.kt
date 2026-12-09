package com.bence.remindme.ui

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
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.ReminderList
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

val accentCount: Int get() = ListAccents.size

fun listColor(index: Int): Color = ListAccents[abs(index % ListAccents.size)]

@Composable
fun ListDot(colorIndex: Int, modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp).background(listColor(colorIndex), CircleShape))
}

/** Create-group dialog shared by the home speed dial and the editor's list picker. */
@Composable
fun NewListDialog(onDismiss: () -> Unit, onConfirm: (name: String, colorIndex: Int) -> Unit) {
    ListEditorDialog("New group", "", 0, "Create", onDismiss, onConfirm)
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
                    (0 until accentCount).forEach { i ->
                        Box(
                            modifier = Modifier
                                .size(27.dp)
                                .clip(CircleShape)
                                .background(listColor(i))
                                .clickable { color = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (color == i) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = Color.White)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val trimmed = name.trim()
                if (trimmed.isNotEmpty()) onConfirm(trimmed, color)
            }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
