package com.loot.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SortUndoStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `store round trips snapshot json`() {
        val file = File(File(temp.root, "loot-undo"), "snapshot.json")
        val store = SortUndoStore(file)
        val snapshot = SortUndoSnapshot(
            gameId = "skyrim_le",
            rootPath = temp.root.absolutePath,
            usesTimestamps = false,
            pluginsPath = File(temp.root, "Plugins.txt").absolutePath,
            loadorderPath = File(temp.root, "loadorder.txt").absolutePath,
            pluginsContent = "A.esp\nB.esp\n",
            loadorderContent = "A.esp\nB.esp\nC.esp\n",
            timestamps = mapOf(File(temp.root, "A.esp").absolutePath to 12345L),
            capturedAtMillis = 999L,
            previousReport = "old report"
        )

        store.save(snapshot)
        assertTrue(store.exists())
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals(snapshot, loaded)

        store.clear()
        assertFalse(store.exists())
        assertNull(store.load())
    }

    @Test
    fun `capture then restore returns files and timestamps to previous state`() {
        val root = temp.newFolder("game")
        val dataDir = File(root, "Data").apply { mkdirs() }
        val portDir = File(root, "port").apply { mkdirs() }
        val pluginsFile = File(portDir, "Plugins.txt").apply { writeText("Old.esp\n") }
        val loadorderFile = File(portDir, "loadorder.txt").apply { writeText("Old.esp\nDisabled.esp\n") }
        val pluginA = File(dataDir, "Old.esp").apply { writeText("a") }
        val pluginB = File(dataDir, "Disabled.esp").apply { writeText("b") }
        pluginA.setLastModified(1_600_000_000_000L)
        pluginB.setLastModified(1_600_000_060_000L)

        val snapshot = SortUndoFiles.capture(
            gameId = "skyrim_le",
            root = root,
            usesTimestamps = false,
            pluginsFile = pluginsFile,
            loadorderFile = loadorderFile,
            pluginFiles = listOf(pluginA, pluginB),
            previousReport = "previous",
            nowMillis = 1234L
        )

        pluginsFile.writeText("New.esp\n")
        loadorderFile.writeText("New.esp\n")
        pluginA.setLastModified(1_700_000_000_000L)
        pluginB.setLastModified(1_700_000_060_000L)

        val restored = SortUndoFiles.restore(snapshot, root)
        assertEquals("Old.esp\n", pluginsFile.readText())
        assertEquals("Old.esp\nDisabled.esp\n", loadorderFile.readText())
        assertEquals(2, restored.restoredTimestamps)
        assertEquals(1_600_000_000_000L, pluginA.lastModified())
        assertEquals(1_600_000_060_000L, pluginB.lastModified())
        assertEquals(2, restored.restoredFiles.size)
    }

    @Test
    fun `capture rejects files outside the game root`() {
        val root = temp.newFolder("root")
        val outside = File(temp.root, "outside.txt").apply { writeText("x") }
        assertThrows(IOException::class.java) {
            SortUndoFiles.capture(
                gameId = "skyrim_le",
                root = root,
                usesTimestamps = false,
                pluginsFile = outside,
                loadorderFile = null,
                pluginFiles = emptyList(),
                previousReport = null
            )
        }
    }

    @Test
    fun `restore rejects a snapshot for another root`() {
        val root = temp.newFolder("root")
        val otherRoot = temp.newFolder("other")
        val pluginsFile = File(root, "Plugins.txt").apply { writeText("Old.esp\n") }
        val snapshot = SortUndoFiles.capture(
            gameId = "skyrim_le",
            root = root,
            usesTimestamps = false,
            pluginsFile = pluginsFile,
            loadorderFile = null,
            pluginFiles = emptyList(),
            previousReport = null
        )

        assertThrows(IOException::class.java) {
            SortUndoFiles.restore(snapshot.copy(rootPath = otherRoot.absolutePath), root)
        }
    }
}
