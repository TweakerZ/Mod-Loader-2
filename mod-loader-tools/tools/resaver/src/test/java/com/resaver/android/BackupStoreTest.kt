package com.resaver.android

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun backupCopiesSavePreservesMtimeAndWritesManifest() {
        val root = temp.newFolder("backups")
        val saves = temp.newFolder("saves")
        val source = File(saves, "Save 1.ess")
        val content = byteArrayOf(1, 2, 3, 4, 5)
        source.writeBytes(content)
        val modified = 1_600_000_000_000L
        source.setLastModified(modified)

        val store = SaveBackupStore(root) { 1_700_000_000_000L }
        val record = store.createBackup(source)

        assertEquals("Save 1.ess", record.originalName)
        assertEquals(source.absolutePath, record.originalPath)
        assertEquals(source.length(), record.sizeBytes)
        assertEquals(1_700_000_000_000L, record.timestampMillis)
        assertEquals(modified, record.originalModifiedMillis)

        val backedUp = store.backupFile(record)
        assertTrue(backedUp.isFile)
        assertArrayEquals(content, backedUp.readBytes())
        assertEquals(modified, backedUp.lastModified())
        assertArrayEquals(content, source.readBytes())
        assertEquals(modified, source.lastModified())

        val manifest = File(root, SaveBackupStore.MANIFEST_NAME)
        assertTrue(manifest.isFile)
        val json = JSONObject(manifest.readText())
        val backups = json.getJSONArray("backups")
        assertEquals(1, backups.length())
        val entry = backups.getJSONObject(0)
        assertEquals("Save 1.ess", entry.getString("originalName"))
        assertEquals(source.absolutePath, entry.getString("originalPath"))
        assertEquals(modified, entry.getLong("originalModifiedMillis"))
        assertEquals(1_700_000_000_000L, entry.getLong("timestampMillis"))
        assertEquals(content.size.toLong(), entry.getLong("sizeBytes"))
    }

    @Test
    fun listBackupsReloadsAcrossInstancesNewestFirst() {
        val root = temp.newFolder("backups")
        val saves = temp.newFolder("saves")
        val first = File(saves, "First.ess").apply { writeText("one") }
        val second = File(saves, "Second.ess").apply { writeText("two") }

        var now = 1_000L
        val store = SaveBackupStore(root) { now }
        store.createBackup(first)
        now = 2_000L
        store.createBackup(second)

        val reopened = SaveBackupStore(root)
        val listed = reopened.listBackups()
        assertEquals(2, listed.size)
        assertEquals("Second.ess", listed[0].originalName)
        assertEquals(2_000L, listed[0].timestampMillis)
        assertEquals("First.ess", listed[1].originalName)
        assertEquals(1_000L, listed[1].timestampMillis)
    }

    @Test
    fun backupIdsAvoidCollisionsWhenClockDoesNotAdvance() {
        val root = temp.newFolder("backups")
        val saves = temp.newFolder("saves")
        val source = File(saves, "Same.ess").apply { writeText("same") }
        val store = SaveBackupStore(root) { 1_700_000_000_000L }

        val first = store.createBackup(source)
        val second = store.createBackup(source)

        assertNotEquals(first.id, second.id)
        assertNotEquals(first.backupRelativePath, second.backupRelativePath)
        assertTrue(store.backupFile(first).isFile)
        assertTrue(store.backupFile(second).isFile)
        assertEquals(2, store.listBackups().size)
    }

    @Test
    fun restoreToNewDestinationPreservesMtimeAndContent() {
        val root = temp.newFolder("backups")
        val saves = temp.newFolder("saves")
        val source = File(saves, "Save.ess")
        source.writeText("original-save")
        val modified = 1_610_000_000_000L
        source.setLastModified(modified)

        val store = SaveBackupStore(root) { 1_700_000_000_000L }
        val record = store.createBackup(source)
        source.writeText("modified-save")

        val destination = File(temp.root, "restored/New Save.ess")
        val restored = store.restore(record, destination, overwrite = false)

        assertEquals(destination.absolutePath, restored.absolutePath)
        assertEquals("original-save", destination.readText())
        assertEquals(modified, destination.lastModified())
        assertEquals("modified-save", source.readText())
    }

    @Test
    fun restoreRefusesCollisionUnlessOverwriteRequested() {
        val root = temp.newFolder("backups")
        val saves = temp.newFolder("saves")
        val source = File(saves, "Save.ess").apply { writeText("backup-content") }
        val modified = 1_620_000_000_000L
        source.setLastModified(modified)

        val store = SaveBackupStore(root) { 1_700_000_000_000L }
        val record = store.createBackup(source)

        val destination = File(temp.root, "Existing.ess").apply { writeText("keep-me") }
        try {
            store.restore(record, destination, overwrite = false)
            fail("Expected DestinationExistsException")
        } catch (_: DestinationExistsException) {
        }
        assertEquals("keep-me", destination.readText())

        store.restore(record, destination, overwrite = true)
        assertEquals("backup-content", destination.readText())
        assertEquals(modified, destination.lastModified())
    }

    @Test
    fun missingSourceIsRejected() {
        val root = temp.newFolder("backups")
        val store = SaveBackupStore(root)
        try {
            store.createBackup(File(temp.root, "does-not-exist.ess"))
            fail("Expected IOException")
        } catch (_: java.io.IOException) {
        }
        assertTrue(store.listBackups().isEmpty())
    }
}
