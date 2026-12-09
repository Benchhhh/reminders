package com.bence.remindme.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bence.remindme.ui.ExpressiveMenuItem
import com.bence.remindme.ui.list.SectionHeader

/** Settings home: grouped sections (General, Appearance, Accessibility). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    barStyle: BarStyle,
    onBarStyle: (BarStyle) -> Unit,
) {
    // Hardware/gesture back returns Home instead of exiting the app.
    BackHandler(onBack = onBack)

    var barDialog by remember { mutableStateOf(false) }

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
            SettingsGroup("General")
            SettingsGroup("Appearance") {
                SettingsRow(
                    title = "Change the Reminder Bar",
                    support = "Choose how the Reminder Bar should look.",
                    value = barStyle.label,
                    onClick = { barDialog = true },
                )
            }
            SettingsGroup("Accessibility")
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
            color = MaterialTheme.colorScheme.tertiary,
        )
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
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Column(Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                Text(
                    "Change the Reminder Bar",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                )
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
