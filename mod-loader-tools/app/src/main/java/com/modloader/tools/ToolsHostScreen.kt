package com.modloader.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bodyslide.android.BodyTab
import com.loot.android.LootTab
import com.modloader.xtools.XToolsTab
import com.resaver.android.ResaverTab
import kotlinx.coroutines.delay

private const val SWITCH_LOADING_MILLIS = 1_000L

/**
 * One entry point with a pill tab row above the active tool. Each tool renders
 * its own suite chrome and receives the shared tab row as the pinned header.
 *
 * Switching tools shows a one-second loading animation. A freshly created tool
 * controller has not confirmed storage access on its first frame, so without
 * the cover the red "grant all files access" card would flash before the tool
 * restores its real state.
 */
@Composable
fun ToolsHostScreen() {
    var selected by rememberSaveable { mutableStateOf(ToolsTab.LOOT) }
    var switching by remember { mutableStateOf(false) }
    val appTitle = stringResource(R.string.app_name)

    LaunchedEffect(selected) {
        if (switching) {
            delay(SWITCH_LOADING_MILLIS)
            switching = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val tab = selected
        val header: @Composable () -> Unit = {
            ToolsTabRow(
                tabs = ToolsTab.entries,
                selected = tab,
                onSelect = { next ->
                    if (next != selected) {
                        // Set the cover before the new tool composes, so its
                        // first frame is never visible.
                        switching = true
                        selected = next
                    }
                }
            )
        }

        when (tab) {
            ToolsTab.LOOT -> LootTab(header = header, appTitle = appTitle)
            ToolsTab.BODY -> BodyTab(header = header, appTitle = appTitle)
            ToolsTab.RESAVER -> ResaverTab(header = header, appTitle = appTitle)
            ToolsTab.XTOOLS -> XToolsTab(header = header, appTitle = appTitle)
        }

        if (switching) {
            ToolSwitchingOverlay(tab = tab)
        }
    }
}

@Composable
private fun ToolSwitchingOverlay(tab: ToolsTab) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Loading ${tab.label}\u2026",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}