package com.autodnd.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.material3.Card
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
import com.autodnd.app.data.AppState
import com.autodnd.app.data.ScheduleEngine
import com.autodnd.app.dnd.DndController
import com.autodnd.app.schedule.AlarmScheduler
import com.autodnd.app.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Permission + OEM-survival checklist. The DND *code* is identical on every
 * OEM (AOSP API); what differs per brand is only these user settings —
 * so instructions branch on manufacturer here, nowhere else.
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
    // Recomputed whenever this screen recomposes after returning from Settings.
    val tick = refreshTick

    fun openIntent(intent: Intent, fallbackLabel: String) {
        val ok = runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) {
            Toast.makeText(ctx, "Couldn't open $fallbackLabel — open Settings > Apps > Auto DND manually", Toast.LENGTH_LONG).show()
        }
        refreshTick++
    }

    val dndGranted = remember(tick) { DndController.hasAccess(ctx) }
    val exactGranted = remember(tick) { AlarmScheduler.canScheduleExact(ctx) }
    val batteryExempt = remember(tick) {
        val pm = ctx.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("All three permissions are needed for auto-DND to work reliably. Tap each button, grant it, come back.", style = MaterialTheme.typography.bodyMedium)

        SetupRow(
            title = "1. Do Not Disturb access",
            done = dndGranted,
            doneText = "Granted — the app may toggle DND",
            todoText = "Not granted — app cannot change DND yet",
            buttonText = "Allow Do Not Disturb access…"
        ) {
            openIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "DND access settings")
        }

        SetupRow(
            title = "2. Exact alarms (“Alarms & reminders”)",
            done = exactGranted,
            doneText = "Granted — switches exactly at class time",
            todoText = "Not granted — switching may be minutes late",
            buttonText = "Allow exact alarms…"
        ) {
            openIntent(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.parse("package:${ctx.packageName}")),
                "exact alarm settings"
            )
        }

        SetupRow(
            title = "3. Battery — don't optimize",
            done = batteryExempt,
            doneText = "Unrestricted — system won't kill the app",
            todoText = "Optimized — OEM may kill alarms in background",
            buttonText = "Allow unrestricted battery…"
        ) {
            openIntent(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:${ctx.packageName}")),
                "battery settings"
            )
        }

        OutlinedButton(onClick = { refreshTick++ }, modifier = Modifier.fillMaxWidth()) {
            Text("Re-check permissions")
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("4. Brand-specific survival steps", style = MaterialTheme.typography.titleSmall)
                manufacturerSteps().forEach { step -> Text("• $step") }
                Text("Note: don't use “Force stop” — that pauses all alarms until you open the app again. Swipe-away from Recents is fine.")
            }
        }

        // ---- Preferences: updates (GitHub only) + privacy + delete data ----
        var repoText by remember(state.updateRepo) { mutableStateOf(state.updateRepo) }
        var updatesEnabled by remember(state.updateCheckEnabled) { mutableStateOf(state.updateCheckEnabled) }
        var checkResult by remember { mutableStateOf<String?>(null) }
        var checking by remember { mutableStateOf(false) }
        var showDeleteConfirm by remember { mutableStateOf(false) }
        val normalizedRepo = Updater.normalizeRepo(repoText)
        val appVersion = remember {
            runCatching {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
            }.getOrDefault("?")
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preferences — updates", style = MaterialTheme.typography.titleSmall)
                Text("App version: $appVersion")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Allow GitHub update checks", modifier = Modifier.weight(1f))
                    Switch(checked = updatesEnabled, onCheckedChange = { updatesEnabled = it })
                }
                OutlinedTextField(
                    value = repoText,
                    onValueChange = { repoText = it },
                    label = { Text("Your GitHub repo (owner/repo)") },
                    placeholder = { Text("your-username/your-repo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Not hardcoded in the app: this is stored only on this phone. Empty = updater never runs. Release candidates are published as GitHub Releases on that repo.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = { onSaveUpdatePrefs(repoText.trim(), updatesEnabled) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save preferences")
                }
                OutlinedButton(
                    enabled = updatesEnabled && normalizedRepo != null && !checking,
                    onClick = {
                        checking = true
                        checkResult = "Checking GitHub…"
                        val repo = normalizedRepo!!
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { Updater.checkForUpdate(repo) }
                            checking = false
                            checkResult = when (result) {
                                is Updater.UpdateCheck.Found ->
                                    "Latest: ${result.info.versionName}" +
                                        (if (result.info.notes.isNotBlank()) " — ${result.info.notes}" else "") +
                                        "\nDownload: ${result.info.downloadUrl}"
                                is Updater.UpdateCheck.Failed -> result.message
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (checking) "Checking…" else "Check for updates (GitHub only)") }
                OutlinedButton(
                    enabled = !checking,
                    onClick = {
                        checking = true
                        checkResult = "Testing connection to api.github.com…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { Updater.ping() }
                            checking = false
                            checkResult = if (result.ok) "✓ ${result.message}" else "✗ ${result.message}"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Test connection to GitHub") }
                OutlinedButton(
                    enabled = state.lastUpdateUrl.isNotBlank(),
                    onClick = {
                        openIntent(
                            Intent(Intent.ACTION_VIEW, Uri.parse(state.lastUpdateUrl)),
                            "update download"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Download update APK") }
                OutlinedButton(
                    enabled = normalizedRepo != null,
                    onClick = {
                        openIntent(
                            Intent(Intent.ACTION_VIEW, Uri.parse(Updater.releasesPageUrl(normalizedRepo!!))),
                            "GitHub releases page"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Open GitHub releases page") }
                checkResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (state.lastUpdateCheckedMs > 0) {
                    val checkedFmt = DateTimeFormatter.ofPattern("dd MMM HH:mm")
                    val checkedAt = Instant.ofEpochMilli(state.lastUpdateCheckedMs)
                        .atZone(ZoneId.systemDefault()).format(checkedFmt)
                    val latest = state.lastUpdateTag.ifBlank { "none found yet" }
                    val updateLine = if (
                        state.lastUpdateTag.isNotBlank() &&
                        state.lastUpdateTag.removePrefix("v") != appVersion
                    ) "Update available: ${state.lastUpdateTag} — use “Open GitHub releases page”."
                    else "No newer release recorded."
                    Text("Last background check: $checkedAt · Latest on GitHub: $latest", style = MaterialTheme.typography.bodySmall)
                    Text(updateLine, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val dndScan = remember(refreshTick, state) {
            com.autodnd.app.dnd.DndController.scan(ctx)
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("DND rules scan (what else is controlling DND?)", style = MaterialTheme.typography.titleSmall)
                Text("System DND now: ${dndScan.currentLabel}" + if (dndScan.accessGranted) "" else " (grant DND access above to scan rules)")
                if (dndScan.rules.isEmpty()) {
                    Text("No automatic Zen rules found.")
                } else {
                    dndScan.rules.forEach { rule ->
                        Text(
                            "• ${rule.ownerPackage} — ${rule.name} — " +
                                (if (rule.isOurs) "this app" else "other app/user") +
                                " — " + (if (rule.enabled) "enabled" else "disabled") +
                                " — ${rule.filterLabel}"
                        )
                    }
                }
                Text("This app can only change its own rule. Rules from Quick Settings, Samsung Modes, OxygenOS schedules, Bedtime or other apps must be turned off there — this scan shows you which one is active.")
            }
        }

        val nextSwitchText = remember(refreshTick, state) {
            val next = ScheduleEngine.nextTransition(state, LocalDateTime.now())
            if (next == null) {
                "Next automatic switch: none scheduled"
            } else {
                val fmt = DateTimeFormatter.ofPattern("EEE dd MMM, HH:mm")
                val at = ScheduleEngine.desiredAt(state, next)
                "Next automatic switch: ${next.format(fmt)} — ${at.source} (${at.mode?.label ?: "Normal"})"
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Battery & resource use", style = MaterialTheme.typography.titleSmall)
                Text(nextSwitchText)
                Text("• No polling loop and no foreground service: the system fires one alarm at the next switch, the app does a few ms of work, and exits.")
                Text("• Between switches the app process is not running — near-zero CPU/memory cost. Alarms are held by Android, not by this app.")
                Text("• Only background wake-up is a 15-minute state check (a few ms) as a safety net against OEM battery killers.")
                Text("• To measure on your phone: Settings > Battery > Battery usage shows Auto DND's actual drain.")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Privacy", style = MaterialTheme.typography.titleSmall)
                Text("• No telemetry, no analytics, no ads, no crash reporting — this app contains none of those SDKs.")
                Text("• No accounts, no tracking, no terms to agree to. Your timetable never leaves this phone.")
                Text("• The only network call anywhere in the app is the optional GitHub release check above, and only when you enable it and press the button.")
                Text("• Everything (timetable, preferences) is stored locally on this device only.")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Delete data", style = MaterialTheme.typography.titleSmall)
                Text("Erases the timetable, quick sessions and preferences from this phone and restores DND to normal.")
                OutlinedButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete all app data…", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete everything?") },
                text = { Text("Timetable, sessions and preferences on this phone will be erased. This cannot be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        repoText = ""
                        updatesEnabled = false
                        checkResult = null
                        onClearAllData()
                    }) { Text("Delete all data", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
private fun SetupRow(
    title: String,
    done: Boolean,
    doneText: String,
    todoText: String,
    buttonText: String,
    onAction: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(if (done) doneText else todoText)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!done) Button(onClick = onAction) { Text(buttonText) }
                else Text("✓ Done")
            }
        }
    }
}

/** Text-only branching — the app code itself never differs per OEM. */
private fun manufacturerSteps(): List<String> {
    return when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> listOf(
            "Settings > Apps > Auto DND > Battery → Unrestricted",
            "Settings > Battery and device care > Battery > Background usage limits: remove Auto DND from Sleeping/Deep sleeping apps, add to Never sleeping apps",
            "Turn OFF “Put unused apps to sleep”",
            "Samsung Modes/Sleep schedules still merge with app DND — that's normal (most-restrictive wins)"
        )
        "realme", "oppo", "oneplus" -> listOf(
            "Settings > Battery > App battery management > Auto DND: Allow auto-launch ON, Allow foreground activity ON, Allow background activity ON, Optimize battery use OFF",
            "Make sure Auto DND is NOT in “App quick freeze” (frozen apps can't run)",
            "Turn OFF sleep standby optimization / power saving modes while testing",
            "Optionally lock Auto DND in Recents (padlock icon)"
        )
        else -> listOf(
            "Settings > Apps > Auto DND > Battery → Unrestricted (or Don't optimize)",
            "Remove the app from any “sleeping / frozen / restricted” app lists",
            "Some brands (Xiaomi, Vivo, Infinix…) add an “Autostart” toggle — enable it for Auto DND if present"
        )
    }
}
