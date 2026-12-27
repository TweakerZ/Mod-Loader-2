package com.modloader

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.modloader.ui.DashboardActions
import com.modloader.ui.InstallerDialogAction
import com.modloader.ui.InstallerDialogState
import com.modloader.ui.InstallerPage
import com.modloader.engine.install.ArchiveInstallConfirmation
import com.modloader.engine.install.ExistingModAction
import com.modloader.engine.install.InstallerType
import com.modloader.engine.install.InstallCancellationController
import com.modloader.engine.install.InstallCancelledException
import com.modloader.engine.install.requireValidModName
import com.modloader.engine.companion.CompanionToolCatalog
import com.modloader.engine.companion.CurrentGameIntent
import com.modloader.engine.companion.CurrentGameIntentData
import com.modloader.engine.companion.CurrentGameManifest
import com.modloader.ui.workflow.editManualInstallerChoices
import android.os.Bundle
import android.util.Log
import com.modloader.attention.AppAttentionId
import com.modloader.attention.AppAttentionIds
import com.modloader.attention.AppAttentionKind
import com.modloader.engine.ModEngine
import com.modloader.engine.game.GamePlatforms
import com.modloader.engine.model.Mod
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.plugins.GamePluginLoadOrderRules
import com.modloader.engine.storage.GameFolderPreferences
import com.modloader.engine.storage.StoredGameFolder
import com.modloader.engine.deploy.GameInstallationResolver
import com.modloader.ui.MainActivityUiState
import com.modloader.ui.MutableMainActivityUiState
import com.modloader.ui.updateInstallRecoveryAttention
import com.modloader.ui.FullscreenPanel
import com.modloader.engine.profile.ProfileBundleStateWriter
import com.modloader.engine.profile.ProfileRepositoryFactory
import com.modloader.engine.profile.StagingProfileScanner
import java.io.File
import android.os.Looper
import com.modloader.ui.workflow.OperationReporter
import com.modloader.ui.workflow.OperationAttempt
import com.modloader.ui.workflow.OperationContext
import com.modloader.ui.workflow.OperationHistoryRepository
import com.modloader.ui.workflow.OperationHistoryAvailability
import com.modloader.ui.workflow.OperationKind
import com.modloader.ui.OperationHistoryPresentationMapper
import com.modloader.ui.workflow.DeploymentConfigUiMapper
import com.modloader.ui.workflow.GameCatalog
import com.modloader.ui.workflow.GameConfigurationWorkflow
import com.modloader.ui.workflow.ProfileConfigUiMapper
import com.modloader.ui.workflow.ProfileStartupWorkflow
import com.modloader.ui.workflow.StagingRestoreRepositoryAdapter
import com.modloader.ui.workflow.StagingRestoreWorkflow
import com.modloader.ui.workflow.PriorityNormalizationEngineAdapter
import com.modloader.ui.workflow.PriorityNormalizationWorkflow
import com.modloader.ui.workflow.PluginSyncWorkflowController
import com.modloader.ui.workflow.PluginSynchronizationEngineAdapter
import com.modloader.ui.workflow.PluginSynchronizationWorkflow
import com.modloader.ui.workflow.PluginActionWorkflowController
import com.modloader.ui.workflow.PluginManagementEngineAdapter
import com.modloader.ui.workflow.PluginManagementWorkflow
import com.modloader.ui.workflow.InstallerWorkflowController
import com.modloader.ui.workflow.PendingInstallerEngine
import com.modloader.ui.workflow.PendingInstallerEngineAdapter
import com.modloader.ui.workflow.PendingInstallerSession
import com.modloader.ui.workflow.PendingInstallerWorkflow
import com.modloader.engine.io.ArchiveImportFileStore
import com.modloader.engine.io.ProfileStoragePaths
import com.modloader.engine.io.LegacyProfileStorageMigrator
import com.modloader.engine.io.SessionLogWriter
import com.modloader.engine.io.StagingStorageMigrator
import com.modloader.ui.workflow.ProfileWorkflowController
import com.modloader.ui.workflow.ProfileManagementWorkflow
import com.modloader.ui.workflow.ProfileSwitchEngineAdapter
import com.modloader.ui.workflow.FirstSetupInput
import com.modloader.ui.workflow.AdditionalProfileInput
import com.modloader.ui.workflow.DashboardProfileInput
import com.modloader.ui.workflow.ModActionWorkflowController
import com.modloader.ui.workflow.ModManagementEngineAdapter
import com.modloader.ui.workflow.ModManagementWorkflow
import com.modloader.ui.workflow.ArchiveImportWorkflowController
import com.modloader.ui.workflow.ArchiveImportExecutionWorkflow
import com.modloader.engine.download.ArchiveFolderPreferences
import com.modloader.engine.download.ArchiveFolderScanner
import com.modloader.engine.download.LegacyArchiveCleanup
import com.modloader.ui.workflow.ArchiveBrowserHistory
import com.modloader.ui.workflow.ArchiveBrowserWorkflow
import com.modloader.ui.workflow.GameConfigurationInput
import com.modloader.ui.workflow.FolderSelectionScope
import com.modloader.ui.workflow.FolderPickMode
import com.modloader.ui.workflow.FolderPickerWorkflowController
import com.modloader.ui.workflow.DirectFolderSelectionCoordinator
import com.modloader.ui.workflow.DeploymentActionWorkflowController
import com.modloader.ui.workflow.DashboardRefreshEngineAdapter
import com.modloader.ui.workflow.DashboardRefreshWorkflow
import com.modloader.ui.workflow.DashboardRefreshCoordinator
import com.modloader.ui.workflow.DeploymentExecutionEngineAdapter
import com.modloader.ui.workflow.DeploymentExecutionWorkflow
import com.modloader.ui.workflow.DeployRecoveryWorkflowController
import com.modloader.ui.workflow.DeployRecoveryEngineAdapter
import com.modloader.ui.workflow.DeployRecoveryWorkflow
import com.modloader.ui.workflow.DeveloperToolsWorkflowController
import com.modloader.ui.workflow.DeveloperDiagnosticsCoordinator
import com.modloader.ui.workflow.DeveloperDiagnosticsEngineAdapter
import com.modloader.ui.workflow.OverwriteActionWorkflowController
import com.modloader.ui.workflow.FullscreenPanelActionWorkflowController
import com.modloader.ui.workflow.PreviewDialogActionWorkflowController
import com.modloader.ui.workflow.AppDiagnosticInfo
import com.modloader.ui.workflow.SupportReportCoordinator
import com.modloader.ui.workflow.SupportDiagnostics
import com.modloader.ui.workflow.SupportReportEngineSnapshot
import com.modloader.ui.workflow.ProfileContentInspectionCoordinator
import com.modloader.ui.workflow.ProfileContentInspectionEngineAdapter
import com.modloader.ui.workflow.SecondScreenPluginCoordinator
import com.modloader.ui.workflow.ActivityThreadRunner
import com.modloader.ui.workflow.AppStartupCoordinator
import com.modloader.ui.workflow.StartupPhase
import com.modloader.ui.workflow.ProfileSessionCoordinator
import com.modloader.ui.workflow.SelectedFolderConfigurationCoordinator
import com.modloader.ui.workflow.DashboardActionBindings
import com.modloader.engine.storage.AllFilesAccessManager
import com.modloader.engine.storage.AllFilesAccessPolicy
import com.modloader.engine.storage.DirectFolderBrowser
import com.modloader.engine.storage.DirectPathValidator
import com.modloader.engine.storage.DirectStorageRootProvider
import com.modloader.engine.storage.StagingFolderPreferences
import com.modloader.engine.factory.ProfileScopedEngineFactory
import com.modloader.ui.workflow.InstallReplacementRecoveryEngineAdapter
import com.modloader.ui.workflow.InstallReplacementStartupWorkflow
import com.modloader.ui.workflow.ArchiveImportEngineAdapter
import com.modloader.engine.deploy.health.DeploymentHealthProjector

/** Retains the existing UI/workflow graph, never an Activity or native window. */
internal class SessionViewModel @JvmOverloads constructor(
    application: Application,
    // Optional application-independent engine boundary for controlled lifecycle tests.
    private val pendingInstallerEngineFactory: (() -> PendingInstallerEngine?)? = null
) : AndroidViewModel(application),
    MainActivityUiState by MutableMainActivityUiState() {

    companion object {
        private const val TAG = "ModLoader2"
        private const val STATE_DISMISSED_ATTENTION_IDS =
            "ml2.dismissed_attention_ids"
        private const val STATE_SUPPRESSED_ATTENTION_PROMPT_IDS =
            "ml2.suppressed_attention_prompt_ids"
    }
    private val applicationContext: Context = application
    private val filesDir = application.filesDir
    private val packageManager = application.packageManager
    private val packageName = application.packageName
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun notifyToast(message: String) {
        runOnUiThread { showToast(message) }
    }

    var settingsRequested by mutableStateOf(false)
        private set
    var pendingDeleteMod by mutableStateOf<Mod?>(null)
        private set
    private var pendingDeleteContext: Pair<String?, GameConfigurationInput>? = null
    var pendingSupportReportFile by mutableStateOf<File?>(null)
        private set
    private var pendingSupportReportContext: Pair<String?, GameConfigurationInput>? = null

    /**
     * Archives chosen from the system picker. A single installer session can run at a time, so
     * extras wait here and are advanced after install, cancellation or failure.
     */
    private val pendingArchiveImports = ArrayDeque<Uri>()

    fun importPickedArchives(uris: List<Uri>) {
        if (uris.isEmpty()) return
        runOnUiThread {
            pendingArchiveImports.addAll(uris)
            pendingArchiveImportCount = pendingArchiveImports.size
            advanceArchiveImportQueue()
        }
    }

    /** Replaces the picked mod's files with a newly chosen archive, keeping its priority. */
    fun importPickedUpdateArchive(uri: Uri, targetModId: String) {
        if (targetModId.isBlank()) return
        archiveImportWorkflowController.handleImportedUriForUpdate(
            uri = uri,
            displayName = displayNameForUri(uri),
            targetModId = targetModId
        )
    }

    private fun advanceArchiveImportQueue() {
        if (operationInProgress || archiveImportInProgress ||
            activityThreadRunner.isOperationAdmitted ||
            pendingArchiveInstall != null || showInstallerDialog) {
            return
        }
        val uri = pendingArchiveImports.firstOrNull()
        if (uri == null) {
            pendingArchiveImportCount = 0
            return
        }
        val accepted = archiveImportWorkflowController.handleImportedUri(
            uri = uri,
            displayName = displayNameForUri(uri)
        )
        if (accepted) pendingArchiveImports.removeFirst()
        pendingArchiveImportCount = pendingArchiveImports.size
    }

    private fun displayNameForUri(uri: Uri): String {
        runCatching {
            applicationContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { return it }
                    }
                }
            }
        }
        return uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "imported_mod.zip"
    }

    private fun getExternalFilesDir(type: String?) = applicationContext.getExternalFilesDir(type)
    private fun getSharedPreferences(name: String, mode: Int) = applicationContext.getSharedPreferences(name, mode)

    private val stagingFolderPreferences by lazy {
        StagingFolderPreferences(
            getSharedPreferences(StagingFolderPreferences.PREFERENCES_NAME, Context.MODE_PRIVATE)
        )
    }

    /** Last game folder per game, shared across that game's profiles. */
    private val gameFolderPreferences by lazy {
        GameFolderPreferences(
            getSharedPreferences(GameFolderPreferences.PREFERENCES_NAME, Context.MODE_PRIVATE)
        )
    }

    private fun storedGameFolder(gameId: String): StoredGameFolder? =
        gameFolderPreferences.get(gameId)

    private var lastPublishedManifestSignature: String? = null

    /**
     * Publishes the current game and folder for the companion apps. Called when
     * a game folder is set and on resume; unchanged selections are not rewritten.
     */
    private fun publishCurrentGame() {
        val root = rootTargetPathText
        if (root.isBlank()) return
        val sharedRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }
            .getOrNull() ?: return
        val profileId = activeProfileId.orEmpty()
        val profileName = activeProfileName
        val modsFolderPath = File(
            internalBaseDir(),
            "profiles/${profileStoragePaths.getActiveProfileStorageKey()}/mods"
        ).absolutePath
        val manifest = CurrentGameManifest(
            gameId = selectedGameId,
            gameDisplayName = GameCatalog.displayName(selectedGameId),
            gameRootPath = root,
            dataPath = targetPathText,
            portPath = File(root, "port").absolutePath,
            pluginsFolderPath = GamePlatforms.portPluginsFolder(
                File(root, "port"),
                selectedGameId
            ).absolutePath,
            updatedAtMillis = System.currentTimeMillis(),
            profileId = profileId,
            profileName = profileName,
            modsFolderPath = modsFolderPath
        )
        val signature = manifest.signature()
        if (signature == lastPublishedManifestSignature) return
        lastPublishedManifestSignature = signature
        Thread {
            CurrentGameManifest.write(sharedRoot, manifest)
            // Second access path: broadcast the same data to the companions.
            CurrentGameIntent.broadcast(
                applicationContext,
                CurrentGameIntentData.from(manifest, sharedRoot),
                CompanionToolCatalog.tools.map { it.packageName }
            )
        }.start()
    }

    /** True once the user dismissed the storage-folder prompt for this session. */
    private var stagingPromptDismissed = false

    /** The user-chosen ML2 data root, or null while app-private storage is still in use. */
    private fun stagingRootOrNull(): File? =
        stagingFolderPreferences.getStagingRootPath()?.let(::File)

    /** Base for external-style data: state, downloads, deploy target and logs. */
    private fun dataBaseDir(): File? = stagingRootOrNull() ?: getExternalFilesDir(null)

    /** Base for internal-style data: staged mods, legacy mods and operation history. */
    private fun internalBaseDir(): File = stagingRootOrNull() ?: filesDir

    private fun refreshStagingFolderState() {
        val rootPath = stagingFolderPreferences.getStagingRootPath().orEmpty()
        stagingFolderPath = rootPath
        stagingFolderSetupRequired =
            allFilesAccessManager.isGranted() && rootPath.isBlank() && !stagingPromptDismissed
    }

    private fun dismissStagingFolderSetup() {
        stagingPromptDismissed = true
        stagingFolderSetupRequired = false
    }

    private val stagingStorageMigrator by lazy {
        StagingStorageMigrator(
            internalBaseDirProvider = { filesDir },
            externalBaseDirProvider = { getExternalFilesDir(null) },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable ->
                operationReporter.appendError(message, throwable)
            }
        )
    }

    private val stagingProfileScanner = StagingProfileScanner()
    private val stagingRestoreWorkflow = StagingRestoreWorkflow()

    private fun saveStagingFolderPath(path: String) {
        // Dismiss the prompt immediately: migration and profile restore can be
        // slow, and the prompt must not reappear once the folder is chosen.
        runOnUiThread {
            stagingPromptDismissed = true
            stagingFolderSetupRequired = false
        }

        // Drive the app-wide busy bar and grey out actions while the folder is
        // scanned and any existing profiles are restored.
        operationReporter.beginOperation("Detecting profiles in the storage folder...")
        try {
            val newRoot = File(path)
            val previousRoot = stagingFolderPreferences.getStagingRootPath()?.let(::File)
            stagingStorageMigrator.migrateInto(newRoot, previousRoot)
            stagingFolderPreferences.saveStagingRootPath(newRoot.absolutePath)
            restoreStagingProfiles(newRoot)

            runOnUiThread {
                stagingPromptDismissed = true
                refreshStagingFolderState()
                operationReporter.appendLog("Mod storage folder set to ${newRoot.absolutePath}")
            }
        } finally {
            operationReporter.finishOperation("Storage folder ready.")
        }

        // Rebuild the engine graph against the new location so the dashboard and
        // mod library read the data that was just moved.
        dashboardRefreshCoordinator.refresh()
    }

    /**
     * Scans the chosen staging folder for profiles that already exist there and
     * merges them into the saved list, restoring the last active profile. Also
     * records each profile's last deployment so the profile list can show it.
     */
    private fun restoreStagingProfiles(root: File) {
        val discovered = runCatching { stagingProfileScanner.scan(root) }.getOrElse { failure ->
            operationReporter.appendError(
                "Could not scan ${root.absolutePath} for existing profiles: ${failure.message}",
                failure
            )
            return
        }
        if (discovered.isEmpty()) {
            operationReporter.appendLog("No existing profiles found in ${root.absolutePath}.")
            return
        }

        val repository = profileRepositoryFactory.create() ?: return
        val result = stagingRestoreWorkflow.restore(
            repository = StagingRestoreRepositoryAdapter(repository),
            discovered = discovered.map { it.profile }
        )
        result.messages.forEach(operationReporter::appendLog)

        if (result.profiles.isNotEmpty() && result.setupComplete) {
            // Rehydrate the profile list and active profile against the new root.
            profileSessionCoordinator.loadSetupState()
        }
    }

    private fun runOnUiThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post { action() }
    }
    private val allFilesAccessManager by lazy {
        AllFilesAccessManager(applicationContext)
    }
    private val directPathValidator by lazy { DirectPathValidator() }
    private val gameInstallationResolver by lazy { GameInstallationResolver() }
    private val directFolderBrowser by lazy {
        DirectFolderBrowser(
            roots = DirectStorageRootProvider(applicationContext).roots(),
            pathValidator = directPathValidator
        )
    }
    private val directFolderSelectionCoordinator by lazy {
        DirectFolderSelectionCoordinator(
            accessGrantedProvider = { allFilesAccessManager.isGranted() },
            browser = directFolderBrowser,
            pathValidator = directPathValidator,
            currentPathProvider = { mode ->
                when (mode) {
                    FolderPickMode.FirstSetupGameFolder -> setupRootTargetPathText
                    FolderPickMode.ActiveGameFolder -> rootTargetPathText
                    FolderPickMode.NewProfileGameFolder -> newProfileRootPathText
                    FolderPickMode.FirstSetupDataFolder -> setupTargetPathText
                    FolderPickMode.ActiveDataFolder -> targetPathText
                    FolderPickMode.ActiveGameRootFolder -> rootTargetPathText
                    FolderPickMode.NewProfileDataFolder -> newProfileDataPathText
                    FolderPickMode.ArchiveLibraryFolder -> activeProfileId
                        ?.let(archiveFolderPreferences::getSelectedFolderPath)
                        .orEmpty()
                    FolderPickMode.StagingFolder -> stagingFolderPreferences.getStagingRootPath().orEmpty()
                }
            },
            requestAllFilesAccess = { settingsRequested = true },
            handlePickedFolder = { mode, path ->
                folderPickerWorkflowController.handlePickedFolder(mode, path)
            },
            onFolderSelectionAccepted = { mode ->
                if (mode == FolderPickMode.StagingFolder) {
                    // Hide the prompt before the browser closes and the slow
                    // migration/restore runs in the background.
                    stagingPromptDismissed = true
                    stagingFolderSetupRequired = false
                }
            },
            gameInstallationResolver = gameInstallationResolver,
            selectedGameIdProvider = { mode ->
                when (mode) {
                    FolderPickMode.FirstSetupGameFolder -> setupGameId
                    FolderPickMode.ActiveGameFolder -> selectedGameId
                    FolderPickMode.NewProfileGameFolder -> newProfileGameId
                    else -> null
                }
            },
            handlePickedGameInstallation = { mode, installation ->
                folderPickerWorkflowController.handlePickedGameInstallation(mode, installation)
            },
            selectionScopeProvider = { mode ->
                when (mode) {
                    FolderPickMode.StagingFolder -> FolderSelectionScope(null, "staging")
                    else -> FolderSelectionScope(
                        activeProfileId,
                        when (mode) {
                            FolderPickMode.FirstSetupGameFolder,
                            FolderPickMode.FirstSetupDataFolder -> setupGameId
                            FolderPickMode.NewProfileGameFolder,
                            FolderPickMode.NewProfileDataFolder -> newProfileGameId
                            else -> selectedGameId
                        }
                    )
                }
            }
        )
    }
    private val activityThreadRunner by lazy {
        ActivityThreadRunner(
            isOnUiThread = { Looper.myLooper() == Looper.getMainLooper() },
            postToUiThread = { action -> runOnUiThread(action) }
        )
    }
    val isOperationAdmitted: Boolean
        get() = activityThreadRunner.isOperationAdmitted

    private val admittedOperationContext = ThreadLocal<OperationContext>()

    private val gameLoadOrderRules = GamePluginLoadOrderRules()

    /**
     * Auto-detects the Android port folder from the selected game root:
     * <game root>/port, reading Plugins.txt (and loadorder.txt when the game
     * keeps one) from <port>/save/AppData/Local/<game>.
     *
     * Oblivion and Skyrim share the parent folder and differ only by the game
     * name ("Skyrim" vs "Oblivion").
     *
     * This is read-only: nothing is ever written to the port folder. It is
     * derived automatically (like the Data folder) so it survives app relaunch.
     */
    private fun refreshPortFolderState() {
        val root = rootTargetPathText
        if (root.isBlank()) {
            portFolderPath = ""
            portFolderValidationMessage = null
            return
        }

        val relativePath = GamePlatforms.portPluginsRelativePath(selectedGameId)
        val requiresLoadorder = gameLoadOrderRules.find(selectedGameId)?.loadorderTxtMembership != null
        val portDir = File(root, "port")
        val espDir = GamePlatforms.portPluginsFolder(portDir, selectedGameId)
        val pluginsFile = File(espDir, "Plugins.txt")
        val loadorderFile = File(espDir, "loadorder.txt")

        if (portDir.isDirectory && pluginsFile.exists() && (!requiresLoadorder || loadorderFile.exists())) {
            portFolderPath = portDir.absolutePath
            portFolderValidationMessage = null
            operationReporter.appendLog("Port folder auto-detected: $portFolderPath")
        } else {
            portFolderPath = ""
            portFolderValidationMessage = if (portDir.isDirectory) {
                val expected = if (requiresLoadorder) "Plugins.txt/loadorder.txt" else "Plugins.txt"
                "Port folder found but $expected is missing in $relativePath/"
            } else {
                "Port folder not detected at <game root>/port"
            }
        }
    }

    /**
     * Initializes the pending ESP plugin list from the current plugins on first use.
     * Pending enable/disable and reorder edits are accumulated here and only written
     * to the port folder's Plugins.txt / loadorder.txt when savePendingEspOrder() is
     * tapped. Nothing is written to the port folder until then.
     */
    private fun ensurePendingEspPlugins() {
        if (pendingEspPlugins.isNotEmpty()) return
        pendingEspPlugins = visiblePlugins.toMutableList()
        pendingEspHasChanges = false
    }

    fun togglePendingEspPlugin(normalizedPath: String) {
        ensurePendingEspPlugins()
        val mutable = pendingEspPlugins.toMutableList()
        val index = mutable.indexOfFirst { it.normalizedPath == normalizedPath }
        if (index == -1) return
        // Locked official plugins are not user-toggleable.
        if (mutable[index].locked) return
        mutable[index] = mutable[index].copy(enabled = !mutable[index].enabled)
        pendingEspPlugins = mutable
        refreshPendingEspHasChanges()
    }

    fun movePendingEspPluginUp(normalizedPath: String) {
        ensurePendingEspPlugins()
        val mutable = pendingEspPlugins.toMutableList()
        val index = mutable.indexOfFirst { it.normalizedPath == normalizedPath }
        if (index <= 0) return
        // Never move an unlocked plugin across a locked official plugin.
        if (mutable[index].locked || mutable[index - 1].locked) return
        val previous = mutable[index - 1]
        mutable[index - 1] = mutable[index]
        mutable[index] = previous
        pendingEspPlugins = mutable
        refreshPendingEspHasChanges()
    }

    fun movePendingEspPluginDown(normalizedPath: String) {
        ensurePendingEspPlugins()
        val mutable = pendingEspPlugins.toMutableList()
        val index = mutable.indexOfFirst { it.normalizedPath == normalizedPath }
        if (index == -1 || index >= mutable.lastIndex) return
        // Never move an unlocked plugin across a locked official plugin.
        if (mutable[index].locked || mutable[index + 1].locked) return
        val next = mutable[index + 1]
        mutable[index + 1] = mutable[index]
        mutable[index] = next
        pendingEspPlugins = mutable
        refreshPendingEspHasChanges()
    }

    private fun refreshPendingEspHasChanges() {
        // Compare against the same display order the card shows (port load order),
        // not the internal priority numbers.
        val current = visiblePlugins
        pendingEspHasChanges = pendingEspPlugins.map { it.normalizedPath } != current.map { it.normalizedPath } ||
            pendingEspPlugins.any { p ->
                current.firstOrNull { it.normalizedPath == p.normalizedPath }?.enabled != p.enabled
            }
    }

    /**
     * Applies the pending ESP enable/disable and order changes and writes them
     * to the port folder's Plugins.txt / loadorder.txt. Nothing is written until
     * this is called.
     */
    fun savePendingEspOrder(): Boolean {
        ensurePendingEspPlugins()
        if (pendingEspPlugins.isEmpty()) return true

        val portPath = portFolderPath
        if (portPath.isBlank()) {
            operationReporter.appendError(
                "Cannot save ESP order: no port folder detected under the game root.", null
            )
            lastOperationStatus = "ESP order not saved: port folder missing."
            notifyToast("ESP order not saved: no port folder found.")
            return false
        }

        // Re-number the list to the order currently shown in the card.
        val ordered = pendingEspPlugins.mapIndexed { index, plugin ->
            plugin.copy(priority = index + 1)
        }

        try {
            // Keep the app's own plugin list in sync with what is written to the port.
            profileScopedEngineFactory.create()?.let { engine ->
                engine.saveCurrentPlugins(engine.normalizePluginPriorities(ordered))
            }
            writePortPluginFiles(portPath, ordered)
            operationReporter.appendLog("Saved ESP order to $portPath")
            lastOperationStatus = "ESP order saved."
            notifyToast("ESP order saved.")
        } catch (e: Exception) {
            operationReporter.appendError("Could not save ESP order: ${e.message}", e)
            lastOperationStatus = "ESP order save failed."
            notifyToast("ESP order save failed.")
            return false
        }

        // Reset pending state so it re-initializes from the freshly written files.
        pendingEspPlugins = emptyList()
        pendingEspHasChanges = false
        dashboardRefreshCoordinator.refresh()
        return true
    }

    /**
     * Writes the Skyrim LE plugin files in the port folder. Plugins.txt lists
     * only enabled plugins; loadorder.txt lists every plugin in the chosen
     * order. Both use one plugin filename per line, matching the files the
     * Skyrim Android port reads.
     */
    private fun writePortPluginFiles(portPath: String, ordered: List<PluginEntry>) {
        val espDir = GamePlatforms.portPluginsFolder(File(portPath), selectedGameId)
        espDir.mkdirs()

        val activePlugins = ordered.filter { it.enabled }.joinToString("\n") { it.pluginName }
        val loadOrder = ordered.joinToString("\n") { it.pluginName }

        File(espDir, "Plugins.txt").writeText(if (activePlugins.isEmpty()) "" else "$activePlugins\n")
        // Games that order with file timestamps have no loadorder.txt.
        if (gameLoadOrderRules.find(selectedGameId)?.loadorderTxtMembership != null) {
            File(espDir, "loadorder.txt").writeText(if (loadOrder.isEmpty()) "" else "$loadOrder\n")
        }
    }

    private var pendingInstallerOperation: OperationAttempt? = null

    private var manualChoicesCancellation: InstallCancellationController? = null

    private fun handleInstallerAction(action: InstallerDialogAction) {
        if (isOperationAdmitted || operationInProgress) return
        val prepared = pendingArchiveInstall ?: return
        val before = installerChoices
        when (action) {
            is InstallerDialogAction.Name -> installerChoices = before.copy(
                modName = action.value, error = null, showExisting = false, existingAction = ExistingModAction.ASK)
            InstallerDialogAction.Back -> installerChoices = before.copy(page = InstallerPage.NAME, error = null)
            is InstallerDialogAction.SelectFolder -> installerChoices = before.copy(selectedFolder = action.path)
            InstallerDialogAction.DismissConfirmation -> installerChoices = before.copy(
                showExisting = false, showUnrecognized = false,
                allowUnrecognized = false, existingAction = ExistingModAction.ASK)
            InstallerDialogAction.InstallAnyway -> {
                installerChoices = before.copy(showUnrecognized = false, allowUnrecognized = true)
                requestInstallerConfirmation()
            }
            is InstallerDialogAction.Existing -> {
                installerChoices = before.copy(showExisting = false, existingAction = action.action)
                requestInstallerConfirmation()
            }
            InstallerDialogAction.Install -> {
                if (before.page == InstallerPage.NAME && before.proposal == null &&
                    prepared.plan.installerType == InstallerType.MANUAL_DATA_FOLDER) {
                    handleInstallerAction(InstallerDialogAction.ChooseFiles)
                } else if (before.page == InstallerPage.NAME && before.proposal == null && prepared.plan.requiresUserChoice) {
                    installerChoices = before.copy(page = InstallerPage.OPTIONS)
                } else requestInstallerConfirmation()
            }
            InstallerDialogAction.StepBack -> {
                val maxIndex = (prepared.plan.visibleStepNames(pendingInstallerSelectedOptionIds).size - 1).coerceAtLeast(0)
                installerChoices = before.copy(
                    currentStepIndex = (before.currentStepIndex - 1).coerceIn(0, maxIndex),
                    error = null
                )
            }
            InstallerDialogAction.StepNext -> {
                val maxIndex = (prepared.plan.visibleStepNames(pendingInstallerSelectedOptionIds).size - 1).coerceAtLeast(0)
                installerChoices = before.copy(
                    currentStepIndex = (before.currentStepIndex + 1).coerceIn(0, maxIndex),
                    error = null
                )
            }
            else -> {
                val selectedIds = pendingInstallerSelectedOptionIds.toSet()
                val cancellation = InstallCancellationController()
                val busy = before.copy(busy = true)
                installerChoices = busy
                manualChoicesCancellation = cancellation
                val accepted = runSessionOperation(refreshArchives = false) {
                    try {
                        val result = runCatching { editManualInstallerChoices(prepared, before, selectedIds, action, cancellation.signal) }
                        if (result.exceptionOrNull() is InstallCancelledException) {
                            pendingInstallerWorkflow.cancelPendingInstall()
                        } else activityThreadRunner.runOnUiThreadBlocking {
                            if (pendingArchiveInstall === prepared && installerChoices === busy) {
                                result.fold(onSuccess = { (updated, choices) ->
                                    pendingArchiveInstall = updated
                                    installerChoices = choices
                                }, onFailure = { failure ->
                                    installerChoices = before.copy(error = failure.message ?: "Could not read prepared files.")
                                })
                            }
                        }
                    } finally {
                        activityThreadRunner.runOnUiThreadBlocking { manualChoicesCancellation = null }
                    }
                }
                if (!accepted) {
                    installerChoices = before
                    manualChoicesCancellation = null
                }
            }
        }
    }

    private fun requestInstallerConfirmation() {
        val choices = installerChoices
        try {
            requireValidModName(choices.modName)
        } catch (failure: Exception) {
            installerChoices = choices.copy(error = failure.message)
            return
        }
        if (choices.layoutError != null) return
        if (choices.proposal != null && !choices.recognized && !choices.allowUnrecognized) {
            installerChoices = choices.copy(showUnrecognized = true)
            return
        }
        val prepared = pendingArchiveInstall ?: return
        // Block the install when the FOMOD selection violates a group constraint
        // (select exactly one / at least one / at most one), mirroring MO2/Vortex.
        val validation = prepared.plan.validateSelections(pendingInstallerSelectedOptionIds)
        if (validation.isNotEmpty()) {
            installerChoices = choices.copy(error = validation.joinToString("\n"))
            return
        }
        installerWorkflowController.finalizeInstall()
    }

    private fun runSessionOperation(
        requireNoPendingInstaller: Boolean = false,
        refreshArchives: Boolean = true,
        preserveHealthEvidence: Boolean = false,
        prepare: () -> Boolean = { true },
        task: () -> Unit
    ): Boolean {
        var context: OperationContext? = null
        val accepted = activityThreadRunner.runExclusiveInBackground(
            beforeSchedule = {
                val allowed = !requireNoPendingInstaller || captureOnUiThread { pendingArchiveInstall == null }
                if (allowed && prepare()) {
                    captureOnUiThread {
                        context = captureOperationContext()
                        if (!preserveHealthEvidence) {
                            deploymentHealth = deploymentHealth?.let(DeploymentHealthProjector::invalidate)
                        }
                        pendingSupportReportFile = null
                        pendingSupportReportContext = null
                    }
                    true
                } else {
                    false
                }
            },
            onFinished = {
                if (refreshArchives) runOnUiThread { archiveBrowserWorkflow.refreshIfOpen() }
                runOnUiThread { advanceArchiveImportQueue() }
            }
        ) {
            admittedOperationContext.set(checkNotNull(context))
            try {
                loadAndReportOperationHistory()
                task()
            } catch (failure: Throwable) {
                operationReporter.failOperation("Operation failed: ${failure.message}", failure)
            } finally {
                admittedOperationContext.remove()
                // Publish queued state (including pending choices) before another request can own it.
                activityThreadRunner.runOnUiThreadBlocking {}
            }
        }
        if (!accepted) {
            operationReporter.appendLog("Ignoring request: session operation was not admitted.")
        }
        return accepted
    }

    private fun captureOperationContext() = OperationContext(
        activeProfileId, selectedGameId, realDeployEnabledState, targetPathText, rootTargetPathText
    )

    private fun <T> captureOnUiThread(capture: () -> T): T {
        var result: Result<T>? = null
        activityThreadRunner.runOnUiThreadBlocking { result = runCatching(capture) }
        return checkNotNull(result).getOrThrow()
    }

    private val sessionLogWriter by lazy {
        SessionLogWriter { dataBaseDir() }
    }
    private val operationHistory by lazy {
        OperationHistoryRepository(File(internalBaseDir(), "operation-history.json"))
    }
    private var historyReported = false

    private fun loadAndReportOperationHistory() {
        if (historyReported) return
        historyReported = true
        val history = operationHistory.load()
        val presentation = OperationHistoryPresentationMapper.present(history)
        runOnUiThread { operationHistoryPresentation = presentation }
        if (history.availability != OperationHistoryAvailability.AVAILABLE) {
            operationReporter.appendLog(checkNotNull(history.reason))
            return
        }
        operationReporter.appendLog("Recent operation history: ${history.records.size} recorded attempts.")
        history.records.takeLast(3).reversed().forEach { record ->
            val outcome = if (record.interrupted) "Interrupted; outcome unknown" else record.outcome?.name ?: "Outcome unknown"
            val context = if (record.context.unavailable) "context unavailable" else
                "profile=${record.context.profileId ?: "unassigned"}, game=${record.context.gameId}"
            operationReporter.appendLog(
                "RECENT OPERATION [${record.id}]: $outcome; last phase=${record.phase}; $context; " +
                    "updated=${record.updatedAtMillis}; ${record.reason}"
            )
        }
    }

    private val operationReporter: OperationReporter by lazy {
        OperationReporter(
            runOnUiThread = { action -> runOnUiThread(action) },
            currentLogText = { logText },
            updateLogText = { logText = it },
            updateOperationInProgress = { active ->
                operationInProgress = active
                if (!active) advanceArchiveImportQueue()
            },
            updateActiveOperationText = { activeOperationText = it },
            updateLastOperationStatus = { lastOperationStatus = it },
            debugLog = { line -> Log.d(TAG, line) },
            errorLog = { line, throwable ->
                if (throwable == null) {
                    Log.e(TAG, line)
                } else {
                    Log.e(TAG, line, throwable)
                }
            },
            appendLogFile = { line -> sessionLogWriter.append(line) },
            recordAttempt = { record ->
                val before = operationHistory.snapshot
                val after = operationHistory.record(record)
                val presentation = OperationHistoryPresentationMapper.present(after)
                runOnUiThread { operationHistoryPresentation = presentation }
                if (after.availability != OperationHistoryAvailability.AVAILABLE &&
                    (before.availability != after.availability || before.reason != after.reason)) {
                    operationReporter.appendLog(checkNotNull(after.reason))
                }
            }
        )
    }
    private val profileContentInspectionCoordinator by lazy {
        ProfileContentInspectionCoordinator(
            engineProvider = {
                profileScopedEngineFactory.create()?.let(::ProfileContentInspectionEngineAdapter)
            },
            selectedGameIdProvider = { selectedGameId },
            runOnUiThread = { action -> runOnUiThread(action) },
            showModPreview = { preview ->
                selectedModFilePreview = preview
                showModFilePreviewDialog = true
            },
            showOverwriteResult = { result ->
                overwriteEntries = result.entries
                overwriteBaselineExists = result.baselineExists
                overwriteMessage = result.message
                showOverwriteDialog = true
            },
            updateBaselineState = { exists, message ->
                overwriteBaselineExists = exists
                overwriteMessage = message
            },
            updateLastOperationStatus = { status -> lastOperationStatus = status },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) }
        )
    }
    private fun appDiagnosticInfo(): AppDiagnosticInfo {
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        return AppDiagnosticInfo(
            versionName = packageInfo.versionName ?: "unknown",
            versionCode = packageInfo.longVersionCode,
            packageName = packageName,
            androidVersion = android.os.Build.VERSION.RELEASE,
            deviceModel = android.os.Build.MODEL,
            sdkInt = android.os.Build.VERSION.SDK_INT
        )
    }

    private val supportReportCoordinator by lazy {
        SupportReportCoordinator(
            engineProvider = {
                captureOnUiThread {
                    if (activeProfileId == null) null else SupportReportEngineSnapshot(visibleMods, visiblePlugins)
                }
            },
            diagnosticInfoProvider = ::appDiagnosticInfo,
            lastOperationStatusProvider = { lastOperationStatus },
            developerModeEnabledProvider = { developerModeEnabled },
            currentLogTextProvider = { logText },
            sessionLogWriter = sessionLogWriter,
            deploymentHealthProvider = { captureOnUiThread { currentDeploymentHealth() } },
            diagnosticsProvider = {
                val provenance = runCatching {
                    applicationContext.assets.open("ml2-build-provenance.json").bufferedReader().use {
                        SupportDiagnostics.readBuildProvenance(it.readText())
                    }
                }.getOrDefault(emptyMap())
                captureOnUiThread {
                    SupportDiagnostics(
                        context = captureOperationContext(), profileName = activeProfileName,
                        history = operationHistory.snapshot, archive = archiveBrowserState.inspection,
                        allFilesAccess = allFilesAccessManager.state(), buildProvenance = provenance
                    )
                }
            }
        )
    }
    private val pluginSynchronizationWorkflow by lazy {
        PluginSynchronizationWorkflow { message -> operationReporter.appendLog(message) }
    }
    private val pluginSyncWorkflowController = PluginSyncWorkflowController(
        createEngine = { profileScopedEngineFactory.create() },
        syncPluginsFromCurrentState = { engine -> syncPluginsFromCurrentState(engine) },
        refreshDashboard = { dashboardRefreshCoordinator.refreshBlocking() }
    )
    private val pluginManagementWorkflow by lazy {
        PluginManagementWorkflow(
            createEngine = {
                profileScopedEngineFactory.create()?.let { engine ->
                    PluginManagementEngineAdapter(
                        engine = engine,
                        syncPlugins = { syncPluginsFromCurrentState(engine) }
                    )
                }
            },
            isOperationInProgress = { operationInProgress },
            beginOperation = { text ->
                operationReporter.beginRecordedOperation(OperationKind.PLUGIN_OUTPUT, checkNotNull(admittedOperationContext.get()), text)
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            updateLastOperationStatus = { status -> lastOperationStatus = status },
            selectedGameIdProvider = { selectedGameId },
            refreshDashboard = dashboardRefreshCoordinator::refresh
        )
    }

    private val pluginActionWorkflowController by lazy {
        PluginActionWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            writeLoadOrderFiles = { pluginManagementWorkflow.writeLoadOrderFiles() },
            togglePluginEnabled = { normalizedPath ->
                pluginManagementWorkflow.togglePluginEnabled(normalizedPath)
            },
            movePluginUp = { normalizedPath ->
                pluginManagementWorkflow.movePluginUp(normalizedPath)
            },
            movePluginDown = { normalizedPath ->
                pluginManagementWorkflow.movePluginDown(normalizedPath)
            },
            applyPluginOrder = { orderedPluginPaths ->
                pluginManagementWorkflow.applyPluginOrder(orderedPluginPaths)
            },
            applyEspOrder = { orderedPluginPaths ->
                pluginManagementWorkflow.applyPluginOrder(orderedPluginPaths)
            },
            autoSortPlugins = { pluginManagementWorkflow.autoSortPlugins() },
            setPluginLoadAfter = { normalizedPath, targets ->
                pluginManagementWorkflow.setPluginLoadAfter(normalizedPath, targets)
            }
        )
    }
    private val pendingInstallerWorkflowOwner: Lazy<PendingInstallerWorkflow> = lazy {
        PendingInstallerWorkflow(
            pendingSessionProvider = {
                pendingArchiveInstall?.let { prepared ->
                    PendingInstallerSession(
                        prepared = prepared.copy(confirmation = ArchiveInstallConfirmation(
                            modName = installerChoices.modName.ifBlank { prepared.modName },
                            manualLayout = installerChoices.proposal,
                            allowUnrecognizedLayout = installerChoices.allowUnrecognized,
                            existingModAction = installerChoices.existingAction
                        )),
                        archiveRecordId = pendingInstallerArchiveRecordId,
                        selectedOptionIds = pendingInstallerSelectedOptionIds,
                        operation = pendingInstallerOperation
                    )
                }
            },
            isOperationInProgress = { operationInProgress },
            createEngine = pendingInstallerEngineFactory ?: {
                profileScopedEngineFactory.create()?.let { engine ->
                    PendingInstallerEngineAdapter(
                        engine = engine,
                        syncPlugins = { syncPluginsFromCurrentState(engine) },
                        appendRoutingSummary = { mod ->
                            developerDiagnosticsCoordinator.appendInstalledModRoutingSummary(DeveloperDiagnosticsEngineAdapter(engine), mod)
                        }
                    )
                }
            },
            beginOperation = { previous, message ->
                operationReporter.continueArchiveInstall(previous, checkNotNull(admittedOperationContext.get()), message)
            },
            updatePendingOperation = { operation ->
                activityThreadRunner.runOnUiThreadBlocking { pendingInstallerOperation = operation }
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            updateLastOperationStatus = { status -> lastOperationStatus = status },
            updateSelectedOptionIds = { selectedOptionIds ->
                pendingInstallerSelectedOptionIds = selectedOptionIds
            },
            clearPendingInstallerState = {
                runOnUiThread {
                    pendingArchiveInstall = null
                    pendingInstallerOperation = null
                    pendingInstallerArchiveRecordId = null
                    pendingInstallerSelectedOptionIds = emptySet()
                    installerChoices = InstallerDialogState()
                    showInstallerDialog = false
                    installerDialogFullscreen = false
                    installCollisionNotice = emptyList()
                }
            },
            refreshDashboard = {
                dashboardRefreshCoordinator.refresh()
                archiveBrowserWorkflow.refreshIfOpen()
            },
            showToast = ::notifyToast,
            onExistingInstall = {
                runOnUiThread { installerChoices = installerChoices.copy(showExisting = true) }
            },
            onFinalizationFailure = { message ->
                runOnUiThread { installerChoices = installerChoices.copy(error = message) }
            }
        )
    }
    private val pendingInstallerWorkflow by pendingInstallerWorkflowOwner

    private val installerWorkflowController by lazy {
        InstallerWorkflowController(
            finalizeInstallerInstall = {
                var finalization: PendingInstallerWorkflow.Finalization? = null
                try {
                    runSessionOperation(
                        prepare = {
                            if (pendingInstallerOperation?.snapshot()?.context?.let { it != captureOperationContext() } == true) {
                                installerChoices = installerChoices.copy(error = "The profile or game target changed. Cancel and install again.")
                                false
                            } else {
                                finalization = pendingInstallerWorkflow.prepareFinalization()
                                finalization != null
                            }
                        }
                    ) { checkNotNull(finalization).run() }
                } catch (failure: Throwable) {
                    finalization?.abandon()
                    throw failure
                }
            },
            cancelInstallerInstall = {
                val editing = manualChoicesCancellation
                if (editing != null) {
                    editing.cancel()
                    lastOperationStatus = "Cancelling installer..."
                } else if (!pendingInstallerWorkflow.cancelActiveInstall()) {
                    runSessionOperation { pendingInstallerWorkflow.cancelPendingInstall() }
                }
            },
            toggleInstallerOption = { optionId ->
                if (!isOperationAdmitted && !operationInProgress) pendingInstallerWorkflow.toggleOption(optionId)
            },
            handleInstallerAction = ::handleInstallerAction
        )
    }
    private fun <T> withProfileLoading(statusText: String, block: () -> T): T {
        runOnUiThread {
            profileSwitchStatusText = statusText
            profileSwitchLoading = true
        }
        return try {
            block()
        } finally {
            runOnUiThread {
                profileSwitchLoading = false
                profileSwitchStatusText = ""
            }
        }
    }

    private val profileWorkflowController by lazy {
        ProfileWorkflowController(
            runInBackground = { task -> runSessionOperation(requireNoPendingInstaller = true, task = task) },
            prepareFirstSetup = {
                captureFirstSetupInput().let { input -> { profileManagementWorkflow.completeFirstSetup(input) } }
            },
            prepareAdditionalProfile = {
                captureAdditionalProfileInput().let { input ->
                    {
                        withProfileLoading("Creating profile...") {
                            profileManagementWorkflow.createAdditionalProfile(input)
                        }
                    }
                }
            },
            switchActiveProfile = { profileId ->
                withProfileLoading("Switching profile...") {
                    profileManagementWorkflow.switchActiveProfile(profileId)
                }
            },
            deleteProfileAction = { profileId -> profileManagementWorkflow.deleteProfile(profileId) },
            saveDashboardSettings = { profileManagementWorkflow.saveDashboardSettings() },
            exportProfileAction = { exportActiveProfile() }
        )
    }
    private fun captureFirstSetupInput(): FirstSetupInput = captureOnUiThread {
        FirstSetupInput(
            profileNameText = profileNameText,
            gameId = setupGameId,
            targetDataPath = setupTargetPathText,
            realDeployEnabled = DeploymentConfigUiMapper.isGameInstallationResolved(
                setupRootTargetPathText, setupTargetPathText
            ),
            targetRootPath = setupRootTargetPathText
        )
    }

    private fun captureAdditionalProfileInput(): AdditionalProfileInput = captureOnUiThread {
        AdditionalProfileInput(
            profileNameText = newProfileNameText,
            gameId = newProfileGameId,
            targetDataPath = newProfileDataPathText,
            realDeployEnabled = DeploymentConfigUiMapper.isGameInstallationResolved(
                newProfileRootPathText, newProfileDataPathText
            ),
            targetRootPath = newProfileRootPathText
        )
    }

    private val profileManagementWorkflow by lazy {
        ProfileManagementWorkflow(
            repositoryProvider = { profileRepositoryFactory.create() },
            gameDisplayNameProvider = GameCatalog::displayName,
            firstSetupInputProvider = ::captureFirstSetupInput,
            additionalProfileInputProvider = ::captureAdditionalProfileInput,
            activeProfileIdProvider = { activeProfileId },
            dashboardProfileInputProvider = { captureOnUiThread {
                DashboardProfileInput(
                    targetPathText = targetPathText,
                    rootTargetPathText = rootTargetPathText,
                    realDeployEnabled = realDeployEnabledState,
                    dataPathReselectionRequired = dataPathReselectionRequired,
                    rootPathReselectionRequired = rootPathReselectionRequired
                )
            } },
            applyFirstSetupUiState = { profiles, profile ->
                activityThreadRunner.runOnUiThreadBlocking {
                    setupComplete = true
                    activeProfileId = profile.profileId
                    activeProfileName = ProfileConfigUiMapper.displayName(profile)
                    profileOptions = profiles

                    profileSessionCoordinator.applyProfileConfigUiState(
                        ProfileConfigUiMapper.fromProfile(profile)
                    )
                    archiveBrowserWorkflow.onProfileChanged()
                    publishCurrentGame()
                }
            },
            applyCreatedProfileUiState = { profiles, profile ->
                activityThreadRunner.runOnUiThreadBlocking {
                    profileOptions = profiles
                    activeProfileId = profile.profileId
                    activeProfileName = ProfileConfigUiMapper.displayName(profile)
                    profileSessionCoordinator.applyProfileConfigUiState(
                        ProfileConfigUiMapper.fromProfile(profile)
                    )
                    visibleMods = emptyList()
                    visiblePlugins = emptyList()
                    pendingEspPlugins = emptyList()
                    pendingEspHasChanges = false
                    visibleModContentIndexes = emptyMap()
                    visibleModFlags = emptyMap()

                    newProfileNameText = ""
                    newProfileDataPathText = ""
                    newProfileRootPathText = ""
                    showProfileDialog = false
                    archiveBrowserWorkflow.onProfileChanged()
                    publishCurrentGame()
                }
            },
            applySwitchedProfileUiState = { profile ->
                activityThreadRunner.runOnUiThreadBlocking {
                    activeProfileId = profile.profileId
                    activeProfileName = ProfileConfigUiMapper.displayName(profile)
                    profileSessionCoordinator.applyProfileConfigUiState(
                        ProfileConfigUiMapper.fromProfile(profile)
                    )
                    visibleMods = emptyList()
                    visiblePlugins = emptyList()
                    pendingEspPlugins = emptyList()
                    pendingEspHasChanges = false
                    visibleModContentIndexes = emptyMap()
                    visibleModFlags = emptyMap()
                    archiveBrowserWorkflow.onProfileChanged()
                    publishCurrentGame()
                }
            },
            applySavedProfileUiState = { profiles, updatedProfile ->
                runOnUiThread {
                    profileOptions = profiles
                    activeProfileName = ProfileConfigUiMapper.displayName(updatedProfile)
                    publishCurrentGame()
                }
            },
            applyDeletedProfileUiStateAsync = { profiles, newActiveProfile ->
                runOnUiThread {
                    profileOptions = profiles
                    activeProfileId = newActiveProfile?.profileId
                    activeProfileName = newActiveProfile?.let(ProfileConfigUiMapper::displayName)
                        ?: "No profile"
                    setupComplete = profiles.isNotEmpty()

                    if (newActiveProfile != null) {
                        profileSessionCoordinator.applyProfileConfigUiState(
                            ProfileConfigUiMapper.fromProfile(newActiveProfile)
                        )
                    } else {
                        profileSessionCoordinator.applyProfileConfigUiState(
                            ProfileConfigUiMapper.emptyState()
                        )
                        visiblePlugins = emptyList()
                        pendingEspPlugins = emptyList()
                        pendingEspHasChanges = false
                    }
                    archiveBrowserWorkflow.onProfileChanged()
                    publishCurrentGame()
                }
            },
            applyDeletedProfileUiStateBlocking = { profiles, newActiveProfile ->
                activityThreadRunner.runOnUiThreadBlocking {
                    profileOptions = profiles
                    activeProfileId = newActiveProfile?.profileId
                    activeProfileName = newActiveProfile?.let(ProfileConfigUiMapper::displayName)
                        ?: "No profile"
                    setupComplete = profiles.isNotEmpty()

                    if (newActiveProfile != null) {
                        profileSessionCoordinator.applyProfileConfigUiState(
                            ProfileConfigUiMapper.fromProfile(newActiveProfile)
                        )
                    } else {
                        profileSessionCoordinator.applyProfileConfigUiState(
                            ProfileConfigUiMapper.emptyState()
                        )
                        showProfileDialog = false
                    }

                    archiveBrowserWorkflow.onProfileChanged()
                    publishCurrentGame()
                    visibleMods = emptyList()
                    visiblePlugins = emptyList()
                    pendingEspPlugins = emptyList()
                    pendingEspHasChanges = false
                    visibleModContentIndexes = emptyMap()
                    visibleModFlags = emptyMap()
                }
            },
            saveSelectedGameConfigFromUi = { profileSessionCoordinator.saveSelectedGameConfigFromUi() },
            loadSelectedGameConfigIntoUi = { profileSessionCoordinator.loadSelectedGameConfigIntoUi() },
            recoverActiveProfile = {
                createInstallReplacementRecoveryEngine()?.let { recoveryEngine ->
                    installReplacementStartupWorkflow.checkStartup(
                        recoveryEngine,
                        profileId = recoveryEngine.profileId,
                        gameId = recoveryEngine.gameId
                    )
                }
            },
            syncPluginsFromCurrentState = {
                val engine = profileScopedEngineFactory.create()
                if (engine != null) {
                    syncPluginsFromCurrentState(engine)
                }
            },
            refreshDashboard = dashboardRefreshCoordinator::refresh,
            createSwitchEngine = {
                profileScopedEngineFactory.create()?.let { engine ->
                    ProfileSwitchEngineAdapter(
                        engine = engine,
                        syncPluginsAction = { syncPluginsFromCurrentState(engine) }
                    )
                }
            },
            savePendingEspOrder = ::savePendingEspOrder,
            beginOperation = { message -> operationReporter.beginOperation(message) },
            finishOperation = { message -> operationReporter.finishOperation(message) },
            failOperation = { message, throwable ->
                operationReporter.failOperation(message, throwable)
            },
            closeProfileDialog = {
                activityThreadRunner.runOnUiThreadBlocking { showProfileDialog = false }
            },
            deleteProfileStorage = { profileId ->
                val externalBaseDir = dataBaseDir()
                if (externalBaseDir == null) {
                    operationReporter.appendError(
                        "Could not delete profile files: external files directory is null."
                    )
                    false
                } else {
                    profileStoragePaths.deleteProfileStorage(profileId, externalBaseDir)
                }
            },
            writeImportedProfileState = { profileId, bundle, sourceModsDir ->
                val externalBaseDir = dataBaseDir()
                    ?: throw IllegalStateException("External files directory is unavailable.")
                ProfileBundleStateWriter(profileStoragePaths).write(
                    externalBaseDir = externalBaseDir,
                    profileId = profileId,
                    bundle = bundle,
                    sourceModsDir = sourceModsDir
                )
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message -> operationReporter.appendError(message) },
            updateLastOperationStatus = { status -> lastOperationStatus = status }
        )
    }
    private val modManagementWorkflow by lazy {
        ModManagementWorkflow(
            withEngine = { action ->
                val engine = profileScopedEngineFactory.create()
                if (engine != null) {
                    action(
                        ModManagementEngineAdapter(
                            engine = engine,
                            syncPlugins = { syncPluginsFromCurrentState(engine) }
                        )
                    )
                }
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            updateLastOperationStatus = { status -> lastOperationStatus = status },
            refreshDashboard = { dashboardRefreshCoordinator.refreshBlocking() },
            showToast = ::notifyToast
        )
    }
    private val modActionWorkflowController by lazy {
        ModActionWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            onToggleModEnabled = { modId ->
                runTrackedOperation("Updating mod…", "Mod updated.") {
                    modManagementWorkflow.toggleModEnabled(modId)
                }
            },
            onMoveModUp = { modId ->
                runTrackedOperation("Reordering mods…", "Mod order updated.") {
                    modManagementWorkflow.moveModUp(modId)
                }
            },
            onMoveModDown = { modId ->
                runTrackedOperation("Reordering mods…", "Mod order updated.") {
                    modManagementWorkflow.moveModDown(modId)
                }
            },
            onMoveModToPosition = { modId, position ->
                runTrackedOperation("Reordering mods…", "Mod order updated.") {
                    modManagementWorkflow.moveModToPosition(modId, position)
                }
            },
            onSetAllModsEnabled = { enabled ->
                runTrackedOperation(
                    if (enabled) "Enabling all mods…" else "Disabling all mods…",
                    "Mods updated."
                ) {
                    modManagementWorkflow.setAllModsEnabled(enabled)
                }
            },
            onSetModsEnabled = { modIds, enabled ->
                runTrackedOperation(
                    if (enabled) "Enabling selected mods…" else "Disabling selected mods…",
                    "Mods updated."
                ) {
                    modManagementWorkflow.setModsEnabled(modIds, enabled)
                }
            },
            onRequestDeleteMod = { mod -> showDeleteConfirmDialog(mod) },
            onViewModFiles = { modId ->
                runTrackedOperation("Reading mod files…", "Mod files ready.") {
                    profileContentInspectionCoordinator.openModFilePreview(modId)
                }
            },
            onApplyModOrder = { orderedModIds ->
                runTrackedOperation("Applying mod order…", "Mod order applied.") {
                    modManagementWorkflow.applyModOrder(orderedModIds)
                }
            },
            onAddEmptyMod = { name ->
                runTrackedOperation("Adding empty mod…", "Empty mod added.") {
                    modManagementWorkflow.addEmptyMod(name)
                }
            }
        )
    }
    private val archiveImportWorkflowController: ArchiveImportWorkflowController by lazy {
        ArchiveImportWorkflowController(
            appendLog = { message -> operationReporter.appendLog(message) },
            runInBackground = { task -> runSessionOperation(requireNoPendingInstaller = true, task = task) },
            handleImportedArchive = { file -> archiveImportExecutionWorkflow.importArchive(file) },
            handleImportedArchiveUri = { uri, displayName ->
                archiveImportExecutionWorkflow.importArchive(uri, displayName)
            },
            handleImportedArchiveUriForUpdate = { uri, displayName, targetModId ->
                archiveImportExecutionWorkflow.importArchiveForUpdate(uri, displayName, targetModId)
            }
        )
    }
    private val folderPickerWorkflowController by lazy {
        FolderPickerWorkflowController(
            runInBackground = { task -> runSessionOperation(requireNoPendingInstaller = true, task = task) },
            saveFirstSetupDataPath = { path ->
                runOnUiThread {
                    setupTargetPathText = path
                    selectedDataPathText = path
                }
            },
            savePickedDataFolderToSelectedGameConfig = selectedFolderConfigurationCoordinator::saveDataFolder,
            savePickedRootFolderToSelectedGameConfig = selectedFolderConfigurationCoordinator::saveGameRoot,
            setNewProfileDataPathText = { path ->
                runOnUiThread {
                    newProfileDataPathText = path
                }
            },
            saveArchiveLibraryPath = { path ->
                archiveBrowserWorkflow.selectFolder(path)
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            saveFirstSetupGameInstallation = { installation ->
                runOnUiThread {
                    if (setupGameId == installation.gameId) {
                        setupRootTargetPathText = installation.gameRootPath
                        setupTargetPathText = installation.dataPath
                    }
                }
            },
            saveActiveGameInstallation = { installation ->
                runOnUiThread {
                    selectedFolderConfigurationCoordinator.saveGameInstallation(installation)
                    refreshPortFolderState()
                }
            },
            setNewProfileGameInstallation = { installation ->
                runOnUiThread {
                    if (newProfileGameId == installation.gameId) {
                        newProfileRootPathText = installation.gameRootPath
                        newProfileDataPathText = installation.dataPath
                    }
                }
            },
            saveStagingFolderPath = ::saveStagingFolderPath
        )
    }
    private val dashboardRefreshWorkflow = DashboardRefreshWorkflow()
    private val gameConfigurationWorkflow = GameConfigurationWorkflow()
    private val profileStartupWorkflow = ProfileStartupWorkflow()
    private val priorityNormalizationWorkflow by lazy {
        PriorityNormalizationWorkflow { message -> operationReporter.appendLog(message) }
    }
    private val deploymentExecutionWorkflow by lazy {
        DeploymentExecutionWorkflow(
            isOperationInProgress = { operationInProgress },
            selectedGameIdProvider = { selectedGameId },
            simulatedDataTargetPathProvider = {
                File(
                    dataBaseDir(),
                    "deploy_target/profiles/${profileStoragePaths.getActiveProfileStorageKey()}/$selectedGameId/Data"
                ).absolutePath
            },
            saveActiveProfile = {
                profileManagementWorkflow.saveActiveProfileFromDashboard()
            },
            saveSelectedGameConfig = {
                profileSessionCoordinator.saveSelectedGameConfigFromUi()
            },
            createEngine = {
                profileScopedEngineFactory.create()?.let { engine ->
                    DeploymentExecutionEngineAdapter(
                        engine = engine,
                        syncPluginsAction = { syncPluginsFromCurrentState(engine) }
                    )
                }
            },
            beginOperation = { kind, message ->
                operationReporter.beginRecordedOperation(kind, checkNotNull(admittedOperationContext.get()), message)
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            refreshDashboard = dashboardRefreshCoordinator::refresh,
            markDeployed = { profileManagementWorkflow.markActiveProfileDeployed() },
            showToast = ::notifyToast,
            showDeployPreview = { text ->
                runOnUiThread {
                    deployPreviewText = text
                    showDeployPreviewDialog = true
                }
            },
            onDeployPreviewFinished = {
                runOnUiThread {
                    deployPreviewLoading = false
                    deployPreviewStatusText = ""
                }
            },
            updateDeploymentProgress = { text ->
                runOnUiThread { deploymentProgressText = text }
            },
            updateDeploymentProgressDetail = { text ->
                runOnUiThread { deploymentProgressDetail = text }
            },
            updateDeploymentCanCancel = { canCancel ->
                runOnUiThread { deploymentCanCancel = canCancel }
            },
            showDeploymentDrift = { text ->
                runOnUiThread {
                    deploymentDriftText = text
                    showDeploymentDriftDialog = true
                }
            },
            beginSimpleOperation = { message -> operationReporter.beginOperation(message) },
            finishSimpleOperation = { message -> operationReporter.finishOperation(message) }
        )
    }
    private val deploymentActionWorkflowController by lazy {
        DeploymentActionWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            runDeploy = { deploymentExecutionWorkflow.deploy() },
            runForceFullRedeploy = { deploymentExecutionWorkflow.forceFullRedeploy() },
            runRestoreGameFolder = { deploymentExecutionWorkflow.restoreGameFolder() },
            runPreviewDeploy = { deploymentExecutionWorkflow.previewDeploy() },
            buildDeploymentPlan = { developerDiagnosticsCoordinator.buildDeploymentPlanSummary() },
            runRetryDeploy = { deploymentExecutionWorkflow.retryDeploy() },
            runUndoLastDeployment = { deploymentExecutionWorkflow.undoLastDeployment() },
            runCheckExternalDrift = { deploymentExecutionWorkflow.checkExternalDrift() },
            cancelActiveDeployment = { deploymentExecutionWorkflow.cancelActiveDeployment() }
        )
    }
    private val deployRecoveryWorkflow by lazy {
        DeployRecoveryWorkflow(
            engineProvider = {
                profileScopedEngineFactory.create()?.let(::DeployRecoveryEngineAdapter)
            },
            selectedGameIdProvider = { selectedGameId },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            updateRecoveryState = { warning, attentionRequired ->
                runOnUiThread {
                    if (!attentionRequired) {
                        clearAttentionSessionState(AppAttentionKind.DEPLOY_RECOVERY)
                    }
                    deployRecoveryWarningText = warning
                    deployRecoveryAttentionRequired = attentionRequired
                    deployRecoveryAttentionProfileId =
                        activeProfileId.takeIf { attentionRequired }
                    deployRecoveryAttentionGameId =
                        selectedGameId.takeIf { attentionRequired }
                }
            },
            updateLastOperationStatus = { status -> lastOperationStatus = status },
            refreshDashboard = dashboardRefreshCoordinator::refresh
        )
    }
    private val deployRecoveryWorkflowController by lazy {
        DeployRecoveryWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            showRecoveryDetails = {
                showDeployRecoveryDialog = true
            },
            hideRecoveryDetails = {
                showDeployRecoveryDialog = false
            },
            markDeployRecoveryReviewed = {
                deployRecoveryWorkflow.markReviewed()
            }
        )
    }
    private val developerDiagnosticsCoordinator by lazy {
        DeveloperDiagnosticsCoordinator(
            operationInProgressProvider = { operationInProgress },
            engineProvider = {
                profileScopedEngineFactory.create()?.let(::DeveloperDiagnosticsEngineAdapter)
            },
            selectedGameIdProvider = { selectedGameId },
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            beginOperation = { message -> operationReporter.beginOperation(message) },
            finishOperation = { message -> operationReporter.finishOperation(message) },
            failOperation = { message, throwable -> operationReporter.failOperation(message, throwable) },
            refreshDashboard = dashboardRefreshCoordinator::refresh
        )
    }
    private val developerToolsWorkflowController by lazy {
        DeveloperToolsWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            buildResolvedDataGraph = {
                developerDiagnosticsCoordinator.buildResolvedDataGraphSummary()
            }
        )
    }
    private val overwriteActionWorkflowController by lazy {
        OverwriteActionWorkflowController(
            runInBackground = { task -> runSessionOperation(task = task) },
            openOverwriteFolderPanel = {
                runTrackedOperation("Opening overwrite folder…", "Overwrite folder ready.") {
                    profileContentInspectionCoordinator.openOverwriteFolderPanel()
                }
            },
            closeOverwriteFolderPanel = {
                showOverwriteDialog = false
            },
            deleteOverwriteFiles = { paths ->
                runTrackedOperation("Deleting overwrite files…", "Overwrite files deleted.") {
                    profileContentInspectionCoordinator.deleteOverwriteFiles(paths)
                }
            }
        )
    }
    private val fullscreenPanelActionWorkflowController by lazy {
        FullscreenPanelActionWorkflowController(
            openModsPanel = {
                fullscreenPanel = FullscreenPanel.MODS
            },
            openPluginsPanel = {
                fullscreenPanel = FullscreenPanel.PLUGINS
            },
            closePanel = {
                fullscreenPanel = FullscreenPanel.NONE
            },
            applyModOrder = { orderedModIds ->
                modActionWorkflowController.applyModOrder(orderedModIds)
            },
            applyPluginOrder = { orderedPluginPaths ->
                pluginActionWorkflowController.applyPluginOrder(orderedPluginPaths)
            }
        )
    }
    // Rebuilt on every access so the paths follow a newly chosen staging folder.
    private val profileStoragePaths: ProfileStoragePaths
        get() = ProfileStoragePaths(
            filesDir = internalBaseDir(),
            activeProfileIdProvider = { activeProfileId },
            selectedGameIdProvider = { selectedGameId }
        )

    private fun captureProfileContext(): Pair<String?, GameConfigurationInput> = captureOnUiThread {
        activeProfileId to GameConfigurationInput(
            selectedGameId = selectedGameId,
            targetDataPath = targetPathText,
            realDeployEnabled = realDeployEnabledState,
            targetRootPath = rootTargetPathText,
            dataPathReselectionRequired = dataPathReselectionRequired,
            rootPathReselectionRequired = rootPathReselectionRequired
        )
    }

    private val profileScopedEngineFactory: ProfileScopedEngineFactory
        get() {
            val (profileId, configuration) = captureProfileContext()
            val gameId = configuration.selectedGameId
            return ProfileScopedEngineFactory(
                appContext = applicationContext,
                externalFilesDirProvider = { dataBaseDir() },
                profileStoragePaths = ProfileStoragePaths(
                    filesDir = internalBaseDir(),
                    activeProfileIdProvider = { profileId },
                    selectedGameIdProvider = { gameId }
                ),
                selectedGameIdProvider = { gameId },
                appendError = { message -> operationReporter.appendError(message) }
            )
        }
    private val profileRepositoryFactory by lazy {
        ProfileRepositoryFactory(
            externalFilesDirProvider = { dataBaseDir() },
            appendError = { message -> operationReporter.appendError(message) }
        )
    }

    private val profileSessionCoordinator by lazy {
        ProfileSessionCoordinator(
            state = this,
            profileRepositoryFactory = profileRepositoryFactory,
            profileScopedEngineFactoryProvider = { profileScopedEngineFactory },
            configurationInputProvider = { captureProfileContext().second },
            profileStartupWorkflow = profileStartupWorkflow,
            gameConfigurationWorkflow = gameConfigurationWorkflow,
            runOnUiThreadBlocking = activityThreadRunner::runOnUiThreadBlocking,
            appendLog = operationReporter::appendLog
        )
    }

    private val selectedFolderConfigurationCoordinator by lazy {
        SelectedFolderConfigurationCoordinator(
            state = this,
            runOnUiThreadBlocking = activityThreadRunner::runOnUiThreadBlocking,
            saveSelectedGameConfig = profileSessionCoordinator::saveSelectedGameConfigFromUi,
            saveActiveProfile = profileManagementWorkflow::saveActiveProfileFromDashboard,
            ensureDataBaselineIfMissing = profileContentInspectionCoordinator::ensureDataBaselineIfMissing,
            refreshDashboard = dashboardRefreshCoordinator::refresh,
            appendLog = operationReporter::appendLog,
            onGameInstallationResolved = {
                runOnUiThread {
                    clearAttentionSessionState(
                        AppAttentionKind.GAME_INSTALLATION_RESELECTION
                    )
                }
            },
            recordGameFolder = { gameId, gameRootPath, dataPath ->
                gameFolderPreferences.save(
                    gameId,
                    StoredGameFolder(gameRootPath = gameRootPath, dataPath = dataPath)
                )
                publishCurrentGame()
            }
        )
    }

    private val legacyProfileStorageMigrator by lazy {
        LegacyProfileStorageMigrator(
            filesDir = internalBaseDir(),
            externalFilesDirProvider = { dataBaseDir() },
            activeProfileIdProvider = { activeProfileId },
            profileStoragePaths = profileStoragePaths,
            appendLog = { message -> operationReporter.appendLog(message) },
            appendError = { message, throwable -> operationReporter.appendError(message, throwable) },
            updateLastOperationStatus = { status -> lastOperationStatus = status }
        )
    }

    private val archiveImportFileStore by lazy {
        ArchiveImportFileStore(
            externalFilesDirProvider = { dataBaseDir() },
            appendError = { message -> operationReporter.appendError(message) },
            contentResolver = applicationContext.contentResolver
        )
    }

    private val archiveImportExecutionWorkflowOwner: Lazy<ArchiveImportExecutionWorkflow> = lazy {
        ArchiveImportExecutionWorkflow(
            operationInProgressProvider = {
                operationInProgress
            },
            beginOperation = { message ->
                operationReporter.beginArchiveInstall(checkNotNull(admittedOperationContext.get()), message)
            },
            createEngine = {
                profileScopedEngineFactory
                    .create()
                    ?.let { engine ->
                        ArchiveImportEngineAdapter(
                            engine = engine,
                            syncPluginsFromCurrentState = {
                                syncPluginsFromCurrentState(
                                    engine
                                )
                            },
                            appendRoutingSummary = { mod ->
                                developerDiagnosticsCoordinator
                                    .appendInstalledModRoutingSummary(
                                        DeveloperDiagnosticsEngineAdapter(
                                            engine
                                        ),
                                        mod
                                    )
                            },
                            gameIdProvider = { selectedGameId }
                        )
                    }
            },
            archiveImportFileStore =
                archiveImportFileStore,
            showInstallerChoices = {
                    prepared,
                    archiveRecordId,
                    operation,
                    existingModWarning,
                    manualCollisions ->
                runOnUiThread {
                    pendingArchiveInstall = prepared
                    installerChoices = InstallerDialogState(
                        modName = prepared.modName,
                        existingModWarning = existingModWarning,
                        existingAction = prepared.confirmation?.existingModAction
                            ?: ExistingModAction.ASK
                    )
                    pendingInstallerOperation = operation
                    pendingInstallerArchiveRecordId =
                        archiveRecordId
                    pendingInstallerSelectedOptionIds =
                        prepared.plan
                            .initialSelection()
                    if (manualCollisions.isEmpty()) {
                        showInstallerDialog = true
                        installerDialogFullscreen = false
                    } else {
                        // Warn about hand-installed files first; the installer
                        // dialog opens once the notice is acknowledged.
                        installCollisionNotice = manualCollisions
                    }
                }
            },
            appendLog = { message ->
                operationReporter.appendLog(message)
            },
            appendError = {
                    message,
                    throwable ->
                operationReporter.appendError(
                    message,
                    throwable
                )
            },
            updateLastOperationStatus = { status ->
                runOnUiThread {
                    lastOperationStatus = status
                }
            },
            updateArchiveImportInProgress = { active ->
                runOnUiThread {
                    archiveImportInProgress = active
                    if (!active) advanceArchiveImportQueue()
                }
            },
            inspectionPublisher = { sourcePath ->
                val context = admittedOperationContext.get()
                archiveBrowserWorkflow.captureInspectionPublisher(
                    context?.profileId, sourcePath,
                    isContextCurrent = { context != null && context == captureOperationContext() }
                )
            },
            showToast = ::notifyToast
        )
    }

    private val archiveImportExecutionWorkflow by archiveImportExecutionWorkflowOwner

    private val archiveFolderPreferences by lazy {
        ArchiveFolderPreferences(
            getSharedPreferences(
                ArchiveFolderPreferences.PREFERENCES_NAME,
                Context.MODE_PRIVATE
            )
        )
    }

    private val archiveFolderScanner by lazy {
        ArchiveFolderScanner()
    }

    private val archiveBrowserWorkflow: ArchiveBrowserWorkflow by lazy {
        ArchiveBrowserWorkflow(
            preferences = archiveFolderPreferences,
            activeProfileIdProvider = { activeProfileId },
            runInBackground = { task -> runSessionOperation(refreshArchives = false, task = task) },
            isOperationInProgress = { activityThreadRunner.isOperationAdmitted },
            isBrowserOpen = { fullscreenPanel == FullscreenPanel.ARCHIVES },
            scanFolder = { folderPath -> archiveFolderScanner.scan(folderPath) },
            loadHistory = {
                val engine = profileScopedEngineFactory.create()
                    ?: throw IllegalStateException("Archive browser is unavailable.")
                ArchiveBrowserHistory(
                    records = engine.getDownloadedArchives(),
                    currentMods = engine.getCurrentMods()
                )
            },
            canonicalIdentityForSourcePath = { sourcePath ->
                archiveFolderScanner.canonicalIdentityForPath(sourcePath)
            },
            showFolderSetup = {
                runOnUiThread {
                    showArchiveFolderSetupDialog = true
                }
            },
            showBrowser = {
                runOnUiThread {
                    showArchiveFolderSetupDialog = false
                    fullscreenPanel = FullscreenPanel.ARCHIVES
                }
            },
            updateState = { state ->
                runOnUiThread {
                    archiveBrowserState = state
                }
            },
            installArchivePath = { sourcePath ->
                archiveImportWorkflowController.handleArchivePath(sourcePath)
            },
            appendLog = { message -> operationReporter.appendLog(message) },
            postToUiThread = { action -> runOnUiThread(action) }
        )
    }

    val secondScreenPluginCoordinator by lazy {
        SecondScreenPluginCoordinator(
            appendLog = { message -> operationReporter.appendLog(message) },
            updateLastOperationStatus = { status -> lastOperationStatus = status }
        )
    }

    private val dashboardRefreshExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "ml2-dashboard-refresh").apply { isDaemon = true }
    }

    private val dashboardRefreshCoordinator by lazy {
        DashboardRefreshCoordinator(
            state = this,
            buildResult = { onBaseReady ->
                captureOnUiThread { refreshPortFolderState() }
                val (profileId, gameId, engine) = captureOnUiThread {
                    Triple(activeProfileId.orEmpty(), selectedGameId, profileScopedEngineFactory.create(prepareDirectories = false))
                }
                engine?.let { engine ->
                    val result = dashboardRefreshWorkflow.build(
                        engine = DashboardRefreshEngineAdapter(engine), selectedGameId = gameId,
                        profileId = profileId,
                        portFolderPath = portFolderPath,
                        onBaseReady = onBaseReady
                    )
                    runOnUiThread {
                        if (pendingEspPlugins.isEmpty() && result.plugins.isNotEmpty()) {
                            pendingEspPlugins = result.plugins.toMutableList()
                            pendingEspHasChanges = false
                        }
                    }
                    result
                }
            },
            runOnUiThread = { action -> runOnUiThread(action) },
            appendLog = operationReporter::appendLog,
            dispatch = { task -> dashboardRefreshExecutor.execute(task) }
        )
    }

    private val previewDialogActionWorkflowController by lazy {
        PreviewDialogActionWorkflowController(
            toggleInstallerFullscreen = {
                installerDialogFullscreen = !installerDialogFullscreen
            },
            closeModFilePreview = {
                selectedModFilePreview = null
                showModFilePreviewDialog = false
            }
        )
    }

    private fun createInstallReplacementRecoveryEngine(): InstallReplacementRecoveryEngineAdapter? {
        lateinit var createEngine: () -> InstallReplacementRecoveryEngineAdapter?
        activityThreadRunner.runOnUiThreadBlocking {
            val profileId = activeProfileId
            val gameId = selectedGameId
            val factory = ProfileScopedEngineFactory(
                appContext = applicationContext,
                externalFilesDirProvider = { dataBaseDir() },
                profileStoragePaths = ProfileStoragePaths(
                    filesDir = internalBaseDir(),
                    activeProfileIdProvider = { profileId },
                    selectedGameIdProvider = { gameId }
                ),
                selectedGameIdProvider = { gameId },
                appendError = { message -> operationReporter.appendError(message) }
            )
            createEngine = {
                factory.create()?.let { engine ->
                    InstallReplacementRecoveryEngineAdapter(engine, profileId, gameId)
                }
            }
        }
        // Keep filesystem work off the UI thread, using the captured profile/game throughout.
        return createEngine()
    }

    private val installReplacementStartupWorkflow by lazy {
        InstallReplacementStartupWorkflow(
            appendLog = operationReporter::appendLog,
            appendError = { message ->
                operationReporter.appendError(message)
            },
            onInstallRecoveryAttention = { profileId, gameId, requiresAttention ->
                updateInstallRecoveryAttention(profileId, gameId, requiresAttention)
            },
            postToUiThread = { action -> runOnUiThread(action) }
        )
    }

    private val appStartupCoordinator by lazy {
        AppStartupCoordinator(
            runInBackground = { task -> runSessionOperation(task = task) },
            cleanTemporaryArchives = {
                try {
                    archiveImportFileStore.cleanAbandonedSnapshots()
                } catch (exception: Exception) {
                    operationReporter.appendError("Temporary archive cleanup failed: ${exception.message}", exception)
                }
            },
            loadSetupState = profileSessionCoordinator::loadSetupState,
            migrateLegacyProfileStorage = legacyProfileStorageMigrator::migrateIfNeeded,
            refreshGameOptions = profileSessionCoordinator::refreshGameOptions,
            loadSelectedGameConfig = profileSessionCoordinator::loadSelectedGameConfigIntoUi,
            migratePrioritySpacing = {
                profileScopedEngineFactory.create()?.let { engine ->
                    priorityNormalizationWorkflow.migrateIfNeeded(
                        PriorityNormalizationEngineAdapter(engine)
                    )
                }
            },
            ensureDataBaseline = {
                profileContentInspectionCoordinator.ensureDataBaselineIfMissing("startup")
            },
            createRuntime = ::createInstallReplacementRecoveryEngine,
            checkRecovery = { recoveryEngine ->
                installReplacementStartupWorkflow.checkStartup(
                    recoveryEngine,
                    profileId = recoveryEngine.profileId,
                    gameId = recoveryEngine.gameId
                )

                deployRecoveryWorkflow.checkStartup(
                    DeployRecoveryEngineAdapter(recoveryEngine.engine)
                )
            },
            synchronizePlugins = { recoveryEngine ->
                pluginSyncWorkflowController.syncWithExistingEngineThenRefresh(recoveryEngine?.engine)
            },
            refreshDashboard = {
                dashboardRefreshCoordinator.refreshBlocking()
            },
            appendLog = operationReporter::appendLog,
            onPhase = { phase ->
                val status = when (phase) {
                    StartupPhase.PREPARING -> getApplication<Application>().getString(R.string.startup_preparing)
                    StartupPhase.LOADING_SETTINGS -> getApplication<Application>().getString(R.string.startup_loading_settings)
                    StartupPhase.CHECKING_RECOVERY -> getApplication<Application>().getString(R.string.startup_checking_recovery)
                    StartupPhase.SYNCING_PLUGINS -> getApplication<Application>().getString(R.string.startup_syncing_plugins)
                    StartupPhase.INDEXING_MODS -> getApplication<Application>().getString(R.string.startup_indexing_mods)
                }
                runOnUiThread { startupStatusText = status }
            },
            onComplete = {
                runOnUiThread {
                    startupLoading = false
                    startupStatusText = ""
                }
            }
        )
    }

    // These platform callbacks live only in the Activity's UI bindings, not in
    // this retained graph. Never cache the returned actions here.
    fun buildActions(
        shareLogs: () -> Unit,
        requestAllFilesAccess: () -> Unit,
        pickModArchives: () -> Unit = {},
        onUpdateMod: (Mod) -> Unit = {},
        pickProfileBundle: () -> Unit = {}
    ): DashboardActions =
        DashboardActionBindings(
            state = this,
            archiveBrowserWorkflow = archiveBrowserWorkflow,
            directFolderSelectionCoordinator = directFolderSelectionCoordinator,
            deploymentActionWorkflowController = deploymentActionWorkflowController,
            pluginActionWorkflowController = pluginActionWorkflowController,
            modActionWorkflowController = modActionWorkflowController,
            profileWorkflowController = profileWorkflowController,
            installerWorkflowController = installerWorkflowController,
            previewDialogActionWorkflowController = previewDialogActionWorkflowController,
            secondScreenPluginCoordinator = secondScreenPluginCoordinator,
            fullscreenPanelActionWorkflowController = fullscreenPanelActionWorkflowController,
            overwriteActionWorkflowController = overwriteActionWorkflowController,
            developerToolsWorkflowController = developerToolsWorkflowController,
            deployRecoveryWorkflowController = deployRecoveryWorkflowController,
            selectGame = { gameId ->
                runSessionOperation(requireNoPendingInstaller = true) {
                    activityThreadRunner.runOnUiThreadBlocking { selectedGameId = gameId }
                    profileSessionCoordinator.loadSelectedGameConfigIntoUi()
                    profileContentInspectionCoordinator.ensureDataBaselineIfMissing("selected game changed")
                    pluginSyncWorkflowController.syncWithNewEngineThenRefresh()
                }
            },
            appendLog = operationReporter::appendLog,
            archiveImportExecutionWorkflow =
                archiveImportExecutionWorkflow,
            cleanOldArchiveCopies = ::cleanOldArchiveCopies,
            loadStoredGameFolder = ::storedGameFolder,
            onTogglePendingPlugin = { togglePendingEspPlugin(it) },
            onMovePendingPluginUp = { movePendingEspPluginUp(it) },
            onMovePendingPluginDown = { movePendingEspPluginDown(it) },
            onSaveEspOrder = { savePendingEspOrder() },
            onAutoSortPlugins = pluginActionWorkflowController::autoSortPlugins,
            onSetPluginLoadAfter = pluginActionWorkflowController::setPluginLoadAfter,
            dismissStagingFolderSetup = ::dismissStagingFolderSetup,
            onUpdateMod = onUpdateMod,
            pickProfileBundle = pickProfileBundle,
        ).build(
            shareLogs = shareLogs,
            requestAllFilesAccess = requestAllFilesAccess,
            pickModArchives = pickModArchives
        )

    private fun cleanOldArchiveCopies() {
        runSessionOperation(requireNoPendingInstaller = true) {
            operationReporter.beginOperation("Verifying old ML2 archive copies...")
            check(allFilesAccessManager.isGranted()) { "All-files access is required to verify originals." }
            val base = checkNotNull(dataBaseDir()) { "External files directory is unavailable." }
            val result = LegacyArchiveCleanup(
                base,
                internalBaseDir(),
                selectedFolders = archiveFolderPreferences::selectedFoldersForCleanup,
                report = operationReporter::appendLog
            ).clean()
            operationReporter.finishOperation(
                "Old archive cleanup: ${result.removedFiles} removed (${result.removedBytes} bytes), " +
                    "${result.preservedFiles} preserved. See log for details."
            )
        }
    }

    private fun clearAttentionSessionState(kind: AppAttentionKind) {
        val profileId = activeProfileId ?: return
        val gameId = selectedGameId
        if (gameId.isBlank()) return

        val attentionId = AppAttentionIds.scoped(kind, profileId, gameId)
        dismissedAttentionIds = dismissedAttentionIds - attentionId
        suppressedAttentionPromptIds = suppressedAttentionPromptIds - attentionId
    }

    private fun restoreAttentionSessionState(savedInstanceState: Bundle?) {
        dismissedAttentionIds = savedInstanceState
            ?.getStringArrayList(STATE_DISMISSED_ATTENTION_IDS)
            ?.map(::AppAttentionId)
            ?.toSet()
            .orEmpty()
        suppressedAttentionPromptIds = savedInstanceState
            ?.getStringArrayList(STATE_SUPPRESSED_ATTENTION_PROMPT_IDS)
            ?.map(::AppAttentionId)
            ?.toSet()
            .orEmpty()
    }

    fun initialize(savedInstanceState: Bundle?) {
        refreshAccessState()
        appStartupCoordinator.initialize {
            restoreAttentionSessionState(savedInstanceState)
            startupLoading = true
            startupStatusText = getApplication<Application>().getString(R.string.startup_preparing)
        }
    }

    fun saveAttentionState(outState: Bundle) {
        outState.putStringArrayList(
            STATE_DISMISSED_ATTENTION_IDS,
            ArrayList(dismissedAttentionIds.map { it.value })
        )
        outState.putStringArrayList(
            STATE_SUPPRESSED_ATTENTION_PROMPT_IDS,
            ArrayList(suppressedAttentionPromptIds.map { it.value })
        )
    }

    fun refreshAccessState() {
        directFolderSelectionCoordinator.refreshAccessState()
        refreshStagingFolderState()
    }

    fun onResume() {
        refreshAccessState()
        publishCurrentGame()
        archiveBrowserWorkflow.refreshIfOpen()
    }

    fun dashboardState() = toDashboardUiState(
        secondScreenEnabled = secondScreenPluginCoordinator.enabled,
        allFilesAccessRequired = android.os.Build.VERSION.SDK_INT >= AllFilesAccessPolicy.ANDROID_11_API_LEVEL,
        directFolderState = com.modloader.ui.DirectFolderSelectionUiState(
            allFilesAccessGranted = directFolderSelectionCoordinator.allFilesAccessGranted,
            showBrowser = directFolderSelectionCoordinator.showBrowser,
            browserTitle = directFolderSelectionCoordinator.browserTitle,
            browserRequiresWritable = directFolderSelectionCoordinator.browserRequiresWritable,
            browserState = directFolderSelectionCoordinator.browserState
        )
    )

    /**
     * Runs a background mutation and its follow-up refresh/indexing under the
     * global operation state, so the same busy bar used by deploy, import and
     * install stays visible until indexing finishes and later taps are not
     * silently queued behind it.
     */
    private inline fun runTrackedOperation(
        label: String,
        successText: String,
        block: () -> Unit
    ) {
        operationReporter.beginOperation(label)
        var completed = false
        try {
            block()
            completed = true
        } finally {
            if (completed) {
                operationReporter.finishOperation(successText)
            }
        }
    }

    private fun showDeleteConfirmDialog(mod: Mod) {
        runOnUiThread {
            pendingDeleteContext = captureProfileContext()
            pendingDeleteMod = mod
        }
    }

    fun cancelDelete() {
        pendingDeleteMod = null
        pendingDeleteContext = null
    }

    fun confirmDelete(mod: Mod) {
        if (pendingDeleteMod != mod) return
        if (pendingDeleteContext != captureProfileContext()) {
            cancelDelete()
            operationReporter.appendLog("Ignoring delete confirmation: profile, game or target changed.")
            return
        }
        if (runSessionOperation {
                runTrackedOperation("Deleting mod…", "Delete finished.") {
                    modManagementWorkflow.deleteInstalledMod(mod.id)
                    // Removing the mod's files from the game folder needs a deploy;
                    // run it in the same operation so one busy period covers both.
                    deploymentExecutionWorkflow.deployUnderCallerOperation()
                }
            }) {
            cancelDelete()
        }
    }

    fun consumeSettingsRequest() { settingsRequested = false }

    fun exportActiveProfile() {
        var context: Pair<String?, GameConfigurationInput>? = null
        runSessionOperation(
            refreshArchives = false,
            preserveHealthEvidence = true,
            prepare = {
                context = captureProfileContext()
                true
            }
        ) {
            runTrackedOperation("Exporting profile...", "Profile exported.") {
                val text = profileManagementWorkflow.exportProfileBundle()
                val directory = File(applicationContext.cacheDir, "support-reports")
                check(directory.isDirectory || directory.mkdirs()) {
                    "Could not create export cache directory."
                }
                val file = File.createTempFile("ml2-profile-", ".json", directory)
                try {
                    file.writeText(text)
                    val published = captureOnUiThread {
                        if (context == captureProfileContext()) {
                            pendingSupportReportContext = context
                            pendingSupportReportFile = file
                            true
                        } else {
                            false
                        }
                    }
                    if (!published) file.delete()
                } catch (failure: Throwable) {
                    file.delete()
                    throw failure
                }
            }
        }
    }

    fun importProfileBundle(uri: Uri) {
        runSessionOperation(
            requireNoPendingInstaller = true,
            task = {
                val text = applicationContext.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("Could not read the selected profile bundle.")
                val sourceModsDir = captureOnUiThread {
                    File(profileStoragePaths.getProfileInternalDir(), "mods")
                }
                withProfileLoading("Importing profile...") {
                    profileManagementWorkflow.importProfileBundle(text, sourceModsDir)
                }
            }
        )
    }

    fun requestSupportReport() {
        var context: Pair<String?, GameConfigurationInput>? = null
        runSessionOperation(
            refreshArchives = false,
            preserveHealthEvidence = true,
            prepare = {
                context = captureProfileContext()
                true
            }
        ) {
            val report = supportReportCoordinator.buildShareFile(applicationContext.cacheDir)
            val published = captureOnUiThread {
                if (context == captureProfileContext()) {
                    pendingSupportReportContext = context
                    pendingSupportReportFile = report
                    true
                } else {
                    false
                }
            }
            if (!published) report.delete()
        }
    }

    fun consumeSupportReport(): File? {
        val report = pendingSupportReportFile.takeIf { pendingSupportReportContext == captureProfileContext() }
        pendingSupportReportFile = null
        pendingSupportReportContext = null
        return report
    }
    fun logShareUnavailable(error: RuntimeException) {
        operationReporter.appendError("Could not open Share Logs chooser: ${error.message}", error)
        lastOperationStatus = "Could not open Share Logs. See session log for details."
    }

    fun logSettingsUnavailable(error: Throwable? = null) {
        if (error == null) operationReporter.appendLog("All-files access settings are unavailable on this device.")
        else operationReporter.appendError("All-files access settings are unavailable: ${error.message}", error)
    }

    override fun onCleared() {
        // Configuration recreation does not clear this owner. On final removal,
        // request cooperative cancellation; never interrupt filesystem promotion.
        pendingArchiveImports.clear()
        if (archiveImportExecutionWorkflowOwner.isInitialized()) {
            archiveImportExecutionWorkflow.cancelActiveImport()
        }
        if (pendingInstallerWorkflowOwner.isInitialized()) {
            pendingInstallerWorkflow.cancelActiveInstall()
        }
        dashboardRefreshExecutor.shutdown()
        super.onCleared()
    }


    private fun syncPluginsFromCurrentState(engine: ModEngine) {
        pluginSynchronizationWorkflow.sync(
            engine = PluginSynchronizationEngineAdapter(engine),
            selectedGameId = selectedGameId
        )
        syncPortPluginFiles(engine)
    }

    /**
     * Mirrors the synchronized plugin list into the port folder after installs,
     * deploys, removals and enable/disable changes. Without this the port's
     * Plugins.txt / loadorder.txt keep stale entries and the ESP card keeps
     * showing plugins whose source mod is gone until the app restarts.
     */
    private fun syncPortPluginFiles(engine: ModEngine) {
        val root = captureOnUiThread { rootTargetPathText }
        if (root.isBlank()) return

        val portDir = File(root, "port")
        val espDir = GamePlatforms.portPluginsFolder(portDir, selectedGameId)
        if (!espDir.isDirectory) return

        val plugins = engine.loadPlugins().sortedBy { it.priority }
        if (plugins.isEmpty()) return

        // Only touch the port when the plugin set actually changed. This keeps
        // the user's existing port load order and active flags untouched on
        // ordinary startup/refresh syncs.
        val currentNames = plugins.map { it.pluginName.lowercase() }.toSet()
        if (readPortPluginNames(espDir) == currentNames) return

        try {
            writePortPluginFiles(portDir.absolutePath, plugins)
            operationReporter.appendLog("Port plugin files updated after plugin sync.")
        } catch (e: Exception) {
            operationReporter.appendError("Could not update port plugin files: ${e.message}", e)
        }
    }

    private fun readPortPluginNames(espDir: File): Set<String> {
        val names = mutableSetOf<String>()
        listOf("Plugins.txt", "loadorder.txt").forEach { fileName ->
            val file = File(espDir, fileName)
            if (!file.exists()) return@forEach
            file.readLines()
                .map { it.trim().removePrefix("*").trim().lowercase() }
                .filter { it.isNotBlank() }
                .forEach { names.add(it) }
        }
        return names
    }


}