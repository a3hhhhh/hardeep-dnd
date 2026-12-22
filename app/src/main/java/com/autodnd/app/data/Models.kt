package com.autodnd.app.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/** What should happen to notifications while an entry/session is active. */
@Serializable
enum class DndMode(val label: String) {
    FULL("Full DND — silent"),
    PRIORITY("Priority only — important calls")
}

/** A named timetable, e.g. "College", "Library", "Exam week". Exactly one is active. */
@Serializable
data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String
)

/**
 * One weekly recurring slot inside a [Profile].
 * day: 1=Monday .. 7=Sunday. startMin/endMin: minutes since midnight (e.g. 9:00 = 540).
 */
@Serializable
data class Slot(
    val id: String = UUID.randomUUID().toString(),
    val profileId: String,
    val day: Int,
    val startMin: Int,
    val endMin: Int,
    val label: String,
    val mode: DndMode = DndMode.FULL,
    val enabled: Boolean = true
)

/**
 * A manual, one-off session ("Library for 2 hours"). ALWAYS has an end time:
 * when it expires the scheduler restores normal sound automatically —
 * this is the fix for "forgot to turn off silent/vibrate and missed class/calls".
 */
@Serializable
data class TempSession(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val mode: DndMode,
    val endEpochMs: Long
)

/** Whole persisted state, stored as one JSON string in Preferences DataStore. */
@Serializable
data class AppState(
    // Deterministic seed IDs: AppState() is rebuilt on every read before the
    // first save, so random IDs would make UI-created slots point at profiles
    // that don't exist in the stored copy.
    val profiles: List<Profile> = listOf(
        Profile(id = "seed-college", name = "College"),
        Profile(id = "seed-library", name = "Library")
    ),
    val activeProfileId: String = profiles.first().id,
    val slots: List<Slot> = emptyList(),
    val temp: TempSession? = null,
    /**
     * Preferences (stored on-device only, never hardcoded in the app):
     * GitHub "owner/repo" for the optional release check. Empty = updater off.
     */
    val updateRepo: String = "",
    val updateCheckEnabled: Boolean = false,
    /** Transient updater status, written by the background reconciler. */
    val lastUpdateTag: String = "",
    val lastUpdateUrl: String = "",
    val lastUpdateCheckedMs: Long = 0L
) {
    fun activeProfile(): Profile = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()
}

/** Desired sound state right now. mode == null means "normal" (no DND from us). */
data class Effective(val mode: DndMode?, val source: String)

/**
 * Pure schedule maths (no Android types) so it is unit-testable on the JVM.
 * Priority: manual temp session > timetable slot > normal.
 */
object ScheduleEngine {

    /** Slots that can affect the schedule: enabled, active profile only. */
    private fun activeSlots(state: AppState): List<Slot> =
        state.slots.filter { it.enabled && it.profileId == state.activeProfileId }

    fun desiredAt(state: AppState, now: LocalDateTime): Effective {
        val nowMs = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        state.temp?.let { temp ->
            if (nowMs < temp.endEpochMs) return Effective(temp.mode, temp.label)
        }
        val mins = now.hour * 60 + now.minute
        val day = now.dayOfWeek.value // 1=Mon..7=Sun
        val slot = activeSlots(state).firstOrNull {
            it.day == day && mins in it.startMin until it.endMin
        }
        return if (slot != null) Effective(slot.mode, slot.label) else Effective(null, "Normal")
    }

    /** Earliest future moment where the desired state changes, or null. */
    fun nextTransition(state: AppState, now: LocalDateTime): LocalDateTime? {
        val current = desiredAt(state, now)
        return transitionCandidates(state, now).firstOrNull { desiredAt(state, it) != current }
    }

    /**
     * Every future moment at which the desired state *could* change, in
     * chronological order: temp-session expiry plus each active slot's
     * start/end over the next 8 days (today + a full week, so weekly
     * schedules always produce a next event). Slots are indexed by weekday
     * once (O(n)) instead of rescanned for every day (O(n·days)).
     */
    private fun transitionCandidates(state: AppState, now: LocalDateTime): List<LocalDateTime> {
        val candidates = sortedSetOf<LocalDateTime>()
        state.temp?.let {
            val end = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.endEpochMs), ZoneId.systemDefault())
            if (end.isAfter(now)) candidates += end
        }
        val slotsByDay: Map<Int, List<Slot>> = activeSlots(state).groupBy { it.day }
        for (offset in 0..7) {
            val date = now.toLocalDate().plusDays(offset.toLong())
            for (slot in slotsByDay[date.dayOfWeek.value].orEmpty()) {
                val start = date.atTime(slot.startMin / 60, slot.startMin % 60)
                val end = date.atTime(slot.endMin / 60, slot.endMin % 60)
                if (start.isAfter(now)) candidates += start
                if (end.isAfter(now)) candidates += end
            }
        }
        return candidates.toList()
    }

    fun fmt(minsSinceMidnight: Int): String =
        "%02d:%02d".format(minsSinceMidnight / 60, minsSinceMidnight % 60)
}
