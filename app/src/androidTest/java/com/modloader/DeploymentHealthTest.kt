package com.modloader

import androidx.test.platform.app.InstrumentationRegistry
import com.modloader.engine.ModEngine
import com.modloader.engine.data.DeploymentManifestRepository
import com.modloader.engine.data.ModStateRepository
import com.modloader.engine.deploy.health.*
import com.modloader.engine.deploy.journal.*
import com.modloader.engine.index.*
import com.modloader.engine.integrity.ManagedContentIntegrity
import com.modloader.engine.model.*
import com.modloader.engine.service.DeploymentService
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Disposable fixture state only; never selects, deploys to or repairs an actual game. */
class DeploymentHealthTest {

    @Test fun engineHealthStaysUnverifiedAndRecoveryDrivesAttentionWithoutWrites() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val internal = File.createTempFile("health-fixture-", "", context.cacheDir)
        check(internal.delete() && internal.mkdir())
        val external = File.createTempFile("health-fixture-", "", checkNotNull(context.getExternalFilesDir(null)))
        check(external.delete() && external.mkdir())
        try {
            val state = File(external, "profile").apply { mkdirs() }
            val mods = File(internal, "mods").apply { mkdirs() }
            val root = File(mods, "fixture").apply { mkdirs() }
            val mod = Mod("fixture", "Fixture", root.path, true, 1, ModType.MIXED)
            val paths = listOf("textures/test.dds", "nvse_loader.exe")
            val sourceFiles = paths.map { File(root, it).apply { parentFile!!.mkdirs(); writeText("old") } }
            val hash = ManagedContentIntegrity.digest("old".toByteArray())
            val stateFile = File(state, "installed_mods.json")
            val stateRepo = ModStateRepository(stateFile)
            stateRepo.saveMods(listOf(mod))
            val indexRepo = ModFileIndexRepository(File(state, "mod_file_indexes"))
            indexRepo.save(ModFileIndexSnapshot(1, mod.id, mod.name, mod.installPath, 1,
                sourceFiles.mapIndexed { i, file -> ModFileIndexEntry(paths[i], paths[i], hash, file.length(), file.lastModified()) }))
            val indexFile = indexRepo.getIndexFile(mod)
            val originalIndex = indexFile.readText()
            val configFile = File(state, "game_deployment_configs.json")
            val manifestFile = File(state, "deployment_manifest.json")
            val deploy = File(external, "deploy/Data")
            val targets = DeploymentService(context.filesDir, File(internal, "temp"), stateFile,
                manifestFile, deploy, configFile, { emptyList() }, { emptyList() })
                .captureTargetIntegrityInputs("fallout_nv")
            targets.forEachIndexed { index, target ->
                File(target.root, paths[index]).apply { parentFile!!.mkdirs(); writeText("old") }
                DeploymentManifestRepository(target.evidenceFile).save(listOf(
                    DeploymentRecord(paths[index], mod.id, sourceFiles[index].path, mod.name, hash)))
            }
            val engine = ModEngine(context, File(internal, "temp"), mods, stateFile, manifestFile, deploy,
                configFile, File(state, "plugins.json"), File(state, "plugins.txt"), File(state, "loadorder.txt"),
                File(external, "archives"), File(state, "downloaded_archives.json"))
            fun indexes() = mapOf(mod.id to engine.indexModContent(mod))
            fun health(profile: String = "fixture-profile") =
                engine.buildDeploymentHealth(profile, "fallout_nv", indexes())
            fun snapshot(): Map<String, String> = (internal.walkTopDown() + external.walkTopDown())
                .filter { it.isFile }.associate { it.path to ManagedContentIntegrity.digest(it.readBytes()) }
            val before = snapshot()

            val initial = health()
            assertEquals(DeploymentHealthPhase.UNVERIFIED, initial.phase)
            assertEquals(DeploymentIntegrityFact.UNVERIFIED, initial.integrity.fact)
            assertTrue(DeploymentHealthReason.INTEGRITY_UNVERIFIED in initial.reasons)
            assertEquals(before, snapshot())
            assertEquals(originalIndex, indexFile.readText())

            stateRepo.saveMods(listOf(mod.copy(enabled = false)))
            val pending = health()
            assertEquals(DeploymentHealthPhase.PENDING_CHANGES, pending.phase)
            assertEquals(2, pending.targets.sumOf { it.pendingChanges!! })
            stateRepo.saveMods(listOf(mod))

            val journalRepo = DeploymentJournalRepository(File(state, "deployment_journal_fallout_nv.json"))
            val interrupted = DeploymentJournalRecord(operationId = "health-fixture", gameId = "fallout_nv",
                profileId = state.name, status = DeploymentJournalStatus.STARTED, startedAtEpochMillis = 1,
                completedAtEpochMillis = null, planSummary = DeploymentJournalPlanSummary(0, 0, 0, null, null, true, 0, 0),
                resultSummary = null, failureMessage = null)
            journalRepo.saveStarted(interrupted)
            val unfinished = health()
            assertEquals(DeploymentHealthPhase.RECOVERY_ATTENTION, unfinished.phase)
            assertFalse(unfinished.recoveryCapabilities.reviewAllowed)
            journalRepo.markReviewed(interrupted) // legacy annotation remains unresolved
            val reviewed = health()
            assertEquals(DeploymentHealthPhase.RECOVERY_ATTENTION, reviewed.phase)
            assertEquals(DeploymentRecoveryFact.REVIEWED, reviewed.recovery)
            assertTrue(DeploymentHealthReason.REVIEWED_NOT_REPAIRED in reviewed.reasons)
            assertFalse(reviewed.recoveryCapabilities.reviewAllowed)
            assertEquals(DeploymentIntegrityFact.UNVERIFIED, reviewed.integrity.fact)
            check(File(state, "deployment_journal_fallout_nv.json").delete()) // owned fixture only; not a recovery API
            val fresh = health()
            assertEquals(DeploymentHealthPhase.UNVERIFIED, fresh.phase)
            assertEquals(DeploymentRecoveryFact.NONE, fresh.recovery)

            sourceFiles[0].writeText("new")
            val changed = snapshot()
            assertEquals(DeploymentHealthPhase.UNVERIFIED, health().phase)
            assertEquals(changed, snapshot())
            assertEquals(originalIndex, indexFile.readText())
        } finally {
            check(internal.deleteRecursively())
            check(external.deleteRecursively())
        }
    }
}
