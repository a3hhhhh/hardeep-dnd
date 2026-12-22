package com.autodnd.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ScheduleEngineTest {

    // 2026-12-28 is a Monday.
    private fun monday(hour: Int, minute: Int): LocalDateTime =
        LocalDateTime.of(2026, 12, 28, hour, minute)

    private fun epochMs(dt: LocalDateTime): Long =
        dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val period1Slot = Slot(
        profileId = "seed-college", day = 1,
        startMin = 480, endMin = 530, label = "Period 1", mode = DndMode.FULL
    )

    private fun stateWith(vararg slots: Slot, temp: TempSession? = null) =
        AppState(slots = slots.toList(), temp = temp)

    @Test
    fun `desiredAt is the slot mode inside the slot and normal outside`() {
        val state = stateWith(period1Slot)
        assertEquals(DndMode.FULL, ScheduleEngine.desiredAt(state, monday(8, 30)).mode)
        assertEquals("Period 1", ScheduleEngine.desiredAt(state, monday(8, 30)).source)
        assertNull(ScheduleEngine.desiredAt(state, monday(7, 59)).mode)
        assertNull(ScheduleEngine.desiredAt(state, monday(8, 50)).mode)
    }

    @Test
    fun `slots of inactive profiles are ignored`() {
        val other = period1Slot.copy(profileId = "seed-library")
        assertNull(ScheduleEngine.desiredAt(stateWith(other), monday(8, 30)).mode)
    }

    @Test
    fun `temp session overrides slot until it expires, then slot resumes`() {
        val temp = TempSession(
            label = "Library", mode = DndMode.PRIORITY,
            endEpochMs = epochMs(monday(10, 0))
        )
        val state = stateWith(period1Slot, temp = temp)
        val during = ScheduleEngine.desiredAt(state, monday(8, 30))
        assertEquals(DndMode.PRIORITY, during.mode)
        assertEquals("Library", during.source)
        // After temp expiry (and slot over) -> normal.
        assertNull(ScheduleEngine.desiredAt(state, monday(10, 0)).mode)
    }

    @Test
    fun `expired temp session is ignored`() {
        val temp = TempSession(
            label = "Library", mode = DndMode.PRIORITY,
            endEpochMs = epochMs(monday(8, 0))
        )
        val state = stateWith(period1Slot, temp = temp)
        assertEquals(DndMode.FULL, ScheduleEngine.desiredAt(state, monday(8, 30)).mode)
    }

    @Test
    fun `nextTransition finds slot start, then slot end, then next week`() {
        val state = stateWith(period1Slot)
        assertEquals(monday(8, 0), ScheduleEngine.nextTransition(state, monday(7, 0)))
        assertEquals(monday(8, 50), ScheduleEngine.nextTransition(state, monday(8, 30)))
        assertEquals(
            monday(8, 0).plusDays(7),
            ScheduleEngine.nextTransition(state, monday(9, 0))
        )
    }

    @Test
    fun `nextTransition is null with no slots and no temp session`() {
        assertNull(ScheduleEngine.nextTransition(AppState(), monday(8, 0)))
    }
}
