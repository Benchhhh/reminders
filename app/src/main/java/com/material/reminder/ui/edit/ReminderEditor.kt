package com.material.reminder.ui.edit

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimeScroll
import androidx.compose.material3.VibrantTimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.RepeatPreset
import com.material.reminder.data.parseTags
import com.material.reminder.data.tagList
import com.material.reminder.data.tagsToColumn
import com.material.reminder.domain.NextTrigger
import com.material.reminder.ui.AppSwitch
import com.material.reminder.ui.ExpressiveMenu
import com.material.reminder.ui.ExpressiveMenuDivider
import com.material.reminder.ui.ExpressiveMenuItem
import com.material.reminder.ui.ListDot
import com.material.reminder.ui.NewListDialog
import com.material.reminder.ui.dayShort
import com.material.reminder.ui.label
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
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
    /** Tags already used by live reminders (tombstones excluded), alphabetical —
     *  the quick-add chips under the Tags field. Empty = no chips. */
    knownTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (Reminder) -> Unit,
    onCreateList: (name: String, colorIndex: Int, onCreated: (Long) -> Unit) -> Unit,
    /** True inside the wide side sheet: the form fills the whole sheet instead
     *  of 70% (the sheet already spans the content area), and window insets are
     *  padded here because there is no sheet chrome consuming them. */
    wide: Boolean = false,
) {
    // A stored localTime of 0 is the "nothing picked" sentinel (unscheduled reminder).
    val initialWall: LocalDateTime? = original?.takeIf { it.localTime > 0L }?.let { NextTrigger.wallClock(it) }

    // The system-hosted "Scheduled" group is never offered as a choice: it fills
    // itself with one derived preview per repeating group.
    val pickableLists = lists.filterNot { it.isSystem }

    var title by rememberSaveable { mutableStateOf(original?.title ?: "") }
    var notes by rememberSaveable { mutableStateOf(original?.notes ?: "") }
    var url by rememberSaveable { mutableStateOf(original?.url ?: "") }
    var location by rememberSaveable { mutableStateOf(original?.location ?: "") }
    /** Tag text as typed; normalized into the column on save. Display form seeds
     *  from the row: "#a #b". */
    var tagsRaw by rememberSaveable {
        mutableStateOf(original?.tagList()?.joinToString(" ") { "#$it" } ?: "")
    }
    var urgent by rememberSaveable { mutableStateOf(original?.urgent ?: false) }
    // "Event": saving with this on mirrors the reminder into the device calendar —
    // event title = reminder title, event description = reminder notes. Flipping it
    // on asks for calendar access right away; a denial keeps the switch off. A row
    // that already carries an event starts switched on.
    var asEvent by rememberSaveable { mutableStateOf((original?.calendarEventId ?: 0L) > 0L) }
    val appContext = LocalContext.current
    val calendarAccess = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants -> asEvent = grants[Manifest.permission.WRITE_CALENDAR] == true }
    // First-time explainer popups: shown once per option EVER when the switch is
    // turned on (persisted flag). OK stays greyed out for 3 s so the text gets
    // read; Cancel (or dismiss) leaves the switch off.
    val dialogPrefs = remember {
        appContext.getSharedPreferences("editor_dialogs", Context.MODE_PRIVATE)
    }
    var showUrgentInfo by rememberSaveable { mutableStateOf(false) }
    var showEventInfo by rememberSaveable { mutableStateOf(false) }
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

    // Switching "Event" on needs calendar access NOW (so the switch can honestly
    // show ON); switching off just records intent — the event is removed on save.
    fun toggleEvent(on: Boolean) {
        if (!on) {
            asEvent = false
            return
        }
        val granted = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            .all { ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) asEvent = true
        else calendarAccess.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }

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
            RepeatPreset.YEARLY -> anchor = date.monthValue * 100 + date.dayOfMonth
            else -> Unit
        }
    }

    // rememberSaveable: rotating while a picker/menu is open used to drop it and
    // its pending selection.
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showEndPicker by rememberSaveable { mutableStateOf(false) }
    var showYearPicker by rememberSaveable { mutableStateOf(false) }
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
            // In the wide side sheet the container IS the content area, so fill it
            // fully — at 0.7 the Date/Time/Repeat/Ends/List pills fell below the
            // visible column — and clear the status bar here (no sheet insets).
            .then(if (wide) Modifier.safeDrawingPadding() else Modifier)
            .fillMaxHeight(if (wide) 1f else 0.7f)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // The title is centered against the WHOLE bar: Cancel and Save have
        // different widths, so the old spacer-sandwich parked "New"/"Edit"
        // visibly off-center. A Box overlay centers it exactly.
        Box {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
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
                            url = url.trim(),
                            location = location.trim(),
                            tags = tagsToColumn(parseTags(tagsRaw)),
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
                            // -1 = "create the calendar event on save"; id > 0 = keep/refresh it.
                            calendarEventId = if (asEvent) original?.calendarEventId ?: -1L else null,
                        )
                    )
                },
                enabled = title.isNotBlank() && listId != 0L && scheduleConflict == null,
            ) { Text("Save") }
            }
            Text(
                if (original == null) "New reminder" else "Edit reminder",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Settings-row look: one M3 segmented group — surfaceContainerHigh cards at
        // SegmentedGap spacing (near-touching slit), rounded only at the outer edges
        // of the group — the exact treatment the SettingsScreen cards use.
        val fieldColors = segmentFieldColors()
        // Half-gap group: the outer column spaces its children by 12.dp, but the
        // chip row and switch pills want a 6.dp rhythm against the field group.
        // Group the three in a zero-spaced column and pad the last two positively
        // — the padding modifier rejects negative values (it crashed the sheet).
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            TextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Reminder") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                shape = ListItemDefaults.segmentedShapes(0, FIELD_COUNT).shape,
                colors = fieldColors,
            )
            TextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
                shape = ListItemDefaults.segmentedShapes(1, FIELD_COUNT).shape,
                colors = fieldColors,
            )
            TextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("URL") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                shape = ListItemDefaults.segmentedShapes(2, FIELD_COUNT).shape,
                colors = fieldColors,
            )
            TextField(
                value = location,
                onValueChange = { location = it },
                label = { Text("Location") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                shape = ListItemDefaults.segmentedShapes(3, FIELD_COUNT).shape,
                colors = fieldColors,
            )
            TextField(
                value = tagsRaw,
                onValueChange = { tagsRaw = it },
                label = { Text("Tags (#work #home)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                shape = ListItemDefaults.segmentedShapes(4, FIELD_COUNT).shape,
                colors = fieldColors,
            )
        }
        // Quick-add chips for tags already in use elsewhere — the same sideways
        // FilterChip bar as in search mode. Tapping one appends it to the tag text,
        // and it drops out of the row (a tag already on this reminder is not offered
        // again). Removing stays a text edit; the chips only ever add.
        val usedTags = parseTags(tagsRaw).mapTo(mutableSetOf()) { it.lowercase() }
        val tagSuggestions = knownTags.filterNot { it.lowercase() in usedTags }
        if (tagSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    // Half of the outer column's 12.dp sibling gap, per the
                    // tighter rhythm requested for the tags row.
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tagSuggestions.forEach { tag ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            tagsRaw = if (tagsRaw.isBlank()) "#$tag" else "${tagsRaw.trimEnd()} #$tag"
                        },
                        shape = RoundedCornerShape(50),
                        label = { Text("#$tag", maxLines = 1) },
                    )
                }
            }
        }
        // Urgent and Event sit side by side, each in its own pill (same fill and
        // shape as the Date/Time buttons below); tapping anywhere on the pill
        // toggles. Urgent: alarm-style firing + persistent live notification after
        // dismiss (see Notifier) — works for one-shots and repeats alike. Event:
        // mirrors the reminder into the device calendar (event title = reminder
        // title, description = reminder notes); it needs a schedule to anchor on,
        // so it stays disabled while date, time and repeat are all unset.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Same half-gap as above the chip row, so the space below the
                // chips mirrors the space above them.
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SwitchPill(
                label = "Urgent",
                checked = urgent,
                modifier = Modifier.weight(1f),
                onCheckedChange = { on ->
                    if (on && !dialogPrefs.getBoolean(KEY_URGENT_SEEN, false)) showUrgentInfo = true
                    else urgent = on
                },
            )
            SwitchPill(
                label = "Event",
                checked = asEvent,
                modifier = Modifier.weight(1f),
                enabled = hasSchedule || repeat != RepeatPreset.NONE,
                onCheckedChange = { on ->
                    if (on && !dialogPrefs.getBoolean(KEY_EVENT_SEEN, false)) showEventInfo = true
                    else toggleEvent(on)
                },
            )
        }
        }

        FullWidthPill(
            "Date",
            // With only a time picked the schedule math falls back to today anyway —
            // show that date instead of a misleading "Not set".
            epochDay?.let {
                LocalDate.ofEpochDay(it).format(DATE_PILL)
            } ?: if (minuteOfDay != null) {
                date.format(DATE_PILL)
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
        if (repeat == RepeatPreset.YEARLY && epochDay == null) {
            // The anniversary: month+day picked on its own, without committing to a
            // start date. With a date picked the date IS the anchor, like Weekly/Monthly.
            FullWidthPill(
                "Repeats on",
                Month.of((anchor / 100).coerceIn(1, 12))
                    .getDisplayName(TextStyle.SHORT, Locale.getDefault()) +
                    " ${(anchor % 100).coerceIn(1, 31)}",
            ) { showYearPicker = true }
        }
        if (repeat != RepeatPreset.NONE) {
            FullWidthPill(
                "Ends",
                endEpochDay?.let {
                    LocalDate.ofEpochDay(it).format(DATE_PILL)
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
                            if (repeat == RepeatPreset.YEARLY) anchor = picked.monthValue * 100 + picked.dayOfMonth
                        }
                        showDatePicker = false
                    }) { Text("OK") }
                }
            },
        ) { DatePicker(state = state) }
    }

    if (showYearPicker) {
        // Anniversary picker: only month+day are kept from the selection; the year
        // shown is just the calendar grid the user browses.
        val thisYear = LocalDate.now().year
        val aMonth = (anchor / 100).coerceIn(1, 12)
        val aDay = (anchor % 100).coerceIn(1, LocalDate.of(thisYear, aMonth, 1).lengthOfMonth())
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.of(thisYear, aMonth, aDay).toEpochDay() * 86_400_000L,
        )
        DatePickerDialog(
            onDismissRequest = { showYearPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        val picked = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        anchor = picked.monthValue * 100 + picked.dayOfMonth
                    }
                    showYearPicker = false
                }) { Text("OK") }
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

    if (showUrgentInfo) {
        OneTimeInfoDialog(
            title = "Urgent",
            body = "This option sets an alarm for the set date and time, if you dismiss " +
                "the timer a persistent notification will be displayed in the notification " +
                "bar until the reminder is marked as completed. This will not be shown again.",
            onConfirm = {
                showUrgentInfo = false
                dialogPrefs.edit().putBoolean(KEY_URGENT_SEEN, true).apply()
                urgent = true
            },
            onDismiss = { showUrgentInfo = false },
        )
    }
    if (showEventInfo) {
        OneTimeInfoDialog(
            title = "Event",
            body = "This option uses CalDav to set up an event for the set date and time, " +
                "make sure to enable CalDav sync, or allow local calendars on your calendar " +
                "app for full functionality. This will not be shown again.",
            onConfirm = {
                showEventInfo = false
                dialogPrefs.edit().putBoolean(KEY_EVENT_SEEN, true).apply()
                toggleEvent(true)
            },
            onDismiss = { showEventInfo = false },
        )
    }
}

private const val KEY_URGENT_SEEN = "dlg_urgent_seen"
private const val KEY_EVENT_SEEN = "dlg_event_seen"

/** Explainer popup: OK is greyed out for 3 s (read-before-acknowledge); Cancel opts out. */
@Composable
private fun OneTimeInfoDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var okEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(3_000)
        okEnabled = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        // bodyMedium (the AlertDialog default) reads small for a full paragraph;
        // one step up keeps the popup's proportions.
        text = { Text(body, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = okEnabled) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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

/** Field palette shared by the editor's segmented group: the settings-card fill
 *  (surfaceContainerHigh) and a transparent indicator instead of the underline. */
@Composable
private fun segmentFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f),
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    cursorColor = MaterialTheme.colorScheme.primary,
)

/** One 56dp switch pill — same fill, shape and label treatment as [FullWidthPill],
 *  but the control is a switch; the whole pill is the tap target. */
@Composable
private fun SwitchPill(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = { if (enabled) onCheckedChange(!checked) },
        enabled = enabled,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = ButtonDefaults.shape,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
            AppSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

/** Size of the editor's segmented field group (Reminder, Notes, URL, Location, Tags). */
private const val FIELD_COUNT = 5

/** Date/Ends pill label: "Sat, Dec 19". */
private val DATE_PILL: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
