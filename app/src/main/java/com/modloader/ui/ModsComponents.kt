package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.modloader.R
import com.modloader.engine.flags.ModFlag
import com.modloader.engine.index.ModContentEntry
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModOverlapSummary
import com.modloader.engine.index.OverlappingMod
import com.modloader.engine.model.Mod
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults
import com.skyrimsuite.ui.SuiteTextInputDialog

private enum class ModListFilter {
    ALL,
    ENABLED,
    CONFLICTS
}

/** Rows composed eagerly per page; later pages are added on demand. */
private const val MOD_RENDER_PAGE = 60

@Composable
private fun ModListSearchField(
    value: String,
    onValueChange: (String) -> Unit
) {
    val shape = MaterialTheme.shapes.small
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface
        ),
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        shape
                    )
                    .border(1.dp, Ml2Colors.BorderDim, shape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.mod_search_hint),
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
fun ModsCard(
    mods: List<Mod>,
    modContentIndexes: Map<String, ModContentIndex>,
    modFlags: Map<String, Set<ModFlag>>,
    modOverlaps: Map<String, ModOverlapSummary>,
    fileConflictCount: Int = 0,
    onOpenFileConflicts: () -> Unit = {},
    onToggleMod: (String) -> Unit,
    onMoveModUp: (String) -> Unit,
    onMoveModDown: (String) -> Unit,
    onMoveModToPosition: (String, Int) -> Unit,
    onDeleteMod: (Mod) -> Unit,
    onViewModFiles: (String) -> Unit,
    onUpdateMod: (Mod) -> Unit = {},
    onOpenOverwriteFolder: () -> Unit,
    onSetModsEnabled: (List<String>, Boolean) -> Unit = { _, _ -> },
    onAddEmptyMod: (String) -> Unit = {},
    foreignGames: Map<String, String> = emptyMap(),
    enabled: Boolean = true
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ModListFilter.ALL) }
    var visibleLimit by rememberSaveable { mutableStateOf(MOD_RENDER_PAGE) }
    var batchMode by rememberSaveable { mutableStateOf(false) }
    var selectedModIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showAddEmptyModDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(query, filter) {
        visibleLimit = MOD_RENDER_PAGE
    }

    val orderedMods = mods.sortedBy { it.priority }
    val shownMods = orderedMods.filter { mod ->
        val matchesQuery = query.isBlank() ||
            mod.name.contains(query, ignoreCase = true) ||
            mod.id.contains(query, ignoreCase = true)
        val matchesFilter = when (filter) {
            ModListFilter.ALL -> true
            ModListFilter.ENABLED -> mod.enabled
            ModListFilter.CONFLICTS -> modOverlaps[mod.id]?.isEmpty == false
        }
        matchesQuery && matchesFilter
    }
    val visibleMods = shownMods.take(visibleLimit)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.panelCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.mods_title), fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = {
                        batchMode = !batchMode
                        if (!batchMode) selectedModIds = emptySet()
                    },
                    enabled = enabled && mods.isNotEmpty()
                ) {
                    Text(
                        stringResource(
                            if (batchMode) R.string.btn_batch_done
                            else R.string.btn_batch_select
                        )
                    )
                }
            }

            ModListSearchField(
                value = query,
                onValueChange = { query = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModListFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = {
                            Text(
                                stringResource(
                                    when (option) {
                                        ModListFilter.ALL -> R.string.filter_all
                                        ModListFilter.ENABLED -> R.string.filter_enabled
                                        ModListFilter.CONFLICTS -> R.string.filter_conflicts
                                    }
                                )
                            )
                        },
                        enabled = enabled
                    )
                }
            }

            if (batchMode) {
                Text(
                    text = stringResource(
                        R.string.batch_selection_count,
                        selectedModIds.size,
                        shownMods.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_select_shown),
                        onClick = {
                            selectedModIds = selectedModIds + shownMods.map { it.id }
                        },
                        enabled = enabled && shownMods.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_clear_selection),
                        onClick = { selectedModIds = emptySet() },
                        enabled = enabled && selectedModIds.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_disable_selected),
                        onClick = {
                            onSetModsEnabled(selectedModIds.toList(), false)
                        },
                        enabled = enabled && selectedModIds.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_enable_selected),
                        onClick = {
                            onSetModsEnabled(selectedModIds.toList(), true)
                        },
                        enabled = enabled && selectedModIds.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ml2Buttons.Secondary(
                    text = stringResource(R.string.btn_open_overwrite_short),
                    onClick = onOpenOverwriteFolder,
                    enabled = enabled,
                    modifier = if (fileConflictCount > 0) Modifier.weight(1f) else Modifier.fillMaxWidth()
                )
                if (fileConflictCount > 0) {
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_file_conflicts_short, fileConflictCount),
                        onClick = onOpenFileConflicts,
                        enabled = enabled,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (mods.isEmpty()) {
                Text(stringResource(R.string.no_mods))
            } else if (shownMods.isEmpty()) {
                Text(stringResource(R.string.no_matching_mods))
            } else {
                visibleMods.forEach { mod ->
                    key(mod.id) {
                        CompactModRow(
                            mod = mod,
                            contentIndex = modContentIndexes[mod.id],
                            flags = modFlags[mod.id].orEmpty(),
                            overlap = modOverlaps[mod.id] ?: ModOverlapSummary(),
                            maxPosition = orderedMods.size,
                            foreignGame = foreignGames[mod.id],
                            batchSelection = batchMode,
                            selected = mod.id in selectedModIds,
                            onSelectionChange = { checked ->
                                selectedModIds = if (checked) {
                                    selectedModIds + mod.id
                                } else {
                                    selectedModIds - mod.id
                                }
                            },
                            onToggleMod = onToggleMod,
                            onMoveModUp = onMoveModUp,
                            onMoveModDown = onMoveModDown,
                            onMoveModToPosition = onMoveModToPosition,
                            onDeleteMod = onDeleteMod,
                            onViewModFiles = onViewModFiles,
                            onUpdateMod = onUpdateMod,
                            enabled = enabled
                        )
                    }
                }

                Text(
                    text = stringResource(
                        R.string.mods_showing_count,
                        visibleMods.size,
                        shownMods.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (visibleMods.size < shownMods.size) {
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_show_more_mods),
                        onClick = { visibleLimit += MOD_RENDER_PAGE },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Ml2Buttons.Secondary(
                text = stringResource(R.string.btn_add_empty_mod),
                onClick = { showAddEmptyModDialog = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showAddEmptyModDialog) {
        SuiteTextInputDialog(
            title = stringResource(R.string.btn_add_empty_mod),
            body = stringResource(R.string.add_empty_mod_body),
            initialValue = stringResource(R.string.empty_mod_default_name),
            confirmLabel = stringResource(R.string.btn_add),
            onConfirm = { name ->
                showAddEmptyModDialog = false
                onAddEmptyMod(name)
            },
            onDismiss = { showAddEmptyModDialog = false },
            dismissLabel = stringResource(R.string.btn_cancel)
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
        DetailHeader(stringResource(R.string.mod_contents))
        StatGrid(
            stats = listOf(
                stringResource(R.string.stat_deployable) to contentIndex.deployableFiles.size,
                stringResource(R.string.stat_data_folder) to contentIndex.dataFiles.size,
                stringResource(R.string.stat_game_root) to contentIndex.gameRootFiles.size,
                stringResource(R.string.stat_plugins) to contentIndex.plugins.size,
                stringResource(R.string.stat_archives) to contentIndex.archives.size,
                stringResource(R.string.stat_config) to contentIndex.configs.size,
                stringResource(R.string.stat_setup) to contentIndex.setupOnlyFiles.size,
                stringResource(R.string.stat_docs) to contentIndex.documentationFiles.size,
                stringResource(R.string.stat_optional) to contentIndex.optionalModules.size,
                stringResource(R.string.stat_ignored) to contentIndex.ignoredFiles.size,
                stringResource(R.string.stat_unknown) to contentIndex.unknownFiles.size
            )
        )

        ContentEntryList(title = stringResource(R.string.list_plugins), entries = contentIndex.plugins)
        ContentEntryList(title = stringResource(R.string.list_archives), entries = contentIndex.archives)
        ContentEntryList(title = stringResource(R.string.list_config_files), entries = contentIndex.configs)
        ContentEntryList(title = stringResource(R.string.list_game_root_files), entries = contentIndex.gameRootFiles, limit = 8)
        ContentEntryList(title = stringResource(R.string.list_optional), entries = contentIndex.optionalModules, showReason = true)
        ContentEntryList(title = stringResource(R.string.list_unknown), entries = contentIndex.unknownFiles, showReason = true)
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DetailHeader(title)
            Text(
                text = entries.size.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        entries.take(limit).forEach { entry ->
            Text(
                text = entry.normalizedPath,
                style = MaterialTheme.typography.bodyMedium,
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
                text = stringResource(R.string.more_count, remaining),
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
                ModFlag.MISSING_INSTALL_PATH -> stringResource(R.string.flag_missing_folder)
                ModFlag.NO_VALID_GAME_DATA -> stringResource(R.string.flag_no_valid_game_data)
            }
        }

    if (labels.isNotEmpty()) {
        Text(
            text = stringResource(R.string.flags_label, labels.joinToString(" | ")),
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
                description = stringResource(R.string.overwrites) + " " + describeMods(overlap.overwrites.size)
            )
        }

        if (overlap.overwrittenBy.isNotEmpty()) {
            OverlapBadge(
                symbol = "↓",
                count = overlap.overwrittenFileCount,
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
                description = stringResource(R.string.overwritten_by) + " " + describeMods(overlap.overwrittenBy.size)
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (overlap.overwrites.isNotEmpty()) {
            DetailSection(stringResource(R.string.overwrites)) {
                DetailValue(formatOverlappingMods(overlap.overwrites))
            }
        }

        if (overlap.overwrittenBy.isNotEmpty()) {
            DetailSection(stringResource(R.string.overwritten_by)) {
                DetailValue(formatOverlappingMods(overlap.overwrittenBy))
            }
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
        modifier = modifier.height(52.dp),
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
                    .height(52.dp)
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
    foreignGame: String? = null,
    batchSelection: Boolean = false,
    selected: Boolean = false,
    onSelectionChange: (Boolean) -> Unit = {},
    onToggleMod: (String) -> Unit,
    onMoveModUp: (String) -> Unit,
    onMoveModDown: (String) -> Unit,
    onMoveModToPosition: (String, Int) -> Unit,
    onDeleteMod: (Mod) -> Unit,
    onViewModFiles: (String) -> Unit,
    onUpdateMod: (Mod) -> Unit = {},
    enabled: Boolean = true
) {
    var expanded by remember(mod.id) { mutableStateOf(false) }
    var positionText by remember(mod.id) { mutableStateOf("") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (enabled) {
                    Modifier.clickable {
                        if (batchSelection) {
                            onSelectionChange(!selected)
                        } else {
                            expanded = !expanded
                        }
                    }
                } else {
                    Modifier
                }
            ),
        colors = if (selected) {
            androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            Ml2Defaults.raisedCardColors()
        },
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else Ml2Colors.BorderDim
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = mod.priority.toString().padStart(3, '0'),
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = mod.name,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (expanded) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!overlap.isEmpty) {
                            ModOverlapBadges(overlap)
                        }
                    }
                }

                if (batchSelection) {
                    ModSelectionIndicator(selected = selected)
                } else {
                    ModEnabledToggle(
                        checked = mod.enabled,
                        interactive = enabled,
                        onCheckedChange = { onToggleMod(mod.id) }
                    )
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mod.modType.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (foreignGame != null) {
                        Text(
                            text = stringResource(R.string.foreign_game, foreignGame),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (contentIndex != null) {
                        Text(
                            text = stringResource(
                                R.string.content_summary,
                                contentIndex.dataFiles.size,
                                contentIndex.gameRootFiles.size,
                                contentIndex.plugins.size,
                                contentIndex.optionalModules.size
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (contentIndex.hasGameRootFiles) {
                            Text(
                                text = stringResource(R.string.contains_game_root_files),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_up),
                            onClick = {
                                expanded = false
                                positionText = ""
                                onMoveModUp(mod.id)
                            },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )

                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_down),
                            onClick = {
                                expanded = false
                                positionText = ""
                                onMoveModDown(mod.id)
                            },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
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
                            text = stringResource(R.string.btn_set),
                            onClick = {
                                val position = positionText.toIntOrNull()
                                if (position != null) {
                                    expanded = false
                                    positionText = ""
                                    onMoveModToPosition(mod.id, position)
                                }
                            },
                            enabled = enabled && positionText.toIntOrNull()?.let { it in 1..maxPosition } == true,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )
                    }

                    ModFlagSummary(flags)

                    DetailSection(stringResource(R.string.install_path)) {
                        DetailValue(mod.installPath)
                    }

                    if (contentIndex != null) {
                        ModContentSummary(contentIndex)
                    }

                    ModOverlapDetails(overlap)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_view_files),
                            onClick = { onViewModFiles(mod.id) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )

                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_update),
                            onClick = { onUpdateMod(mod) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )

                        Ml2Buttons.Danger(
                            text = stringResource(R.string.btn_delete),
                            onClick = {
                                expanded = false
                                positionText = ""
                                onDeleteMod(mod)
                            },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModEnabledToggle(
    checked: Boolean,
    interactive: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val track = if (checked) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val thumb = if (checked) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .width(58.dp)
            .height(34.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(enabled = interactive) { onCheckedChange(!checked) }
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "Enabled" else "Disabled"
            }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(thumb),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ModSelectionIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
            .border(
                2.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                CircleShape
            )
            .semantics {
                contentDescription = if (selected) "Selected" else "Not selected"
            },
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Text(
                text = "✓",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
