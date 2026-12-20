package com.modloader.ui.workflow

internal class DeploymentActionWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val runDeploy: () -> Unit,
    private val runForceFullRedeploy: () -> Unit,
    private val runRestoreGameFolder: () -> Unit,
    private val runPreviewDeploy: () -> Unit,
    private val buildDeploymentPlan: () -> Unit,
    private val runRetryDeploy: () -> Unit = {},
    private val runUndoLastDeployment: () -> Unit = {},
    private val runCheckExternalDrift: () -> Unit = {},
    private val cancelActiveDeployment: () -> Unit = {}
) {

    fun deploy() {
        runInBackground {
            runDeploy()
        }
    }

    fun forceFullRedeploy() {
        runInBackground {
            runForceFullRedeploy()
        }
    }

    fun restoreGameFolder() {
        runInBackground {
            runRestoreGameFolder()
        }
    }

    fun previewDeploy() {
        runInBackground {
            runPreviewDeploy()
        }
    }

    fun buildDeployPlan() {
        runInBackground {
            buildDeploymentPlan()
        }
    }

    fun retryDeploy() {
        runInBackground { runRetryDeploy() }
    }

    fun undoLastDeployment() {
        runInBackground { runUndoLastDeployment() }
    }

    fun checkExternalDrift() {
        runInBackground { runCheckExternalDrift() }
    }

    /** Cancellation must be requested immediately, not queued behind the job. */
    fun cancelDeployment() {
        cancelActiveDeployment()
    }
}
