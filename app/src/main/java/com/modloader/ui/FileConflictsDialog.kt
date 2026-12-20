package com.modloader.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.modloader.R
import com.modloader.engine.index.FileConflict
import com.skyrimsuite.ui.SuiteLogDialog

@Composable
fun FileConflictsDialog(
    conflicts: List<FileConflict>,
    onClose: () -> Unit
) {
    val limit = 300
    val shown = conflicts.take(limit)
    val winnerLabel = stringResource(R.string.file_conflicts_winner)
    val losersLabel = stringResource(R.string.file_conflicts_losers)
    val moreTemplate = stringResource(R.string.file_conflicts_more)
    val text = buildString {
        shown.forEachIndexed { index, conflict ->
            if (index > 0) appendLine().appendLine()
            appendLine(conflict.normalizedPath)
            appendLine("  $winnerLabel: ${conflict.winnerModName}")
            append("  $losersLabel: ")
            appendLine(
                conflict.losers.joinToString(", ") { loser ->
                    val files = if (loser.fileCount == 1) "1 file" else "${loser.fileCount} files"
                    "${loser.modName} ($files)"
                }
            )
        }
        val remaining = conflicts.size - shown.size
        if (remaining > 0) {
            appendLine()
            append(moreTemplate.format(remaining))
        }
    }

    SuiteLogDialog(
        title = stringResource(R.string.file_conflicts_title),
        log = text,
        closeLabel = stringResource(R.string.btn_close),
        onDismiss = onClose,
        emptyText = stringResource(R.string.file_conflicts_empty)
    )
}