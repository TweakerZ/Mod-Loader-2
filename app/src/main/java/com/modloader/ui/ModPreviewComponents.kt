package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.modloader.engine.index.ModFileFolderSummary
import com.modloader.engine.index.ModFilePreview
import com.modloader.engine.index.ModFilePreviewEntry
import com.modloader.engine.index.ModFilePreviewStatus
import com.modloader.ui.theme.Ml2Colors
import com.skyrimsuite.ui.SuiteCard
import com.skyrimsuite.ui.SuiteSectionHeader

@Composable
fun ModFilePreviewDialog(
    preview: ModFilePreview,
    onClose: () -> Unit
) {
    var showOnlyConflicts by rememberSaveable { mutableStateOf(false) }

    val fileEntries = preview.entries.filter { entry ->
        !showOnlyConflicts ||
            entry.status == ModFilePreviewStatus.OVERWRITTEN ||
            entry.overwrittenByModNames.isNotEmpty()
    }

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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Files",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = preview.modName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SuiteCard {
                    StatGrid(stats = previewSummaryStats(preview))
                }

                Text(
                    text = "Winners are chosen by mod order; this does not check which files are currently in the game folders.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (preview.gameRootFiles.isNotEmpty()) {
                    SuiteCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            text = "This mod contains Game Root files",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "These deploy to the selected Game Root Folder, not the Data folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                SuiteSectionHeader(title = "File tree")

                FilterChip(
                    selected = showOnlyConflicts,
                    onClick = { showOnlyConflicts = !showOnlyConflicts },
                    label = { Text("Conflicts only") }
                )

                if (fileEntries.isEmpty()) {
                    Text(
                        text = if (showOnlyConflicts) "No conflicting deployable files." else "No files found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    fileEntries.groupBy { entry -> topLevelFolder(entry.normalizedPath) }
                        .toList()
                        .sortedWith(
                            compareBy(
                                { (folder, _) -> folder.isNotEmpty() },
                                { (folder, _) -> folder.lowercase() }
                            )
                        )
                        .forEach { (folder, entries) ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = folder.ifEmpty { "Top-level files" },
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Column(
                                    modifier = Modifier.padding(start = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    entries.forEach { entry ->
                                        val displayPath = if (folder.isEmpty()) {
                                            entry.normalizedPath
                                        } else {
                                            entry.normalizedPath.removePrefix(folder)
                                        }
                                        FilePreviewRow(entry = entry, displayPath = displayPath)
                                    }
                                }
                            }
                        }
                }

                SuiteSectionHeader(title = "Folders")

                if (preview.folderSummaries.isEmpty()) {
                    Text(
                        text = "No files found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    preview.folderSummaries.forEach { summary ->
                        FolderSummaryRow(summary)
                    }
                }

                Button(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Close")
                }
            }
        }
    }
}

private fun topLevelFolder(normalizedPath: String): String =
    if (normalizedPath.contains("/")) normalizedPath.substringBefore("/") + "/" else ""

private fun previewSummaryStats(preview: ModFilePreview): List<Pair<String, Int>> = buildList {
    fun addIfPositive(label: String, count: Int) {
        if (count > 0) add(label to count)
    }

    add("Winning files" to preview.winningFiles.size)
    addIfPositive("Overwritten", preview.overwrittenFiles.size)
    addIfPositive("Not deployed", preview.entries.count { it.status == ModFilePreviewStatus.NOT_DEPLOYED })
    addIfPositive("Plugins", preview.pluginFiles.size)
    addIfPositive("Archives", preview.archiveFiles.size)
    addIfPositive("Config files", preview.configFiles.size)
    addIfPositive("Setup files", preview.setupFiles.size)
    addIfPositive("Docs", preview.documentationFiles.size)
    addIfPositive("Optional", preview.optionalFiles.size)
    addIfPositive("Ignored", preview.ignoredFiles.size)
    addIfPositive("Unknown", preview.unknownFiles.size)
}

@Composable
private fun FilePreviewRow(
    entry: ModFilePreviewEntry,
    displayPath: String
) {
    val detail = when {
        entry.status == ModFilePreviewStatus.OVERWRITTEN ->
            "Overwritten by ${entry.winningModName ?: "higher priority mod"}"

        entry.overwrittenByModNames.isNotEmpty() ->
            "Wins over ${entry.overwrittenByModNames.joinToString(", ")}"

        entry.status == ModFilePreviewStatus.WINNING -> "Winner"
        entry.status == ModFilePreviewStatus.NOT_DEPLOYED -> "Not deployed"
        entry.status == ModFilePreviewStatus.PLUGIN -> "Plugin"
        entry.status == ModFilePreviewStatus.ARCHIVE -> "Archive"
        entry.status == ModFilePreviewStatus.CONFIG -> "Config file"
        entry.status == ModFilePreviewStatus.SETUP_ONLY -> "Setup only"
        entry.status == ModFilePreviewStatus.DOCUMENTATION -> "Documentation"
        entry.status == ModFilePreviewStatus.OPTIONAL -> "Optional"
        entry.status == ModFilePreviewStatus.IGNORED -> "Ignored"
        else -> "Unknown"
    }
    val color = when (entry.status) {
        ModFilePreviewStatus.OVERWRITTEN -> MaterialTheme.colorScheme.error
        ModFilePreviewStatus.WINNING -> Ml2Colors.Green
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = displayPath,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FolderSummaryRow(
    summary: ModFileFolderSummary
) {
    val background = when (summary.dominantStatus) {
        ModFilePreviewStatus.WINNING -> Ml2Colors.Green.copy(alpha = 0.18f)
        ModFilePreviewStatus.OVERWRITTEN -> Ml2Colors.RedDark.copy(alpha = 0.55f)
        ModFilePreviewStatus.PLUGIN -> Ml2Colors.SurfaceRaised
        ModFilePreviewStatus.ARCHIVE -> Ml2Colors.SurfaceRaised
        ModFilePreviewStatus.CONFIG -> Ml2Colors.Amber.copy(alpha = 0.18f)
        else -> Ml2Colors.SurfaceRaised
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = background,
            contentColor = Ml2Colors.Text
        ),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.displayName,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (summary.isTopLevelFile) {
                    Text(
                        text = "Top-level file",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            StatGrid(stats = folderStats(summary))

            if (summary.overwritingModNames.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Overwritten by",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = summary.overwritingModNames.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

private fun folderStats(summary: ModFileFolderSummary): List<Pair<String, Int>> = buildList {
    fun addIfPositive(label: String, count: Int) {
        if (count > 0) add(label to count)
    }

    addIfPositive("Winning", summary.winningCount)
    addIfPositive("Overwritten", summary.overwrittenCount)
    addIfPositive("Not deployed", summary.notDeployedCount)
    addIfPositive("Plugins", summary.pluginCount)
    addIfPositive("Archives", summary.archiveCount)
    addIfPositive("Config", summary.configCount)
    addIfPositive("Setup", summary.setupCount)
    addIfPositive("Docs", summary.documentationCount)
    addIfPositive("Optional", summary.optionalCount)
    addIfPositive("Ignored", summary.ignoredCount)
    addIfPositive("Unknown", summary.unknownCount)
}
