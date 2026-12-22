package com.a3hhhhh.quietperiods.ui

import android.app.NotificationManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.a3hhhhh.quietperiods.data.AppState
import com.a3hhhhh.quietperiods.data.ScheduleEngine
import com.a3hhhhh.quietperiods.data.TimetableGrid
import com.a3hhhhh.quietperiods.dnd.DndController

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri")

/**
 * Minimal timetable screen (v3): just the period grid.
 * Tap a period cell once = red (DND), again = light gray (free).
 * Edits are a draft until Save; Undo steps back one tap, Back discards.
 * Always-free periods (P6/P8 daily, P5 Thu/Fri) are locked grey "FREE".
 */
@Composable
fun TimetableScreen(
    state: AppState,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    onSaveGrid: (redPeriods: Set<String>) -> Unit
) {
    var showAddProfile by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    val savedRed = remember(state.activeProfileId, state.slots) {
        TimetableGrid.redPeriodsFromSlots(state)
    }
    var draftRed by remember(state.activeProfileId, state.slots) {
        mutableStateOf(savedRed)
    }
    var undoStack by remember(state.activeProfileId) {
        mutableStateOf<List<Set<String>>>(emptyList())
    }
    val dirty = draftRed != savedRed

    fun togglePeriod(key: String) {
        undoStack = undoStack + listOf(draftRed)
        draftRed = if (key in draftRed) draftRed - key else draftRed + key
    }

    // One-line conflict warning only when an external rule keeps DND on
    // while the timetable wants Normal. Computed from the system filter.
    val externalDndOn = remember(state.activeProfileId, state.slots) {
        desiredNow(state).mode == null &&
            DndController.currentFilter(ctx) != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.profiles.forEach { profile ->
                FilterChip(
                    selected = profile.id == state.activeProfileId,
                    onClick = { onSelectProfile(profile.id) },
                    label = { Text(profile.name) }
                )
            }
            TextButton(onClick = { showAddProfile = true }) { Text("+ Timetable") }
        }

        if (externalDndOn) {
            Text(
                "⚠ External DND still on (Quick Settings / Mode / another app)",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall
            )
        }

        if (dirty || undoStack.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        draftRed = undoStack.last()
                        undoStack = undoStack.dropLast(1)
                    }
                ) { Text("Undo") }
                OutlinedButton(
                    enabled = dirty,
                    onClick = {
                        draftRed = savedRed
                        undoStack = emptyList()
                    }
                ) { Text("Back") }
                Button(
                    enabled = dirty,
                    onClick = {
                        onSaveGrid(draftRed)
                        undoStack = emptyList()
                    }
                ) { Text("Save") }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Box(Modifier.width(76.dp))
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
                    Text(
                        "P${period.number} ${ScheduleEngine.fmt(period.startMin)}–${ScheduleEngine.fmt(period.classEndMin)}",
                        modifier = Modifier.width(76.dp),
                        style = MaterialTheme.typography.labelSmall
                    )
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
    }

    if (showAddProfile) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddProfile = false },
            title = { Text("New timetable") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onAddProfile(name.trim())
                        showAddProfile = false
                    }
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddProfile = false }) { Text("Cancel") } }
        )
    }
}
