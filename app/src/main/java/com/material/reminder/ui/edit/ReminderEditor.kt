package com.material.reminder.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimeScroll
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
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.data.RepeatPreset
import com.material.reminder.domain.NextTrigger
import com.material.reminder.ui.ExpressiveMenu
import com.material.reminder.ui.ExpressiveMenuDivider
import com.material.reminder.ui.ExpressiveMenuItem
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.NewListDialog
import com.material.reminder.ui.dayShort
import com.material.reminder.ui.label
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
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
    // A stored localTime of 0 is the "nothing picked" sentinel (unscheduled reminder).
    val initialWall: LocalDateTime? = original?.takeIf { it.localTime > 0L }?.let { NextTrigger.wallClock(it) }

    // The system-hosted "Scheduled" group is never offered as a choice: it fills
    // itself with one derived preview per repeating group.
    val pickableLists = lists.filterNot { it.isSystem }

    var title by rememberSaveable { mutableStateOf(original?.title ?: "") }
    var notes by rememberSaveable { mutableStateOf(original?.notes ?: "") }
    var urgent by rememberSaveable { mutableStateOf(original?.urgent ?: false) }
    var listId by rememberSaveable {
        mutableStateOf(original?.listId ?: presetListId ?: pickableLists.firstOrNull()?.id ?: 0L)
    }
    var epochDay by rememberSaveable { mutableStateOf<Long?>(initialWall?.toLocalDate()?.toEpochDay()) }
    var minuteOfDay by rememberSaveable { mutableStateOf<Int?>(initialWall?.let { it.hour * 60 + it.minute }) }
    var repeat by rememberSaveable { mutableStateOf(original?.repeat ?: RepeatPreset.NONE) }
    var anchor by rememberSaveable {
        mutableStateOf(original?.repeatAnchor ?: LocalDate.now().dayOfMonth)
    }
    // CUSTOM: weekday bitmask (bit0=Mon..bit6=Sun), stored in repeatAnchor on save.
    // Restored from the row when editing a custom series; seeded on entering the mode.
    var customMask by rememberSaveable {
        mutableStateOf((original?.repeatAnchor ?: 0).let { if (original?.repeat == RepeatPreset.CUSTOM) it else 0 })
    }
    // End of a repeating series (epoch-day; NULL = never). Restored from the stored
    // endsAt instant by projecting it back through the reminder's own zone.
    // A legacy/corrupt zoneId must not throw during initial composition — parse
    // ONCE defensively and reuse the resolved zone everywhere (save included).
    val storedZone = remember(original) {
        runCatching { ZoneId.of(original?.zoneId ?: "") }.getOrElse { ZoneId.systemDefault() }
    }
    var endEpochDay by rememberSaveable {
        mutableStateOf<Long?>(
            original?.let { o ->
                o.endsAt?.let {
                    Instant.ofEpochMilli(it).atZone(storedZone).toLocalDate().toEpochDay()
                }
            },
        )
    }

    // Date and time are each optional. The half that stays unset falls back for the
    // schedule math: no time -> 9:00am on the picked day (a sane morning default,
    // not midnight); no date -> today.
    // When NEITHER is picked the reminder saves with the localTime 0 sentinel:
    // no trigger, no alarm, no notification.
    val date = epochDay?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()
    val time = minuteOfDay?.let { LocalTime.of(it / 60, it % 60) } ?: LocalTime.of(9, 0)
    val hasSchedule = epochDay != null || minuteOfDay != null

    // A date that doesn't sit on the schedule is never an error: the repeat engine
    // rolls the series forward to its next real occurrence (picking a Wednesday on a
    // Thursday just means the series starts next Wednesday). Only an unmatchable
    // custom selection or an end before the start blocks the save.
    val scheduleConflict: String? = when {
        repeat == RepeatPreset.CUSTOM && customMask and 0x7F == 0 ->
            "Pick at least one weekday to repeat on."
        repeat != RepeatPreset.NONE && endEpochDay?.let { it < date.toEpochDay() } == true ->
            "The end date comes before the start date."
        else -> null
    }

    fun selectRepeat(mode: RepeatPreset) {
        if (mode == RepeatPreset.CUSTOM) {
            // The mask is reset whenever Custom gets hidden again (auto-collapse or
            // picking another preset), so re-entering Custom starts from the current
            // preset's days instead of a stale multi-selection.
            if (customMask and 0x7F == 0) {
                customMask = when (repeat) {
                    RepeatPreset.DAILY -> 0x7F
                    RepeatPreset.WEEKDAYS -> 0x1F
                    RepeatPreset.WEEKENDS -> 0x60
                    RepeatPreset.WEEKLY -> 1 shl (anchor.coerceIn(1, 7) - 1)
                    else -> 1 shl (date.dayOfWeek.value - 1)
                }
            }
        } else if (repeat == RepeatPreset.CUSTOM) {
            customMask = 0
        }
        repeat = mode
        // A series needs a real start: if neither date nor time was picked, choosing
        // a repeat mode seeds the default schedule (today at 9:00) instead of letting
        // the save silently produce a "No scheduled time" reminder that never fires.
        if (mode != RepeatPreset.NONE && epochDay == null && minuteOfDay == null) {
            epochDay = LocalDate.now().toEpochDay()
            minuteOfDay = 9 * 60
        }
        // Re-seed the anchor from the picked date so "Weekly" means the shown weekday.
        when (mode) {
            RepeatPreset.WEEKLY -> anchor = date.dayOfWeek.value
            RepeatPreset.MONTHLY -> anchor = date.dayOfMonth
            else -> Unit
        }
    }

    // rememberSaveable: rotating while a picker/menu is open used to drop it and
    // its pending selection.
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showEndPicker by rememberSaveable { mutableStateOf(false) }
    var repeatMenuOpen by rememberSaveable { mutableStateOf(false) }
    var listMenuOpen by rememberSaveable { mutableStateOf(false) }
    var newListOpen by rememberSaveable { mutableStateOf(false) }

    // The ModalBottomSheet is the container now: shape, color, tonal elevation, and
    // drag handle all come from the sheet. The form is its scrollable content — the
    // sheet consumes window insets and imePadding lifts fields above the keyboard.
    Column(
        modifier = Modifier
            .imePadding()
            // ~70% of the screen: the handle and form sit high enough to show every
            // field, but the dimmed home stays visible above the sheet.
            .fillMaxHeight(0.7f)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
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
                    val zoneForSave = storedZone.id
                    // A picked time that has already passed would create a ghost
                    // "Overdue" row that fires its alarm the second it is saved —
                    // roll it to the same time tomorrow instead.
                    var saveDate = date
                    // Roll-forward only applies to a selection made/changed in this
                    // session. Editing an already-past reminder (e.g. just toggling
                    // Urgent on a fired one-shot) must keep its stored instant —
                    // otherwise saving silently jumps the row to tomorrow.
                    val origPicked = original?.takeIf { it.localTime != 0L }?.let {
                        Instant.ofEpochMilli(it.localTime).atZone(ZoneOffset.UTC)
                    }
                    val untouchedOriginal = origPicked != null &&
                        origPicked.toLocalDate() == date && origPicked.toLocalTime() == time
                    if (!untouchedOriginal && (hasSchedule || repeat != RepeatPreset.NONE) &&
                        // Wall-clock comparison: localTime stores the picked wall time
                        // encoded as UTC, so comparing that encoding to Instant.now()
                        // would misjudge "past" by the whole zone offset (in ET every
                        // same-day pick looked past and rolled to tomorrow).
                        LocalDateTime.of(saveDate, time).isBefore(LocalDateTime.now())
                    ) {
                        saveDate = saveDate.plusDays(1)
                    }
                    onSave(
                        (original ?: Reminder(title = "", listId = 0, localTime = 0, zoneId = "")).copy(
                            title = title.trim(),
                            notes = notes.trim(),
                            listId = listId,
                            localTime = if (hasSchedule || repeat != RepeatPreset.NONE)
                                LocalDateTime.of(saveDate, time).toInstant(ZoneOffset.UTC).toEpochMilli()
                            else 0L, // no date, no time, no repeat: reminder without a notification
                            zoneId = zoneForSave,
                            repeat = repeat,
                            repeatAnchor = if (repeat == RepeatPreset.CUSTOM) customMask else anchor,
                            endsAt = if (repeat == RepeatPreset.NONE) null else endEpochDay?.let {
                                ZonedDateTime.of(LocalDate.ofEpochDay(it), LocalTime.MAX, ZoneId.of(zoneForSave))
                                    .toInstant().toEpochMilli()
                            },
                            urgent = urgent,
                        )
                    )
                },
                enabled = title.isNotBlank() && listId != 0L && scheduleConflict == null,
            ) { Text("Save") }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Reminder") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        // Urgent: alarm-style firing + persistent live notification after dismiss
        // (see Notifier). The switch works for one-shots and repeats alike; a
        // repeating reminder fires urgent with EVERY occurrence.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Urgent Reminder", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Fires as an alarm; dismissing it keeps a live notification until you complete the reminder",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = urgent, onCheckedChange = { urgent = it })
        }

        FullWidthPill(
            "Date",
            // With only a time picked the schedule math falls back to today anyway —
            // show that date instead of a misleading "Not set".
            epochDay?.let {
                LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
            } ?: if (minuteOfDay != null) {
                date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
            } else "Not set",
        ) { showDatePicker = true }
        FullWidthPill(
            "Time",
            minuteOfDay?.let {
                LocalTime.of(it / 60, it % 60).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
            } ?: "Not set",
        ) { showTimePicker = true }

        // Repeat: one full-width dropdown instead of a chip row.
        Box {
            FullWidthPill("Repeat", repeat.label, expanded = repeatMenuOpen) {
                repeatMenuOpen = true
            }
            ExpressiveMenu(expanded = repeatMenuOpen, onDismissRequest = { repeatMenuOpen = false }) {
                RepeatPreset.entries.forEach { mode ->
                    ExpressiveMenuItem(
                        label = mode.label,
                        selected = repeat == mode,
                        onClick = {
                            selectRepeat(mode)
                            repeatMenuOpen = false
                        },
                    )
                }
            }
        }
        if (repeat == RepeatPreset.WEEKLY && epochDay == null) {
            // Only without an explicit date does the chip row pick the weekday;
            // with a date selected, that date IS the weekly anchor.
            // Centered: the narrow day chips were pulled to the left edge.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                DayOfWeek.entries.forEach { day ->
                    FilterChip(
                        selected = anchor == day.value,
                        onClick = { anchor = day.value },
                        label = { Text(dayShort(day)) },
                    )
                }
            }
        }
        if (repeat == RepeatPreset.CUSTOM) {
            // Multi-select version of the weekly row. The mask always shows (a picked
            // date only anchors WHEN the series starts, not WHICH days repeat).
            // Exact Mon-Fri collapses to Weekdays; all seven collapses to Daily.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                DayOfWeek.entries.forEach { day ->
                    val bit = 1 shl (day.value - 1)
                    FilterChip(
                        selected = customMask and bit != 0,
                        onClick = {
                            val next = customMask xor bit
                            when (next and 0x7F) {
                                // An exact preset selection leaves Custom behind; the mask
                                // clears so re-entering Custom starts fresh.
                                0x1F -> { repeat = RepeatPreset.WEEKDAYS; customMask = 0 }
                                0x60 -> { repeat = RepeatPreset.WEEKENDS; customMask = 0 }
                                0x7F -> { repeat = RepeatPreset.DAILY; customMask = 0 }
                                else -> customMask = next
                            }
                        },
                        label = { Text(dayShort(day)) },
                    )
                }
            }
        }
        if (repeat == RepeatPreset.MONTHLY && epochDay == null) {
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
        if (repeat != RepeatPreset.NONE) {
            FullWidthPill(
                "Ends",
                endEpochDay?.let {
                    LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
                } ?: "Never",
            ) { showEndPicker = true }
        }
        if (scheduleConflict != null) {
            Text(
                scheduleConflict,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        // List: same full-width dropdown treatment.
        Box {
            FullWidthPill(
                "List",
                lists.firstOrNull { it.id == listId }?.name ?: "Choose list",
                expanded = listMenuOpen,
            ) { listMenuOpen = true }
            ExpressiveMenu(expanded = listMenuOpen, onDismissRequest = { listMenuOpen = false }) {
                pickableLists.forEach { l ->
                    ExpressiveMenuItem(
                        label = l.name,
                        leading = { ListDot(l.colorIndex) },
                        selected = listId == l.id,
                        onClick = {
                            listId = l.id
                            listMenuOpen = false
                        },
                    )
                }
                ExpressiveMenuDivider()
                ExpressiveMenuItem(
                    label = "New list…",
                    leading = { Icon(Icons.Rounded.Add, null) },
                    onClick = {
                        listMenuOpen = false
                        newListOpen = true
                    },
                )
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (epochDay ?: LocalDate.now().toEpochDay()) * 86_400_000L,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                Row {
                    // Explicit way back to "no date picked".
                    TextButton(onClick = {
                        epochDay = null
                        showDatePicker = false
                    }) { Text("Clear") }
                    TextButton(onClick = {
                        state.selectedDateMillis?.let {
                            val picked = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                            epochDay = picked.toEpochDay()
                            // With a date picked the day selectors hide — the date IS
                            // the anchor: weekly = that weekday, monthly = that day-of-month.
                            if (repeat == RepeatPreset.WEEKLY) anchor = picked.dayOfWeek.value
                            if (repeat == RepeatPreset.MONTHLY) anchor = picked.dayOfMonth
                        }
                        showDatePicker = false
                    }) { Text("OK") }
                }
            },
        ) { DatePicker(state = state) }
    }

    if (showEndPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (endEpochDay ?: date.toEpochDay()) * 86_400_000L,
        )
        DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                Row {
                    // Explicit way back to an open-ended series.
                    TextButton(onClick = {
                        endEpochDay = null
                        showEndPicker = false
                    }) { Text("Never") }
                    TextButton(onClick = {
                        state.selectedDateMillis?.let {
                            endEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                        }
                        showEndPicker = false
                    }) { Text("OK") }
                }
            },
        ) { DatePicker(state = state) }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            // Date-only reminders land at 9:00am — open the wheel there so the
            // default is visible and adjustable, not whatever the clock says.
            initialHour = minuteOfDay?.let { it / 60 } ?: 9,
            initialMinute = minuteOfDay?.let { it % 60 } ?: 0,
            is24Hour = true,
        )
        // Expressive variant: vibrant scroll wheel instead of the analog dial.
        VibrantTimePickerDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                Row {
                    // Explicit way back to "no time picked" (reminder then fires at
                    // 9:00am of its date, or stays silent if no date either).
                    TextButton(onClick = {
                        minuteOfDay = null
                        showTimePicker = false
                    }) { Text("Clear") }
                    TextButton(onClick = {
                        minuteOfDay = state.hour * 60 + state.minute
                        showTimePicker = false
                    }) { Text("OK") }
                }
            },
        ) { TimeScroll(state = state, shapes = TimePickerDefaults.shapes()) }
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
