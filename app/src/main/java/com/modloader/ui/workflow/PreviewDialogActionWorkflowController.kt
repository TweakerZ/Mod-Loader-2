package com.modloader.ui.workflow

internal class PreviewDialogActionWorkflowController(
    private val toggleInstallerFullscreen: () -> Unit,
    private val closeModFilePreview: () -> Unit
) {

    fun toggleInstallerFullscreen() {
        toggleInstallerFullscreen.invoke()
    }

    fun closeModFilePreview() {
        closeModFilePreview.invoke()
    }
}