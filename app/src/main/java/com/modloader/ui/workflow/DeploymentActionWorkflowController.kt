package com.modloader.ui.workflow

internal class DeploymentActionWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val runDeploy: () -> Unit,
    private val runForceFullRedeploy: () -> Unit,
    private val runRestoreGameFolder: () -> Unit,
    private val runPreviewDeploy: () -> Unit,
    private val buildDeploymentPlan: () -> Unit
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
}
