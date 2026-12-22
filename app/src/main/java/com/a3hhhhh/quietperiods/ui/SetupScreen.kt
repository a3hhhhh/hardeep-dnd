package com.a3hhhhh.quietperiods.ui

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.a3hhhhh.quietperiods.data.AppState
import com.a3hhhhh.quietperiods.data.ScheduleEngine
import com.a3hhhhh.quietperiods.dnd.DndController
import com.a3hhhhh.quietperiods.schedule.AlarmScheduler
import com.a3hhhhh.quietperiods.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Minimal Preferences (v3): permission rows, GitHub update settings,
 * next-switch/system-DND status, delete-all-data.
 * Brand-specific survival steps and full explanations live in the repo
 * docs (README / docs/EDGE_CASES.md) — not repeated in the UI.
 */
@Composable
fun SetupScreen(
    state: AppState,
    onSaveUpdatePrefs: (repo: String, enabled: Boolean) -> Unit,
    onClearAllData: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    val tick = refreshTick

    fun openIntent(intent: Intent, fallbackLabel: String) {
        val ok = runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) {
            Toast.makeText(ctx, "Open Settings > Apps > Quiet Periods manually", Toast.LENGTH_LONG).show()
        }
        refreshTick++
    }

    val dndGranted = remember(tick) { DndController.hasAccess(ctx) }
    val exactGranted = remember(tick) { AlarmScheduler.canScheduleExact(ctx) }
    val batteryExempt = remember(tick) {
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }
    val nextSwitchText = remember(tick, state) {
        val next = ScheduleEngine.nextTransition(state, LocalDateTime.now())
        val system = DndController.filterLabel(DndController.currentFilter(ctx))
        val nextLabel = next?.format(DateTimeFormatter.ofPattern("EEE HH:mm")) ?: "none"
        "Next switch: $nextLabel · System DND: $system"
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Permissions", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { refreshTick++ }) { Text("Refresh") }
        }
        PermissionRow("Do Not Disturb access", dndGranted) {
            openIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "DND access")
        }
        PermissionRow("Exact alarms", exactGranted) {
            openIntent(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.parse("package:${ctx.packageName}")),
                "exact alarms"
            )
        }
        PermissionRow("Battery unrestricted", batteryExempt) {
            openIntent(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:${ctx.packageName}")),
                "battery"
            )
        }
        Text(nextSwitchText, style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()

        var repoText by remember(state.updateRepo) { mutableStateOf(state.updateRepo) }
        var updatesEnabled by remember(state.updateCheckEnabled) { mutableStateOf(state.updateCheckEnabled) }
        var checkResult by remember { mutableStateOf<String?>(null) }
        var checking by remember { mutableStateOf(false) }
        var showDeleteConfirm by remember { mutableStateOf(false) }
        val appVersion = remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" }
                .getOrDefault("?")
        }

        Text("Updates", style = MaterialTheme.typography.titleSmall)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("GitHub update checks", modifier = Modifier.weight(1f))
            Switch(checked = updatesEnabled, onCheckedChange = { updatesEnabled = it })
        }
        OutlinedTextField(
            value = repoText,
            onValueChange = { repoText = it },
            label = { Text("GitHub repo (owner/repo)") },
            placeholder = { Text("your-username/your-repo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSaveUpdatePrefs(repoText.trim(), updatesEnabled) }) {
                Text("Save")
            }
            OutlinedButton(
                enabled = updatesEnabled && Updater.normalizeRepo(repoText) != null && !checking,
                onClick = {
                    checking = true
                    checkResult = "Checking…"
                    val repo = repoText.trim()
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { Updater.checkForUpdate(repo) }
                        checking = false
                        checkResult = when (result) {
                            is Updater.UpdateCheck.Found ->
                                "Latest: ${result.info.versionName}" +
                                    (if (result.info.notes.isNotBlank()) " — ${result.info.notes}" else "")
                            is Updater.UpdateCheck.Failed -> result.message
                        }
                    }
                }
            ) { Text("Check") }
        }
        if (state.lastUpdateUrl.isNotBlank()) {
            OutlinedButton(
                onClick = { openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(state.lastUpdateUrl)), "update") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Download update (${state.lastUpdateTag})") }
        }
        checkResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (state.lastUpdateCheckedMs > 0) {
            val checkedAt = Instant.ofEpochMilli(state.lastUpdateCheckedMs)
                .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM HH:mm"))
            Text("Last background check: $checkedAt", style = MaterialTheme.typography.bodySmall)
        }
        Text("Version $appVersion · Offline except GitHub checks · No telemetry", style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()

        TextButton(onClick = { showDeleteConfirm = true }) {
            Text("Delete all data", color = MaterialTheme.colorScheme.error)
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete everything?") },
                text = { Text("Timetable and preferences on this phone will be erased.") },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        repoText = ""
                        updatesEnabled = false
                        checkResult = null
                        onClearAllData()
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        if (granted) {
            Text("✓", color = MaterialTheme.colorScheme.primary)
        } else {
            TextButton(onClick = onAction) { Text("Allow") }
        }
    }
}
