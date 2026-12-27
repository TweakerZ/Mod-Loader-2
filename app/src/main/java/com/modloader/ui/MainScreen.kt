package com.modloader.ui

import com.skyrimsuite.ui.SuiteScaledAlertDialog
import com.skyrimsuite.ui.SuiteAlertDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.modloader.R
import com.modloader.attention.AppAttention
import com.modloader.attention.AppAttentionAction
import com.modloader.attention.AppAttentionId
import com.modloader.engine.deploy.health.DeploymentHealth
import com.modloader.engine.deploy.health.DeploymentRecoveryFact
import com.modloader.engine.flags.ModFlag
import com.modloader.engine.index.FileConflict
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModFilePreview
import com.modloader.engine.index.ModOverlapSummary
import com.modloader.engine.install.PreparedArchiveInstall
import com.modloader.engine.model.GameProfile
import com.modloader.engine.model.Mod
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.plugins.PluginDependencyReport
import com.modloader.engine.overwrite.OverwriteEntry

import com.modloader.ui.archive.ArchiveBrowserUiState
import com.modloader.ui.attention.AppAttentionPresentationMapper
import com.modloader.ui.EspCard

import com.modloader.ui.theme.Ml2Buttons
import com.modloader.ui.theme.Ml2MatteBackground
import com.modloader.engine.storage.DirectFolderBrowserState
import com.modloader.ui.workflow.GameCatalog
import com.skyrimsuite.ui.SuiteBarAction
import com.skyrimsuite.ui.SuiteChip
import com.skyrimsuite.ui.SuiteChipTone
import com.skyrimsuite.ui.SuiteDetailRow
import com.skyrimsuite.ui.SuiteLogDialog
import com.skyrimsuite.ui.SuitePathRow
import com.skyrimsuite.ui.SuiteScreen
import com.skyrimsuite.ui.SuiteSectionHeader
import com.skyrimsuite.ui.SuiteSettingsSheet

data class DashboardUiState(
    val appName: String,
    val versionLabel: String,
    val developerModeEnabled: Boolean,
    val lastOperationStatus: String,
    val toast: UiToast? = null,
    val summaryText: String,
    val deploymentHealth: DeploymentHealth? = null,
    val mods: List<Mod>,
    val plugins: List<PluginEntry>,
    val pendingEspPlugins: List<PluginEntry>,
    val pendingEspHasChanges: Boolean,
    val gameOptions: List<String>,
    val selectedGameId: String,
    val selectedDataPathText: String,
    val selectedRootPathText: String,
    val portFolderPath: String,
    val portFolderValidationMessage: String?,
    val realDeployEnabled: Boolean,
    val logText: String,
    val setupComplete: Boolean,
    val profileNameText: String,
    val setupGameId: String,
    val setupTargetPathText: String,
    val setupInstallationResolved: Boolean,
    val activeProfileName: String,
    val profileOptions: List<GameProfile>,
    val activeProfileId: String?,
    val newProfileNameText: String,
    val newProfileGameId: String,
    val newProfileInstallationResolved: Boolean,
    val showProfileDialog: Boolean,
    val newProfileDataPathText: String,
    val operationInProgress: Boolean,
    val activeOperationText: String,
    val modContentIndexes: Map<String, ModContentIndex>,
    val modFlags: Map<String, Set<ModFlag>>,
    val modOverlaps: Map<String, ModOverlapSummary> = emptyMap(),
    val pluginMasters: Map<String, List<String>> = emptyMap(),
    val pluginMissingMasters: Map<String, List<String>> = emptyMap(),
    val pluginLoadAfter: Map<String, List<String>> = emptyMap(),
    val pluginDependencyReport: PluginDependencyReport = PluginDependencyReport(),
    val modForeignGames: Map<String, String> = emptyMap(),
    val fileConflicts: List<FileConflict> = emptyList(),
    val showFileConflictsDialog: Boolean = false,
    val pendingArchiveInstall: PreparedArchiveInstall?,
    val selectedInstallerOptionIds: Set<String>,
    val showInstallerDialog: Boolean,
    val installerDialogFullscreen: Boolean,
    val selectedModFilePreview: ModFilePreview?,
    val showModFilePreviewDialog: Boolean,
    val secondScreenEnabled: Boolean,
    val fullscreenPanel: FullscreenPanel,
    val overwriteEntries: List<OverwriteEntry>,
    val showOverwriteDialog: Boolean,
    val overwriteBaselineExists: Boolean,
    val overwriteMessage: String,
    val deployRecoveryWarningText: String = "",
    val deployRecoveryAttentionRequired: Boolean = false,
    val appAttention: List<AppAttention> = emptyList(),
    val dismissedAttentionIds: Set<AppAttentionId> = emptySet(),
    val suppressedAttentionPromptIds: Set<AppAttentionId> = emptySet(),
    val showDeployRecoveryDialog: Boolean = false,
    val showRestoreGameFolderConfirmDialog: Boolean = false,
    val showForceFullRedeployConfirmDialog: Boolean = false,
    val showDeployPreviewDialog: Boolean = false,
    val deployPreviewText: String = "",
    val deployPreviewLoading: Boolean = false,
    val deployPreviewStatusText: String = "",
    val deploymentProgressText: String = "",
    val deploymentProgressDetail: String = "",
    val deploymentCanCancel: Boolean = false,
    val showRetryDeployConfirmDialog: Boolean = false,
    val showUndoLastDeployConfirmDialog: Boolean = false,
    val showDeploymentDriftDialog: Boolean = false,
    val deploymentDriftText: String = "",
    val showArchiveFolderSetupDialog: Boolean = false,
    val archiveBrowserState: ArchiveBrowserUiState = ArchiveBrowserUiState(),
    val allFilesAccessRequired: Boolean = false,
    val allFilesAccessGranted: Boolean = true,
    val stagingFolderSetupRequired: Boolean = false,
    val stagingFolderPath: String = "",
    val showDirectFolderBrowser: Boolean = false,
    val directFolderBrowserTitle: String = "Choose Folder",
    val directFolderBrowserRequiresWritable: Boolean = false,
    val directFolderBrowserState: DirectFolderBrowserState = DirectFolderBrowserState(),
    val archiveImportInProgress: Boolean,
    val pendingArchiveImportCount: Int = 0,
    val setupRootTargetPathText: String = "",
    val newProfileRootPathText: String = "",
    val dataTargetReady: Boolean = false,
    val rootTargetReady: Boolean = false,
    val operationHistory: OperationHistoryPresentation = OperationHistoryPresentation(),
    val installerChoices: InstallerDialogState = InstallerDialogState(),
    val installCollisionNotice: List<String> = emptyList(),
    val startupLoading: Boolean = false,
    val startupStatusText: String = "",
    val profileSwitchLoading: Boolean = false,
    val profileSwitchStatusText: String = ""
)

data class DashboardActions(
    val onVersionTap: () -> Unit,
    val onInstallMod: () -> Unit,
    val onChooseArchiveFolder: () -> Unit,
    val onDismissArchiveFolderSetup: () -> Unit,
    val onRefreshArchiveFolder: () -> Unit,
    val onChangeArchiveFolder: () -> Unit,
    val onInstallArchiveFromFolder: (String) -> Unit,
    val onDeployMods: () -> Unit,
    val onWriteLoadOrderFiles: () -> Unit,
    val onToggleMod: (String) -> Unit,
    val onMoveModUp: (String) -> Unit,
    val onMoveModDown: (String) -> Unit,
    val onMoveModToPosition: (String, Int) -> Unit,
    val onDisableAllMods: () -> Unit,
    val onEnableAllMods: () -> Unit,
    val onSetModsEnabled: (List<String>, Boolean) -> Unit = { _, _ -> },
    val onAddEmptyMod: (String) -> Unit = {},
    val onDeleteMod: (Mod) -> Unit,
    val onUpdateMod: (Mod) -> Unit = {},
    val onTogglePlugin: (String) -> Unit,
    val onMovePluginUp: (String) -> Unit,
    val onMovePluginDown: (String) -> Unit,
    val onTogglePendingPlugin: (String) -> Unit,
    val onMovePendingPluginUp: (String) -> Unit,
    val onMovePendingPluginDown: (String) -> Unit,
    val onSaveEspOrder: () -> Unit,
    val onAutoSortPlugins: () -> Unit = {},
    val onSetPluginLoadAfter: (String, List<String>) -> Unit = { _, _ -> },
    val onSelectGame: (String) -> Unit,
    val onPickTargetFolder: () -> Unit,
    val onSaveSettings: () -> Unit,
    val onShareLogs: () -> Unit,

    val onProfileNameChanged: (String) -> Unit,
    val onSetupGameChanged: (String) -> Unit,
    val onSetupTargetPathChanged: (String) -> Unit,
    val onCompleteSetup: () -> Unit,

    val onSelectProfile: (String) -> Unit,
    val onNewProfileNameChanged: (String) -> Unit,
    val onNewProfileGameChanged: (String) -> Unit,
    val onCreateAdditionalProfile: () -> Unit,

    val onOpenProfileDialog: () -> Unit,
    val onCloseProfileDialog: () -> Unit,
    val onPickNewProfileTargetFolder: () -> Unit,
    val onDeleteProfile: (String) -> Unit,
    val onExportProfile: () -> Unit = {},
    val onImportProfile: () -> Unit = {},

    val onToggleInstallerOption: (String) -> Unit,
    val onConfirmInstaller: () -> Unit,
    val onCancelInstaller: () -> Unit,
    val onAcknowledgeInstallCollision: () -> Unit = {},
    val onDismissInstallCollision: () -> Unit = {},
    val onInstallerAction: (InstallerDialogAction) -> Unit = {},
    val onToggleInstallerFullscreen: () -> Unit,

    val onViewModFiles: (String) -> Unit,
    val onCloseModFilePreview: () -> Unit,

    val onToggleSecondScreen: () -> Unit,

    val onOpenModsFullscreen: () -> Unit,
    val onOpenPluginsFullscreen: () -> Unit,
    val onCloseFullscreenPanel: () -> Unit,

    val onOpenOverwriteFolder: () -> Unit,
    val onCloseOverwriteFolder: () -> Unit,
    val onDeleteOverwriteEntry: (String) -> Unit = {},
    val onDeleteAllOverwrite: () -> Unit = {},

    val onBuildResolvedDataGraph: () -> Unit = {},
    val onBuildDeploymentPlan: () -> Unit = {},
    val onCleanOldArchiveCopies: () -> Unit = {},

    val onOpenDeployRecoveryDetails: () -> Unit = {},
    val onCloseDeployRecoveryDetails: () -> Unit = {},
    val onAttentionAction: (AppAttentionAction) -> Unit = {},
    val onDismissAttentionForSession: (AppAttentionId) -> Unit = {},
    val onSuppressAttentionPromptForSession: (AppAttentionId) -> Unit = {},

    val onPreviewDeploy: () -> Unit = {},
    val onCloseDeployPreview: () -> Unit = {},
    val onOpenFileConflicts: () -> Unit = {},
    val onCloseFileConflicts: () -> Unit = {},
    val onRequestRestoreGameFolder: () -> Unit = {},
    val onConfirmRestoreGameFolder: () -> Unit = {},
    val onCancelRestoreGameFolder: () -> Unit = {},
    val onRequestForceFullRedeploy: () -> Unit = {},
    val onConfirmForceFullRedeploy: () -> Unit = {},
    val onCancelForceFullRedeploy: () -> Unit = {},
    val onCheckExternalDrift: () -> Unit = {},
    val onCancelDeployment: () -> Unit = {},
    val onRequestRetryDeploy: () -> Unit = {},
    val onConfirmRetryDeploy: () -> Unit = {},
    val onCancelRetryDeploy: () -> Unit = {},
    val onRequestUndoLastDeploy: () -> Unit = {},
    val onConfirmUndoLastDeploy: () -> Unit = {},
    val onCancelUndoLastDeploy: () -> Unit = {},
    val onCloseDeploymentDrift: () -> Unit = {},
    val onFixFileCase: () -> Unit = {},
    val onRequestAllFilesAccess: () -> Unit = {},
    val onOpenStagingFolderPicker: () -> Unit = {},
    val onDismissStagingFolderSetup: () -> Unit = {},
    val onDirectFolderBrowserOpenPath: (String) -> Unit = {},
    val onDirectFolderBrowserNavigateUp: () -> Unit = {},
    val onDirectFolderBrowserSelectCurrent: () -> Unit = {},
    val onDirectFolderBrowserCancel: () -> Unit = {},
    val onCancelArchiveImport: () -> Unit,

)

@Composable
private fun SectionHeader(title: String) {
    SuiteSectionHeader(title = title)
}

@Composable
private fun MainDashboardScreen(
    state: DashboardUiState,
    actions: DashboardActions
) {
    var settingsVisible by rememberSaveable { mutableStateOf(false) }
    var logsVisible by rememberSaveable { mutableStateOf(false) }
    val previewLoading = state.deployPreviewLoading
    val uiEnabled = !state.operationInProgress && !state.archiveImportInProgress && !previewLoading
    val busy = state.operationInProgress || state.archiveImportInProgress || previewLoading
    val busyText = when {
        previewLoading -> state.deployPreviewStatusText
        state.deploymentProgressText.isNotBlank() -> state.deploymentProgressText
        else -> state.activeOperationText
    }
    val busyDetailText = if (state.deploymentProgressText.isNotBlank()) {
        state.deploymentProgressDetail.ifBlank { " " }
    } else {
        ""
    }

    val visibleNotifications = state.appAttention.filterNot { it.id in state.dismissedAttentionIds }

    val chips = buildList {
        add(SuiteChip(stringResource(R.string.chip_profile, state.activeProfileName), SuiteChipTone.Neutral))
        add(SuiteChip(GameCatalog.displayName(state.selectedGameId), SuiteChipTone.Neutral))
        add(
            SuiteChip(
                label = stringResource(
                    if (state.rootTargetReady) R.string.chip_game_folder_ready
                    else R.string.chip_game_folder_missing
                ),
                tone = if (state.rootTargetReady) SuiteChipTone.Positive else SuiteChipTone.Warning
            )
        )
        add(
            SuiteChip(
                label = stringResource(
                    if (state.dataTargetReady) R.string.chip_data_ready else R.string.chip_data_missing
                ),
                tone = if (state.dataTargetReady) SuiteChipTone.Positive else SuiteChipTone.Warning
            )
        )
        add(SuiteChip(stringResource(R.string.chip_mods, state.mods.size)))
        add(SuiteChip(stringResource(R.string.chip_plugins, state.plugins.size)))
        if (visibleNotifications.isNotEmpty()) {
            add(SuiteChip(stringResource(R.string.chip_notices, visibleNotifications.size), SuiteChipTone.Warning))
        }
        if (busy) {
            add(SuiteChip(busyText.ifBlank { stringResource(R.string.chip_working) }, SuiteChipTone.Warning))
        }
    }

    SuiteScreen(
        title = state.appName,
        subtitle = state.versionLabel,
        chips = chips,
        onSettings = if (uiEnabled) ({ settingsVisible = true }) else null,
        primaryAction = SuiteBarAction(
            label = stringResource(R.string.btn_deploy),
            onClick = actions.onDeployMods,
            enabled = !state.operationInProgress
        ),
        secondaryActions = listOf(
            SuiteBarAction(
                label = stringResource(
                    if (state.archiveImportInProgress) R.string.btn_importing else R.string.btn_import
                ),
                onClick = actions.onInstallMod,
                enabled = !state.operationInProgress && !state.archiveImportInProgress
            ),
            SuiteBarAction(
                label = stringResource(R.string.btn_view_logs),
                onClick = { logsVisible = true },
                enabled = uiEnabled
            )
        ),
        busy = busy,
        busyText = busyText,
        busyDetailText = busyDetailText
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (visibleNotifications.isNotEmpty()) {
                SectionHeader(stringResource(R.string.section_notifications))
            }
            visibleNotifications.forEach { attention ->
                AppAttentionCard(
                    attention = attention,
                    onAction = actions.onAttentionAction,
                    onDismissForSession = {
                        actions.onDismissAttentionForSession(attention.id)
                    }
                )
            }

            StatusCard(
                activeProfileName = state.activeProfileName,
                selectedGameId = state.selectedGameId,
                dataTargetReady = state.dataTargetReady,
                rootTargetReady = state.rootTargetReady,
                realDeployEnabled = state.realDeployEnabled,
                lastOperationStatus = state.lastOperationStatus,
                summaryText = state.summaryText,
                onOpenProfileDialog = actions.onOpenProfileDialog,
                enabled = uiEnabled
            )

            ModsCard(
                mods = state.mods,
                modContentIndexes = state.modContentIndexes,
                modFlags = state.modFlags,
                modOverlaps = state.modOverlaps,
                fileConflictCount = state.fileConflicts.size,
                onOpenFileConflicts = actions.onOpenFileConflicts,
                onToggleMod = actions.onToggleMod,
                onMoveModUp = actions.onMoveModUp,
                onMoveModDown = actions.onMoveModDown,
                onMoveModToPosition = actions.onMoveModToPosition,
                onDeleteMod = actions.onDeleteMod,
                onUpdateMod = actions.onUpdateMod,
                onViewModFiles = actions.onViewModFiles,
                onOpenOverwriteFolder = actions.onOpenOverwriteFolder,
                onSetModsEnabled = actions.onSetModsEnabled,
                onAddEmptyMod = actions.onAddEmptyMod,
                enabled = uiEnabled
            )

            EspCard(
                plugins = state.pendingEspPlugins.takeIf { it.isNotEmpty() } ?: state.plugins,
                archives = state.modContentIndexes.values
                    .flatMap { index -> index.archives }
                    .distinctBy { archive -> archive.normalizedPath },
                onTogglePlugin = actions.onTogglePendingPlugin,
                onMovePluginUp = actions.onMovePendingPluginUp,
                onMovePluginDown = actions.onMovePendingPluginDown,
                onSaveEspOrder = actions.onSaveEspOrder,
                hasPendingChanges = state.pendingEspHasChanges,
                pluginMasters = state.pluginMasters,
                pluginMissingMasters = state.pluginMissingMasters,
                pluginLoadAfter = state.pluginLoadAfter,
                pluginDependencyReport = state.pluginDependencyReport,
                onAutoSortPlugins = actions.onAutoSortPlugins,
                onSetPluginLoadAfter = actions.onSetPluginLoadAfter,
                enabled = uiEnabled
            )

            RecentOperationsCard(state.operationHistory)

            ReportCard(
                logText = state.logText,
                onShareLogs = actions.onShareLogs
            )

            if (state.developerModeEnabled) {
                DeveloperToolsCard(
                    operationInProgress = state.operationInProgress,
                    onBuildResolvedDataGraph = actions.onBuildResolvedDataGraph,
                    onBuildDeploymentPlan = actions.onBuildDeploymentPlan
                )
            }

            RecoveryToolsCard(
                operationInProgress = state.operationInProgress || previewLoading,
                deploymentBlockedByRecovery = state.deploymentHealth?.let {
                    it.installRecoveryRequired || it.recovery != DeploymentRecoveryFact.NONE
                } ?: true,
                canCancelDeployment = state.deploymentCanCancel,
                onCancelDeployment = actions.onCancelDeployment,
                onPreviewDeploy = actions.onPreviewDeploy,
                onRequestRestoreGameFolder = actions.onRequestRestoreGameFolder,
                onRequestForceFullRedeploy = actions.onRequestForceFullRedeploy,
                onRequestRetryDeploy = actions.onRequestRetryDeploy,
                onRequestUndoLastDeploy = actions.onRequestUndoLastDeploy,
                onCheckExternalDrift = actions.onCheckExternalDrift
            )
        }
    }

    SuiteSettingsSheet(
        visible = settingsVisible,
        onDismiss = { settingsVisible = false },
        title = stringResource(R.string.settings_title)
    ) {
        DeploymentSettingsCard(
            selectedDataPathText = state.selectedDataPathText,
            selectedRootPathText = state.selectedRootPathText,
            portFolderPath = state.portFolderPath,
            portFolderValidationMessage = state.portFolderValidationMessage,
            onPickTargetFolder = actions.onPickTargetFolder
        )

        SuitePathRow(
            title = stringResource(R.string.settings_mod_storage),
            path = state.stagingFolderPath,
            placeholder = stringResource(R.string.settings_app_storage)
        )

        Ml2Buttons.Secondary(
            text = stringResource(R.string.btn_change_mod_storage),
            onClick = {
                settingsVisible = false
                actions.onOpenStagingFolderPicker()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Ml2Buttons.Secondary(
            text = stringResource(R.string.btn_fix_file_case),
            onClick = {
                settingsVisible = false
                actions.onFixFileCase()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = stringResource(R.string.fix_case_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        QuickStartCard()

        // Tapping the version keeps the hidden developer-tools unlock without a
        // misleading "App info" button.
        SuiteDetailRow(
            stringResource(R.string.settings_version),
            state.versionLabel,
            modifier = Modifier.clickable { actions.onVersionTap() }
        )
    }

    if (logsVisible) {
        SuiteLogDialog(
            title = stringResource(R.string.logs_title),
            log = state.logText,
            closeLabel = stringResource(R.string.btn_close),
            onDismiss = { logsVisible = false },
            emptyText = stringResource(R.string.logs_empty)
        )
    }

    if (state.showDeployRecoveryDialog) {
        SuiteScaledAlertDialog(
            onDismissRequest = actions.onCloseDeployRecoveryDetails,
            title = {
                Text(stringResource(R.string.recovery_details_title))
            },
            text = {
                Text(
                    state.deployRecoveryWarningText,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = actions.onCloseDeployRecoveryDetails) {
                    Text(stringResource(R.string.btn_close))
                }
            }
        )
    }
}

@Composable
fun ModLoader2Screen(
    state: DashboardUiState,
    actions: DashboardActions
) {
    if (state.startupLoading) {
        StartupLoadingScreen(statusText = state.startupStatusText)
        return
    }

    if (state.profileSwitchLoading) {
        StartupLoadingScreen(
            statusText = state.profileSwitchStatusText,
            showIcon = false
        )
        return
    }

    if (state.allFilesAccessRequired && !state.allFilesAccessGranted) {
        AllFilesAccessDialog(
            onOpenSettings = actions.onRequestAllFilesAccess
        )
        return
    }

    if (state.showDirectFolderBrowser) {
        DirectFolderBrowserDialog(
            title = state.directFolderBrowserTitle,
            state = state.directFolderBrowserState,
            requireWritable = state.directFolderBrowserRequiresWritable,
            onOpenPath = actions.onDirectFolderBrowserOpenPath,
            onNavigateUp = actions.onDirectFolderBrowserNavigateUp,
            onSelectCurrent = actions.onDirectFolderBrowserSelectCurrent,
            onCancel = actions.onDirectFolderBrowserCancel
        )
    }

    if (!state.showDirectFolderBrowser && state.stagingFolderSetupRequired) {
        StagingFolderSetupDialog(
            currentPath = state.stagingFolderPath,
            onChooseFolder = actions.onOpenStagingFolderPicker,
            onDismiss = actions.onDismissStagingFolderSetup
        )
    }

    if (!state.setupComplete) {
        SetupScreen(
            state = state,
            actions = actions
        )
        return
    }

    val blockingDialogVisible =
        state.showDirectFolderBrowser ||
            state.showProfileDialog ||
            state.showInstallerDialog ||
            state.showModFilePreviewDialog ||
            state.showOverwriteDialog ||
            state.showDeployRecoveryDialog ||
            state.showRestoreGameFolderConfirmDialog ||
            state.showForceFullRedeployConfirmDialog ||
            state.showDeployPreviewDialog ||
            state.showRetryDeployConfirmDialog ||
            state.showUndoLastDeployConfirmDialog ||
            state.showDeploymentDriftDialog ||
            state.showFileConflictsDialog

    if (!blockingDialogVisible) {
        state.appAttention
            .firstOrNull { attention ->
                attention.id !in state.dismissedAttentionIds &&
                    attention.id !in state.suppressedAttentionPromptIds &&
                    AppAttentionPresentationMapper.map(attention).automaticPrompt
            }
            ?.let { attention ->
                AppAttentionPromptDialog(
                    attention = attention,
                    onAction = { action ->
                        actions.onSuppressAttentionPromptForSession(attention.id)
                        actions.onAttentionAction(action)
                    },
                    onNotNow = {
                        actions.onSuppressAttentionPromptForSession(attention.id)
                    }
                )
            }
    }

    MainDashboardScreen(
        state = state,
        actions = actions
    )

    if (state.showProfileDialog) {
        ProfileManagerDialog(
            profiles = state.profileOptions,
            activeProfileId = state.activeProfileId,
            newProfileNameText = state.newProfileNameText,
            newProfileGameId = state.newProfileGameId,
            newProfileDataPathText = state.newProfileDataPathText,
            newProfileRootPathText = state.newProfileRootPathText,
            newProfileInstallationResolved = state.newProfileInstallationResolved,
            onSelectProfile = actions.onSelectProfile,
            onDeleteProfile = actions.onDeleteProfile,
            onExportProfile = actions.onExportProfile,
            onImportProfile = actions.onImportProfile,
            onNewProfileNameChanged = actions.onNewProfileNameChanged,
            onNewProfileGameChanged = actions.onNewProfileGameChanged,
            onPickNewProfileTargetFolder = actions.onPickNewProfileTargetFolder,
            onCreateAdditionalProfile = actions.onCreateAdditionalProfile,
            onClose = actions.onCloseProfileDialog,
            gameOptions = state.gameOptions
        )
    }

    if (state.showInstallerDialog && state.pendingArchiveInstall != null) {
        InstallerChoiceDialog(
            prepared = state.pendingArchiveInstall,
            selectedOptionIds = state.selectedInstallerOptionIds,
            onToggleOption = actions.onToggleInstallerOption,
            onCancel = actions.onCancelInstaller,
            lastOperationStatus = state.lastOperationStatus,
            choices = state.installerChoices,
            busy = state.operationInProgress || state.installerChoices.busy,
            onAction = actions.onInstallerAction
        )
    }

    if (state.installCollisionNotice.isNotEmpty()) {
        val shown = state.installCollisionNotice.take(8)
        val extra = state.installCollisionNotice.size - shown.size
        SuiteAlertDialog(
            title = stringResource(R.string.collision_title),
            body = stringResource(
                R.string.collision_body,
                state.installCollisionNotice.size,
                shown.joinToString("\n") +
                    if (extra > 0) stringResource(R.string.collision_more, extra) else ""
            ),
            confirmLabel = stringResource(R.string.btn_continue),
            dismissLabel = stringResource(R.string.btn_cancel),
            onConfirm = actions.onAcknowledgeInstallCollision,
            onDismiss = actions.onDismissInstallCollision
        )
    }

    if (state.showModFilePreviewDialog && state.selectedModFilePreview != null) {
        ModFilePreviewDialog(
            preview = state.selectedModFilePreview,
            onClose = actions.onCloseModFilePreview
        )
    }

    if (state.showOverwriteDialog) {
        OverwriteDialog(
            entries = state.overwriteEntries,
            baselineExists = state.overwriteBaselineExists,
            message = state.overwriteMessage,
            onClose = actions.onCloseOverwriteFolder,
            onDeleteEntry = actions.onDeleteOverwriteEntry,
            onDeleteAll = actions.onDeleteAllOverwrite
        )
    }

    if (state.showFileConflictsDialog) {
        FileConflictsDialog(
            conflicts = state.fileConflicts,
            onClose = actions.onCloseFileConflicts
        )
    }

    if (state.showDeployPreviewDialog) {
        SuiteLogDialog(
            title = stringResource(R.string.deploy_preview_title),
            log = state.deployPreviewText,
            closeLabel = stringResource(R.string.btn_close),
            onDismiss = actions.onCloseDeployPreview,
            emptyText = stringResource(R.string.deploy_preview_empty)
        )
    }

    if (state.showRestoreGameFolderConfirmDialog) {
        SuiteScaledAlertDialog(
            onDismissRequest = actions.onCancelRestoreGameFolder,
            title = {
                Text(stringResource(R.string.restore_game_folder_title))
            },
            text = {
                Text(stringResource(R.string.restore_game_folder_body))
            },
            confirmButton = {
                TextButton(onClick = actions.onConfirmRestoreGameFolder) {
                    Text(stringResource(R.string.btn_restore_game_folder))
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onCancelRestoreGameFolder) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (state.showForceFullRedeployConfirmDialog) {
        SuiteScaledAlertDialog(
            onDismissRequest = actions.onCancelForceFullRedeploy,
            title = {
                Text(stringResource(R.string.force_redeploy_title))
            },
            text = {
                Text(stringResource(R.string.force_redeploy_body))
            },
            confirmButton = {
                TextButton(onClick = actions.onConfirmForceFullRedeploy) {
                    Text(stringResource(R.string.btn_run_full_redeploy))
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onCancelForceFullRedeploy) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (state.showRetryDeployConfirmDialog) {
        SuiteScaledAlertDialog(
            onDismissRequest = actions.onCancelRetryDeploy,
            title = { Text(stringResource(R.string.retry_deploy_title)) },
            text = { Text(stringResource(R.string.retry_deploy_body)) },
            confirmButton = {
                TextButton(onClick = actions.onConfirmRetryDeploy) {
                    Text(stringResource(R.string.btn_retry_deploy))
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onCancelRetryDeploy) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (state.showUndoLastDeployConfirmDialog) {
        SuiteScaledAlertDialog(
            onDismissRequest = actions.onCancelUndoLastDeploy,
            title = { Text(stringResource(R.string.undo_last_deploy_title)) },
            text = { Text(stringResource(R.string.undo_last_deploy_body)) },
            confirmButton = {
                TextButton(onClick = actions.onConfirmUndoLastDeploy) {
                    Text(stringResource(R.string.btn_undo_last_deploy))
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onCancelUndoLastDeploy) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (state.showDeploymentDriftDialog) {
        SuiteLogDialog(
            title = stringResource(R.string.drift_title),
            log = state.deploymentDriftText,
            closeLabel = stringResource(R.string.btn_close),
            onDismiss = actions.onCloseDeploymentDrift,
            emptyText = stringResource(R.string.drift_empty)
        )
    }
}
