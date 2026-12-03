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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.modloader.engine.model.PluginEntry
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults
@Composable
fun PluginsCard(
    plugins: List<PluginEntry>,
    onTogglePlugin: (String) -> Unit,
    onMovePluginUp: (String) -> Unit,
    onMovePluginDown: (String) -> Unit,
    onOpenFullscreen: () -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Plugins", fontWeight = FontWeight.Bold)

                Ml2Buttons.Secondary(
                    text = "Fullscreen",
                    onClick = onOpenFullscreen
                )
            }

            if (plugins.isEmpty()) {
                Text("No plugins found.")
            } else {
                plugins.sortedBy { it.priority }.forEach { plugin ->
                    PluginRow(
                        plugin = plugin,
                        onTogglePlugin = onTogglePlugin,
                        onMovePluginUp = onMovePluginUp,
                        onMovePluginDown = onMovePluginDown
                    )
                }
            }
        }
    }
}

@Composable
fun PluginRow(
    plugin: PluginEntry,
    onTogglePlugin: (String) -> Unit,
    onMovePluginUp: (String) -> Unit,
    onMovePluginDown: (String) -> Unit
) {
    val sourceLabel = when (plugin.sourceType) {
        "base_game" -> "Base Game"
        "official_dlc" -> "Official DLC"
        "unmanaged_data" -> "Game Data folder"
        "managed_mod" -> plugin.sourceModName
        else -> plugin.sourceModName
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (plugin.locked) Modifier.alpha(0.45f) else Modifier),
        colors = Ml2Defaults.raisedCardColors(),
        border = BorderStroke(1.dp, Ml2Colors.BorderDim)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${plugin.priority.toString().padStart(3, '0')} | ${plugin.pluginName} | ${plugin.pluginType}",
                fontWeight = FontWeight.Bold
            )

            Text(if (plugin.enabled) "Enabled" else "Disabled")
            Text("From: $sourceLabel")

            if (plugin.sourceType == "unmanaged_data") {
                Text(
                    text = "Detected in target Data folder",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (plugin.locked) {
                Text(
                    text = "Locked official plugin",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (!plugin.locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ml2Buttons.Secondary(
                        text = if (plugin.enabled) "Disable" else "Enable",
                        onClick = { onTogglePlugin(plugin.normalizedPath) }
                    )

                    Ml2Buttons.Secondary(
                        text = "Up",
                        onClick = { onMovePluginUp(plugin.normalizedPath) }
                    )

                    Ml2Buttons.Secondary(
                        text = "Down",
                        onClick = { onMovePluginDown(plugin.normalizedPath) }
                    )
                }
            }
        }
    }
}