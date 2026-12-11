package com.modloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.modloader.R
import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.workflow.GameCatalog
import com.skyrimsuite.ui.SuiteCard
import com.skyrimsuite.ui.SuiteSectionHeader

/**
 * Compact "what just happened" strip. Everything it used to repeat (profile,
 * game, deploy target, data/root readiness) is now a chip in the header, so
 * only the live operation status and summary remain here.
 */
@Composable
fun StatusCard(
    activeProfileName: String,
    selectedGameId: String,
    dataTargetReady: Boolean,
    rootTargetReady: Boolean,
    realDeployEnabled: Boolean,
    lastOperationStatus: String,
    summaryText: String,
    onOpenProfileDialog: () -> Unit,
    enabled: Boolean = true
) {
    SuiteCard {
        Text(
            text = GameCatalog.displayName(selectedGameId),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.status_prefix, lastOperationStatus),
            style = MaterialTheme.typography.titleSmall
        )
        if (summaryText.isNotBlank()) {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Ml2Buttons.Secondary(
            text = stringResource(R.string.btn_manage_profiles),
            onClick = onOpenProfileDialog,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * The old header, status and "install & deploy" cards are gone.
 *
 * * the app title now lives in the centered top app bar,
 * * deployment status is a row of chips under the bar,
 * * import/deploy actions are the pinned pill buttons at the bottom.
 *
 * What remains here is the short in-app help, which lives in the advanced
 * settings sheet so it does not push the working screen down.
 */
@Composable
fun QuickStartCard() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SuiteSectionHeader(
            title = stringResource(R.string.quick_start_title),
            subtitle = stringResource(R.string.quick_start_subtitle)
        )

        SuiteCard {
            Text(
                text = stringResource(R.string.quick_start_1),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.quick_start_2),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.quick_start_3),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.quick_start_4),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.quick_start_5),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.quick_start_6),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
