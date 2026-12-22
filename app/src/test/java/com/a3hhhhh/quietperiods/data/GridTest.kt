package com.a3hhhhh.quietperiods.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridTest {

    @Test
    fun `periods are 50 minute class plus 10 minute break`() {
        val p1 = TimetableGrid.period(1)
        assertEquals(480, p1.startMin) // 08:00
        assertEquals(530, p1.classEndMin) // 08:50
        assertEquals(540, p1.breakEndMin) // 09:00
        val p8 = TimetableGrid.period(8)
        assertEquals(900, p8.startMin) // 15:00
        assertEquals(950, p8.classEndMin) // 15:50
        assertEquals(8, TimetableGrid.periods.size)
    }

    @Test
    fun `always free periods 6 and 8 daily, period 5 on Thu and Fri only`() {
        assertTrue(TimetableGrid.isPeriodAlwaysFree(day = 1, periodNumber = 6)) // Mon 13:00
        assertTrue(TimetableGrid.isPeriodAlwaysFree(day = 3, periodNumber = 8)) // Wed 15:00
        assertTrue(TimetableGrid.isPeriodAlwaysFree(day = 4, periodNumber = 5)) // Thu 12:00
        assertTrue(TimetableGrid.isPeriodAlwaysFree(day = 5, periodNumber = 5)) // Fri 12:00
        assertFalse(TimetableGrid.isPeriodAlwaysFree(day = 1, periodNumber = 5)) // Mon 12:00 editable
        assertFalse(TimetableGrid.isPeriodAlwaysFree(day = 2, periodNumber = 1))
    }

    @Test
    fun `red periods convert to 50 minute slots without breaks`() {
        val red = setOf(
            TimetableGrid.periodKey(day = 1, periodNumber = 2),
            TimetableGrid.periodKey(day = 1, periodNumber = 1)
        )
        val slots = TimetableGrid.slotsFromPeriods("seed-college", red, DndMode.FULL)
        assertEquals(2, slots.size)
        assertEquals(480 to 530, slots[0].startMin to slots[0].endMin) // 08:00-08:50
        assertEquals(540 to 590, slots[1].startMin to slots[1].endMin) // 09:00-09:50
    }

    @Test
    fun `locked periods never produce slots`() {
        val red = setOf(
            TimetableGrid.periodKey(day = 1, periodNumber = 6),
            TimetableGrid.periodKey(day = 5, periodNumber = 5),
            TimetableGrid.periodKey(day = 5, periodNumber = 8)
        )
        assertTrue(TimetableGrid.slotsFromPeriods("seed-college", red, DndMode.FULL).isEmpty())
    }

    @Test
    fun `saved slots convert back to red periods, disabled slots ignored`() {
        val state = AppState(
            slots = listOf(
                Slot(
                    profileId = "seed-college", day = 1,
                    startMin = 480, endMin = 530, label = "Period 1"
                ),
                Slot(
                    profileId = "seed-college", day = 1,
                    startMin = 540, endMin = 590, label = "Period 2", enabled = false
                )
            )
        )
        val red = TimetableGrid.redPeriodsFromSlots(state)
        assertEquals(setOf(TimetableGrid.periodKey(1, 1)), red)
    }
}
