package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.modloader.R
import com.modloader.engine.index.ModContentEntry
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.plugins.PluginDependencyAnalyzer
import com.modloader.engine.plugins.PluginDependencyReport
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults

/**
 * Editable ESP / plugin inventory for the Bethesda Android static ports.
 *
 * Plugins are shown with an enable/disable tick and a priority number, like the
 * Mods card. Reordering (Up / Down) and toggling are kept as pending changes and
 * only written to the port folder's Plugins.txt / loadorder.txt when "Save ESP
 * Order" is tapped. Nothing is written to the port folder until then.
 *
 * A plugin whose TES4 masters are missing from the profile is drawn red with a
 * "Missing master" note; tapping the card expands its details.
 */
@Composable
fun EspCard(
    plugins: List<PluginEntry>,
    archives: List<ModContentEntry>,
    onTogglePlugin: (String) -> Unit,
    onMovePluginUp: (String) -> Unit,
    onMovePluginDown: (String) -> Unit,
    onSaveEspOrder: () -> Unit,
    hasPendingChanges: Boolean = false,
    pluginMasters: Map<String, List<String>> = emptyMap(),
    pluginMissingMasters: Map<String, List<String>> = emptyMap(),
    pluginLoadAfter: Map<String, List<String>> = emptyMap(),
    pluginDependencyReport: PluginDependencyReport = PluginDependencyReport(),
    onAutoSortPlugins: () -> Unit = {},
    onSetPluginLoadAfter: (String, List<String>) -> Unit = { _, _ -> },
    enabled: Boolean = true
) {
    // Keep the caller's order exactly. The pending list is already in display
    // order, so sorting by priority here would undo live Up/Down moves.
    val orderedPlugins = plugins
    var loadAfterDialogPlugin by remember { mutableStateOf<PluginEntry?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = Ml2Defaults.panelCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.esp_title), fontWeight = FontWeight.Bold)

            Text(
                text = stringResource(R.string.esp_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pluginDependencyReport.hasIssues) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    border = BorderStroke(1.dp, Ml2Colors.BorderDim)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.plugin_dependency_issues),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = pluginDependencyReport.toSummary(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else if (orderedPlugins.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.plugin_dependency_ok),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (orderedPlugins.isEmpty()) {
                Text(stringResource(R.string.no_plugins), style = MaterialTheme.typography.bodySmall)
            } else {
                orderedPlugins.withIndex().forEach { (index, plugin) ->
                    CompactPluginRow(
                        plugin = plugin,
                        position = index,
                        canMoveUp = index > 0 && !plugin.locked && !orderedPlugins[index - 1].locked,
                        canMoveDown = index < orderedPlugins.lastIndex && !plugin.locked &&
                            !orderedPlugins[index + 1].locked,
                        masters = pluginMasters[plugin.normalizedPath].orEmpty(),
                        missingMasters = pluginMissingMasters[plugin.normalizedPath].orEmpty(),
                        loadAfter = pluginLoadAfter[plugin.normalizedPath]
                            ?: pluginLoadAfter.entries.firstOrNull { (key, _) ->
                                key.equals(plugin.normalizedPath, ignoreCase = true) ||
                                    key.equals(plugin.pluginName, ignoreCase = true)
                            }?.value.orEmpty(),
                        onTogglePlugin = onTogglePlugin,
                        onMovePluginUp = onMovePluginUp,
                        onMovePluginDown = onMovePluginDown,
                        onEditLoadAfter = { loadAfterDialogPlugin = plugin },
                        enabled = enabled
                    )
                }

                Ml2Buttons.Secondary(
                    text = stringResource(R.string.btn_auto_sort_plugins),
                    onClick = onAutoSortPlugins,
                    enabled = enabled && orderedPlugins.size > 1,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Text(
                text = stringResource(R.string.archives_count, archives.size),
                fontWeight = FontWeight.SemiBold
            )

            if (archives.isEmpty()) {
                Text(stringResource(R.string.no_archives), style = MaterialTheme.typography.bodySmall)
            } else {
                archives.forEach { archive ->
                    Text(
                        text = archive.normalizedPath,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Ml2Buttons.Primary(
                text = stringResource(R.string.btn_save_esp_order),
                onClick = onSaveEspOrder,
                enabled = enabled && hasPendingChanges,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    loadAfterDialogPlugin?.let { plugin ->
        val initialTargets = pluginLoadAfter[plugin.normalizedPath]
            ?: pluginLoadAfter.entries.firstOrNull { (key, _) ->
                key.equals(plugin.normalizedPath, ignoreCase = true) ||
                    key.equals(plugin.pluginName, ignoreCase = true)
            }?.value.orEmpty()
        PluginLoadAfterDialog(
            plugin = plugin,
            initialTargets = initialTargets,
            onDismiss = { loadAfterDialogPlugin = null },
            onConfirm = { targets ->
                loadAfterDialogPlugin = null
                onSetPluginLoadAfter(plugin.normalizedPath, targets)
            }
        )
    }
}

@Composable
private fun PluginLoadAfterDialog(
    plugin: PluginEntry,
    initialTargets: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var text by remember(plugin.normalizedPath, initialTargets) {
        mutableStateOf(initialTargets.joinToString(", "))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plugin_load_after_title, plugin.pluginName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.plugin_load_after_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.plugin_load_after_label)) },
                    singleLine = false
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(PluginDependencyAnalyzer.parseRuleTargets(text))
                }
            ) {
                Text(stringResource(R.string.dialog_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

@Composable
private fun CompactPluginRow(
    plugin: PluginEntry,
    position: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    masters: List<String>,
    missingMasters: List<String>,
    loadAfter: List<String>,
    onTogglePlugin: (String) -> Unit,
    onMovePluginUp: (String) -> Unit,
    onMovePluginDown: (String) -> Unit,
    onEditLoadAfter: () -> Unit,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val hasMissingMasters = missingMasters.isNotEmpty()

    val canExpand = enabled && (!plugin.locked || hasMissingMasters)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (plugin.locked) Modifier.alpha(0.45f) else Modifier)
            .clickable(enabled = canExpand) { expanded = !expanded },
        colors = if (hasMissingMasters) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        } else {
            Ml2Defaults.raisedCardColors()
        },
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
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
                        text = (position + 1).toString().padStart(3, '0'),
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = plugin.pluginName,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (expanded) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (plugin.locked) {
                                stringResource(R.string.plugin_locked, plugin.pluginType)
                            } else {
                                plugin.pluginType
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasMissingMasters) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (hasMissingMasters) {
                            Text(
                                text = stringResource(
                                    if (missingMasters.size == 1) R.string.missing_master_one
                                    else R.string.missing_masters,
                                    missingMasters.joinToString(", ")
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Checkbox(
                    checked = plugin.enabled,
                    onCheckedChange = {
                        if (!plugin.locked) onTogglePlugin(plugin.normalizedPath)
                    },
                    enabled = enabled && !plugin.locked
                )
            }

            if (expanded) {
                if (!plugin.locked) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_up),
                            onClick = { onMovePluginUp(plugin.normalizedPath) },
                            enabled = enabled && canMoveUp,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )

                        Ml2Buttons.Secondary(
                            text = stringResource(R.string.btn_down),
                            onClick = { onMovePluginDown(plugin.normalizedPath) },
                            enabled = enabled && canMoveDown,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 6.dp
                        )
                    }
                }

                if (masters.isNotEmpty()) {
                    DetailSection(stringResource(R.string.masters)) {
                        DetailValue(masters.joinToString(", "))
                    }
                }

                if (hasMissingMasters) {
                    DetailSection(stringResource(R.string.missing)) {
                        DetailValue(missingMasters.joinToString(", "))
                    }
                }

                DetailSection(stringResource(R.string.load_after)) {
                    DetailValue(
                        if (loadAfter.isEmpty()) {
                            stringResource(R.string.load_after_none)
                        } else {
                            loadAfter.joinToString(", ")
                        }
                    )
                }

                if (!plugin.locked) {
                    Ml2Buttons.Secondary(
                        text = stringResource(R.string.btn_edit_load_after),
                        onClick = onEditLoadAfter,
                        enabled = enabled
                    )
                }
            }
        }
    }
}
