package com.autodnd.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.autodnd.app.data.AppState
import com.autodnd.app.data.DndMode
import com.autodnd.app.data.ScheduleEngine
import com.autodnd.app.data.TimetableGrid
import kotlinx.coroutines.delay

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri")
private val Red = Color(0xFFD32F2F)
private val Green = Color(0xFF2E7D32)
private val LockedGrey = Color(0xFF9E9E9E)

/**
 * v2 timetable: a simple table, Mon–Fri × 08:00–16:00.
 * Tap an hour cell → 12 buttons, one per 5-minute chunk.
 * Tap a chunk once = RED (DND in that time), tap again = GREEN (free).
 * Changes are a draft until Save; Undo steps back one tap, Discard ("back")
 * restores the last saved grid. Always-free hours are locked (grey):
 * 1–2 PM & 3–4 PM daily, 12–1 PM on Thu/Fri.
 */
@Composable
fun TimetableScreen(
    state: AppState,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    onSaveGrid: (redChunks: Set<String>, mode: DndMode) -> Unit,
    onStartTemp: (label: String, mode: DndMode, minutes: Int) -> Unit,
    onEndTemp: () -> Unit
) {
    var showAddProfile by remember { mutableStateOf(false) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            nowTick = System.currentTimeMillis()
        }
    }
    val desired = desiredNow(state)

    // Draft grid (unsaved edits), reloaded when profile or saved slots change.
    val savedRed = remember(state.activeProfileId, state.slots) {
        TimetableGrid.redFromSlots(state)
    }
    var draftRed by remember(state.activeProfileId, state.slots) {
        mutableStateOf(savedRed)
    }
    var undoStack by remember(state.activeProfileId) {
        mutableStateOf<List<Set<String>>>(emptyList())
    }
    var saveMode by remember { mutableStateOf(DndMode.FULL) }
    var editingHour by remember { mutableStateOf<Pair<Int, Int>?>(null) } // day to hourStart

    fun applyDraft(newDraft: Set<String>) {
        undoStack = undoStack + listOf(draftRed)
        draftRed = newDraft
    }

    fun toggleChunk(key: String) {
        applyDraft(if (key in draftRed) draftRed - key else draftRed + key)
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- Live status banner ---
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Now: ${desired.source} — ${desired.mode?.label ?: "Normal"}")
                state.temp?.let { temp ->
                    val remainingMin = ((temp.endEpochMs - nowTick) / 60_000L).coerceAtLeast(0)
                    Text("Manual session ends in ${remainingMin} min (auto-restores to normal)")
                    OutlinedButton(onClick = onEndTemp) { Text("End now & restore normal") }
                }
            }
        }

        // --- Quick session (Library / one-off), always auto-off ---
        var quickLabel by remember { mutableStateOf("Library") }
        var quickMinutes by remember { mutableIntStateOf(120) }
        var quickMode by remember { mutableStateOf(DndMode.FULL) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Quick session (always auto-restores)")
                OutlinedTextField(
                    value = quickLabel,
                    onValueChange = { quickLabel = it },
                    label = { Text("Name (e.g. Library, Study)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 60, 120, 180, 240).forEach { mins ->
                        FilterChip(
                            selected = quickMinutes == mins,
                            onClick = { quickMinutes = mins },
                            label = { Text(if (mins >= 60) "${mins / 60}h" else "${mins}m") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DndMode.entries.forEach { mode ->
                        FilterChip(
                            selected = quickMode == mode,
                            onClick = { quickMode = mode },
                            label = { Text(mode.label.substringBefore(" —")) }
                        )
                    }
                }
                Button(
                    onClick = { onStartTemp(quickLabel.ifBlank { "Session" }, quickMode, quickMinutes) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Start for ${quickMinutes} min, then auto-restore normal") }
            }
        }

        // --- Profile (timetable set) selector ---
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.profiles.forEach { profile ->
                FilterChip(
                    selected = profile.id == state.activeProfileId,
                    onClick = { onSelectProfile(profile.id) },
                    label = { Text(profile.name) }
                )
            }
            OutlinedButton(onClick = { showAddProfile = true }) { Text("+ Timetable") }
        }

        // --- Edit controls (draft workflow) ---
        val dirty = draftRed != savedRed
        Text(
            "Timetable: ${state.activeProfile().name} — tap an hour, then tap its 5-minute buttons. Red = DND, Green = free. " +
                "Grey FREE hours (1–2 PM, 3–4 PM daily; 12–1 PM Thu/Fri) are always free.",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DndMode.entries.forEach { mode ->
                FilterChip(
                    selected = saveMode == mode,
                    onClick = { saveMode = mode },
                    label = { Text(mode.label.substringBefore(" —")) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = undoStack.isNotEmpty(),
                onClick = {
                    draftRed = undoStack.last()
                    undoStack = undoStack.dropLast(1)
                }
            ) { Text("↩ Undo tap") }
            OutlinedButton(
                enabled = dirty,
                onClick = {
                    draftRed = savedRed
                    undoStack = emptyList()
                }
            ) { Text("Back (discard)") }
            Button(
                enabled = dirty,
                onClick = {
                    onSaveGrid(draftRed, saveMode)
                    undoStack = emptyList()
                }
            ) { Text("Save") }
        }
        if (dirty) Text("Unsaved changes — press Save to apply, Back to discard.")

        // --- The grid table ---
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Box(Modifier.width(52.dp))
                for (day in 1..TimetableGrid.DAYS) {
                    Text(
                        dayNames[day - 1],
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            for (hour in TimetableGrid.START_HOUR until TimetableGrid.END_HOUR) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${ScheduleEngine.fmt(hour * 60)}–${ScheduleEngine.fmt((hour + 1) * 60)}",
                        modifier = Modifier.width(52.dp),
                        style = MaterialTheme.typography.labelSmall
                    )
                    for (day in 1..TimetableGrid.DAYS) {
                        HourCell(
                            modifier = Modifier.weight(1f),
                            day = day,
                            hourStart = hour,
                            red = draftRed,
                            onClick = { editingHour = day to hour }
                        )
                    }
                }
            }
        }
        Text("Red stripes = minutes where DND will be ON. Tap any hour cell to edit its 5-minute buttons.")
    }

    editingHour?.let { (day, hour) ->
        HourEditorDialog(
            day = day,
            hourStart = hour,
            red = draftRed,
            onToggle = { segment -> toggleChunk(TimetableGrid.key(day, segment)) },
            onSetHour = { makeRed ->
                val base = (hour - TimetableGrid.START_HOUR) * TimetableGrid.SEGMENTS_PER_HOUR
                val keys = (0 until TimetableGrid.SEGMENTS_PER_HOUR).map { TimetableGrid.key(day, base + it) }
                applyDraft(if (makeRed) draftRed + keys else draftRed - keys.toSet())
            },
            onDismiss = { editingHour = null }
        )
    }

    if (showAddProfile) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddProfile = false },
            title = { Text("New timetable") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name (Library, Exam week…)") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onAddProfile(name.trim())
                        showAddProfile = false
                    }
                ) { Text("Add & activate") }
            },
            dismissButton = { TextButton(onClick = { showAddProfile = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HourCell(
    modifier: Modifier = Modifier,
    day: Int,
    hourStart: Int,
    red: Set<String>,
    onClick: () -> Unit
) {
    val locked = TimetableGrid.isAlwaysFree(day, hourStart)
    val baseSegment = (hourStart - TimetableGrid.START_HOUR) * TimetableGrid.SEGMENTS_PER_HOUR
    Box(
        modifier
            .padding(horizontal = 2.dp)
            .height(34.dp)
            .background(if (locked) LockedGrey.copy(alpha = 0.35f) else Color(0xFFE8F5E9))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (locked) {
            Text("FREE", style = MaterialTheme.typography.labelSmall, color = LockedGrey)
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (i in 0 until TimetableGrid.SEGMENTS_PER_HOUR) {
                    val isRed = TimetableGrid.key(day, baseSegment + i) in red
                    Box(
                        Modifier
                            .weight(1f)
                            .height(18.dp)
                            .background(if (isRed) Red else Green)
                    )
                }
            }
        }
    }
}

@Composable
private fun HourEditorDialog(
    day: Int,
    hourStart: Int,
    red: Set<String>,
    onToggle: (segment: Int) -> Unit,
    onSetHour: (makeRed: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val locked = TimetableGrid.isAlwaysFree(day, hourStart)
    val hourLabel = "${ScheduleEngine.fmt(hourStart * 60)}–${ScheduleEngine.fmt((hourStart + 1) * 60)}"
    val baseSegment = (hourStart - TimetableGrid.START_HOUR) * TimetableGrid.SEGMENTS_PER_HOUR

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${dayNames[day - 1]} $hourLabel") },
        text = {
            if (locked) {
                Text("This hour is always FREE (break) — DND stays off and it can't be changed.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tap each 5-minute button: red = DND on, green = free.")
                    // 12 buttons, 3 per row
                    for (row in 0..3) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (col in 0..2) {
                                val i = row * 3 + col
                                val segment = baseSegment + i
                                val isRed = TimetableGrid.key(day, segment) in red
                                Button(
                                    onClick = { onToggle(segment) },
                                    modifier = Modifier.weight(1f),
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                        containerColor = if (isRed) Red else Green
                                    )
                                ) {
                                    Text(ScheduleEngine.fmt(hourStart * 60 + i * 5))
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSetHour(true) }, modifier = Modifier.weight(1f)) {
                            Text("Whole hour DND")
                        }
                        OutlinedButton(onClick = { onSetHour(false) }, modifier = Modifier.weight(1f)) {
                            Text("Clear hour")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (locked) "OK" else "Done") }
        }
    )
}
