package com.modloader.ui.workflow

import com.modloader.attention.AppAttentionAction
import com.modloader.ui.DashboardActions
import com.modloader.ui.MainActivityUiState

/**
 * Binds dashboard callbacks to focused workflow controllers and mutable UI state.
 * Android platform launches remain callbacks supplied by MainActivity.
 */
internal class DashboardActionBindings(
    private val state: MainActivityUiState,
    private val archiveBrowserWorkflow: ArchiveBrowserWorkflow,
    private val directFolderSelectionCoordinator: DirectFolderSelectionCoordinator,
    private val deploymentActionWorkflowController: DeploymentActionWorkflowController,
    private val pluginActionWorkflowController: PluginActionWorkflowController,
    private val modActionWorkflowController: ModActionWorkflowController,
    private val profileWorkflowController: ProfileWorkflowController,
    private val installerWorkflowController: InstallerWorkflowController,
    private val previewDialogActionWorkflowController: PreviewDialogActionWorkflowController,
    private val secondScreenPluginCoordinator: SecondScreenPluginCoordinator,
    private val fullscreenPanelActionWorkflowController: FullscreenPanelActionWorkflowController,
    private val overwriteActionWorkflowController: OverwriteActionWorkflowController,
    private val developerToolsWorkflowController: DeveloperToolsWorkflowController,
    private val deployRecoveryWorkflowController: DeployRecoveryWorkflowController,
    private val selectGame: (String) -> Unit,
    private val appendLog: (String) -> Unit,
    private val archiveImportExecutionWorkflow: ArchiveImportExecutionWorkflow,
    private val cleanOldArchiveCopies: () -> Unit,
    /** Last game folder chosen for a game, used to prefill new same-game profiles. */
    private val loadStoredGameFolder: (String) -> com.modloader.engine.storage.StoredGameFolder? = { null },
    private val pickModArchives: () -> Unit = {},
    private val onTogglePendingPlugin: (String) -> Unit = {},
    private val onMovePendingPluginUp: (String) -> Unit = {},
    private val onMovePendingPluginDown: (String) -> Unit = {},
    private val onSaveEspOrder: () -> Unit = {},
    private val onAutoSortPlugins: () -> Unit = {},
    private val onSetPluginLoadAfter: (String, List<String>) -> Unit = { _, _ -> },
    private val dismissStagingFolderSetup: () -> Unit = {},
    private val onUpdateMod: (com.modloader.engine.model.Mod) -> Unit = {},
    private val pickProfileBundle: () -> Unit = {}
) {
    // Do not store Activity callbacks on this binder: its background action
    // closures capture the binder and can outlive the originating Activity.
    fun build(
        shareLogs: () -> Unit,
        requestAllFilesAccess: () -> Unit,
        pickModArchives: () -> Unit = {}
    ): DashboardActions {
        return DashboardActions(
            onVersionTap = {
                state.developerTapCount++
                if (!state.developerModeEnabled && state.developerTapCount >= 5) {
                    state.developerModeEnabled = true
                    appendLog("Developer tools unlocked.")
                }
            },
            onInstallMod = pickModArchives,
            onChooseArchiveFolder = {
                state.showArchiveFolderSetupDialog = false
                directFolderSelectionCoordinator.open(FolderPickMode.ArchiveLibraryFolder)
            },
            onDismissArchiveFolderSetup = {
                state.showArchiveFolderSetupDialog = false
            },
            onRefreshArchiveFolder = archiveBrowserWorkflow::refresh,
            onChangeArchiveFolder = {
                directFolderSelectionCoordinator.open(FolderPickMode.ArchiveLibraryFolder)
            },
            onInstallArchiveFromFolder = archiveBrowserWorkflow::installArchive,
            onCleanOldArchiveCopies = cleanOldArchiveCopies,
            onDeployMods = deploymentActionWorkflowController::deploy,
            onWriteLoadOrderFiles = pluginActionWorkflowController::writeLoadOrderFiles,
            onToggleMod = modActionWorkflowController::toggleMod,
            onMoveModUp = modActionWorkflowController::moveModUp,
            onMoveModDown = modActionWorkflowController::moveModDown,
            onMoveModToPosition = modActionWorkflowController::moveModToPosition,
            onDisableAllMods = modActionWorkflowController::disableAllMods,
            onEnableAllMods = modActionWorkflowController::enableAllMods,
            onSetModsEnabled = modActionWorkflowController::setModsEnabled,
            onAddEmptyMod = modActionWorkflowController::addEmptyMod,
            onDeleteMod = modActionWorkflowController::requestDeleteMod,
            onUpdateMod = onUpdateMod,
            onTogglePlugin = pluginActionWorkflowController::togglePlugin,
            onMovePluginUp = pluginActionWorkflowController::movePluginUp,
            onMovePluginDown = pluginActionWorkflowController::movePluginDown,
            onTogglePendingPlugin = onTogglePendingPlugin,
            onMovePendingPluginUp = onMovePendingPluginUp,
            onMovePendingPluginDown = onMovePendingPluginDown,
            onSaveEspOrder = onSaveEspOrder,
            onAutoSortPlugins = onAutoSortPlugins,
            onSetPluginLoadAfter = onSetPluginLoadAfter,
            onSelectGame = selectGame,
            onPickTargetFolder = {
                directFolderSelectionCoordinator.open(
                    if (state.setupComplete) {
                        FolderPickMode.ActiveGameFolder
                    } else {
                        FolderPickMode.FirstSetupGameFolder
                    }
                )
            },
            onSaveSettings = profileWorkflowController::saveSettings,
            onShareLogs = shareLogs,
            onProfileNameChanged = { state.profileNameText = it },
            onSetupGameChanged = { gameId ->
                if (!GameCatalog.isAvailable(gameId)) {
                    appendLog("${GameCatalog.displayName(gameId)} is coming soon.")
                } else {
                    if (state.setupGameId != gameId) {
                        state.setupRootTargetPathText = ""
                        state.setupTargetPathText = ""
                    }
                    state.setupGameId = gameId
                    state.setupGameDisplayName = GameCatalog.displayName(gameId)
                    loadStoredGameFolder(gameId)?.let { folder ->
                        state.setupRootTargetPathText = folder.gameRootPath
                        state.setupTargetPathText = folder.dataPath
                    }
                }
            },
            onSetupTargetPathChanged = { state.setupTargetPathText = it },
            onCompleteSetup = profileWorkflowController::completeSetup,
            onSelectProfile = profileWorkflowController::switchProfile,
            onNewProfileNameChanged = { state.newProfileNameText = it },
            onNewProfileGameChanged = { gameId ->
                if (!GameCatalog.isAvailable(gameId)) {
                    appendLog("${GameCatalog.displayName(gameId)} is coming soon.")
                } else {
                    if (state.newProfileGameId != gameId) {
                        state.newProfileRootPathText = ""
                        state.newProfileDataPathText = ""
                    }
                    state.newProfileGameId = gameId
                    state.newProfileGameDisplayName = GameCatalog.displayName(gameId)
                    loadStoredGameFolder(gameId)?.let { folder ->
                        state.newProfileRootPathText = folder.gameRootPath
                        state.newProfileDataPathText = folder.dataPath
                    }
                }
            },
            onCreateAdditionalProfile = profileWorkflowController::createProfile,
            onOpenProfileDialog = {
                // Prefill the add-profile game folder from the last folder set
                // for the currently chosen game, without clobbering typed input.
                loadStoredGameFolder(state.newProfileGameId)?.let { folder ->
                    if (state.newProfileRootPathText.isBlank()) {
                        state.newProfileRootPathText = folder.gameRootPath
                    }
                    if (state.newProfileDataPathText.isBlank()) {
                        state.newProfileDataPathText = folder.dataPath
                    }
                }
                state.showProfileDialog = true
            },
            onCloseProfileDialog = { state.showProfileDialog = false },
            onPickNewProfileTargetFolder = {
                directFolderSelectionCoordinator.open(FolderPickMode.NewProfileGameFolder)
            },
            onDeleteProfile = profileWorkflowController::deleteProfile,
            onExportProfile = { profileWorkflowController.exportProfile() },
            onImportProfile = pickProfileBundle,
            onToggleInstallerOption = installerWorkflowController::toggleOption,
            onConfirmInstaller = installerWorkflowController::finalizeInstall,
            onCancelInstaller = installerWorkflowController::cancelInstall,
            onAcknowledgeInstallCollision = {
                state.installCollisionNotice = emptyList()
                state.showInstallerDialog = true
                state.installerDialogFullscreen = false
            },
            onDismissInstallCollision = {
                state.installCollisionNotice = emptyList()
                installerWorkflowController.cancelInstall()
            },
            onInstallerAction = installerWorkflowController::action,
            onToggleInstallerFullscreen = previewDialogActionWorkflowController::toggleInstallerFullscreen,
            onViewModFiles = modActionWorkflowController::viewModFiles,
            onCloseModFilePreview = previewDialogActionWorkflowController::closeModFilePreview,
            onToggleSecondScreen = secondScreenPluginCoordinator::toggle,
            onOpenModsFullscreen = fullscreenPanelActionWorkflowController::openModsFullscreen,
            onOpenPluginsFullscreen = fullscreenPanelActionWorkflowController::openPluginsFullscreen,
            onCloseFullscreenPanel = fullscreenPanelActionWorkflowController::closeFullscreenPanel,
            onOpenOverwriteFolder = overwriteActionWorkflowController::openOverwriteFolder,
            onCloseOverwriteFolder = overwriteActionWorkflowController::closeOverwriteFolder,
            onDeleteOverwriteEntry = overwriteActionWorkflowController::deleteOverwriteFile,
            onDeleteAllOverwrite = {
                overwriteActionWorkflowController.deleteAllOverwriteFiles(
                    state.overwriteEntries.map { it.normalizedPath }
                )
            },
            onBuildResolvedDataGraph = developerToolsWorkflowController::buildResolvedDataGraph,
            onBuildDeploymentPlan = deploymentActionWorkflowController::buildDeployPlan,
            onOpenDeployRecoveryDetails = deployRecoveryWorkflowController::openRecoveryDetails,
            onCloseDeployRecoveryDetails = deployRecoveryWorkflowController::closeRecoveryDetails,
            onAttentionAction = { action ->
                when (action) {
                    AppAttentionAction.SELECT_GAME_FOLDER -> {
                        directFolderSelectionCoordinator.open(FolderPickMode.ActiveGameFolder)
                    }

                    AppAttentionAction.VIEW_DEPLOY_RECOVERY -> {
                        deployRecoveryWorkflowController.openRecoveryDetails()
                    }

                    AppAttentionAction.MARK_DEPLOY_RECOVERY_REVIEWED -> {
                        deployRecoveryWorkflowController.markReviewed()
                    }
                }
            },
            onDismissAttentionForSession = { attentionId ->
                state.dismissedAttentionIds = state.dismissedAttentionIds + attentionId
                appendLog("Dismissed app attention ${attentionId.value} for this session.")
            },
            onSuppressAttentionPromptForSession = { attentionId ->
                state.suppressedAttentionPromptIds =
                    state.suppressedAttentionPromptIds + attentionId
            },
            onPreviewDeploy = {
                state.deployPreviewStatusText = "Building deploy preview..."
                state.deployPreviewLoading = true
                deploymentActionWorkflowController.previewDeploy()
            },
            onCloseDeployPreview = {
                state.showDeployPreviewDialog = false
            },
            onOpenFileConflicts = {
                state.showFileConflictsDialog = true
            },
            onCloseFileConflicts = {
                state.showFileConflictsDialog = false
            },
            onRequestRestoreGameFolder = {
                state.showRestoreGameFolderConfirmDialog = true
            },
            onConfirmRestoreGameFolder = {
                state.showRestoreGameFolderConfirmDialog = false
                deploymentActionWorkflowController.restoreGameFolder()
            },
            onCancelRestoreGameFolder = {
                state.showRestoreGameFolderConfirmDialog = false
            },
            onRequestForceFullRedeploy = {
                state.showForceFullRedeployConfirmDialog = true
            },
            onFixFileCase = {
                state.showForceFullRedeployConfirmDialog = true
            },
            onConfirmForceFullRedeploy = {
                state.showForceFullRedeployConfirmDialog = false
                deploymentActionWorkflowController.forceFullRedeploy()
            },
            onCancelForceFullRedeploy = {
                state.showForceFullRedeployConfirmDialog = false
            },
            onCheckExternalDrift = deploymentActionWorkflowController::checkExternalDrift,
            onCancelDeployment = deploymentActionWorkflowController::cancelDeployment,
            onRequestRetryDeploy = {
                state.showRetryDeployConfirmDialog = true
            },
            onConfirmRetryDeploy = {
                state.showRetryDeployConfirmDialog = false
                deploymentActionWorkflowController.retryDeploy()
            },
            onCancelRetryDeploy = {
                state.showRetryDeployConfirmDialog = false
            },
            onRequestUndoLastDeploy = {
                state.showUndoLastDeployConfirmDialog = true
            },
            onConfirmUndoLastDeploy = {
                state.showUndoLastDeployConfirmDialog = false
                deploymentActionWorkflowController.undoLastDeployment()
            },
            onCancelUndoLastDeploy = {
                state.showUndoLastDeployConfirmDialog = false
            },
            onCloseDeploymentDrift = {
                state.showDeploymentDriftDialog = false
            },
            onRequestAllFilesAccess = requestAllFilesAccess,
            onOpenStagingFolderPicker = {
                directFolderSelectionCoordinator.open(FolderPickMode.StagingFolder)
            },
            onDismissStagingFolderSetup = dismissStagingFolderSetup,
            onDirectFolderBrowserOpenPath = directFolderSelectionCoordinator::openPath,
            onDirectFolderBrowserNavigateUp = directFolderSelectionCoordinator::navigateUp,
            onDirectFolderBrowserSelectCurrent = directFolderSelectionCoordinator::selectCurrent,
            onDirectFolderBrowserCancel = directFolderSelectionCoordinator::cancel,
            onCancelArchiveImport = {
                archiveImportExecutionWorkflow.cancelImport()
            },
        )
    }
}
