package com.modloader.ui.workflow

import com.modloader.engine.deploy.DeploymentCancelledException
import com.modloader.engine.deploy.DeploymentDriftItem
import com.modloader.engine.deploy.DeploymentDriftKind
import com.modloader.engine.deploy.DeploymentDriftReport
import com.modloader.engine.deploy.DeploymentResult
import com.modloader.engine.deploy.ScopedDeploymentResult
import com.modloader.engine.deploy.plan.DeploymentPlan
import com.modloader.engine.deploy.plan.DeploymentPlanScope
import com.modloader.engine.deploy.plan.DeploymentPreflightException
import com.modloader.engine.deploy.plan.DeploymentPreflightIssue
import com.modloader.engine.deploy.plan.DeploymentPreflightResult
import com.modloader.engine.deploy.plan.DeploymentPreflightSeverity
import com.modloader.engine.deploy.plan.ScopedDeploymentPlan
import com.modloader.engine.model.GameDeploymentConfig
import java.io.File
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeploymentExecutionWorkflowTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun admissionRejectsDuplicateDeployProfileAndTargetWorkBeforeFilesystemCallbacks() {
        val directory = temporaryFolder.newFolder()
        val scheduled = mutableListOf<() -> Unit>()
        val runner = ActivityThreadRunner({ true }, { it() }, scheduled::add)
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            beforeDeploy = { File(directory, "deploy").writeText("writer") }
        )
        // Busy publication is deliberately absent, as when UI posting is delayed.
        val harness = Harness(engine)
        val schedule: (() -> Unit) -> Unit = { runner.runExclusiveInBackground(it) }
        val deployment = DeploymentActionWorkflowController(
            runInBackground = schedule,
            runDeploy = harness.workflow::deploy,
            runForceFullRedeploy = harness.workflow::forceFullRedeploy,
            runRestoreGameFolder = harness.workflow::restoreGameFolder,
            runPreviewDeploy = harness.workflow::previewDeploy,
            buildDeploymentPlan = {}
        )
        val changeProfile = { File(directory, "profile").writeText("changed") }
        val profiles = ProfileWorkflowController(schedule, { changeProfile }, { changeProfile },
            { changeProfile() }, { changeProfile() }, changeProfile)
        val changeTarget: (String) -> Unit = { File(directory, "target").writeText(it) }
        val folders = FolderPickerWorkflowController(schedule, changeTarget, changeTarget,
            changeTarget, changeTarget, changeTarget, {})

        deployment.deploy()
        deployment.deploy()
        deployment.forceFullRedeploy()
        deployment.restoreGameFolder()
        profiles.switchProfile("profile-b")
        folders.handlePickedFolder(FolderPickMode.ActiveDataFolder, "/other-target")

        assertEquals(1, scheduled.size)
        assertTrue(directory.listFiles()!!.isEmpty())
        scheduled.removeAt(0)()
        assertEquals(listOf("deploy"), directory.list()!!.toList())
        assertEquals(null, engine.fullRedeployedGameId)
        assertEquals(1, harness.saveProfileCount)
        assertFalse(runner.isOperationAdmitted)

        profiles.switchProfile("profile-b")
        scheduled.removeAt(0)()
        assertTrue(File(directory, "profile").isFile)
    }

    @Test
    fun deploySavesConfigurationLogsResultsAndFinishes() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            rootRecordCount = 2,
            validPaths = setOf("/data", "/root"),
            deployResult = scopedResult()
        )
        val harness = Harness(engine = engine)

        harness.workflow.deploy()

        assertEquals(1, harness.saveProfileCount)
        assertEquals(1, harness.saveConfigCount)
        assertEquals(listOf("Deploying mods..."), harness.begunOperations)
        assertEquals(listOf("Deploy succeeded (Direct Path)."), harness.finishedOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals(1, harness.refreshCount)
        assertEquals("skyrim_le", engine.deployedGameId)
        assertEquals(1, engine.syncPluginsCount)
        assertTrue(harness.logs.contains("Selected game: skyrim_le"))
        assertTrue(harness.logs.contains("Root-scope deployable file count: 2"))
        assertTrue(harness.logs.contains("Deploy mode: Direct Path"))
        assertTrue(harness.logs.contains("Data deploy target: /data"))
        assertTrue(harness.logs.contains("Game root deploy target: /root"))
        assertTrue(harness.logs.contains("Data deploy result:"))
        assertTrue(harness.logs.contains("Game root deploy result:"))
        assertTrue(harness.logs.contains("Combined deploy result:"))
        assertTrue(harness.logs.contains("----- Last Deploy Journal -----"))
        assertTrue(harness.logs.contains("journal line one"))
        assertTrue(harness.logs.contains("RESULT: PASS"))
        assertEquals("----- Deploy Workflow End -----", harness.logs.last())
    }

    @Test
    fun deployWarnsWhenRootFilesExistWithoutRootTarget() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(
                targetDataPath = "/invalid/data",
                targetRootPath = ""
            ),
            rootRecordCount = 3,
            validPaths = emptySet(),
            deployResult = scopedResult()
        )
        val harness = Harness(engine = engine)

        harness.workflow.deploy()

        assertTrue(
            harness.logs.contains(
                "WARNING: Root-scope files were detected, but no game root folder is selected. " +
                    "Pick the game root folder to deploy files like SKSE/NVSE loaders, DLLs, ENB files, or other root-level files."
            )
        )
        assertTrue(harness.logs.contains("Deploy mode: Simulated"))
        assertTrue(harness.logs.contains("Data deploy target: /simulated/profile/skyrim_le/Data"))
        assertTrue(harness.logs.contains("Game root deploy target: Simulated game root"))
    }

    @Test
    fun deployReportsPreflightFailureAndRefreshes() {
        val preflightException = preflightException()
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            deployThrowable = preflightException
        )
        val harness = Harness(engine = engine)

        harness.workflow.deploy()

        assertTrue(harness.finishedOperations.isEmpty())
        assertEquals("Deploy blocked by readiness check.", harness.failedOperations.single().first)
        assertEquals(preflightException, harness.failedOperations.single().second)
        assertEquals("Deploy blocked by preflight check.", harness.errors.single().first)
        assertTrue(harness.logs.contains("----- Deploy Readiness Check Failed -----"))
        assertTrue(harness.logs.contains("No files were changed."))
        assertTrue(harness.logs.contains("RESULT: FAIL"))
        assertEquals(1, harness.refreshCount)
        assertEquals("----- Deploy Workflow End -----", harness.logs.last())
    }

    @Test
    fun deployReportsUnavailableEngineAsFailure() {
        val harness = Harness(engine = null)

        harness.workflow.deploy()

        assertEquals(1, harness.saveProfileCount)
        assertEquals(1, harness.saveConfigCount)
        assertEquals(listOf("Deploying mods..."), harness.begunOperations)
        assertTrue(harness.finishedOperations.isEmpty())
        assertEquals(
            "Deploy failed: Could not create engine for active profile.",
            harness.failedOperations.single().first
        )
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("----- Deploy Workflow End -----"))
    }

    @Test
    fun previewDeployShowsPlanWithoutChangingFiles() {
        val engine = FakeDeploymentExecutionEngine(config = config())
        val harness = Harness(engine = engine)

        harness.workflow.previewDeploy()

        assertTrue(harness.begunOperations.isEmpty())
        assertTrue(harness.finishedOperations.isEmpty())
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals(0, harness.saveProfileCount)
        assertEquals(0, harness.saveConfigCount)
        assertEquals(0, harness.refreshCount)
        assertTrue(harness.previewText.contains("Deploy Preview"))
        assertTrue(harness.previewText.contains("No files will be changed."))
        assertTrue(harness.previewText.contains("Data"))
        assertTrue(harness.previewText.contains("Game Root"))
    }

    @Test
    fun previewDeployReportsUnavailableEngineWithoutOpeningPreview() {
        val harness = Harness(engine = null)

        harness.workflow.previewDeploy()

        assertTrue(harness.previewText.isBlank())
        assertEquals(1, harness.errors.size)
        assertTrue(harness.errors.single().first.contains("Deploy preview failed"))
    }

    @Test
    fun restoreGameFolderLogsResultsSyncsPluginsAndFinishes() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            restoreResult = scopedResult()
        )
        val harness = Harness(engine = engine)

        harness.workflow.restoreGameFolder()

        assertEquals(1, harness.saveProfileCount)
        assertEquals(1, harness.saveConfigCount)
        assertEquals(listOf("Restoring game folder..."), harness.begunOperations)
        assertEquals(listOf("Game folder restored."), harness.finishedOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals("skyrim_le", engine.restoredGameId)
        assertEquals(1, engine.syncPluginsCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("----- Restore Game Folder Start -----"))
        assertTrue(harness.logs.contains("Data restore result:"))
        assertTrue(harness.logs.contains("Game Root restore result:"))
        assertTrue(harness.logs.contains("Combined restore result:"))
        assertTrue(harness.logs.contains("Mod list left unchanged; mods stay enabled and undeployed."))
        assertTrue(harness.logs.contains("RESULT: PASS"))
        assertEquals("----- Restore Game Folder End -----", harness.logs.last())
    }

    @Test
    fun restoreGameFolderReportsUnavailableEngineAsFailure() {
        val harness = Harness(engine = null)

        harness.workflow.restoreGameFolder()

        assertTrue(harness.finishedOperations.isEmpty())
        assertEquals(
            "Restore failed: Could not create engine for active profile.",
            harness.failedOperations.single().first
        )
        assertEquals(1, harness.errors.size)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("RESULT: FAIL"))
        assertEquals("----- Restore Game Folder End -----", harness.logs.last())
    }

    @Test
    fun forceFullRedeployLogsPlanSyncsPluginsAndFinishes() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            fullRedeployResult = scopedResult(),
            fullRedeployPlanSummary = "plan line one\nplan line two"
        )
        val harness = Harness(engine = engine)

        harness.workflow.forceFullRedeploy()

        assertEquals(1, harness.saveProfileCount)
        assertEquals(1, harness.saveConfigCount)
        assertEquals(listOf("Force full redeploy..."), harness.begunOperations)
        assertEquals(listOf("Full redeploy succeeded."), harness.finishedOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals("skyrim_le", engine.fullRedeployedGameId)
        assertEquals(1, engine.syncPluginsCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("----- Force Full Redeploy Start -----"))
        assertTrue(harness.logs.contains("----- Full Redeploy Plan Before Execution -----"))
        assertTrue(harness.logs.contains("plan line one"))
        assertTrue(harness.logs.contains("plan line two"))
        assertTrue(harness.logs.contains("Data full redeploy result:"))
        assertTrue(harness.logs.contains("Game Root full redeploy result:"))
        assertTrue(harness.logs.contains("Combined full redeploy result:"))
        assertTrue(harness.logs.contains("RESULT: PASS"))
        assertEquals("----- Force Full Redeploy End -----", harness.logs.last())
    }

    @Test
    fun forceFullRedeployReportsUnavailableEngineAsFailure() {
        val harness = Harness(engine = null)

        harness.workflow.forceFullRedeploy()

        assertTrue(harness.finishedOperations.isEmpty())
        assertEquals(1, harness.failedOperations.size)
        assertEquals(
            "Full redeploy failed: Could not create engine for active profile.",
            harness.failedOperations.single().first
        )
        assertEquals(1, harness.errors.size)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("RESULT: FAIL"))
        assertEquals("----- Force Full Redeploy End -----", harness.logs.last())
    }

    @Test
    fun forceFullRedeployReportsPreflightFailureWithoutSyncingPlugins() {
        val preflightException = preflightException()
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            fullRedeployThrowable = preflightException
        )
        val harness = Harness(engine = engine)

        harness.workflow.forceFullRedeploy()

        assertEquals(0, engine.syncPluginsCount)
        assertEquals(
            "Full redeploy blocked by readiness check.",
            harness.failedOperations.single().first
        )
        assertEquals("Full redeploy blocked by preflight check.", harness.errors.single().first)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("No files were changed."))
        assertEquals("----- Force Full Redeploy End -----", harness.logs.last())
    }

    @Test
    fun requestsAreIgnoredWhileAnotherOperationIsRunning() {
        val engine = FakeDeploymentExecutionEngine(config = config())
        val harness = Harness(
            engine = engine,
            operationInProgress = true
        )

        harness.workflow.deploy()
        harness.workflow.forceFullRedeploy()
        harness.workflow.restoreGameFolder()
        harness.workflow.previewDeploy()

        assertEquals(0, harness.saveProfileCount)
        assertEquals(0, harness.saveConfigCount)
        assertTrue(harness.begunOperations.isEmpty())
        assertEquals(0, harness.refreshCount)
        assertEquals(null, engine.deployedGameId)
        assertEquals(null, engine.fullRedeployedGameId)
        assertEquals(
            listOf(
                "Ignoring deploy request: operation already in progress.",
                "Ignoring full redeploy request: operation already in progress.",
                "Ignoring restore request: operation already in progress.",
                "Ignoring preview request: operation already in progress."
            ),
            harness.logs
        )
    }

    @Test
    fun deployAndFullRedeployHaveDistinctTypedAttemptsAndOneTerminalOutcomeEach() {
        val harness = Harness(FakeDeploymentExecutionEngine(config = config()))
        harness.workflow.deploy()
        harness.workflow.forceFullRedeploy()
        harness.workflow.restoreGameFolder()
        val records = harness.attempts.attempts.map { it.snapshot() }
        assertEquals(
            listOf(OperationKind.DEPLOYMENT, OperationKind.FULL_REDEPLOY, OperationKind.RESTORE_GAME_FOLDER),
            records.map { it.kind }
        )
        assertEquals(3, records.map { it.id }.distinct().size)
        assertTrue(records.all { it.outcome == OperationOutcome.SUCCEEDED && it.phase == OperationPhase.EXECUTING })
        assertEquals(3, harness.attempts.records.count { it.outcome != null })
    }

    @Test
    fun retryDeployRunsThroughProgressAndRecoveryLogging() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            retryResult = scopedResult()
        )
        val harness = Harness(engine = engine)

        harness.workflow.retryDeploy()

        assertEquals("skyrim_le", engine.retriedGameId)
        assertEquals(listOf("Retrying deploy..."), harness.begunOperations)
        assertEquals(listOf("Retry deploy succeeded."), harness.finishedOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals(1, engine.syncPluginsCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("----- Safe Retry Deploy Start -----"))
        assertTrue(harness.logs.contains("Combined retry result:"))
        assertTrue(harness.logs.contains("RESULT: PASS"))
        assertEquals("----- Safe Retry Deploy End -----", harness.logs.last())
    }

    @Test
    fun undoLastDeploymentLogsRestoredState() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            undoResult = scopedResult()
        )
        val harness = Harness(engine = engine)

        harness.workflow.undoLastDeployment()

        assertEquals("skyrim_le", engine.undoneGameId)
        assertEquals(listOf("Undoing last deployment..."), harness.begunOperations)
        assertEquals(listOf("Last deployment undone."), harness.finishedOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertEquals(1, engine.syncPluginsCount)
        assertTrue(harness.logs.contains("----- Undo Last Deployment Start -----"))
        assertTrue(harness.logs.contains("Combined undo result:"))
        assertEquals("----- Undo Last Deployment End -----", harness.logs.last())
    }

    @Test
    fun checkExternalDriftShowsReadOnlyReport() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            driftReport = DeploymentDriftReport(
                gameId = "skyrim_le",
                checkedAtEpochMillis = 123L,
                checkedCount = 1,
                items = listOf(
                    DeploymentDriftItem(
                        targetLabel = "Data",
                        normalizedPath = "a.txt",
                        deployPath = "a.txt",
                        kind = DeploymentDriftKind.MODIFIED,
                        expectedHash = "a".repeat(64),
                        actualHash = "b".repeat(64),
                        message = "changed"
                    )
                )
            )
        )
        val harness = Harness(engine = engine)

        harness.workflow.checkExternalDrift()

        assertEquals(listOf("Checking deployed files for drift..."), harness.simpleBegun)
        assertTrue(harness.simpleFinished.single().contains("1 changed file"))
        assertTrue(harness.driftText.contains("Drifted files: 1"))
        assertTrue(harness.logs.contains("----- External Drift Check -----"))
        assertTrue(harness.logs.any { it.contains("[MODIFIED] Data: a.txt") })
    }

    @Test
    fun cancelledDeployMarksAttemptCancelledAndKeepsProgressClean() {
        val engine = FakeDeploymentExecutionEngine(
            config = config(),
            deployThrowable = DeploymentCancelledException(1, 3)
        )
        val harness = Harness(engine = engine)

        harness.workflow.deploy()

        assertEquals(listOf("Deploy cancelled."), harness.cancelledOperations)
        assertTrue(harness.failedOperations.isEmpty())
        assertTrue(harness.logs.contains("Deploy cancelled after 1 of 3 operations."))
        assertTrue(harness.logs.contains("RESULT: CANCELLED"))
    }

    private class Harness(
        private val engine: DeploymentExecutionEngine?,
        private val operationInProgress: Boolean = false
    ) {
        var saveProfileCount = 0
        var saveConfigCount = 0
        var refreshCount = 0
        val attempts = RecordingOperationAttempts()
        val begunOperations = attempts.beginMessages
        val finishedOperations = attempts.finishMessages
        val failedOperations = attempts.failures
        val cancelledOperations = attempts.cancelMessages
        val logs = mutableListOf<String>()
        val errors = mutableListOf<Pair<String, Throwable?>>()
        val simpleBegun = mutableListOf<String>()
        val simpleFinished = mutableListOf<String>()
        val progressUpdates = mutableListOf<String>()
        var driftText = ""
        var previewText = ""

        val workflow = DeploymentExecutionWorkflow(
            isOperationInProgress = { operationInProgress },
            selectedGameIdProvider = { "skyrim_le" },
            simulatedDataTargetPathProvider = { "/simulated/profile/skyrim_le/Data" },
            saveActiveProfile = { saveProfileCount++ },
            saveSelectedGameConfig = { saveConfigCount++ },
            createEngine = { engine },
            beginOperation = attempts::startRecorded,
            appendLog = { logs += it },
            appendError = { message, throwable ->
                errors += message to throwable
            },
            refreshDashboard = { refreshCount++ },
            showDeployPreview = { previewText = it },
            updateDeploymentProgress = { progressUpdates += it },
            showDeploymentDrift = { driftText = it },
            beginSimpleOperation = { simpleBegun += it },
            finishSimpleOperation = { simpleFinished += it }
        )
    }

    private class FakeDeploymentExecutionEngine(
        private val config: GameDeploymentConfig?,
        private val rootRecordCount: Int = 0,
        private val validPaths: Set<String> = emptySet(),
        private val deployResult: ScopedDeploymentResult = scopedResult(),
        private val restoreResult: ScopedDeploymentResult = scopedResult(),
        private val fullRedeployResult: ScopedDeploymentResult = scopedResult(),
        private val deployThrowable: Throwable? = null,
        private val restoreThrowable: Throwable? = null,
        private val fullRedeployThrowable: Throwable? = null,
        private val fullRedeployPlanSummary: String = "plan summary",
        private val journalSummary: String = "journal line one\njournal line two",
        private val retryResult: ScopedDeploymentResult = scopedResult(),
        private val undoResult: ScopedDeploymentResult = scopedResult(),
        private val retryThrowable: Throwable? = null,
        private val undoThrowable: Throwable? = null,
        private val driftReport: DeploymentDriftReport =
            DeploymentDriftReport("skyrim_le", 0L, 0, emptyList()),
        private val beforeDeploy: () -> Unit = {}
    ) : DeploymentExecutionEngine {
        var deployedGameId: String? = null
        var retriedGameId: String? = null
        var undoneGameId: String? = null
        var restoredGameId: String? = null
        var fullRedeployedGameId: String? = null
        var syncPluginsCount = 0

        override fun getGameDeploymentConfig(gameId: String): GameDeploymentConfig? {
            return config
        }

        override fun getDeploymentTargetDebugSummary(gameId: String): String {
            return "target summary for $gameId"
        }

        override fun getCurrentRootWinningRecordCount(): Int {
            return rootRecordCount
        }

        override fun validateTargetDataPath(path: String): Boolean {
            return path in validPaths
        }

        override fun deployForGame(gameId: String): ScopedDeploymentResult {
            beforeDeploy()
            deployThrowable?.let { throw it }
            deployedGameId = gameId
            return deployResult
        }

        override fun buildDeploymentPlanForGame(gameId: String): ScopedDeploymentPlan {
            return ScopedDeploymentPlan(
                dataPlan = DeploymentPlan(DeploymentPlanScope.DATA, emptyList()),
                rootPlan = DeploymentPlan(DeploymentPlanScope.GAME_ROOT, emptyList())
            )
        }

        override fun restoreGameFolderForGame(gameId: String): ScopedDeploymentResult {
            restoreThrowable?.let { throw it }
            restoredGameId = gameId
            return restoreResult
        }

        override fun forceFullRedeployForGame(gameId: String): ScopedDeploymentResult {
            fullRedeployThrowable?.let { throw it }
            fullRedeployedGameId = gameId
            return fullRedeployResult
        }

        override fun buildFullRedeployPlanDebugSummary(gameId: String): String {
            return fullRedeployPlanSummary
        }

        override fun getDeploymentJournalDebugSummary(gameId: String): String {
            return journalSummary
        }

        override fun retryDeployForGame(
            gameId: String,
            cancellation: () -> Boolean,
            onProgress: (com.modloader.engine.deploy.DeploymentProgress) -> Unit
        ): ScopedDeploymentResult {
            retryThrowable?.let { throw it }
            retriedGameId = gameId
            onProgress(com.modloader.engine.deploy.DeploymentProgress("Retrying", 1, 2, "a.txt"))
            return retryResult
        }

        override fun undoLastDeploymentForGame(
            gameId: String,
            cancellation: () -> Boolean,
            onProgress: (com.modloader.engine.deploy.DeploymentProgress) -> Unit
        ): ScopedDeploymentResult {
            undoThrowable?.let { throw it }
            undoneGameId = gameId
            return undoResult
        }

        override fun detectExternalDriftForGame(gameId: String): DeploymentDriftReport = driftReport

        override fun syncPlugins() {
            syncPluginsCount++
        }
    }

    companion object {
        private fun config(
            targetDataPath: String = "/data",
            targetRootPath: String = "/root"
        ): GameDeploymentConfig {
            return GameDeploymentConfig(
                gameId = "skyrim_le",
                displayName = "Skyrim Legendary Edition",
                targetDataPath = targetDataPath,
                realDeployEnabled = true,
                targetRootPath = targetRootPath
            )
        }

        private fun scopedResult(): ScopedDeploymentResult {
            return ScopedDeploymentResult(
                dataResult = DeploymentResult(
                    addCount = 2,
                    removeCount = 1,
                    updateCount = 3,
                    finalRecordCount = 9,
                    backupCount = 1,
                    restoreCount = 2,
                    protectedConflictCount = 3
                ),
                rootResult = DeploymentResult(
                    addCount = 4,
                    removeCount = 2,
                    updateCount = 1,
                    finalRecordCount = 7,
                    backupCount = 2,
                    restoreCount = 1,
                    protectedConflictCount = 1
                )
            )
        }

        private fun preflightException(): DeploymentPreflightException {
            return DeploymentPreflightException(
                DeploymentPreflightResult(
                    issues = listOf(
                        DeploymentPreflightIssue(
                            severity = DeploymentPreflightSeverity.ERROR,
                            title = "Data target is not selected.",
                            details = "Pick the game's Data folder before real deploy."
                        )
                    )
                )
            )
        }
    }
}
