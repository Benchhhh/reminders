package com.material.reminder.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.material.reminder.data.AutoDeleteWindow
import com.material.reminder.ui.ExpressiveMenuItem
import com.material.reminder.ui.list.SectionHeader

/** Settings home: grouped sections (General, Appearance, Accessibility). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    barStyle: BarStyle,
    onBarStyle: (BarStyle) -> Unit,
    accessibility: AccessibilityPrefs,
    onLeftHanded: (Boolean) -> Unit,
    onShapeIds: (Boolean) -> Unit,
    autoDelete: AutoDeleteWindow,
    onAutoDelete: (AutoDeleteWindow) -> Unit,
) {
    var barDialog by remember { mutableStateOf(false) }
    var autoDeleteDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
            SettingsGroup("General") {
                SettingsRow(
                    title = "Auto delete completed",
                    support = "Removes checked-off reminders after the chosen period",
                    value = autoDelete.label,
                    onClick = { autoDeleteDialog = true },
                )
            }
            SectionDivider()
            SettingsGroup("Appearance") {
                SettingsRow(
                    title = "Change the Reminder Bar",
                    support = "Choose how the Reminder Bar should look",
                    value = barStyle.label,
                    onClick = { barDialog = true },
                )
            }
            SectionDivider()
            SettingsGroup("Accessibility") {
                SettingsSwitchRow(
                    title = "Left handed mode",
                    support = "Swaps the + button to the left",
                    checked = accessibility.leftHanded,
                    onChecked = onLeftHanded,
                )
                SettingsSwitchRow(
                    title = "Shape list identifiers",
                    support = "Replaces colors with shapes to identify lists",
                    checked = accessibility.shapeIds,
                    onChecked = onShapeIds,
                )
            }
            SectionDivider()
            Text(
                "Made with ❤️ and Qwen by Bench",
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (barDialog) {
        BarStyleDialog(
            current = barStyle,
            onPick = {
                onBarStyle(it)
                barDialog = false
            },
            onDismiss = { barDialog = false },
        )
    }

    if (autoDeleteDialog) {
        AutoDeleteDialog(
            current = autoDelete,
            onPick = {
                onAutoDelete(it)
                autoDeleteDialog = false
            },
            onDismiss = { autoDeleteDialog = false },
        )
    }
}

/** Hairline between settings sections (M3 outlineVariant keeps it subtle). */
@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 10.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** A named settings section: header + rows. Not-yet-used groups are headers only. */
@Composable
private fun SettingsGroup(title: String, content: (@Composable ColumnScope.() -> Unit)? = null) {
    SectionHeader(title)
    if (content != null) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** Title + supporting text with the current value trailing; whole row tappable. */
@Composable
private fun SettingsRow(title: String, support: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                support,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Title + supporting text with a Material 3 switch trailing (https://developer.android.com/develop/ui/compose/components/switch);
 * the whole row is tappable, the switch itself reflects and toggles the state.
 */
@Composable
private fun SettingsSwitchRow(title: String, support: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onChecked(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                support,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

/**
 * M3 Expressive choice dialog: tonal card with expressive corners and the same stadium
 * pill rows as the vertical menus; the current choice is pre-tinted.
 */
@Composable
private fun BarStyleDialog(
    current: BarStyle,
    onPick: (BarStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                BarStyle.entries.forEach { style ->
                    ExpressiveMenuItem(
                        label = style.label,
                        selected = style == current,
                        onClick = { onPick(style) },
                    )
                }
            }
        }
    }
}

/** Same expressive choice dialog for the auto-delete window (Off / 7 days / 30 days). */
@Composable
private fun AutoDeleteDialog(
    current: AutoDeleteWindow,
    onPick: (AutoDeleteWindow) -> Unit,
    onDismiss: () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                AutoDeleteWindow.entries.forEach { window ->
                    ExpressiveMenuItem(
                        label = window.label,
                        selected = window == current,
                        onClick = { onPick(window) },
                    )
                }
            }
        }
    }
}
