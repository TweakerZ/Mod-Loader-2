package com.modloader.ui.workflow

internal class DeveloperToolsWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val buildResolvedDataGraph: () -> Unit,
    private val showArchiveLibrarySummary: () -> Unit
) {

    fun buildResolvedDataGraph() {
        runInBackground {
            buildResolvedDataGraph.invoke()
        }
    }

    fun showArchiveLibrarySummary() {
        runInBackground {
            showArchiveLibrarySummary.invoke()
        }
    }
}