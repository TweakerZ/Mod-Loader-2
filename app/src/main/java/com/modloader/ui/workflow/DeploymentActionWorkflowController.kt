package com.modloader.ui.workflow

internal class DeploymentActionWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val runDeploy: () -> Unit,
    private val runForceFullRedeploy: () -> Unit,
    private val runRestoreGameFolder: () -> Unit,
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

    fun buildDeployPlan() {
        runInBackground {
            buildDeploymentPlan()
        }
    }
}
