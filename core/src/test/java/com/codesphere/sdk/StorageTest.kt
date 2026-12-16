package com.codesphere.sdk

import androidx.core.util.AtomicFile
import com.codesphere.sdk.internal.FileKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StorageTest {
    @Test
    fun `a failed state write is logged, never thrown, and the value stays in memory`() {
        val blocker = Files.createTempFile("cs", ".tmp").toFile()
        val logged = mutableListOf<Pair<CodesphereLogger.Level, String>>()
        val store = FileKeyValueStore(
            lazy { AtomicFile(File(blocker, "state.properties")) },
            { level, message, _ -> logged += level to message },
            { it.run() },
        )

        store.putString("install_id", "abc")

        assertEquals("abc", store.getString("install_id"))
        assertTrue(logged.any { it.first == CodesphereLogger.Level.WARN && "could not save" in it.second })
        blocker.delete()
    }

    @Test
    fun `writes are coalesced and survive a reload`() {
        val dir = Files.createTempDirectory("cs").toFile()
        val queued = mutableListOf<Runnable>()
        val file = File(dir, "state.properties")
        val store = FileKeyValueStore(lazy { AtomicFile(file) }, CodesphereLogger.Silent, { queued += it })

        store.putString("a", "1")
        store.putString("b", "2")
        assertEquals(1, queued.size)
        queued.single().run()

        val reloaded = FileKeyValueStore(lazy { AtomicFile(file) }, CodesphereLogger.Silent, { it.run() })
        assertEquals("1", reloaded.getString("a"))
        assertEquals("2", reloaded.getString("b"))
        dir.deleteRecursively()
    }
}
