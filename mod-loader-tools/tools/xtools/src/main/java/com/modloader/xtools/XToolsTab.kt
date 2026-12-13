package com.modloader.xtools

import androidx.compose.runtime.Composable

/**
 * X-Tools as a tab: runs the hard-to-port x86 tools (Nemesis, and others the
 * Winlator engine can host) through the engine, writing straight into the
 * selected game folder.
 */
@Composable
fun XToolsTab(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    ToolsScreen(header = header, appTitle = appTitle)
}
