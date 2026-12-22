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

/**
 * v2.1 timetable: a simple table, Mon–Fri × 8 college periods (08:00–16:00).
 * Each period is 50 minutes class + 10 minutes break (breaks stay free).
 * Tap a period cell once = RED (DND during that class), tap again = light gray (free).
 * Changes are a draft until Save; Undo steps back one tap, Discard ("back")
 * restores the last saved grid. Always-free periods are locked (grey FREE):
 * P6 (1–2 PM) & P8 (3–4 PM) daily, P5 (12–1 PM) on Thu/Fri.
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
        // Foreground-only UI refresh; the banner shows whole minutes, so
        // 60 s granularity is enough and avoids needless 20 s wake-ups.
        while (true) {
            delay(60_000)
            nowTick = System.currentTimeMillis()
        }
    }
    val desired = desiredNow(state)
    val ctx = LocalContext.current
    val scanNow = remember(state.temp, state.slots, state.activeProfileId) {
        com.autodnd.app.dnd.DndController.scan(ctx)
    }

    // Draft grid (unsaved edits), reloaded when profile or saved slots change.
    val savedRed = remember(state.activeProfileId, state.slots) {
        TimetableGrid.redPeriodsFromSlots(state)
    }
    var draftRed by remember(state.activeProfileId, state.slots) {
        mutableStateOf(savedRed)
    }
    var undoStack by remember(state.activeProfileId) {
        mutableStateOf<List<Set<String>>>(emptyList())
    }
    var saveMode by remember { mutableStateOf(DndMode.FULL) }

    fun applyDraft(newDraft: Set<String>) {
        undoStack = undoStack + listOf(draftRed)
        draftRed = newDraft
    }

    fun togglePeriod(key: String) {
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
                Text("System DND right now: ${scanNow.currentLabel}")
                if (desired.mode == null &&
                    scanNow.currentFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                ) {
                    Text(
                        "⚠ DND is still ON from Quick Settings / a Mode / another app. " +
                            "Android does not let this app cancel that — turn it off from Quick Settings. " +
                            "Details in Preferences → DND rules scan.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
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
            "Timetable: ${state.activeProfile().name} — tap a period cell once for red (DND), again for light gray (free). " +
                "Grey FREE periods (P6 & P8 daily; P5 Thu/Fri) are always free.",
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

        // --- The period grid table: one tap toggles a whole 50-min class ---
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Box(Modifier.width(64.dp))
                for (day in 1..TimetableGrid.DAYS) {
                    Text(
                        dayNames[day - 1],
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            for (period in TimetableGrid.periods) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(64.dp)) {
                        Text(
                            "P${period.number} ${ScheduleEngine.fmt(period.startMin)}–${ScheduleEngine.fmt(period.classEndMin)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "break to ${ScheduleEngine.fmt(period.breakEndMin)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    for (day in 1..TimetableGrid.DAYS) {
                        PeriodCell(
                            modifier = Modifier.weight(1f),
                            day = day,
                            period = period,
                            isRed = TimetableGrid.periodKey(day, period.number) in draftRed,
                            onClick = { togglePeriod(TimetableGrid.periodKey(day, period.number)) }
                        )
                    }
                }
            }
        }
        Text("Red cell = DND ON during that 50-minute class (breaks stay free). Tap a cell once to turn it red, tap again for light gray. Grey FREE periods are always free.")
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
