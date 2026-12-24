package dev.liquid.launcher.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RestartPlanTest {
    private val tunis = TimeZone.getTimeZone("Africa/Tunis")
    private val hour = 3_600_000L

    private fun at(day: Int, h: Int, m: Int = 0): Long = Calendar.getInstance(tunis).apply {
        clear()
        set(2026, Calendar.DECEMBER, day, h, m)
    }.timeInMillis

    @Test
    fun offIsNeverDue() {
        assertNull(RestartPlan.dueAt("off", 240, at(18, 10)))
        assertFalse(RestartPlan.isDue("off", 240, at(18, 10), at(25, 10), tunis))
        assertNull(RestartPlan.nextCheck("off", 240, at(18, 10), at(18, 11), tunis))
    }

    @Test
    fun everyHoursCountsFromTheStart() {
        assertEquals(at(18, 22), RestartPlan.dueAt("12h", 240, at(18, 10), tunis))
        assertFalse(RestartPlan.isDue("12h", 240, at(18, 10), at(18, 21, 59), tunis))
        assertTrue(RestartPlan.isDue("12h", 240, at(18, 10), at(18, 22), tunis))
        assertTrue(RestartPlan.isDue("6h", 240, at(18, 10), at(18, 16, 1), tunis))
        assertTrue(RestartPlan.isDue("24h", 240, at(18, 10), at(19, 10, 5), tunis))
    }

    @Test
    fun nightIsTheNextNightTime() {
        // Started at 10:00: due at 04:00 the next morning.
        assertEquals(at(19, 4), RestartPlan.dueAt("night", 240, at(18, 10), tunis))
        // Started at 03:30 (half an hour before): already fresh, so the next night.
        assertEquals(at(19, 4), RestartPlan.dueAt("night", 240, at(18, 3, 30), tunis))
        // Started at 01:00: 04:00 the same night.
        assertEquals(at(18, 4), RestartPlan.dueAt("night", 240, at(18, 1), tunis))
    }

    @Test
    fun aMissedNightWaitsForTheNextOne() {
        val since = at(18, 10)
        assertTrue(RestartPlan.isDue("night", 240, since, at(19, 5), tunis))
        assertTrue(RestartPlan.isDue("night", 240, since, at(19, 7, 59), tunis))
        // The screen stayed on past 08:00: no restart in the middle of the day.
        assertFalse(RestartPlan.isDue("night", 240, since, at(19, 14), tunis))
        assertEquals(at(20, 4), RestartPlan.nextCheck("night", 240, since, at(19, 14), tunis))
        // The next night it is due again.
        assertTrue(RestartPlan.isDue("night", 240, since, at(20, 4, 10), tunis))
    }

    @Test
    fun nextCheckIsTheDueTimeBeforeIt() {
        assertEquals(at(18, 22), RestartPlan.nextCheck("12h", 240, at(18, 10), at(18, 12), tunis))
        val now = at(18, 23)
        assertEquals(now + hour / 4, RestartPlan.nextCheck("12h", 240, at(18, 10), now, tunis))
    }

    @Test
    fun describes() {
        assertEquals("every 6 h", RestartPlan.describe("6h", 0))
        assertEquals("every night at 04:30", RestartPlan.describe("night", 270))
        assertEquals("off", RestartPlan.describe("off", 0))
    }
}
