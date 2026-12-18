package dev.liquid.launcher.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ordered by verbosity: a level is recorded when it is at or below [DebugLog.verbosity]. */
enum class LogLevel { ERROR, EVENT, DECISION, TREE }

data class LogEntry(
    val wallTime: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

/**
 * In-memory ring buffer shown on the debug log screen. It is deliberately free of Android
 * classes so the redirect engine can log from plain JVM unit tests; the app installs [sink]
 * to mirror entries to logcat.
 */
object DebugLog {
    @Volatile var enabled: Boolean = true
    @Volatile var verbosity: LogLevel = LogLevel.DECISION
    @Volatile var maxEntries: Int = 2000
    @Volatile var sink: ((LogEntry) -> Unit)? = null

    private val buffer = ArrayDeque<LogEntry>()
    private val _version = MutableStateFlow(0L)

    /** Increments on every change, so UI can observe it and call [snapshot]. */
    val version: StateFlow<Long> = _version

    fun log(level: LogLevel, tag: String, message: String) {
        if (!enabled || level.ordinal > verbosity.ordinal) return
        val entry = LogEntry(System.currentTimeMillis(), level, tag, message)
        synchronized(buffer) {
            buffer.addLast(entry)
            while (buffer.size > maxEntries) buffer.removeFirst()
        }
        _version.value = _version.value + 1
        sink?.invoke(entry)
    }

    fun error(tag: String, message: String) = log(LogLevel.ERROR, tag, message)
    fun event(tag: String, message: String) = log(LogLevel.EVENT, tag, message)
    fun decision(tag: String, message: String) = log(LogLevel.DECISION, tag, message)
    fun tree(tag: String, message: String) = log(LogLevel.TREE, tag, message)

    fun snapshot(): List<LogEntry> = synchronized(buffer) { buffer.toList() }

    /**
     * 0.19.0 (D232): entries written before the launcher restarted itself go back in front of this start's, so a
     * restart loses nothing of the log (it was kept in memory only).
     */
    fun restore(older: List<LogEntry>) {
        if (older.isEmpty()) return
        synchronized(buffer) {
            val now = buffer.toList()
            buffer.clear()
            buffer.addAll(older)
            buffer.addAll(now)
            while (buffer.size > maxEntries) buffer.removeFirst()
        }
        _version.value = _version.value + 1
    }

    /** One entry a line, tab-separated, for [restore] after a restart; line breaks inside a message kept as "\\n". */
    fun encode(entries: List<LogEntry>): String = entries.joinToString("\n") { e ->
        "${e.wallTime}\t${e.level.name}\t${e.tag.replace('\t', ' ').replace("\n", "\\n")}\t${e.message.replace('\t', ' ').replace("\n", "\\n")}"
    }

    fun decode(text: String): List<LogEntry> = text.lineSequence().mapNotNull { line ->
        val parts = line.split('\t', limit = 4)
        if (parts.size < 4) return@mapNotNull null
        val time = parts[0].toLongOrNull() ?: return@mapNotNull null
        val level = runCatching { LogLevel.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
        LogEntry(time, level, parts[2].replace("\\n", "\n"), parts[3].replace("\\n", "\n"))
    }.toList()

    fun clear() {
        synchronized(buffer) { buffer.clear() }
        _version.value = _version.value + 1
    }

    fun format(entries: List<LogEntry> = snapshot()): String {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return entries.joinToString("\n") { e ->
            "${time.format(Date(e.wallTime))} ${e.level.name.first()} ${e.tag}: ${e.message}"
        }
    }
}
