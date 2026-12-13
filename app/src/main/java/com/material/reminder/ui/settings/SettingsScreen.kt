package com.material.reminder.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.material.reminder.data.AutoDeleteWindow
import com.material.reminder.ui.list.SectionHeader

/** Settings home: grouped sections (General, Appearance, Accessibility). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    barStyle: BarStyle,
    onBarStyle: (BarStyle) -> Unit,
    homeView: HomeView,
    onHomeView: (HomeView) -> Unit,
    accessibility: AccessibilityPrefs,
    onLeftHanded: (Boolean) -> Unit,
    onShapeIds: (Boolean) -> Unit,
    autoDelete: AutoDeleteWindow,
    onAutoDelete: (AutoDeleteWindow) -> Unit,
) {
    // rememberSaveable: a dialog open during rotation/process death comes back
    // open instead of silently dropping the user's place.
    var barDialog by rememberSaveable { mutableStateOf(false) }
    var homeDialog by rememberSaveable { mutableStateOf(false) }
    var autoDeleteDialog by rememberSaveable { mutableStateOf(false) }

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
        // Scrollable: at large system fonts the section list used to run off the
        // bottom of the screen with no way to reach Accessibility.
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsGroup("General") {
                SettingsRow(
                    title = "Home screen",
                    support = "Select what shows at the top of the home screen",
                    value = homeView.label,
                    onClick = { homeDialog = true },
                )
                SettingsRow(
                    title = "Auto-delete completed reminders",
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
        ChoiceListDialog(
            entries = BarStyle.entries.toList(),
            labelOf = { it.label },
            current = barStyle,
            onPick = {
                onBarStyle(it)
                barDialog = false
            },
            onDismiss = { barDialog = false },
        )
    }

    if (homeDialog) {
        ChoiceListDialog(
            entries = HomeView.entries.toList(),
            labelOf = { it.label },
            current = homeView,
            onPick = {
                onHomeView(it)
                homeDialog = false
            },
            onDismiss = { homeDialog = false },
        )
    }

    if (autoDeleteDialog) {
        ChoiceListDialog(
            entries = AutoDeleteWindow.entries.toList(),
            labelOf = { it.label },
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
 * Choice dialog built from the same segmented list items as home's lists
 * ([SegmentedListItem] + [ListItemDefaults.segmentedShapes]): the option rows
 * stack into one continuous card that rounds only at the section ends, exactly
 * like the "My Lists" rows on the home screen. The current choice carries a
 * check; BasicAlertDialog contributes no card of its own, so the rows are the
 * whole dialog.
 */
@Composable
private fun <T> ChoiceListDialog(
    entries: List<T>,
    labelOf: (T) -> String,
    current: T,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        // Same separators as home: the SegmentedGap between rows plus square middle
        // corners leaves a thin slit between items; the dialog dim itself provides
        // the contrast, so no panel sits behind the stack.
        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            entries.forEachIndexed { index, entry ->
                val checked = entry == current
                SegmentedListItem(
                    onClick = { onPick(entry) },
                    shapes = ListItemDefaults.segmentedShapes(index, entries.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    elevation = ListItemDefaults.elevation(),
                    trailingContent = if (checked) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                            )
                        }
                    } else {
                        null
                    },
                ) {
                    Text(labelOf(entry))
                }
            }
        }
    }
}
