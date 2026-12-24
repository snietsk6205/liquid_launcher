package dev.liquid.launcher.core.common

import java.util.Calendar
import java.util.TimeZone

/**
 * 0.19.0 (D232): when the launcher restarts itself (Settings › System › Restart timer). Plain arithmetic on wall-clock
 * times, so it is tested without a phone. [mode] is the setting's value: "off", "6h", "12h", "24h" or "night";
 * [nightAt] the night's time in minutes after midnight; [since] when the launcher last started (or restarted).
 */
object RestartPlan {
    /** A night restart is still made this long after its time when the screen stays on through it (then: next night). */
    const val NIGHT_WINDOW_MS = 4 * 60 * 60 * 1000L

    fun hours(mode: String): Int? = when (mode) {
        "6h" -> 6
        "12h" -> 12
        "24h" -> 24
        else -> null
    }

    /** The first moment a restart is due after [since], or null when the timer is off. */
    fun dueAt(mode: String, nightAt: Int, since: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        hours(mode)?.let { return since + it * 3_600_000L }
        if (mode != "night") return null
        val c = Calendar.getInstance(zone)
        c.timeInMillis = since
        c.set(Calendar.HOUR_OF_DAY, (nightAt / 60).coerceIn(0, 23))
        c.set(Calendar.MINUTE, (nightAt % 60).coerceIn(0, 59))
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        // A start just before the night's time (under an hour) waits for the next night: it is fresh already.
        if (c.timeInMillis <= since + 3_600_000L) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    /**
     * Whether a restart may be made [now]: due, and (at night) not past the night's window, which then moves to the
     * next night ([nextAfterMissed]).
     */
    fun isDue(mode: String, nightAt: Int, since: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        val due = dueAt(mode, nightAt, since, zone) ?: return false
        if (now < due) return false
        if (mode != "night") return true
        return now - lastNightTime(nightAt, now, zone) < NIGHT_WINDOW_MS
    }

    /** When to look again: the due time, or (a night missed) the next night's time; null when the timer is off. */
    fun nextCheck(mode: String, nightAt: Int, since: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        val due = dueAt(mode, nightAt, since, zone) ?: return null
        if (now < due) return due
        if (mode != "night") return now + 15 * 60_000L
        val last = lastNightTime(nightAt, now, zone)
        return if (now - last < NIGHT_WINDOW_MS) now + 15 * 60_000L else last + 24 * 3_600_000L
    }

    /** The night's time today if it has passed, else yesterday's. */
    private fun lastNightTime(nightAt: Int, now: Long, zone: TimeZone): Long {
        val c = Calendar.getInstance(zone)
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, (nightAt / 60).coerceIn(0, 23))
        c.set(Calendar.MINUTE, (nightAt % 60).coerceIn(0, 59))
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis > now) c.add(Calendar.DAY_OF_MONTH, -1)
        return c.timeInMillis
    }

    /** "every 12 h", "every night at 04:00". */
    fun describe(mode: String, nightAt: Int): String = hours(mode)?.let { "every $it h" }
        ?: if (mode == "night") "every night at %02d:%02d".format(java.util.Locale.ROOT, nightAt / 60, nightAt % 60) else "off"
}
