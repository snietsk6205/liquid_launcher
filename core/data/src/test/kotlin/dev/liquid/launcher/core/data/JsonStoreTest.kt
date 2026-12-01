package dev.liquid.launcher.core.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class JsonStoreTest {
    private val serializer = MapSerializer(String.serializer(), Int.serializer())
    private val dir: File = Files.createTempDirectory("jsonstore").toFile()
    private val file = File(dir, "usage.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun flushWritesAWaitingChangeAtOnce() {
        val store = JsonStore(file, serializer, emptyMap(), scope, writeDelayMs = 60_000)
        store.set(mapOf("a" to 1))
        assertFalse("the write waits its moment", file.exists())
        store.flush()
        assertTrue(file.exists())
        assertFalse(File(dir, "usage.json.tmp").exists())
        // The next start reads what was written.
        assertEquals(mapOf("a" to 1), JsonStore(file, serializer, emptyMap(), scope).get())
    }

    @Test
    fun flushWithNothingWaitingWritesNothing() {
        val store = JsonStore(file, serializer, emptyMap(), scope)
        store.flush()
        assertFalse(file.exists())
        store.set(mapOf("b" to 2))
        store.flush()
        file.delete()
        // Already written: a second flush has nothing to do.
        store.flush()
        assertFalse(file.exists())
    }

    @Test
    fun aBrokenFileIsKeptAsideAndTheStoreStartsFresh() {
        file.writeText("{not json")
        val store = JsonStore(file, serializer, mapOf("x" to 0), scope)
        assertEquals(mapOf("x" to 0), store.get())
        assertTrue(File(dir, "usage.json.broken").exists())
    }
}
