package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

            Ml2Buttons.Secondary(
                text = "Preview Deploy",
                enabled = !operationInProgress,
                onClick = onPreviewDeploy,
                modifier = Modifier.fillMaxWidth()
            )

            Ml2Buttons.Secondary(
                text = "Retry Failed Deploy",
                enabled = !operationInProgress,
                onClick = onRequestRetryDeploy,
                modifier = Modifier.fillMaxWidth()
            )

            Ml2Buttons.Secondary(
                text = "Undo Last Deploy",
                enabled = !operationInProgress,
                onClick = onRequestUndoLastDeploy,
                modifier = Modifier.fillMaxWidth()
            )

            Ml2Buttons.Secondary(
                text = "Check External Drift",
                enabled = !operationInProgress,
                onClick = onCheckExternalDrift,
                modifier = Modifier.fillMaxWidth()
            )

            Ml2Buttons.Secondary(
                text = "Restore Game Folder",
                enabled = !operationInProgress && !deploymentBlockedByRecovery,
                onClick = onRequestRestoreGameFolder,
                modifier = Modifier.fillMaxWidth()
            )

            Ml2Buttons.Danger(
                text = "Force Full Redeploy",
                enabled = !operationInProgress && !deploymentBlockedByRecovery,
                onClick = onRequestForceFullRedeploy,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Restore Game Folder removes deployed mod files and restores anything that was there before deployment without changing your mod list. Force Full Redeploy rewrites files managed by the current mod list. Retry Failed Deploy archives the unfinished deploy journal and rewrites winning files after a failure. Undo Last Deploy restores the manifest state from before the most recent deploy-like operation. Check External Drift compares recorded deployment hashes against the target files without changing them. Recovery is blocked while earlier changes still need recovery or their records cannot be read.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
