package dev.liquid.launcher.feature.home

import dev.liquid.launcher.core.data.StudyDay
import dev.liquid.launcher.core.data.StudyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/** 0.21.0: the study circle fills with the day; it stayed empty until a block was marked done. */
class DayLevelTest {
    private val hour = 3_600_000L
    private fun event(from: Int, to: Int, title: String = "Maths: series") = StudyEvent(from.toLong(), 1, from * hour, to * hour, false, title)

    @Test fun anUnmarkedDayFillsWithTime() {
        val day = StudyDay(blocks = listOf(event(8, 10), event(14, 16)))
        assertEquals(0f, dayLevel(day, 7 * hour), 0.001f)
        assertEquals(0.25f, dayLevel(day, 9 * hour), 0.001f)
        assertEquals(0.5f, dayLevel(day, 12 * hour), 0.001f)
        assertEquals(1f, dayLevel(day, 20 * hour), 0.001f)
    }

    @Test fun marksComeFirst() {
        val done = event(8, 10, "✓ Maths: series")
        assertEquals(dev.liquid.launcher.core.data.StudyStatus.Done, done.status)
        assertEquals(0.5f, dayLevel(StudyDay(blocks = listOf(done, event(14, 16))), 7 * hour), 0.001f)
    }

    @Test fun aDayOfClassesOnly() {
        assertEquals(0.5f, dayLevel(StudyDay(classes = listOf(event(8, 10))), 9 * hour), 0.001f)
        assertEquals(0f, dayLevel(StudyDay(), 9 * hour), 0.001f)
    }
}
