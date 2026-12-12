package com.modloader.ui.workflow

internal class OverwriteActionWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val openOverwriteFolderPanel: () -> Unit,
    private val closeOverwriteFolderPanel: () -> Unit,
    private val deleteOverwriteFiles: (List<String>) -> Unit
) {

    fun openOverwriteFolder() {
        runInBackground {
            openOverwriteFolderPanel()
        }
    }

    fun closeOverwriteFolder() {
        closeOverwriteFolderPanel()
    }

    fun deleteOverwriteFile(path: String) {
        runInBackground {
            deleteOverwriteFiles(listOf(path))
        }
    }

    fun deleteAllOverwriteFiles(paths: List<String>) {
        runInBackground {
            deleteOverwriteFiles(paths)
        }
    }
}
