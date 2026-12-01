package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

internal val LauncherJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    prettyPrint = true
}

/**
 * A small document kept in memory and saved as one JSON file. Reads are instant; writes go
 * to memory at once and to disk a moment later, through a temporary file so a crash cannot
 * leave a half-written document. 0.16.1: [flush] writes a waiting change at once (the launcher
 * leaving the screen), so a process Android ends in the background loses nothing.
 */
class JsonStore<T>(
    private val file: File?,
    private val serializer: KSerializer<T>,
    default: T,
    private val scope: CoroutineScope,
    private val writeDelayMs: Long = 400,
) {
    // Declared before the value: reading the file (below) sets them.
    /** 0.16.1: how long reading the file took when the store was made (ms), and its size (characters), for the log. */
    var loadMs: Long = 0L
        private set
    var loadSize: Long = 0L
        private set

    /** One write at a time: a [flush] and a waiting write never write the temporary file together. */
    private val writeLock = Any()

    /** A change is waiting to be written. */
    @Volatile
    private var dirty = false

    @Volatile
    private var pending: Job? = null

    private val _value = MutableStateFlow(load(default))
    val value: StateFlow<T> = _value

    private fun load(default: T): T {
        val source = file ?: return default
        if (!source.exists()) return default
        val start = System.nanoTime()
        return try {
            val text = source.readText()
            loadSize = text.length.toLong()
            LauncherJson.decodeFromString(serializer, text)
        } catch (e: Exception) {
            DebugLog.error("Data", "could not read ${source.name}, starting fresh: $e")
            source.renameTo(File(source.parentFile, source.name + ".broken"))
            default
        } finally {
            loadMs = (System.nanoTime() - start) / 1_000_000
        }
    }

    fun get(): T = _value.value

    fun set(newValue: T) {
        if (newValue == _value.value) return
        _value.value = newValue
        if (file == null) return
        dirty = true
        pending?.cancel()
        pending = scope.launch {
            delay(writeDelayMs)
            write()
        }
    }

    /**
     * Writes now a change still waiting for its moment (0.16.1). The wait (0.4 s, 2 s for the apps' use) keeps a drag
     * from writing at every frame, but Android can end a launcher in the background without warning, and a change made
     * just before was lost. Called when a screen of the launcher stops; any thread; nothing to do when all is written.
     */
    fun flush() {
        if (!dirty) return
        pending?.cancel()
        write()
    }

    private fun write() {
        val target = file ?: return
        synchronized(writeLock) {
            if (!dirty) return
            dirty = false
            val snapshot = _value.value
            try {
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, target.name + ".tmp")
                temp.writeText(LauncherJson.encodeToString(serializer, snapshot))
                if (!temp.renameTo(target)) {
                    target.delete()
                    temp.renameTo(target)
                }
            } catch (e: Exception) {
                // Written at the next change or flush.
                dirty = true
                DebugLog.error("Data", "could not write ${target.name}: $e")
            }
        }
    }

    inline fun update(transform: (T) -> T) = set(transform(get()))
}
