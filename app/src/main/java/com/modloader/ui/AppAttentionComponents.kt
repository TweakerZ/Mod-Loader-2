package com.modloader.ui

import com.skyrimsuite.ui.SuiteScaledAlertDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.modloader.attention.AppAttention
import com.modloader.attention.AppAttentionAction
import com.modloader.ui.attention.AppAttentionPresentationMapper
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults

@Composable
fun AppAttentionCard(
    attention: AppAttention,
    onAction: (AppAttentionAction) -> Unit,
    onDismissForSession: () -> Unit
) {
    val presentation = AppAttentionPresentationMapper.map(attention)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.panelCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderHot)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = presentation.title,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = presentation.message,
                style = MaterialTheme.typography.bodySmall
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (
                    presentation.primaryAction != null &&
                    presentation.primaryActionLabel != null
                ) {
                    Ml2Buttons.Secondary(
                        text = presentation.primaryActionLabel,
                        onClick = { onAction(presentation.primaryAction) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (
                    presentation.secondaryAction != null &&
                    presentation.secondaryActionLabel != null
                ) {
                    Ml2Buttons.Secondary(
                        text = presentation.secondaryActionLabel,
                        onClick = { onAction(presentation.secondaryAction) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (presentation.dismissibleForSession) {
                    Ml2Buttons.Secondary(
                        text = "Hide for Now",
                        onClick = onDismissForSession,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun AppAttentionPromptDialog(
    attention: AppAttention,
    onAction: (AppAttentionAction) -> Unit,
    onNotNow: () -> Unit
) {
    val presentation = AppAttentionPresentationMapper.map(attention)
    val primaryAction = presentation.primaryAction
    val primaryActionLabel = presentation.primaryActionLabel

    if (!presentation.automaticPrompt || primaryAction == null || primaryActionLabel == null) {
        return
    }

    SuiteScaledAlertDialog(
        onDismissRequest = onNotNow,
        title = {
            Text(presentation.title)
        },
        text = {
            Text(presentation.message)
        },
        confirmButton = {
            TextButton(onClick = { onAction(primaryAction) }) {
                Text(primaryActionLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onNotNow) {
                Text("Not Now")
            }
        }
    )
}
