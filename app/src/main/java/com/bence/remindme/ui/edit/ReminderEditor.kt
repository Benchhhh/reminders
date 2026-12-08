package com.bence.remindme.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.VibrantTimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import com.bence.remindme.data.RepeatPreset
import com.bence.remindme.domain.NextTrigger
import com.bence.remindme.ui.NewListDialog
import com.bence.remindme.ui.label
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen create/edit form (the agreed "classic form entry"). Every control is a
 * full-width expressive pill stacked in one column; date and time survive rotation via
 * epoch-day / minute-of-day in [rememberSaveable].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(
    original: Reminder?,
    presetListId: Long?,
    lists: List<ReminderList>,
    onDismiss: () -> Unit,
    onSave: (Reminder) -> Unit,
    onCreateList: (name: String, colorIndex: Int, onCreated: (Long) -> Unit) -> Unit,
) {
    val initialWall: LocalDateTime = original?.let { NextTrigger.wallClock(it) }
        ?: LocalDateTime.now().plusMinutes(60).withSecond(0).withNano(0)

    var title by rememberSaveable { mutableStateOf(original?.title ?: "") }
    var notes by rememberSaveable { mutableStateOf(original?.notes ?: "") }
    var listId by rememberSaveable {
        mutableStateOf(original?.listId ?: presetListId ?: lists.firstOrNull()?.id ?: 0L)
    }
    var epochDay by rememberSaveable { mutableStateOf(initialWall.toLocalDate().toEpochDay()) }
    var minuteOfDay by rememberSaveable { mutableStateOf(initialWall.hour * 60 + initialWall.minute) }
    var repeat by rememberSaveable { mutableStateOf(original?.repeat ?: RepeatPreset.NONE) }
    var anchor by rememberSaveable { mutableStateOf(original?.repeatAnchor ?: initialWall.dayOfMonth) }

    val date = LocalDate.ofEpochDay(epochDay)
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)

    fun selectRepeat(mode: RepeatPreset) {
        repeat = mode
        // Re-seed the anchor from the picked date so "Weekly" means the shown weekday.
        anchor = when (mode) {
            RepeatPreset.WEEKLY -> date.dayOfWeek.value
            RepeatPreset.MONTHLY -> date.dayOfMonth
            else -> anchor
        }
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var repeatMenuOpen by remember { mutableStateOf(false) }
    var listMenuOpen by remember { mutableStateOf(false) }
    var newListOpen by remember { mutableStateOf(false) }

    // Card node spans flush to the bottom; insets live on the scrolling content.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                Text(
                    if (original == null) "New" else "Edit",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        onSave(
                            (original ?: Reminder(title = "", listId = 0, localTime = 0, zoneId = "")).copy(
                                title = title.trim(),
                                notes = notes.trim(),
                                listId = listId,
                                localTime = LocalDateTime.of(date, time).toInstant(ZoneOffset.UTC).toEpochMilli(),
                                zoneId = original?.zoneId ?: ZoneId.systemDefault().id,
                                repeat = repeat,
                                repeatAnchor = anchor,
                            )
                        )
                    },
                    enabled = title.isNotBlank() && listId != 0L,
                ) { Text("Save") }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("What") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
            )

            FullWidthPill("Date", date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))) {
                showDatePicker = true
            }
            FullWidthPill("Time", time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))) {
                showTimePicker = true
            }

            // Repeat: one full-width dropdown instead of a chip row.
            Box {
                FullWidthPill("Repeat", repeat.label, expanded = repeatMenuOpen) {
                    repeatMenuOpen = true
                }
                DropdownMenu(expanded = repeatMenuOpen, onDismissRequest = { repeatMenuOpen = false }) {
                    RepeatPreset.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            leadingIcon = if (repeat == mode) {
                                { Icon(Icons.Rounded.Check, null) }
                            } else {
                                null
                            },
                            onClick = {
                                selectRepeat(mode)
                                repeatMenuOpen = false
                            },
                        )
                    }
                }
            }
            if (repeat == RepeatPreset.WEEKLY) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = anchor == day.value,
                            onClick = { anchor = day.value },
                            label = { Text(day.getDisplayName(TextStyle.NARROW, Locale.getDefault())) },
                        )
                    }
                }
            }
            if (repeat == RepeatPreset.MONTHLY) {
                // Plain remember is enough: `anchor` is saveable, so a recreation
                // re-seeds the slider from the restored day-of-month.
                val monthSlider = remember {
                    SliderState(value = anchor.toFloat(), steps = 29, trackRange = 1f..31f)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        state = monthSlider,
                        onValueChange = { v ->
                            monthSlider.value = v
                            anchor = v.roundToInt()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text("day $anchor", modifier = Modifier.padding(start = 12.dp))
                }
            }

            // Group: same full-width dropdown treatment.
            Box {
                FullWidthPill(
                    "Group",
                    lists.firstOrNull { it.id == listId }?.name ?: "Choose group",
                    expanded = listMenuOpen,
                ) { listMenuOpen = true }
                DropdownMenu(expanded = listMenuOpen, onDismissRequest = { listMenuOpen = false }) {
                    lists.forEach { l ->
                        DropdownMenuItem(
                            text = { Text(l.name) },
                            leadingIcon = if (listId == l.id) {
                                { Icon(Icons.Rounded.Check, null) }
                            } else {
                                null
                            },
                            onClick = {
                                listId = l.id
                                listMenuOpen = false
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("New group…") },
                        onClick = {
                            listMenuOpen = false
                            newListOpen = true
                        },
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = epochDay * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        epochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
        ) { DatePicker(state = state) }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            initialHour = time.hour,
            initialMinute = time.minute,
            is24Hour = true,
        )
        // Expressive variant: vibrant dial, stable in material3 1.5.0 (no required title).
        VibrantTimePickerDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    minuteOfDay = state.hour * 60 + state.minute
                    showTimePicker = false
                }) { Text("OK") }
            },
        ) { TimePicker(state = state) }
    }

    if (newListOpen) {
        NewListDialog(
            onDismiss = { newListOpen = false },
            onConfirm = { name, colorIndex ->
                newListOpen = false
                onCreateList(name, colorIndex) { id -> listId = id }
            },
        )
    }
}

/** One full-width expressive pill: caption left, current value, caret right. */
@Composable
private fun FullWidthPill(label: String, value: String, expanded: Boolean = false, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
