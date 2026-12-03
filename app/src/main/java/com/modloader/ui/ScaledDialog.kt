package com.modloader.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.skyrimsuite.ui.SuiteScaledContainer

/**
 * [Dialog] whose content re-applies the shared suite UI scale.
 *
 * Compose gives a dialog its own window, and that window re-derives density
 * from the system configuration, so the theme's scale stops at the window
 * boundary. [SuiteScaledContainer] carries `LocalSuiteDensity` across it.
 */
@Composable
internal fun ScaledDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        SuiteScaledContainer(content = content)
    }
}
