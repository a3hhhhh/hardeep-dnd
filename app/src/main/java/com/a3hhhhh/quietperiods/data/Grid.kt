package com.a3hhhhh.quietperiods.data

import java.util.UUID

/**
 * One college period: 50 minutes of class followed by a 10-minute break.
 * e.g. Period 1 = 08:00–08:50 class, 08:50–09:00 break.
 */
data class CollegePeriod(
    val number: Int,
    val startMin: Int,
    val classEndMin: Int,
    val breakEndMin: Int
)

/**
 * The simple period-grid timetable model (v2.1):
 * College day 08:00–16:00, Mon–Fri, as eight 50-minute periods.
 * A period cell is RED (DND during that class) or GREEN (free/normal).
 * Breaks between periods are never DND. Always-free periods are locked:
 * P6 (1–2 PM) & P8 (3–4 PM) every day, P5 (12–1 PM) on Thu/Fri.
 *
 * On Save, red periods convert into the existing Slot list, so the
 * scheduler/engine underneath is unchanged.
 */
object TimetableGrid {
    const val START_HOUR = 8
    const val END_HOUR = 16
    const val DAYS = 5 // Mon..Fri
    // ---- College periods (v2.1): 50-min class + 10-min break, 08:00-16:00 ----
    // Periods: 1:08:00-08:50 2:09:00-09:50 3:10:00-10:50 4:11:00-11:50
    //          5:12:00-12:50 6:13:00-13:50 7:14:00-14:50 8:15:00-15:50
    // Always-free (locked) periods: 6 & 8 every day, 5 on Thu/Fri.
    // Breaks (the 10 minutes after each class) are never DND in this model,
    // so the phone is reachable between classes.

    val periods: List<CollegePeriod> = (1..8).map { n ->
        val start = START_HOUR * 60 + (n - 1) * 60
        CollegePeriod(number = n, startMin = start, classEndMin = start + 50, breakEndMin = start + 60)
    }

    fun period(number: Int): CollegePeriod = periods[number - 1]

    fun isPeriodAlwaysFree(day: Int, periodNumber: Int): Boolean =
        periodNumber == 6 || periodNumber == 8 ||
            (periodNumber == 5 && (day == 4 || day == 5)) // Thu, Fri

    /** Key for a red period, e.g. "1-p3" (day 1..5, period 1..8). */
    fun periodKey(day: Int, periodNumber: Int): String = "$day-p$periodNumber"

    fun parsePeriodKey(key: String): Pair<Int, Int> {
        val parts = key.split("-p")
        return parts[0].toInt() to parts[1].toInt()
    }

    /** Saved slots (active profile) -> set of red period keys. A period is
     *  red when a slot fully covers its 50-minute class time. */
    fun redPeriodsFromSlots(state: AppState): Set<String> {
        val red = mutableSetOf<String>()
        for (slot in state.slots) {
            if (!slot.enabled || slot.profileId != state.activeProfileId) continue
            if (slot.day !in 1..DAYS) continue
            for (p in periods) {
                if (isPeriodAlwaysFree(slot.day, p.number)) continue
                if (slot.startMin <= p.startMin && slot.endMin >= p.classEndMin) {
                    red += periodKey(slot.day, p.number)
                }
            }
        }
        return red
    }

    /** Red period keys -> one Slot per red period (50 min class only,
     *  breaks stay free). Locked periods are never emitted. */
    fun slotsFromPeriods(profileId: String, redPeriods: Set<String>, mode: DndMode): List<Slot> {
        val out = mutableListOf<Slot>()
        for (key in redPeriods) {
            val (day, periodNumber) = runCatching { parsePeriodKey(key) }.getOrNull() ?: continue
            if (day !in 1..DAYS || periodNumber !in 1..periods.size) continue
            if (isPeriodAlwaysFree(day, periodNumber)) continue
            val p = period(periodNumber)
            out += Slot(
                id = UUID.randomUUID().toString(),
                profileId = profileId,
                day = day,
                startMin = p.startMin,
                endMin = p.classEndMin,
                label = "Period ${p.number} ${ScheduleEngine.fmt(p.startMin)}–${ScheduleEngine.fmt(p.classEndMin)}",
                mode = mode,
                enabled = true
            )
        }
        return out.sortedWith(compareBy({ it.day }, { it.startMin }))
    }
}
