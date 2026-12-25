package com.modloader.ui.workflow

import com.modloader.engine.ModEngine
import com.modloader.engine.deploy.DeploymentCancellationController
import com.modloader.engine.deploy.DeploymentCancelledException
import com.modloader.engine.deploy.DeploymentDriftReport
import com.modloader.engine.deploy.DeploymentProgress
import com.modloader.engine.deploy.ScopedDeploymentResult
import com.modloader.engine.deploy.plan.DeploymentPreflightException
import com.modloader.engine.deploy.plan.ScopedDeploymentPlan
import com.modloader.engine.model.GameDeploymentConfig

internal interface DeploymentExecutionEngine {
    fun getGameDeploymentConfig(gameId: String): GameDeploymentConfig?
    fun getDeploymentTargetDebugSummary(gameId: String): String
    fun getCurrentRootWinningRecordCount(): Int
    fun validateTargetDataPath(path: String): Boolean
    fun deployForGame(gameId: String): ScopedDeploymentResult
    fun buildDeploymentPlanForGame(gameId: String): ScopedDeploymentPlan
    fun restoreGameFolderForGame(gameId: String): ScopedDeploymentResult
    fun forceFullRedeployForGame(gameId: String): ScopedDeploymentResult
    fun buildFullRedeployPlanDebugSummary(gameId: String): String
    fun getDeploymentJournalDebugSummary(gameId: String): String
    fun deployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = deployForGame(gameId)
    fun retryDeployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = deployForGame(gameId)
    fun undoLastDeploymentForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = deployForGame(gameId)
    fun restoreGameFolderForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = restoreGameFolderForGame(gameId)
    fun forceFullRedeployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = forceFullRedeployForGame(gameId)
    fun detectExternalDriftForGame(gameId: String): DeploymentDriftReport =
        DeploymentDriftReport(gameId, 0L, 0, emptyList())
    fun syncPlugins()
}

internal class DeploymentExecutionEngineAdapter(
    private val engine: ModEngine,
    private val syncPluginsAction: () -> Unit
) : DeploymentExecutionEngine {
    override fun getGameDeploymentConfig(gameId: String): GameDeploymentConfig? {
        return engine.getGameDeploymentConfig(gameId)
    }

    override fun getDeploymentTargetDebugSummary(gameId: String): String {
        return engine.getDeploymentTargetDebugSummary(gameId)
    }

    override fun getCurrentRootWinningRecordCount(): Int {
        return engine.getCurrentRootWinningRecords().size
    }

    override fun validateTargetDataPath(path: String): Boolean {
        return engine.validateTargetDataPath(path)
    }

    override fun deployForGame(gameId: String): ScopedDeploymentResult {
        return engine.deployForGame(gameId)
    }

    override fun deployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = engine.deployForGame(gameId, cancellation, onProgress)

    override fun retryDeployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = engine.retryDeployForGame(gameId, cancellation, onProgress)

    override fun undoLastDeploymentForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = engine.undoLastDeploymentForGame(gameId, cancellation, onProgress)

    override fun buildDeploymentPlanForGame(gameId: String): ScopedDeploymentPlan =
        engine.buildDeploymentPlanForGame(gameId)

    override fun restoreGameFolderForGame(gameId: String): ScopedDeploymentResult {
        return engine.restoreGameFolderForGame(gameId)
    }

    override fun restoreGameFolderForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = engine.restoreGameFolderForGame(gameId, cancellation, onProgress)

    override fun forceFullRedeployForGame(gameId: String): ScopedDeploymentResult {
        return engine.forceFullRedeployForGame(gameId)
    }

    override fun forceFullRedeployForGame(
        gameId: String,
        cancellation: () -> Boolean,
        onProgress: (DeploymentProgress) -> Unit
    ): ScopedDeploymentResult = engine.forceFullRedeployForGame(gameId, cancellation, onProgress)

    override fun detectExternalDriftForGame(gameId: String): DeploymentDriftReport =
        engine.detectExternalDriftForGame(gameId)

    override fun buildFullRedeployPlanDebugSummary(gameId: String): String {
        return engine.buildFullRedeployPlanDebugSummary(gameId)
    }

    override fun getDeploymentJournalDebugSummary(gameId: String): String {
        return engine.getDeploymentJournalDebugSummary(gameId)
    }

    override fun syncPlugins() {
        syncPluginsAction.invoke()
    }
}

internal class DeploymentExecutionWorkflow(
    private val isOperationInProgress: () -> Boolean,
    private val selectedGameIdProvider: () -> String,
    private val simulatedDataTargetPathProvider: () -> String,
    private val saveActiveProfile: () -> Unit,
    private val saveSelectedGameConfig: () -> Unit,
    private val createEngine: () -> DeploymentExecutionEngine?,
    private val beginOperation: (OperationKind, String) -> OperationAttempt,
    private val appendLog: (String) -> Unit,
    private val appendError: (String, Throwable?) -> Unit,
    private val refreshDashboard: () -> Unit,
    private val markDeployed: () -> Unit = {},
    private val showToast: (String) -> Unit = {},
    private val showDeployPreview: (String) -> Unit = {},
    private val onDeployPreviewFinished: () -> Unit = {},
    private val updateDeploymentProgress: (String) -> Unit = {},
    private val updateDeploymentProgressDetail: (String) -> Unit = {},
    private val updateDeploymentCanCancel: (Boolean) -> Unit = {},
    private val showDeploymentDrift: (String) -> Unit = {},
    private val beginSimpleOperation: (String) -> Unit = {},
    private val finishSimpleOperation: (String) -> Unit = {}
) {
    private val activeCancellation =
        java.util.concurrent.atomic.AtomicReference<DeploymentCancellationController?>(null)

    /** Requests cancellation at the next safe per-file boundary. */
    fun cancelActiveDeployment() {
        activeCancellation.get()?.cancel()
    }

    private fun beginDeployControl(): Pair<DeploymentCancellationController, (DeploymentProgress) -> Unit> {
        val controller = DeploymentCancellationController()
        activeCancellation.set(controller)
        updateDeploymentCanCancel(true)
        return controller to { progress ->
            updateDeploymentProgress(progress.toTitleText())
            updateDeploymentProgressDetail(progress.currentPath.orEmpty())
        }
    }

    private fun endDeployControl() {
        activeCancellation.set(null)
        updateDeploymentCanCancel(false)
        updateDeploymentProgress("")
        updateDeploymentProgressDetail("")
    }

    fun deploy() {
        runDeploy(standalone = true)
    }

    /**
     * Runs the deploy path without claiming its own recorded operation, for a
     * caller that already owns one (for example delete-then-deploy). The caller's
     * operation remains the single busy indicator.
     */
    fun deployUnderCallerOperation() {
        runDeploy(standalone = false)
    }

    private fun runDeploy(standalone: Boolean) {
        if (standalone && isOperationInProgress()) {
            appendLog("Ignoring deploy request: operation already in progress.")
            return
        }

        val operation = if (standalone) {
            beginOperation(OperationKind.DEPLOYMENT, "Deploying mods...")
        } else {
            null
        }

        try {
            saveActiveProfile()
            saveSelectedGameConfig()

            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()
            val config = engine.getGameDeploymentConfig(gameId)

            appendLog("Selected game: $gameId")
            appendLog("Active config: $config")
            appendLog(engine.getDeploymentTargetDebugSummary(gameId))

            val rootRecordCount = engine.getCurrentRootWinningRecordCount()
            val rootTargetSelected =
                config != null &&
                    config.realDeployEnabled &&
                    !config.rootPathReselectionRequired &&
                    engine.validateTargetDataPath(config.targetRootPath)

            if (rootRecordCount > 0) {
                appendLog("Root-scope deployable file count: $rootRecordCount")
            }

            if (rootRecordCount > 0 && config?.realDeployEnabled == true && !rootTargetSelected) {
                appendLog(
                    "WARNING: Root-scope files were detected, but no game root folder is selected. " +
                        "Pick the game root folder to deploy files like SKSE/NVSE loaders, DLLs, ENB files, or other root-level files."
                )
            }

            val (control, onProgress) = beginDeployControl()
            val result = try {
                engine.deployForGame(gameId, control::isCancelled, onProgress)
            } finally {
                endDeployControl()
            }

            val usingDirectPath =
                config != null &&
                    config.realDeployEnabled &&
                    !config.dataPathReselectionRequired &&
                    engine.validateTargetDataPath(config.targetDataPath)

            val effectiveMode = if (usingDirectPath) "Direct Path" else "Simulated"
            val effectiveTarget = config
                ?.targetDataPath
                ?.takeIf { usingDirectPath }
                ?: simulatedDataTargetPathProvider()

            appendLog("Deploy mode: $effectiveMode")
            appendLog("Data deploy target: $effectiveTarget")

            val rootTarget = if (
                config != null &&
                config.realDeployEnabled &&
                !config.rootPathReselectionRequired &&
                engine.validateTargetDataPath(config.targetRootPath)
            ) {
                config.targetRootPath
            } else {
                "Simulated game root"
            }

            appendLog("Game root deploy target: $rootTarget")

            appendDeploymentResultBlock(
                title = "Data deploy result",
                result = result,
                useRootResult = false
            )
            appendDeploymentResultBlock(
                title = "Game root deploy result",
                result = result,
                useRootResult = true
            )

            appendCombinedResult(
                title = "Combined deploy result:",
                result = result
            )

            appendJournal(engine, gameId)
            // Re-scan plugins after deployment so plugins whose source mod was
            // disabled/removed do not linger in the plugin list or port files.
            engine.syncPlugins()
            appendLog("RESULT: PASS")
            operation?.succeed("Deploy succeeded ($effectiveMode).")
            markDeployed()
            showToast("Mods deployed.")
        } catch (e: DeploymentPreflightException) {
            appendPreflightFailure(
                operation = operation,
                heading = "Deploy",
                failureMessage = "Deploy blocked by readiness check.",
                exception = e
            )
            showToast("Deploy blocked by readiness check.")
        } catch (e: DeploymentCancelledException) {
            appendLog("Deploy cancelled after ${e.completedOperations} of ${e.totalOperations} operations.")
            appendLog("RESULT: CANCELLED")
            operation?.cancel("Deploy cancelled.")
            showToast("Deploy cancelled.")
        } catch (e: Exception) {
            appendError("Deploy workflow failed: ${e.message}", e)
            appendLog("RESULT: FAIL")
            operation?.fail("Deploy failed: ${e.message}", e)
            showToast("Deploy failed.")
        }

        refreshDashboard()
        appendLog("----- Deploy Workflow End -----")
    }

    fun previewDeploy() {
        if (isOperationInProgress()) {
            appendLog("Ignoring preview request: operation already in progress.")
            onDeployPreviewFinished()
            return
        }

        try {
            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()
            val plan = engine.buildDeploymentPlanForGame(gameId)
            val text = buildString {
                appendLine("Deploy Preview")
                appendLine("No files will be changed.")
                appendLine()
                appendLine("Data")
                appendLine(plan.dataPlan.toDebugSummary(maxOperations = 100))
                appendLine()
                appendLine("Game Root")
                appendLine(plan.rootPlan.toDebugSummary(maxOperations = 100))
            }
            showDeployPreview(text)
        } catch (e: Exception) {
            appendError("Deploy preview failed: ${e.message}", e)
            showToast("Deploy preview failed.")
        } finally {
            onDeployPreviewFinished()
        }
    }

    fun restoreGameFolder() {
        if (isOperationInProgress()) {
            appendLog("Ignoring restore request: operation already in progress.")
            return
        }

        val operation = beginOperation(OperationKind.RESTORE_GAME_FOLDER, "Restoring game folder...")

        try {
            saveActiveProfile()
            saveSelectedGameConfig()

            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()
            val config = engine.getGameDeploymentConfig(gameId)

            appendLog("----- Restore Game Folder Start -----")
            appendLog("Selected game: $gameId")
            appendLog("Active config: $config")
            appendLog(engine.getDeploymentTargetDebugSummary(gameId))

            val (control, onProgress) = beginDeployControl()
            val result = try {
                engine.restoreGameFolderForGame(gameId, control::isCancelled, onProgress)
            } finally {
                endDeployControl()
            }

            appendDeploymentResultBlock(
                title = "Data restore result",
                result = result,
                useRootResult = false
            )
            appendDeploymentResultBlock(
                title = "Game Root restore result",
                result = result,
                useRootResult = true
            )

            appendCombinedResult(
                title = "Combined restore result:",
                result = result
            )

            appendJournal(engine, gameId)
            engine.syncPlugins()

            appendLog("Mod list left unchanged; mods stay enabled and undeployed.")
            appendLog("RESULT: PASS")
            operation.succeed("Game folder restored.")
            showToast("Game folder restored.")
        } catch (e: DeploymentPreflightException) {
            appendPreflightFailure(
                operation = operation,
                heading = "Restore",
                failureMessage = "Restore blocked by readiness check.",
                exception = e
            )
            showToast("Restore blocked by readiness check.")
        } catch (e: DeploymentCancelledException) {
            appendLog("Restore cancelled after ${e.completedOperations} of ${e.totalOperations} operations.")
            appendLog("RESULT: CANCELLED")
            operation.cancel("Restore cancelled.")
            showToast("Restore cancelled.")
        } catch (e: Exception) {
            appendError("Restore workflow failed: ${e.message}", e)
            appendLog("RESULT: FAIL")
            operation.fail("Restore failed: ${e.message}", e)
            showToast("Restore failed.")
        }

        refreshDashboard()
        appendLog("----- Restore Game Folder End -----")
    }

    fun forceFullRedeploy() {
        if (isOperationInProgress()) {
            appendLog("Ignoring full redeploy request: operation already in progress.")
            return
        }

        val operation = beginOperation(OperationKind.FULL_REDEPLOY, "Force full redeploy...")

        try {
            saveActiveProfile()
            saveSelectedGameConfig()

            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()
            val config = engine.getGameDeploymentConfig(gameId)

            appendLog("----- Force Full Redeploy Start -----")
            appendLog("Selected game: $gameId")
            appendLog("Active config: $config")
            appendLog(engine.getDeploymentTargetDebugSummary(gameId))

            appendLog("----- Full Redeploy Plan Before Execution -----")
            engine.buildFullRedeployPlanDebugSummary(gameId)
                .lineSequence()
                .forEach { line -> appendLog(line) }
            appendLog("----- Full Redeploy Plan Before Execution End -----")

            val (control, onProgress) = beginDeployControl()
            val result = try {
                engine.forceFullRedeployForGame(gameId, control::isCancelled, onProgress)
            } finally {
                endDeployControl()
            }

            appendDeploymentResultBlock(
                title = "Data full redeploy result",
                result = result,
                useRootResult = false
            )
            appendDeploymentResultBlock(
                title = "Game Root full redeploy result",
                result = result,
                useRootResult = true
            )

            appendCombinedResult(
                title = "Combined full redeploy result:",
                result = result
            )

            appendJournal(engine, gameId)
            engine.syncPlugins()

            appendLog("RESULT: PASS")
            operation.succeed("Full redeploy succeeded.")
            markDeployed()
            showToast("Full redeploy complete.")
        } catch (e: DeploymentPreflightException) {
            appendPreflightFailure(
                operation = operation,
                heading = "Full redeploy",
                failureMessage = "Full redeploy blocked by readiness check.",
                exception = e
            )
            showToast("Full redeploy blocked by readiness check.")
        } catch (e: DeploymentCancelledException) {
            appendLog("Full redeploy cancelled after ${e.completedOperations} of ${e.totalOperations} operations.")
            appendLog("RESULT: CANCELLED")
            operation.cancel("Full redeploy cancelled.")
            showToast("Full redeploy cancelled.")
        } catch (e: Exception) {
            appendError("Full redeploy failed: ${e.message}", e)
            appendLog("RESULT: FAIL")
            operation.fail("Full redeploy failed: ${e.message}", e)
            showToast("Full redeploy failed.")
        }

        refreshDashboard()
        appendLog("----- Force Full Redeploy End -----")
    }

    fun retryDeploy() {
        if (isOperationInProgress()) {
            appendLog("Ignoring retry deploy request: operation already in progress.")
            return
        }

        val operation = beginOperation(OperationKind.DEPLOYMENT, "Retrying deploy...")

        try {
            saveActiveProfile()
            saveSelectedGameConfig()

            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()

            appendLog("----- Safe Retry Deploy Start -----")
            appendLog("Selected game: $gameId")
            appendLog(engine.getDeploymentTargetDebugSummary(gameId))

            val (control, onProgress) = beginDeployControl()
            val result = try {
                engine.retryDeployForGame(gameId, control::isCancelled, onProgress)
            } finally {
                endDeployControl()
            }

            appendDeploymentResultBlock("Data retry result", result, useRootResult = false)
            appendDeploymentResultBlock("Game Root retry result", result, useRootResult = true)
            appendCombinedResult("Combined retry result:", result)
            appendJournal(engine, gameId)
            engine.syncPlugins()

            appendLog("Previous failed journal archived; winning files rewritten.")
            appendLog("RESULT: PASS")
            operation.succeed("Retry deploy succeeded.")
            markDeployed()
            showToast("Mods deployed (retry).")
        } catch (e: DeploymentPreflightException) {
            appendPreflightFailure(
                operation = operation,
                heading = "Retry deploy",
                failureMessage = "Retry deploy blocked by readiness check.",
                exception = e
            )
            showToast("Retry deploy blocked by readiness check.")
        } catch (e: DeploymentCancelledException) {
            appendLog("Retry deploy cancelled after ${e.completedOperations} of ${e.totalOperations} operations.")
            appendLog("RESULT: CANCELLED")
            operation.cancel("Retry deploy cancelled.")
            showToast("Retry deploy cancelled.")
        } catch (e: Exception) {
            appendError("Retry deploy failed: ${e.message}", e)
            appendLog("RESULT: FAIL")
            operation.fail("Retry deploy failed: ${e.message}", e)
            showToast("Retry deploy failed.")
        }

        refreshDashboard()
        appendLog("----- Safe Retry Deploy End -----")
    }

    fun undoLastDeployment() {
        if (isOperationInProgress()) {
            appendLog("Ignoring undo request: operation already in progress.")
            return
        }

        val operation = beginOperation(OperationKind.DEPLOYMENT, "Undoing last deployment...")

        try {
            saveActiveProfile()
            saveSelectedGameConfig()

            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()

            appendLog("----- Undo Last Deployment Start -----")
            appendLog("Selected game: $gameId")
            appendLog(engine.getDeploymentTargetDebugSummary(gameId))

            val (control, onProgress) = beginDeployControl()
            val result = try {
                engine.undoLastDeploymentForGame(gameId, control::isCancelled, onProgress)
            } finally {
                endDeployControl()
            }

            appendDeploymentResultBlock("Data undo result", result, useRootResult = false)
            appendDeploymentResultBlock("Game Root undo result", result, useRootResult = true)
            appendCombinedResult("Combined undo result:", result)
            appendJournal(engine, gameId)
            engine.syncPlugins()

            appendLog("Previous deployment state restored.")
            appendLog("RESULT: PASS")
            operation.succeed("Last deployment undone.")
            showToast("Last deployment undone.")
        } catch (e: DeploymentPreflightException) {
            appendPreflightFailure(
                operation = operation,
                heading = "Undo deploy",
                failureMessage = "Undo blocked by readiness check.",
                exception = e
            )
            showToast("Undo blocked by readiness check.")
        } catch (e: DeploymentCancelledException) {
            appendLog("Undo cancelled after ${e.completedOperations} of ${e.totalOperations} operations.")
            appendLog("RESULT: CANCELLED")
            operation.cancel("Undo cancelled.")
            showToast("Undo cancelled.")
        } catch (e: Exception) {
            appendError("Undo deploy failed: ${e.message}", e)
            appendLog("RESULT: FAIL")
            operation.fail("Undo deploy failed: ${e.message}", e)
            showToast("Undo deploy failed.")
        }

        refreshDashboard()
        appendLog("----- Undo Last Deployment End -----")
    }

    fun checkExternalDrift() {
        if (isOperationInProgress()) {
            appendLog("Ignoring drift check request: operation already in progress.")
            return
        }

        beginSimpleOperation("Checking deployed files for drift...")
        try {
            val engine = createEngine()
                ?: throw IllegalStateException("Could not create engine for active profile.")
            val gameId = selectedGameIdProvider()
            val report = engine.detectExternalDriftForGame(gameId)
            val text = report.toSummary()

            appendLog("----- External Drift Check -----")
            text.lineSequence().forEach { line -> appendLog(line) }
            appendLog("----- External Drift Check End -----")

            showDeploymentDrift(text)
            finishSimpleOperation(
                if (report.hasDrift) {
                    "External drift check found ${report.driftedCount} changed file(s)."
                } else {
                    "No external drift detected."
                }
            )
            showToast(if (report.hasDrift) "External drift detected." else "No external drift detected.")
        } catch (e: Exception) {
            appendError("Drift check failed: ${e.message}", e)
            finishSimpleOperation("Drift check failed.")
            showToast("Drift check failed.")
        }
    }

    private fun appendDeploymentResultBlock(
        title: String,
        result: ScopedDeploymentResult,
        useRootResult: Boolean = false
    ) {
        val scopedResult = if (useRootResult) result.rootResult else result.dataResult
        OperationLogFormatter.deploymentResultBlockLines(
            title = title,
            result = scopedResult
        ).forEach { line -> appendLog(line) }
    }

    private fun appendCombinedResult(
        title: String,
        result: ScopedDeploymentResult
    ) {
        appendLog(title)
        appendLog("  Adds: ${result.addCount}")
        appendLog("  Removes: ${result.removeCount}")
        appendLog("  Updates: ${result.updateCount}")
        appendLog("  Backups created: ${result.dataResult.backupCount + result.rootResult.backupCount}")
        appendLog("  Backups restored: ${result.dataResult.restoreCount + result.rootResult.restoreCount}")
        appendLog("  Protected conflicts: ${result.dataResult.protectedConflictCount + result.rootResult.protectedConflictCount}")
        appendLog("  Final file count: ${result.finalRecordCount}")
    }

    private fun appendJournal(
        engine: DeploymentExecutionEngine,
        gameId: String
    ) {
        appendLog("----- Last Deploy Journal -----")
        engine.getDeploymentJournalDebugSummary(gameId)
            .lineSequence()
            .forEach { line -> appendLog(line) }
        appendLog("----- Last Deploy Journal End -----")
    }

    private fun appendPreflightFailure(
        operation: OperationAttempt?,
        heading: String,
        failureMessage: String,
        exception: DeploymentPreflightException
    ) {
        appendError("$heading blocked by preflight check.", exception)
        appendLog("----- Deploy Readiness Check Failed -----")
        exception.result.toDebugSummary()
            .lineSequence()
            .forEach { line -> appendLog(line) }
        appendLog("----- Deploy Readiness Check Failed End -----")
        appendLog("No files were changed.")
        appendLog("RESULT: FAIL")
        operation?.fail(failureMessage, exception)
    }
}
