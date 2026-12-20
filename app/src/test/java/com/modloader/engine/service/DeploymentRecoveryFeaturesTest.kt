package com.modloader.engine.service

import com.modloader.engine.deploy.DeploymentCancelledException
import com.modloader.engine.deploy.DeploymentDriftKind
import com.modloader.engine.deploy.DeploymentManager
import com.modloader.engine.deploy.DeploymentProgress
import com.modloader.engine.model.FileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class DeploymentRecoveryFeaturesTest {

    @Test
    fun `manager reports per-file progress and stops at a safe cancellation boundary`() {
        val root = Files.createTempDirectory("ml2-deploy-progress").toFile()
        try {
            val deployRoot = File(root, "deploy").apply { mkdirs() }
            val backupRoot = File(root, "backups").apply { mkdirs() }
            val sourceA = File(root, "src/a.txt").apply { parentFile!!.mkdirs(); writeText("a") }
            val sourceB = File(root, "src/b.txt").apply { parentFile!!.mkdirs(); writeText("b") }
            val records = listOf(fileRecord("a.txt", sourceA), fileRecord("b.txt", sourceB))
            val progress = mutableListOf<DeploymentProgress>()
            var checks = 0

            try {
                DeploymentManager(deployRoot, backupRoot).deploy(
                    oldRecords = emptyList(),
                    newFileRecords = records,
                    cancellation = { ++checks > 1 },
                    onProgress = progress::add
                )
                fail("Expected cancellation after the first file")
            } catch (expected: DeploymentCancelledException) {
                assertEquals(1, expected.completedOperations)
                assertEquals(2, expected.totalOperations)
            }

            assertTrue(File(deployRoot, "a.txt").isFile)
            assertFalse(File(deployRoot, "b.txt").exists())
            assertTrue(progress.any { it.currentPath == "a.txt" && it.completedOperations == 1 })
            assertEquals(2, progress.last().totalOperations)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `undo last deployment restores previous winning files and manifest`() {
        withServiceFixture("undo") { fixture ->
            val sourceOne = fixture.source("a-one.txt", "first version")
            val sourceTwo = fixture.source("a-two.txt", "second version")
            val extra = fixture.source("b.txt", "extra file")
            val first = listOf(
                fileRecord("a.txt", sourceOne),
                fileRecord("b.txt", extra)
            )
            fixture.winners = first to emptyList()

            fixture.service.deployForGame("skyrim_le")
            assertEquals("first version", fixture.dataFile("a.txt").readText())
            assertEquals("extra file", fixture.dataFile("b.txt").readText())

            fixture.winners = listOf(fileRecord("a.txt", sourceTwo)) to emptyList()
            fixture.service.deployForGame("skyrim_le")
            assertEquals("second version", fixture.dataFile("a.txt").readText())
            assertFalse(fixture.dataFile("b.txt").exists())

            val undoResult = fixture.service.undoLastDeploymentForGame("skyrim_le")

            assertEquals("first version", fixture.dataFile("a.txt").readText())
            assertEquals("extra file", fixture.dataFile("b.txt").readText())
            assertTrue(undoResult.addCount >= 1)
            assertTrue(fixture.service.getDeploymentUndoDebugSummary("skyrim_le")
                .contains("No undo snapshot"))
        }
    }

    @Test
    fun `safe retry archives failed journal and completes after target blocker is cleared`() {
        withServiceFixture("retry") { fixture ->
            val goodSource = fixture.source("good.txt", "good")
            val secondSource = fixture.source("second.txt", "repaired")
            fixture.winners = listOf(
                fileRecord("good.txt", goodSource),
                fileRecord("second.txt", secondSource)
            ) to emptyList()
            // Preflight passes because both sources exist, but the second target
            // is blocked by a directory after the first file was already written.
            File(fixture.deployRoot, "second.txt").mkdirs()

            try {
                fixture.service.deployForGame("skyrim_le")
                fail("Expected first deploy to fail on the blocked target path")
            } catch (_: Exception) {
            }
            assertTrue(File(fixture.deployRoot, "good.txt").isFile)
            assertTrue(File(fixture.deployRoot, "second.txt").isDirectory)
            assertTrue(
                fixture.service.getDeploymentJournalDebugSummary("skyrim_le")
                    .contains("FAILED")
            )

            try {
                fixture.service.deployForGame("skyrim_le")
                fail("Ordinary deploy must refuse to overwrite an unresolved failed journal")
            } catch (expected: IllegalStateException) {
                assertTrue(expected.message.orEmpty().contains("Refusing to overwrite"))
            }

            File(fixture.deployRoot, "second.txt").delete()
            File(fixture.deployRoot, "good.txt").delete()

            val result = fixture.service.retryDeployForGame("skyrim_le")

            assertEquals("good", fixture.dataFile("good.txt").readText())
            assertEquals("repaired", fixture.dataFile("second.txt").readText())
            assertEquals(2, result.addCount)
            val archives = File(fixture.stateDir, "deployment_journal_archive")
                .listFiles()
                .orEmpty()
                .filter { it.isFile && it.name.contains("retry") }
            assertEquals(1, archives.size)
            assertTrue(archives.single().readText().contains("FAILED"))
            assertTrue(
                fixture.service.getDeploymentJournalDebugSummary("skyrim_le")
                    .contains("COMPLETED")
            )
        }
    }

    @Test
    fun `external drift detection reports missing modified and ignores matching files`() {
        withServiceFixture("drift") { fixture ->
            val source = fixture.source("a.txt", "original content")
            val unchangedSource = fixture.source("stable.txt", "stable content")
            fixture.winners = listOf(
                fileRecord("a.txt", source, sha256("original content")),
                fileRecord("stable.txt", unchangedSource, sha256("stable content"))
            ) to emptyList()

            fixture.service.deployForGame("skyrim_le")

            val clean = fixture.service.detectExternalDriftForGame("skyrim_le")
            assertFalse(clean.hasDrift)
            assertEquals(2, clean.checkedCount)

            fixture.dataFile("a.txt").writeText("changed content!")
            fixture.dataFile("stable.txt").delete()
            File(fixture.deployRoot, "unrecorded.txt").writeText("not in manifest")

            val drifted = fixture.service.detectExternalDriftForGame("skyrim_le")

            assertTrue(drifted.hasDrift)
            val byPath = drifted.items.associateBy { it.normalizedPath }
            assertEquals(DeploymentDriftKind.MODIFIED, byPath.getValue("a.txt").kind)
            assertEquals(DeploymentDriftKind.MISSING, byPath.getValue("stable.txt").kind)
            assertFalse(byPath.containsKey("unrecorded.txt"))
            assertTrue(drifted.toSummary().contains("Drifted files: 2"))
        }
    }

    private fun withServiceFixture(name: String, block: (Fixture) -> Unit) {
        val root = Files.createTempDirectory("ml2-deploy-recovery-$name").toFile()
        try {
            val stateDir = File(root, "state").apply { mkdirs() }
            val deployRoot = File(root, "deploy").apply { mkdirs() }
            var winners: Pair<List<FileRecord>, List<FileRecord>> = emptyList<FileRecord>() to emptyList()
            val service = DeploymentService(
                appFilesDir = File(root, "files").apply { mkdirs() },
                tempDir = File(root, "temp").apply { mkdirs() },
                stateFile = File(stateDir, "mods.json"),
                deploymentManifestFile = File(stateDir, "deployment_manifest.json"),
                deployRootDir = deployRoot,
                gameConfigFile = File(stateDir, "game_config.json"),
                currentDataWinningRecords = { winners.first },
                currentRootWinningRecords = { winners.second },
                currentWinningRecords = { winners }
            )
            val fixture = Fixture(root, stateDir, deployRoot, service) { winners }
            fixture.winnersProvider = { winners }
            fixture.winnersSetter = { winners = it }
            block(fixture)
        } finally {
            root.deleteRecursively()
        }
    }

    private class Fixture(
        val root: File,
        val stateDir: File,
        val deployRoot: File,
        val service: DeploymentService,
        private val winnersGetter: () -> Pair<List<FileRecord>, List<FileRecord>>
    ) {
        var winnersProvider: () -> Pair<List<FileRecord>, List<FileRecord>> = winnersGetter
        var winnersSetter: (Pair<List<FileRecord>, List<FileRecord>>) -> Unit = {}
        var winners: Pair<List<FileRecord>, List<FileRecord>>
            get() = winnersProvider()
            set(value) = winnersSetter(value)

        fun source(name: String, content: String): File =
            File(root, "source/$name").apply {
                parentFile!!.mkdirs()
                writeText(content)
            }

        fun dataFile(path: String): File = File(deployRoot, path)
    }

    private fun fileRecord(
        normalizedPath: String,
        source: File,
        hash: String = "a".repeat(64)
    ) = FileRecord(
        normalizedPath = normalizedPath,
        winningModId = "mod-1",
        winningModName = "Mod One",
        sourceFilePath = source.absolutePath,
        hash = hash,
        deployPath = normalizedPath
    )

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
