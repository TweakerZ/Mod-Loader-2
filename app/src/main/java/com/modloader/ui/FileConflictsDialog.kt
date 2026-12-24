package com.modloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.modloader.R
import com.modloader.engine.index.FileConflict
import com.skyrimsuite.ui.SuiteCard

@Composable
fun FileConflictsDialog(
    conflicts: List<FileConflict>,
    onClose: () -> Unit
) {
    val limit = 300
    val shown = conflicts.take(limit)
    val remaining = conflicts.size - shown.size
    val winnerLabel = stringResource(R.string.file_conflicts_winner)
    val losersLabel = stringResource(R.string.file_conflicts_losers)
    val moreTemplate = stringResource(R.string.file_conflicts_more)
    val emptyText = stringResource(R.string.file_conflicts_empty)
    val closeLabel = stringResource(R.string.btn_close)

    ScaledDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.file_conflicts_title),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )

                if (shown.isEmpty()) {
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    shown.forEach { conflict ->
                        ConflictCard(
                            conflict = conflict,
                            winnerLabel = winnerLabel,
                            losersLabel = losersLabel
                        )
                    }
                    if (remaining > 0) {
                        Text(
                            text = moreTemplate.format(remaining),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(closeLabel)
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(
    conflict: FileConflict,
    winnerLabel: String,
    losersLabel: String
) {
    SuiteCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentPadding = PaddingValues(12.dp)
    ) {
        Text(
            text = conflict.normalizedPath,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            ConflictSide(
                label = winnerLabel,
                value = conflict.winnerModName,
                modifier = Modifier.weight(1f)
            )
            ConflictSide(
                label = losersLabel,
                value = conflict.losers.joinToString(", ") { it.modName },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ConflictSide(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
