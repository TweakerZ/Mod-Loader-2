package com.skyrimsuite.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow

/**
 * Shared building blocks for the tool screens so every tool presents the same
 * cards in the same order:
 *
 * 1. game selector ([SuiteGameSelectorCard]) — LOOT and Body only
 * 2. game selection details ([SuiteGameDetailsCard])
 * 3. tool ready ([SuiteReadyCard])
 * 4. the tool's own body (cards differ per tool)
 * 5. logs ([SuiteLogCard], always last)
 *
 * Only the body differs between tools; these wrappers keep the rest identical.
 */

/** One label/value row in a [SuiteGameDetailsCard]. */
data class SuiteDetailEntry(val label: String, val value: String)

/** Card 1: pick the game a tool should work on. */
@Composable
fun SuiteGameSelectorCard(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true
) {
    SuiteCard {
        SuiteDropdown(
            title = title,
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            enabled = enabled
        )
    }
}

/**
 * Card 2: which game is active and where its selection came from. Display
 * only — folders are changed in the tool's Settings sheet, not here.
 */
@Composable
fun SuiteGameDetailsCard(
    title: String,
    rows: List<SuiteDetailEntry>
) {
    SuiteCard {
        SuiteSectionHeader(title = title)
        rows.forEach { row -> SuiteDetailRow(label = row.label, value = row.value) }
    }
}

/** Card 3: the current status and one line of guidance for the tool. */
@Composable
fun SuiteReadyCard(
    status: String,
    hint: String,
    statusMaxLines: Int = Int.MAX_VALUE
) {
    SuiteCard {
        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            maxLines = statusMaxLines,
            overflow = if (statusMaxLines == Int.MAX_VALUE) {
                TextOverflow.Clip
            } else {
                TextOverflow.Ellipsis
            }
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
