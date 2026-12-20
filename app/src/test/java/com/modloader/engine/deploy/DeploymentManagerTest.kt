package com.modloader.engine.deploy

import com.modloader.engine.model.DeploymentRecord
import com.modloader.engine.model.FileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class DeploymentManagerTest {
    @Test
    fun `first deploy claims identical pre-existing target without rewriting it`() {
        withFixture("identical-pre-existing") { fixture ->
            val source = fixture.sourceFile("managed payload")
            val target = fixture.targetFile("managed payload")

            assertTrue(target.setLastModified(SENTINEL_MTIME))
            val targetMtimeBeforeDeploy = target.lastModified()

            val manager = fixture.manager()
            val (records, result) = manager.deploy(
                oldRecords = emptyList(),
                newFileRecords = listOf(fileRecord(source))
            )

            val deployedRecord = records.single()
            val backupFile = File(requireNotNull(deployedRecord.backupFilePath))

            assertEquals("managed payload", target.readText())
            assertEquals(targetMtimeBeforeDeploy, target.lastModified())
            assertTrue(deployedRecord.hadPreExistingTargetFile)
            assertTrue(backupFile.isFile)
            assertEquals("managed payload", backupFile.readText())
            assertEquals(1, result.addCount)
            assertEquals(1, result.backupCount)

            val (_, removeResult) = manager.deploy(
                oldRecords = records,
                newFileRecords = emptyList()
            )

            assertEquals("managed payload", target.readText())
            assertFalse(backupFile.exists())
            assertEquals(1, removeResult.removeCount)
            assertEquals(1, removeResult.restoreCount)
        }
    }

    @Test
    fun `first deploy still replaces different pre-existing target`() {
        withFixture("different-pre-existing") { fixture ->
            val source = fixture.sourceFile("managed payload")
            val target = fixture.targetFile("original payload")

            assertTrue(target.setLastModified(SENTINEL_MTIME))
            val targetMtimeBeforeDeploy = target.lastModified()

            val (records, result) = fixture.manager().deploy(
                oldRecords = emptyList(),
                newFileRecords = listOf(fileRecord(source))
            )

            val deployedRecord = records.single()
            val backupFile = File(requireNotNull(deployedRecord.backupFilePath))

            assertEquals("managed payload", target.readText())
            assertNotEquals(targetMtimeBeforeDeploy, target.lastModified())
            assertEquals("original payload", backupFile.readText())
            assertTrue(deployedRecord.hadPreExistingTargetFile)
            assertEquals(1, result.addCount)
            assertEquals(1, result.backupCount)
        }
    }

    @Test
    fun `existing managed update still rewrites identical target`() {
        withFixture("managed-update") { fixture ->
            val oldSource = fixture.sourceFile("managed payload", "old-source.txt")
            val newSource = fixture.sourceFile("managed payload", "new-source.txt")
            val target = fixture.targetFile("managed payload")

            assertTrue(target.setLastModified(SENTINEL_MTIME))
            val targetMtimeBeforeDeploy = target.lastModified()

            val oldRecord = DeploymentRecord(
                normalizedPath = MANAGED_PATH,
                winningModId = "fixture-mod",
                winningModName = "Fixture Mod",
                sourceFilePath = oldSource.absolutePath,
                hash = "old-hash"
            )

            val (_, result) = fixture.manager().deploy(
                oldRecords = listOf(oldRecord),
                newFileRecords = listOf(
                    fileRecord(
                        source = newSource,
                        hash = "new-hash"
                    )
                )
            )

            assertEquals("managed payload", target.readText())
            assertNotEquals(targetMtimeBeforeDeploy, target.lastModified())
            assertEquals(0, result.addCount)
            assertEquals(1, result.updateCount)
            assertEquals(0, result.backupCount)
        }
    }

    @Test
    fun `low backup space preserves unmanaged original before any copy`() {
        withFixture("low-backup-space") { f ->
            val source = f.sourceFile("managed payload")
            val target = f.targetFile("original payload")
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) { 0L }
            expectStorageFailure { manager.deploy(emptyList(), listOf(fileRecord(source))) }
            assertEquals("original payload", target.readText())
            assertEquals("managed payload", source.readText())
            assertTrue(f.backupRoot.walkTopDown().none { it.isFile })
        }
    }

    @Test
    fun `low target space cannot truncate an existing managed file`() {
        withFixture("low-target-space") { f ->
            val source = f.sourceFile("new payload")
            val target = f.targetFile("old payload")
            val old = DeploymentRecord(MANAGED_PATH, "fixture-mod", source.path, "Fixture Mod", "old-hash")
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) { 0L }
            expectStorageFailure { manager.deploy(listOf(old), listOf(fileRecord(source))) }
            assertEquals("old payload", target.readText())
            assertEquals("new payload", source.readText())
        }
    }

    @Test
    fun `low restore capacity preserves target and backup without a temporary copy`() {
        withFixture("low-restore-space") { f ->
            val target = f.targetFile("managed payload")
            val backup = File(f.backupRoot, "original").apply { writeText("original payload") }
            val old = DeploymentRecord(MANAGED_PATH, "fixture-mod", "/unused", "Fixture Mod", "hash", true, backup.path)
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) { 0L }
            expectStorageFailure { manager.deploy(listOf(old), emptyList()) }
            assertEquals("managed payload", target.readText())
            assertEquals("original payload", backup.readText())
            assertTrue(f.deployRoot.walkTopDown().none { it.name.startsWith(".ml2_restore_") })
        }
    }

    @Test
    fun `capacity loss after restore staging refuses target deletion and retains evidence`() {
        withFixture("restore-space-loss") { f ->
            val target = f.targetFile("managed payload")
            val backup = File(f.backupRoot, "original").apply { writeText("original payload") }
            val old = DeploymentRecord(MANAGED_PATH, "fixture-mod", "/unused", "Fixture Mod", "hash", true, backup.path)
            var probes = 0
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) { probes++; if (probes == 1) Long.MAX_VALUE else 0L }
            expectStorageFailure { manager.deploy(listOf(old), emptyList()) }
            assertEquals(2, probes)
            assertEquals("managed payload", target.readText())
            assertEquals("original payload", backup.readText())
            val staged = f.deployRoot.walkTopDown().single { it.name.startsWith(".ml2_restore_") }
            assertEquals("original payload", staged.readText())
        }
    }

    @Test
    fun `restore budget reserves the fallback copy before staging`() {
        withFixture("restore-fallback-space") { f ->
            val target = f.targetFile("managed payload")
            val backup = File(f.backupRoot, "original").apply { writeText("original payload") }
            val old = DeploymentRecord(MANAGED_PATH, "fixture-mod", "/unused", "Fixture Mod", "hash", true, backup.path)
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) {
                com.modloader.engine.install.ExtractionLimits.DEFAULT_MINIMUM_FREE_SPACE_BYTES + 2 * backup.length() - 1L
            }
            expectStorageFailure { manager.deploy(listOf(old), emptyList()) }
            assertEquals("managed payload", target.readText())
            assertEquals("original payload", backup.readText())
            assertTrue(f.deployRoot.walkTopDown().none { it.name.startsWith(".ml2_restore_") })
        }
    }

    @Test
    fun `unknown probe does not become a false low space error`() {
        withFixture("unknown-copy-space") { f ->
            val source = f.sourceFile("managed payload")
            val target = f.targetFile("original payload")
            val manager = DeploymentManager(f.deployRoot, f.backupRoot) { throw SecurityException("Unavailable fixture probe") }
            val (records, _) = manager.deploy(emptyList(), listOf(fileRecord(source)))
            assertEquals("managed payload", target.readText())
            assertEquals("original payload", File(checkNotNull(records.single().backupFilePath)).readText())
        }
    }

    @Test
    fun `deploy writes the mod original case and removal deletes it`() {
        withFixture("mixed-case-path") { fixture ->
            val source = fixture.sourceFile("mixed case payload", name = "body.dds")
            val manager = fixture.manager()

            val (records, _) = manager.deploy(
                oldRecords = emptyList(),
                newFileRecords = listOf(
                    FileRecord(
                        normalizedPath = "textures/pack/body.dds",
                        winningModId = "fixture-mod",
                        winningModName = "Fixture Mod",
                        sourceFilePath = source.absolutePath,
                        hash = "mixed",
                        deployPath = "Textures/Pack/Body.dds"
                    )
                )
            )

            val deployed = File(fixture.deployRoot, "Textures/Pack/Body.dds")
            assertTrue(deployed.isFile)
            assertEquals("Textures/Pack/Body.dds", records.single().deployPath)
            assertFalse(File(fixture.deployRoot, "textures/pack/body.dds").exists())

            manager.deploy(oldRecords = records, newFileRecords = emptyList())
            assertFalse(deployed.exists())
        }
    }

    @Test
    fun `removal prunes empty nested folders including top-level Data folders`() {
        withFixture("empty-folders") { fixture ->
            val source = fixture.sourceFile("managed payload", "body.nif")
            val manager = fixture.manager()
            val record = FileRecord(
                normalizedPath = "meshes/armor/mod/body.nif",
                winningModId = "fixture-mod",
                winningModName = "Fixture Mod",
                sourceFilePath = source.absolutePath,
                hash = "fixture-hash",
                deployPath = "meshes/armor/mod/body.nif"
            )

            val (records, _) = manager.deploy(emptyList(), listOf(record))
            val deployed = File(fixture.deployRoot, "meshes/armor/mod/body.nif")
            assertTrue(deployed.isFile)

            manager.deploy(oldRecords = records, newFileRecords = emptyList())

            assertFalse(deployed.exists())
            assertFalse(File(fixture.deployRoot, "meshes/armor/mod").exists())
            assertFalse(File(fixture.deployRoot, "meshes/armor").exists())
            assertFalse(File(fixture.deployRoot, "meshes").exists())
            assertTrue(fixture.deployRoot.isDirectory)
        }
    }

    @Test
    fun `removal keeps folders that still contain unmanaged files`() {
        withFixture("empty-folders-keep-manual") { fixture ->
            val source = fixture.sourceFile("managed payload", "body.nif")
            val manager = fixture.manager()
            val record = FileRecord(
                normalizedPath = "meshes/armor/mod/body.nif",
                winningModId = "fixture-mod",
                winningModName = "Fixture Mod",
                sourceFilePath = source.absolutePath,
                hash = "fixture-hash",
                deployPath = "meshes/armor/mod/body.nif"
            )
            val (records, _) = manager.deploy(emptyList(), listOf(record))
            val manual = File(fixture.deployRoot, "meshes/armor/manual.txt")
            manual.writeText("keep")

            manager.deploy(oldRecords = records, newFileRecords = emptyList())

            assertFalse(File(fixture.deployRoot, "meshes/armor/mod").exists())
            assertTrue(manual.isFile)
            assertTrue(File(fixture.deployRoot, "meshes/armor").isDirectory)
        }
    }

    @Test
    fun `deploy restores a missing managed target without a full redeploy`() {
        withFixture("missing-target") { fixture ->
            val source = fixture.sourceFile("managed payload")
            val manager = fixture.manager()
            val (records, _) = manager.deploy(
                oldRecords = emptyList(),
                newFileRecords = listOf(fileRecord(source))
            )
            val target = File(fixture.deployRoot, MANAGED_PATH)
            assertTrue(target.delete())

            val (restored, result) = manager.deploy(
                oldRecords = records,
                newFileRecords = listOf(fileRecord(source))
            )

            assertEquals(1, result.updateCount)
            assertTrue(target.isFile)
            assertEquals("managed payload", target.readText())
            assertEquals(MANAGED_PATH, restored.single().normalizedPath)
        }
    }

    @Test
    fun `case-only path change rewrites to original case and removes the old target`() {
        withFixture("case-migration") { fixture ->
            val source = fixture.sourceFile("payload", name = "body.dds")
            val oldFile = File(fixture.deployRoot, "textures/pack/body.dds").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("payload")
            }
            val oldRecord = DeploymentRecord(
                normalizedPath = "textures/pack/body.dds",
                winningModId = "fixture-mod",
                sourceFilePath = source.absolutePath,
                winningModName = "Fixture Mod",
                hash = "fixture-hash",
                deployPath = "textures/pack/body.dds"
            )

            val (records, result) = fixture.manager().deploy(
                oldRecords = listOf(oldRecord),
                newFileRecords = listOf(
                    FileRecord(
                        normalizedPath = "textures/pack/body.dds",
                        winningModId = "fixture-mod",
                        winningModName = "Fixture Mod",
                        sourceFilePath = source.absolutePath,
                        hash = "fixture-hash",
                        deployPath = "Textures/Pack/Body.dds"
                    )
                )
            )

            assertEquals(1, result.updateCount)
            assertFalse(oldFile.exists())
            assertTrue(File(fixture.deployRoot, "Textures/Pack/Body.dds").isFile)
            assertEquals("Textures/Pack/Body.dds", records.single().deployPath)
        }
    }

    private fun expectStorageFailure(action: () -> Unit) {
        try {
            action()
            throw AssertionError("Expected insufficient storage failure")
        } catch (failure: IOException) {
            assertTrue(failure.message.orEmpty().contains("Not enough free storage"))
        }
    }

    private fun fileRecord(
        source: File,
        hash: String = "fixture-hash"
    ): FileRecord {
        return FileRecord(
            normalizedPath = MANAGED_PATH,
            winningModId = "fixture-mod",
            winningModName = "Fixture Mod",
            sourceFilePath = source.absolutePath,
            hash = hash
        )
    }

    private fun withFixture(
        name: String,
        block: (Fixture) -> Unit
    ) {
        val root = Files.createTempDirectory("ml2-deployment-manager-$name").toFile()

        try {
            block(Fixture(root))
        } finally {
            root.deleteRecursively()
        }
    }

    private class Fixture(
        val root: File
    ) {
        val deployRoot = File(root, "deploy").apply { mkdirs() }
        val backupRoot = File(root, "backups").apply { mkdirs() }

        fun manager(): DeploymentManager {
            return DeploymentManager(
                deployRootDir = deployRoot,
                backupRootDir = backupRoot
            )
        }

        fun sourceFile(
            content: String,
            name: String = "source.txt"
        ): File {
            return File(root, "sources/$name").apply {
                requireNotNull(parentFile).mkdirs()
                writeText(content)
            }
        }

        fun targetFile(content: String): File {
            return File(deployRoot, MANAGED_PATH).apply {
                requireNotNull(parentFile).mkdirs()
                writeText(content)
            }
        }
    }

    companion object {
        private const val MANAGED_PATH = "uio/settings.ini"
        private const val SENTINEL_MTIME = 946684800000L
    }
}
