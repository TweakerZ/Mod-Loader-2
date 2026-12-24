package com.modloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.modloader.ui.theme.Ml2Buttons
import com.skyrimsuite.ui.SuitePathRow
import com.skyrimsuite.ui.SuiteSectionHeader

/**
 * Contents of the advanced-settings sheet. Every filesystem path in the app
 * lives here; the dashboard itself only shows readable status chips.
 */
@Composable
fun DeploymentSettingsCard(
    selectedDataPathText: String,
    selectedRootPathText: String,
    portFolderPath: String,
    portFolderValidationMessage: String?,
    onPickTargetFolder: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SuiteSectionHeader(
            title = "Game folders",
            subtitle = "ML2 checks the game folder and finds its Data folder automatically."
        )

        SuitePathRow(
            title = "Game folder",
            path = selectedRootPathText
        )

        Ml2Buttons.Secondary(
            text = "Change game folder",
            onClick = onPickTargetFolder,
            modifier = Modifier.fillMaxWidth()
        )

        // Data and port folders are detected from the game folder, so they are
        // display-only here; the Change button only makes sense on the root.
        SuitePathRow(
            title = "Data folder (detected)",
            path = selectedDataPathText
        )

        SuitePathRow(
            title = "Port folder",
            path = portFolderPath
        )

        if (portFolderValidationMessage != null) {
            Text(
                text = portFolderValidationMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}