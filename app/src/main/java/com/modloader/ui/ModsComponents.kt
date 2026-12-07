package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.modloader.engine.flags.ModFlag
import com.modloader.engine.index.ModContentEntry
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModOverlapSummary
import com.modloader.engine.index.OverlappingMod
import com.modloader.engine.model.Mod
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults

@Composable
fun ModsCard(
    mods: List<Mod>,
    modContentIndexes: Map<String, ModContentIndex>,
    modFlags: Map<String, Set<ModFlag>>,
    modOverlaps: Map<String, ModOverlapSummary>,
    onToggleMod: (String) -> Unit,
    onMoveModUp: (String) -> Unit,
    onMoveModDown: (String) -> Unit,
    onMoveModToPosition: (String, Int) -> Unit,
    onDeleteMod: (Mod) -> Unit,
    onViewModFiles: (String) -> Unit,
    onOpenOverwriteFolder: () -> Unit,
    onDisableAllMods: () -> Unit,
    onEnableAllMods: () -> Unit,
    enabled: Boolean = true,
    modsOperationInProgress: Boolean = false,
    modsOperationLabel: String = ""
) {
    val interactionsEnabled = enabled && !modsOperationInProgress
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.panelCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Mods", fontWeight = FontWeight.Bold)

            if (modsOperationInProgress) {
                ModsBusyRow(label = modsOperationLabel)
            }

            Ml2Buttons.Secondary(
                text = "Open Overwrite Folder",
                onClick = onOpenOverwriteFolder,
                enabled = interactionsEnabled,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ml2Buttons.Secondary(
                    text = "Disable All",
                    onClick = onDisableAllMods,
                    enabled = interactionsEnabled && mods.any { it.enabled },
                    modifier = Modifier.weight(1f)
                )
                Ml2Buttons.Secondary(
                    text = "Enable All",
                    onClick = onEnableAllMods,
                    enabled = interactionsEnabled && mods.any { !it.enabled },
                    modifier = Modifier.weight(1f)
                )
            }

            if (mods.isEmpty()) {
                Text("No installed mods found.")
            } else {
                val orderedMods = mods.sortedBy { it.priority }
                orderedMods.forEach { mod ->
                    CompactModRow(
                        mod = mod,
                        contentIndex = modContentIndexes[mod.id],
                        flags = modFlags[mod.id].orEmpty(),
                        overlap = modOverlaps[mod.id] ?: ModOverlapSummary(),
                        maxPosition = orderedMods.size,
                        onToggleMod = onToggleMod,
                        onMoveModUp = onMoveModUp,
                        onMoveModDown = onMoveModDown,
                        onMoveModToPosition = onMoveModToPosition,
                        onDeleteMod = onDeleteMod,
                        onViewModFiles = onViewModFiles,
                        enabled = interactionsEnabled
                    )
                }
            }
        }
    }
}

@Composable
private fun ModsBusyRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )
        Text(
            text = label.ifBlank { "Working…" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ModContentSummary(
    contentIndex: ModContentIndex
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Mod Contents", fontWeight = FontWeight.Bold)

        StatGrid(
            stats = listOf(
                "Deployable" to contentIndex.deployableFiles.size,
                "Data folder" to contentIndex.dataFiles.size,
                "Game root" to contentIndex.gameRootFiles.size,
                "Plugins" to contentIndex.plugins.size,
                "Archives" to contentIndex.archives.size,
                "Config" to contentIndex.configs.size,
                "Setup" to contentIndex.setupOnlyFiles.size,
                "Docs" to contentIndex.documentationFiles.size,
                "Optional" to contentIndex.optionalModules.size,
                "Ignored" to contentIndex.ignoredFiles.size,
                "Unknown" to contentIndex.unknownFiles.size
            )
        )

        ContentEntryList(title = "Plugins", entries = contentIndex.plugins)
        ContentEntryList(title = "Archives", entries = contentIndex.archives)
        ContentEntryList(title = "Config files", entries = contentIndex.configs)
        ContentEntryList(title = "Game root files", entries = contentIndex.gameRootFiles, limit = 8)
        ContentEntryList(title = "Optional", entries = contentIndex.optionalModules, showReason = true)
        ContentEntryList(title = "Unknown", entries = contentIndex.unknownFiles, showReason = true)
    }
}

@Composable
private fun ContentEntryList(
    title: String,
    entries: List<ModContentEntry>,
    limit: Int = 5,
    showReason: Boolean = false
) {
    if (entries.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = entries.size.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        entries.take(limit).forEach { entry ->
            Text(
                text = entry.normalizedPath,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showReason) {
                Text(
                    text = entry.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val remaining = entries.size - limit
        if (remaining > 0) {
            Text(
                text = "+$remaining more",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ModFlagSummary(
    flags: Set<ModFlag>
) {
    val labels = flags
        .sortedBy { it.ordinal }
        .map { flag ->
            when (flag) {
                ModFlag.MISSING_INSTALL_PATH -> "Missing folder"
                ModFlag.NO_VALID_GAME_DATA -> "No valid game data"
            }
        }

    if (labels.isNotEmpty()) {
        Text(
            text = "Flags: ${labels.joinToString(" | ")}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ModOverlapBadges(
    overlap: ModOverlapSummary
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (overlap.overwrites.isNotEmpty()) {
            OverlapBadge(
                symbol = "↑",
                count = overlap.overwritingFileCount,
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
                description = "Overwrites ${describeMods(overlap.overwrites.size)}"
            )
        }

        if (overlap.overwrittenBy.isNotEmpty()) {
            OverlapBadge(
                symbol = "↓",
                count = overlap.overwrittenFileCount,
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
                description = "Overwritten by ${describeMods(overlap.overwrittenBy.size)}"
            )
        }
    }
}

@Composable
private fun OverlapBadge(
    symbol: String,
    count: Int,
    container: Color,
    content: Color,
    description: String
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = content
        )
    }
}

@Composable
private fun ModOverlapDetails(
    overlap: ModOverlapSummary
) {
    if (overlap.isEmpty) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (overlap.overwrites.isNotEmpty()) {
            DetailLine(
                label = "Overwrites",
                value = formatOverlappingMods(overlap.overwrites)
            )
        }

        if (overlap.overwrittenBy.isNotEmpty()) {
            DetailLine(
                label = "Overwritten by",
                value = formatOverlappingMods(overlap.overwrittenBy)
            )
        }
    }
}

private fun describeMods(count: Int): String =
    if (count == 1) "1 mod" else "$count mods"

private fun formatOverlappingMods(mods: List<OverlappingMod>): String =
    mods.joinToString(", ") { mod ->
        val files = if (mod.fileCount == 1) "1 file" else "${mod.fileCount} files"
        "${mod.modName} ($files)"
    }

@Composable
private fun ModPositionField(
    value: String,
    currentPosition: Int,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.height(48.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface
        ),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .border(1.dp, Ml2Colors.BorderDim, shape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = currentPosition.toString().padStart(3, '0'),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                innerTextField()
            }
        }
    )
}

@Composable
fun CompactModRow(
    mod: Mod,
    contentIndex: ModContentIndex?,
    flags: Set<ModFlag>,
    overlap: ModOverlapSummary = ModOverlapSummary(),
    maxPosition: Int,
    onToggleMod: (String) -> Unit,
    onMoveModUp: (String) -> Unit,
    onMoveModDown: (String) -> Unit,
    onMoveModToPosition: (String, Int) -> Unit,
    onDeleteMod: (Mod) -> Unit,
    onViewModFiles: (String) -> Unit,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    var positionText by remember(mod.id) { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.raisedCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = mod.enabled,
                    onCheckedChange = { onToggleMod(mod.id) },
                    enabled = enabled
                )

                Text(
                    text = mod.priority.toString().padStart(3, '0'),
                    fontWeight = FontWeight.Bold
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mod.name,
                        fontWeight = FontWeight.Bold,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = mod.modType.toString(),
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (contentIndex != null) {
                        Text(
                            text = "Data ${contentIndex.dataFiles.size} | Root ${contentIndex.gameRootFiles.size} | Plugins ${contentIndex.plugins.size} | Optional ${contentIndex.optionalModules.size}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (contentIndex.hasGameRootFiles) {
                            Text(
                                text = "Contains Game Root files. Choose and check the game's main folder before deployment.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    ModFlagSummary(flags)

                    if (!overlap.isEmpty) {
                        ModOverlapBadges(overlap)
                    }
                }

                TextButton(onClick = { expanded = !expanded }, enabled = enabled) {
                    Text(if (expanded) "Less" else "More")
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Ml2Buttons.Secondary(
                            text = "Up",
                            onClick = { onMoveModUp(mod.id) },
                            enabled = enabled
                        )

                        Ml2Buttons.Secondary(
                            text = "Down",
                            onClick = { onMoveModDown(mod.id) },
                            enabled = enabled
                        )

                        ModPositionField(
                            value = positionText,
                            currentPosition = mod.priority,
                            onValueChange = { value ->
                                if (value.length <= 3 && value.all(Char::isDigit)) {
                                    positionText = value
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        Ml2Buttons.Secondary(
                            text = "Set",
                            onClick = {
                                val position = positionText.toIntOrNull()
                                if (position != null) {
                                    onMoveModToPosition(mod.id, position)
                                    positionText = ""
                                }
                            },
                            enabled = enabled && positionText.toIntOrNull()?.let { it in 1..maxPosition } == true
                        )
                    }

                    Ml2Buttons.Secondary(
                        text = "View Files",
                        onClick = { onViewModFiles(mod.id) },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Ml2Buttons.Danger(
                        text = "Delete",
                        onClick = { onDeleteMod(mod) },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DetailLine(label = "Install path", value = mod.installPath)

                    if (contentIndex != null) {
                        ModContentSummary(contentIndex)
                    }

                    ModOverlapDetails(overlap)
                }
            }
        }
    }
}
