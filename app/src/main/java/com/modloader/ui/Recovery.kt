package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults

@Composable
fun RecoveryToolsCard(
    operationInProgress: Boolean,
    deploymentBlockedByRecovery: Boolean,
    onPreviewDeploy: () -> Unit = {},
    onRequestRestoreGameFolder: () -> Unit = {},
    onRequestForceFullRedeploy: () -> Unit,
    canCancelDeployment: Boolean = false,
    onCancelDeployment: () -> Unit = {},
    onRequestRetryDeploy: () -> Unit = {},
    onRequestUndoLastDeploy: () -> Unit = {},
    onCheckExternalDrift: () -> Unit = {}
) {
    var showHelp by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.panelCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Recovery Tools",
                fontWeight = FontWeight.Bold
            )

            if (canCancelDeployment) {
                Ml2Buttons.Danger(
                    text = "Cancel Deployment",
                    enabled = true,
                    onClick = onCancelDeployment,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ml2Buttons.Secondary(
                    text = "Preview Deploy",
                    enabled = !operationInProgress,
                    onClick = onPreviewDeploy,
                    modifier = Modifier.weight(1f)
                )
                Ml2Buttons.Secondary(
                    text = "Check Drift",
                    enabled = !operationInProgress,
                    onClick = onCheckExternalDrift,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ml2Buttons.Secondary(
                    text = "Retry Deploy",
                    enabled = !operationInProgress,
                    onClick = onRequestRetryDeploy,
                    modifier = Modifier.weight(1f)
                )
                Ml2Buttons.Secondary(
                    text = "Undo Deploy",
                    enabled = !operationInProgress,
                    onClick = onRequestUndoLastDeploy,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ml2Buttons.Secondary(
                    text = "Restore Folder",
                    enabled = !operationInProgress && !deploymentBlockedByRecovery,
                    onClick = onRequestRestoreGameFolder,
                    modifier = Modifier.weight(1f)
                )
                Ml2Buttons.Danger(
                    text = "Force Redeploy",
                    enabled = !operationInProgress && !deploymentBlockedByRecovery,
                    onClick = onRequestForceFullRedeploy,
                    modifier = Modifier.weight(1f)
                )
            }

            TextButton(
                onClick = { showHelp = !showHelp },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (showHelp) "Hide recovery help" else "What do these tools do?"
                )
            }

            if (showHelp) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Cancel Deployment stops the active deployment at the next safe per-file boundary.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Preview Deploy shows the planned adds, updates, removes and backup restores without changing any files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Check Drift compares recorded deployment hashes against the game folder files without changing them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Retry Deploy archives the unfinished deploy journal and rewrites winning files after a failed or cancelled deploy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Undo Deploy restores the deployment manifest state from before the most recent deploy-like operation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Restore Folder removes deployed mod files and restores anything that was there before deployment without changing your mod list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Force Redeploy rewrites every file managed by the current mod list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Recovery is blocked while earlier changes still need recovery or their records cannot be read.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
