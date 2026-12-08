package com.bence.remindme.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import com.bence.remindme.data.RepeatPreset
import com.bence.remindme.domain.NextTrigger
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

/**
 * Full-screen create/edit form (the agreed "classic form entry"). Date and time are
 * kept as epoch-day / minute-of-day so they survive rotation via [rememberSaveable].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(
    original: Reminder?,
    lists: List<ReminderList>,
    onDismiss: () -> Unit,
    onSave: (Reminder) -> Unit,
    onCreateList: (String, (Long) -> Unit) -> Unit,
) {
    val initialWall: LocalDateTime = original?.let { NextTrigger.wallClock(it) }
        ?: LocalDateTime.now().plusMinutes(60).withSecond(0).withNano(0)

    var title by rememberSaveable { mutableStateOf(original?.title ?: "") }
    var notes by rememberSaveable { mutableStateOf(original?.notes ?: "") }
    var listId by rememberSaveable { mutableStateOf(original?.listId ?: lists.firstOrNull()?.id ?: 0L) }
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
    var listMenuOpen by remember { mutableStateOf(false) }
    var newListOpen by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f),
                ) { Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))) }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.weight(1f),
                ) { Text(time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))) }
            }

            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RepeatPreset.entries.forEach { mode ->
                    FilterChip(
                        selected = repeat == mode,
                        onClick = { selectRepeat(mode) },
                        label = { Text(mode.label) },
                    )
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = anchor.toFloat().coerceIn(1f, 31f),
                        onValueChange = { anchor = it.toInt() },
                        valueRange = 1f..31f,
                        steps = 29,
                        modifier = Modifier.weight(1f),
                    )
                    Text("day $anchor", modifier = Modifier.padding(start = 12.dp))
                }
            }

            Box {
                OutlinedButton(onClick = { listMenuOpen = true }) {
                    Text(lists.firstOrNull { it.id == listId }?.name ?: "Choose list")
                }
                DropdownMenu(expanded = listMenuOpen, onDismissRequest = { listMenuOpen = false }) {
                    lists.forEach { l ->
                        DropdownMenuItem(
                            text = { Text(l.name) },
                            onClick = {
                                listId = l.id
                                listMenuOpen = false
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("New list…") },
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
        AlertDialog(
            onDismissRequest = { newListOpen = false },
            title = { Text("New list") },
            text = {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("Name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newListName.trim()
                    if (name.isNotEmpty()) onCreateList(name) { id -> listId = id }
                    newListName = ""
                    newListOpen = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newListOpen = false }) { Text("Cancel") } },
        )
    }
}
