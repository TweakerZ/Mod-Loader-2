package com.modloader.ui.workflow

internal class DeveloperToolsWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val buildResolvedDataGraph: () -> Unit
) {

    fun buildResolvedDataGraph() {
        runInBackground {
            buildResolvedDataGraph.invoke()
        }
    }
}
