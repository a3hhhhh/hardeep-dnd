package com.autodnd.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.autodnd.app.data.AppState
import com.autodnd.app.data.Profile
import com.autodnd.app.data.ScheduleEngine
import com.autodnd.app.data.TimetableGrid
import com.autodnd.app.data.TempSession
import com.autodnd.app.data.TimetableRepository
import com.autodnd.app.schedule.AlarmScheduler
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.UUID

private enum class Screen(val title: String) {
    TIMETABLE("Timetable"), SETUP("Preferences")
}

/**
 * Root UI: every mutation goes through [mutate] which persists to DataStore and
 * then reconciles (applies DND now + arms the next alarm) so UI and the
 * background scheduler can never drift apart.
 *
 * v1 scope: manual timetable entry only. Import (JSON/HTML/PDF/OCR from the
 * college portal/MyGITAM export) is a later iteration behind the same
 * Slot model.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val repo = remember { TimetableRepository.get(ctx) }
    val scope = rememberCoroutineScope()
    val state by repo.state.collectAsState(initial = AppState())
    var screen by remember { mutableStateOf(Screen.TIMETABLE) }

    fun mutate(transform: (AppState) -> AppState) {
        scope.launch {
            repo.update(transform)
            AlarmScheduler.reconcile(ctx)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Auto DND") }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = screen == Screen.TIMETABLE,
                    onClick = { screen = Screen.TIMETABLE },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    label = { Text(Screen.TIMETABLE.title) }
                )
                NavigationBarItem(
                    selected = screen == Screen.SETUP,
                    onClick = { screen = Screen.SETUP },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(Screen.SETUP.title) }
                )
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
            when (screen) {
                Screen.TIMETABLE -> TimetableScreen(
                    state = state,
                    onSelectProfile = { id -> mutate { it.copy(activeProfileId = id) } },
                    onAddProfile = { name ->
                        mutate {
                            val p = Profile(name = name)
                            it.copy(profiles = it.profiles + p, activeProfileId = p.id)
                        }
                    },
                    onSaveGrid = { redChunks, mode ->
                        mutate { s ->
                            val newSlots = TimetableGrid.slotsFromPeriods(s.activeProfileId, redChunks, mode)
                            s.copy(slots = s.slots.filter { it.profileId != s.activeProfileId } + newSlots)
                        }
                    },
                    onStartTemp = { label, mode, minutes ->
                        mutate {
                            it.copy(
                                temp = TempSession(
                                    id = UUID.randomUUID().toString(),
                                    label = label,
                                    mode = mode,
                                    endEpochMs = System.currentTimeMillis() + minutes * 60_000L
                                )
                            )
                        }
                    },
                    onEndTemp = { mutate { it.copy(temp = null) } }
                )

                Screen.SETUP -> SetupScreen(
                    state = state,
                    onSaveUpdatePrefs = { repo, enabled ->
                        mutate { it.copy(updateRepo = repo, updateCheckEnabled = enabled) }
                    },
                    onClearAllData = { mutate { AppState() } }
                )
            }
        }
    }
}

/** Current desired state, for UI banners. */
fun desiredNow(state: AppState) = ScheduleEngine.desiredAt(state, LocalDateTime.now())
