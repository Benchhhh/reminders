package com.material.reminder.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.material.reminder.data.AutoDeleteWindow
import com.material.reminder.data.AutoClearDeletedWindow
import com.material.reminder.data.ClearScope
import com.material.reminder.ui.AppSwitch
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
    inlineBar: Boolean,
    onInlineBar: (Boolean) -> Unit,
    accessibility: AccessibilityPrefs,
    onLeftHanded: (Boolean) -> Unit,
    onShapeIds: (Boolean) -> Unit,
    autoDelete: AutoDeleteWindow,
    onAutoDelete: (AutoDeleteWindow) -> Unit,
    autoClearDeleted: AutoClearDeletedWindow,
    onAutoClearDeleted: (AutoClearDeletedWindow) -> Unit,
    onClearLists: (ClearScope) -> Unit,
) {
    // rememberSaveable: a dialog open during rotation/process death comes back
    // open instead of silently dropping the user's place.
    var barDialog by rememberSaveable { mutableStateOf(false) }
    var homeDialog by rememberSaveable { mutableStateOf(false) }
    var autoDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var autoClearDeletedDialog by rememberSaveable { mutableStateOf(false) }
    var clearScopeDialog by rememberSaveable { mutableStateOf(false) }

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
                    position = 0,
                    sectionSize = 4,
                    onClick = { homeDialog = true },
                )
                SettingsRow(
                    title = "Auto-delete completed reminders",
                    support = "Removes checked-off reminders after the chosen period",
                    value = autoDelete.label,
                    position = 1,
                    sectionSize = 4,
                    onClick = { autoDeleteDialog = true },
                )
                SettingsRow(
                    title = "Auto-clear deleted reminders",
                    support = "Removes reminders from the Deleted list after the chosen period",
                    value = autoClearDeleted.label,
                    position = 2,
                    sectionSize = 4,
                    onClick = { autoClearDeletedDialog = true },
                )
                SettingsRow(
                    title = "Clear lists",
                    support = "Empties the Completed or Deleted list right away",
                    value = "",
                    position = 3,
                    sectionSize = 4,
                    onClick = { clearScopeDialog = true },
                )
            }
            SettingsGroup("Appearance") {
                SettingsRow(
                    title = "Change the Reminder Bar",
                    support = "Choose how the Reminder Bar should look",
                    value = barStyle.label,
                    position = 0,
                    sectionSize = 2,
                    onClick = { barDialog = true },
                )
                SettingsSwitchRow(
                    title = "Inline search and add",
                    support = "Merges the search bar and the + button into one bottom group",
                    checked = inlineBar,
                    position = 1,
                    sectionSize = 2,
                    onChecked = onInlineBar,
                )
            }
            SettingsGroup("Accessibility") {
                SettingsSwitchRow(
                    title = "Left handed mode",
                    support = "Swaps the + button to the left",
                    checked = accessibility.leftHanded,
                    position = 0,
                    sectionSize = 2,
                    onChecked = onLeftHanded,
                )
                SettingsSwitchRow(
                    title = "Colorblind mode",
                    support = "Replaces colors with shapes as identifiers",
                    checked = accessibility.shapeIds,
                    position = 1,
                    sectionSize = 2,
                    onChecked = onShapeIds,
                )
            }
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

    if (autoClearDeletedDialog) {
        ChoiceListDialog(
            entries = AutoClearDeletedWindow.entries.toList(),
            labelOf = { it.label },
            current = autoClearDeleted,
            onPick = {
                onAutoClearDeleted(it)
                autoClearDeletedDialog = false
            },
            onDismiss = { autoClearDeletedDialog = false },
        )
    }

    if (clearScopeDialog) {
        // Action dialog, not a setting: no "current" choice, so no row carries a check.
        ChoiceListDialog(
            entries = ClearScope.entries.toList(),
            labelOf = { it.label },
            current = null,
            onPick = {
                onClearLists(it)
                clearScopeDialog = false
            },
            onDismiss = { clearScopeDialog = false },
        )
    }
}

/** A named settings section: header + rows. Not-yet-used groups are headers only. */
@Composable
private fun SettingsGroup(title: String, content: (@Composable ColumnScope.() -> Unit)? = null) {
    SectionHeader(title)
    if (content != null) {
        // Segmented gap so stacked rows join into one continuous card, like the
        // home sections and ChoiceListDialog below.
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            content = content,
        )
    }
}

/**
 * Title + supporting text with the current value trailing; whole row tappable.
 * Hand-assembled segmented card (Surface + centered Row) rather than the
 * [SegmentedListItem] trailing slot: ListItem anchors trailing content to the
 * ROW TOP, which parked the value label beside the title line (c1.png crop on
 * device). A CenterVertically Row parks it on the card's y-midline as the user
 * asked. Same fills, corner shapes, elevation, and 16dp content padding as the
 * list-item rows via ListItemDefaults helpers.
 */
@Composable
private fun SettingsRow(
    title: String,
    support: String,
    value: String,
    position: Int,
    sectionSize: Int,
    onClick: () -> Unit,
) {
    SettingsCard(position = position, sectionSize = sectionSize, onClick = onClick) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                support,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(16.dp))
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
 * Same hand-assembled card as [SettingsRow] — the ListItem `checked` overload
 * compiles but renders no switch on this M3 version, and the centered Row also
 * parks the switch on the card's y-midline.
 */
@Composable
private fun SettingsSwitchRow(
    title: String,
    support: String,
    checked: Boolean,
    position: Int,
    sectionSize: Int,
    onChecked: (Boolean) -> Unit,
) {
    SettingsCard(position = position, sectionSize = sectionSize, onClick = { onChecked(!checked) }) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                support,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(16.dp))
        AppSwitch(checked = checked, onCheckedChange = onChecked)
    }
}

/** Segmented card shared by the settings rows: per-position corner shapes and
 *  fills identical to home's list items, whole card clickable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsCard(
    position: Int,
    sectionSize: Int,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ListItemDefaults.segmentedShapes(position, sectionSize).shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = ListItemDefaults.elevation().elevation,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ListItemDefaults.ContentPadding),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceListDialog(
    entries: List<T>,
    labelOf: (T) -> String,
    current: T?,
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
