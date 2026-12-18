package com.modloader.ui.workflow

import com.modloader.engine.ModEngine

internal interface DeployRecoveryEngine {
    fun getDeploymentJournalStartupWarning(gameId: String): String?
    fun markDeploymentJournalReviewed(gameId: String): Boolean
}

internal class DeployRecoveryEngineAdapter(
    private val engine: ModEngine
) : DeployRecoveryEngine {
    override fun getDeploymentJournalStartupWarning(gameId: String): String? =
        engine.getDeploymentJournalStartupWarning(gameId)

    override fun markDeploymentJournalReviewed(gameId: String): Boolean =
        engine.markDeploymentJournalReviewed(gameId)
}

internal class DeployRecoveryWorkflow(
    private val engineProvider: () -> DeployRecoveryEngine?,
    private val selectedGameIdProvider: () -> String,
    private val appendLog: (String) -> Unit,
    private val appendError: (String, Throwable?) -> Unit,
    private val updateRecoveryState: (warningText: String, attentionRequired: Boolean) -> Unit,
    private val updateLastOperationStatus: (String) -> Unit,
    private val refreshDashboard: () -> Unit
) {
    fun checkStartup(engine: DeployRecoveryEngine) {
        try {
            val warning = engine.getDeploymentJournalStartupWarning(selectedGameIdProvider())
            if (warning.isNullOrBlank()) {
                updateRecoveryState("", false)
                return
            }

            appendLog("----- Previous Deploy Journal Warning -----")
            warning.lineSequence().forEach(appendLog)
            appendLog("----- Previous Deploy Journal Warning End -----")
            updateRecoveryState(warning, true)
            updateLastOperationStatus("Previous deploy may need review.")
        } catch (e: Exception) {
            appendError("Failed to check previous deploy journal: ${e.message}", e)
            updateRecoveryState("Deployment journal could not be checked. Recovery remains unknown.", true)
        }
    }

    fun markReviewed() {
        val engine = engineProvider()
        if (engine == null) {
            appendError("Could not mark deploy journal reviewed: engine unavailable.", null)
            return
        }

        try {
            val changed = engine.markDeploymentJournalReviewed(selectedGameIdProvider())
            if (changed) {
                appendLog("Marked unfinished deploy journal as reviewed.")
                updateLastOperationStatus("Previous deploy warning reviewed.")
            } else {
                appendLog("No unfinished deploy journal needed review.")
            }
            checkStartup(engine)
        } catch (e: Exception) {
            appendError("Failed to mark deploy journal reviewed: ${e.message}", e)
        }

        refreshDashboard()
    }
}
