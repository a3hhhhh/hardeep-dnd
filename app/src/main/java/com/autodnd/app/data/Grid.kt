package com.autodnd.app.data

import java.util.UUID

/**
 * The simple button-grid timetable model (v2 UI):
 * College day 08:00–16:00, Mon–Fri. Each hour is 12 chunks of 5 minutes.
 * A chunk is either RED (DND on for those 5 minutes) or GREEN (free/normal).
 * Always-free periods are locked and can never be red:
 *   - 13:00–14:00 (1–2 PM) every day
 *   - 15:00–16:00 (3–4 PM) every day
 *   - 12:00–13:00 (12–1 PM) on Thursday & Friday
 *
 * On Save, contiguous red chunks are converted back into the existing Slot
 * list, so the scheduler/engine underneath is unchanged.
 */
object TimetableGrid {
    const val START_HOUR = 8
    const val END_HOUR = 16
    const val DAYS = 5 // Mon..Fri
    const val SEGMENTS_PER_HOUR = 12
    const val SEGMENTS_PER_DAY = (END_HOUR - START_HOUR) * SEGMENTS_PER_HOUR // 96

    fun isAlwaysFree(day: Int, hourStart: Int): Boolean =
        hourStart == 13 || hourStart == 15 ||
            (hourStart == 12 && (day == 4 || day == 5)) // Thu, Fri lunch free

    fun isAlwaysFreeSegment(day: Int, segment: Int): Boolean {
        val hourStart = START_HOUR + segment / SEGMENTS_PER_HOUR
        return isAlwaysFree(day, hourStart)
    }

    fun segmentStartMin(segment: Int): Int = START_HOUR * 60 + segment * 5

    /** Key for a red chunk, e.g. "1-37" (day 1..5, segment 0..95). */
    fun key(day: Int, segment: Int): String = "$day-$segment"

    fun parseKey(key: String): Pair<Int, Int> {
        val parts = key.split("-")
        return parts[0].toInt() to parts[1].toInt()
    }

    /** Saved slots (active profile) -> set of red chunk keys for the grid. */
    fun redFromSlots(state: AppState): Set<String> {
        val red = mutableSetOf<String>()
        for (slot in state.slots) {
            if (!slot.enabled || slot.profileId != state.activeProfileId) continue
            if (slot.day !in 1..DAYS) continue
            for (segment in 0 until SEGMENTS_PER_DAY) {
                val start = segmentStartMin(segment)
                if (start in slot.startMin until slot.endMin && !isAlwaysFreeSegment(slot.day, segment)) {
                    red += key(slot.day, segment)
                }
            }
        }
        return red
    }

    /** Red chunk keys -> merged contiguous Slots for [profileId] at [mode]. */
    fun slotsFromRed(profileId: String, red: Set<String>, mode: DndMode): List<Slot> {
        val out = mutableListOf<Slot>()
        for (day in 1..DAYS) {
            var runStart: Int? = null
            for (segment in 0..SEGMENTS_PER_DAY) {
                val isRed = segment < SEGMENTS_PER_DAY && key(day, segment) in red &&
                    !isAlwaysFreeSegment(day, segment)
                if (isRed && runStart == null) {
                    runStart = segment
                } else if (!isRed && runStart != null) {
                    val startMin = segmentStartMin(runStart)
                    val endMin = segmentStartMin(segment)
                    out += Slot(
                        id = UUID.randomUUID().toString(),
                        profileId = profileId,
                        day = day,
                        startMin = startMin,
                        endMin = endMin,
                        label = "Class ${ScheduleEngine.fmt(startMin)}–${ScheduleEngine.fmt(endMin)}",
                        mode = mode,
                        enabled = true
                    )
                    runStart = null
                }
            }
        }
        return out
    }
}
