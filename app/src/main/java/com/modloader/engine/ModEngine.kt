package com.modloader.engine

import android.content.Context
import com.modloader.engine.storage.AndroidStorageCapacityProbe
import com.modloader.engine.storage.ManagedArchiveInventory
import com.modloader.engine.storage.StorageCapacity
import com.modloader.engine.storage.StorageCapacityMeasurement
import com.modloader.engine.storage.StorageCapacityProbe
import com.modloader.engine.storage.StorageDiagnostics
import com.modloader.engine.storage.StorageWriteRequirement
import com.modloader.engine.io.ArchiveImportFileStore
import com.modloader.engine.baseline.DataBaselineSnapshot
import com.modloader.engine.deploy.health.DeploymentHealth
import com.modloader.engine.deploy.health.DeploymentHealthProjector
import com.modloader.engine.deploy.health.DeploymentIntegrityEvidence
import com.modloader.engine.integrity.ManagedContentIntegrity
import com.modloader.engine.integrity.ManagedIntegrityReport
import com.modloader.engine.deploy.DeploymentDriftReport
import com.modloader.engine.deploy.DeploymentProgress
import com.modloader.engine.deploy.ScopedDeploymentResult
import com.modloader.engine.deploy.plan.DeploymentPreflightResult
import com.modloader.engine.deploy.plan.ScopedDeploymentPlan
import com.modloader.engine.download.DownloadedArchiveRecord
import com.modloader.engine.flags.ModFlag
import com.modloader.engine.flags.ModFlagEvaluator
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModFilePreview
import com.modloader.engine.install.PreparedArchiveInstall
import com.modloader.engine.model.DeployScope
import com.modloader.engine.model.FileRecord
import com.modloader.engine.model.GameDeploymentConfig
import com.modloader.engine.model.InstalledModRecord
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModFile
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.overwrite.OverwriteScanResult
import com.modloader.engine.overwrite.OverwriteDeleteResult
import com.modloader.engine.plugins.PluginApplicationResult
import com.modloader.engine.resolve.ResolvedDataGraph
import com.modloader.engine.rules.DeployFileClassifier
import com.modloader.engine.util.PathUtils
import com.modloader.engine.service.DeploymentService
import com.modloader.engine.service.DownloadedArchiveService
import com.modloader.engine.service.ModInspectionService
import com.modloader.engine.service.ModLibraryService
import com.modloader.engine.service.PluginManagementService
import java.io.File
import com.modloader.engine.install.InstallReplacementRecoveryResult
import com.modloader.engine.install.InstallCancellationSignal

class ModEngine(
    private val appContext: Context,
    private val tempDir: File,
    private val modsDir: File,
    private val stateFile: File,
    private val deploymentManifestFile: File,
    private val deployRootDir: File,
    private val gameConfigFile: File,
    private val pluginListFile: File,
    private val pluginsTxtFile: File,
    private val loadorderTxtFile: File,
    private val archiveLibraryDir: File,
    private val downloadedArchiveListFile: File
) {

    private val modFlagEvaluator = ModFlagEvaluator()
    private val modLibraryService = ModLibraryService(
        tempDir = tempDir,
        modsDir = modsDir,
        stateFile = stateFile,
        deploymentManifestFile = deploymentManifestFile,
        deployRootDir = deployRootDir,
        gameConfigFile = gameConfigFile,
        pluginListFile = pluginListFile,
        pluginsTxtFile = pluginsTxtFile,
        loadorderTxtFile = loadorderTxtFile
    )
    private val deploymentService = DeploymentService(
        appFilesDir = appContext.filesDir,
        tempDir = tempDir,
        stateFile = stateFile,
        deploymentManifestFile = deploymentManifestFile,
        deployRootDir = deployRootDir,
        gameConfigFile = gameConfigFile,
        currentDataWinningRecords = modLibraryService::getCurrentDataWinningRecords,
        currentRootWinningRecords = modLibraryService::getCurrentRootWinningRecords,
        storageCapacityProbe = AndroidStorageCapacityProbe(appContext),
        currentWinningRecords = modLibraryService::getCurrentWinningRecordsByScope
    )
    private val modInspectionService = ModInspectionService(
        modFileIndexDir = File(stateFile.parentFile, "mod_file_indexes"),
        currentMods = modLibraryService::getCurrentMods,
        indexContent = modLibraryService::indexModContent,
        installedRecords = modLibraryService::loadInstalledModRecords,
        dataWinningRecords = modLibraryService::getCurrentDataWinningRecords,
        rootWinningRecords = modLibraryService::getCurrentRootWinningRecords,
        resolvedDataTarget = deploymentService::resolvedDataTarget,
        currentWinningRecords = modLibraryService::getCurrentWinningRecordsByScope,
        indexContentFromScan = modLibraryService::indexModContent
    )
    private val downloadedArchiveService = DownloadedArchiveService(
        archiveLibraryDir = archiveLibraryDir,
        downloadedArchiveListFile = downloadedArchiveListFile
    )
    private val pluginManagementService = PluginManagementService(
        pluginListFile = pluginListFile,
        pluginsTxtFile = pluginsTxtFile,
        loadorderTxtFile = loadorderTxtFile,
        deployRootDir = deployRootDir,
        getCurrentMods = modLibraryService::getCurrentMods,
        getGameDeploymentConfig = deploymentService::getGameDeploymentConfig,
        validateTargetDataPath = deploymentService::validateTargetDataPath
    )
    fun buildModFromInstalledFolder(modDir: File, priority: Int, enabled: Boolean = true): Mod =
        modLibraryService.buildModFromInstalledFolder(modDir, priority, enabled)
    fun scanMod(mod: Mod): List<ModFile> = modLibraryService.scanMod(mod)
    fun scanMods(mods: List<Mod>): List<ModFile> = modLibraryService.scanMods(mods)
    fun resolve(mods: List<Mod>): List<FileRecord> = modLibraryService.resolve(mods)
    fun saveMods(mods: List<Mod>) = modLibraryService.saveMods(mods)
    fun loadMods(): List<Mod> = modLibraryService.loadMods()
    fun getInstalledModsFromFolders(): List<Mod> = modLibraryService.getInstalledModsFromFolders()
    fun saveInstalledModsFromFolders(): List<Mod> = modLibraryService.saveInstalledModsFromFolders()
    fun getCurrentMods(): List<Mod> = modLibraryService.getCurrentMods()
    fun getEnabledCurrentMods(): List<Mod> = modLibraryService.getEnabledCurrentMods()
    fun saveCurrentMods(mods: List<Mod>) = modLibraryService.saveCurrentMods(mods)
    fun uninstallModAndApplyDiff(modId: String): UninstallResult =
        modLibraryService.uninstallModAndApplyDiff(modId)
    fun resetAllAppData(importsDir: File): Boolean = modLibraryService.resetAllAppData(importsDir)
    fun hasSavedState(): Boolean = modLibraryService.hasSavedState()
    fun getCurrentModSummary(): Triple<Int, Int, Boolean> = modLibraryService.getCurrentModSummary()
    fun installArchiveWithRecord(
        archive: File,
        priority: Int,
        enabled: Boolean = true,
        sourceType: String = "imported_zip",
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE
    ): Mod {
        return modLibraryService.installArchiveWithRecord(
            archive = archive,
            priority = priority,
            enabled = enabled,
            sourceType = sourceType,
            cancellationSignal =
                cancellationSignal
        )
    }
    fun registerExistingInstalledFolderWithRecord(
        modDir: File,
        priority: Int,
        enabled: Boolean = true,
        sourceType: String
    ): Mod = modLibraryService.registerExistingInstalledFolderWithRecord(modDir, priority, enabled, sourceType)

    fun createEmptyMod(
        priority: Int,
        enabled: Boolean = true,
        baseName: String = "Empty Mod"
    ): Mod = modLibraryService.createEmptyMod(priority, enabled, baseName)

    fun loadInstalledModRecord(mod: Mod): InstalledModRecord? =
        modLibraryService.loadInstalledModRecord(mod)
    fun loadInstalledModRecords(mods: List<Mod>): Map<String, InstalledModRecord> =
        modLibraryService.loadInstalledModRecords(mods)
    fun getDeployScopeForPath(normalizedPath: String): DeployScope =
        modLibraryService.getDeployScopeForPath(normalizedPath)
    fun classifyModFiles(modFiles: List<ModFile>): Map<DeployScope, List<ModFile>> =
        modLibraryService.classifyModFiles(modFiles)
    fun filterDeployableModFiles(modFiles: List<ModFile>): List<ModFile> =
        modLibraryService.filterDeployableModFiles(modFiles)
    fun getCurrentDataWinningRecords(): List<FileRecord> =
        modLibraryService.getCurrentDataWinningRecords()
    fun getCurrentRootWinningRecords(): List<FileRecord> =
        modLibraryService.getCurrentRootWinningRecords()
    fun getCurrentWinningRecords(): List<FileRecord> = modLibraryService.getCurrentWinningRecords()
    fun saveGameDeploymentConfigs(configs: List<GameDeploymentConfig>) =
        deploymentService.saveGameDeploymentConfigs(configs)
    fun loadGameDeploymentConfigs(): List<GameDeploymentConfig> =
        deploymentService.loadGameDeploymentConfigs()
    fun getGameDeploymentConfig(gameId: String): GameDeploymentConfig? =
        deploymentService.getGameDeploymentConfig(gameId)
    fun validateTargetDataPath(path: String): Boolean = deploymentService.validateTargetDataPath(path)

    /**
     * Normalized paths a prepared install would write that already exist in the
     * active game folder and are not managed by ML2 — i.e. files from a mod the
     * user installed by hand. Used to warn before the install dialog. Read-only.
     */
    fun findManualInstallCollisions(
        gameId: String,
        prepared: PreparedArchiveInstall
    ): List<String> {
        val config = deploymentService.getGameDeploymentConfig(gameId) ?: return emptyList()

        val dataDir =
            if (config.realDeployEnabled && deploymentService.validateTargetDataPath(config.targetDataPath)) {
                File(config.targetDataPath)
            } else {
                deployRootDir
            }
        val gameRootDir = config.targetRootPath.takeIf { it.isNotBlank() }?.let(::File)

        val (dataWinners, rootWinners) = modLibraryService.getCurrentWinningRecordsByScope()
        val managedData = dataWinners.mapTo(HashSet()) { it.normalizedPath }
        val managedGameRoot = rootWinners.mapTo(HashSet()) { it.normalizedPath }

        val installRoot = File(prepared.installRootPath)
        if (!installRoot.isDirectory) return emptyList()

        val classifier = DeployFileClassifier()
        val collisions = linkedSetOf<String>()

        installRoot.walkTopDown()
            .onEnter { dir -> !dir.name.startsWith(".") }
            .forEach { file ->
                if (!file.isFile) return@forEach
                val relative = file.relativeTo(installRoot).path.replace('\\', '/')
                val normalized = PathUtils.normalize(relative) ?: return@forEach
                when (classifier.classify(normalized)) {
                    DeployScope.DATA ->
                        if (normalized !in managedData && File(dataDir, normalized).isFile) {
                            collisions.add(normalized)
                        }

                    DeployScope.GAME_ROOT ->
                        if (gameRootDir != null && normalized !in managedGameRoot &&
                            File(gameRootDir, normalized).isFile
                        ) {
                            collisions.add(normalized)
                        }

                    else -> Unit
                }
            }

        return collisions.toList()
    }

    fun deployForGame(
        gameId: String,
        cancellation: () -> Boolean = { false },
        onProgress: (DeploymentProgress) -> Unit = {}
    ): ScopedDeploymentResult {
        requireNoPendingInstallRecovery()
        return deploymentService.deployForGame(gameId, cancellation, onProgress)
    }

    fun retryDeployForGame(
        gameId: String,
        cancellation: () -> Boolean = { false },
        onProgress: (DeploymentProgress) -> Unit = {}
    ): ScopedDeploymentResult {
        requireNoPendingInstallRecovery()
        return deploymentService.retryDeployForGame(gameId, cancellation, onProgress)
    }

    fun undoLastDeploymentForGame(
        gameId: String,
        cancellation: () -> Boolean = { false },
        onProgress: (DeploymentProgress) -> Unit = {}
    ): ScopedDeploymentResult {
        requireNoPendingInstallRecovery()
        return deploymentService.undoLastDeploymentForGame(gameId, cancellation, onProgress)
    }

    fun restoreGameFolderForGame(
        gameId: String,
        cancellation: () -> Boolean = { false },
        onProgress: (DeploymentProgress) -> Unit = {}
    ): ScopedDeploymentResult =
        deploymentService.restoreGameFolderForGame(gameId, cancellation, onProgress)

    fun forceFullRedeployForGame(
        gameId: String,
        cancellation: () -> Boolean = { false },
        onProgress: (DeploymentProgress) -> Unit = {}
    ): ScopedDeploymentResult {
        requireNoPendingInstallRecovery()
        return deploymentService.forceFullRedeployForGame(gameId, cancellation, onProgress)
    }

    fun detectExternalDriftForGame(gameId: String): DeploymentDriftReport =
        deploymentService.detectExternalDriftForGame(gameId)

    fun getDeploymentUndoDebugSummary(gameId: String): String =
        deploymentService.getDeploymentUndoDebugSummary(gameId)
    private fun requireNoPendingInstallRecovery() {
        check(modLibraryService.inspectInstallRecovery().isEmpty()) {
            "Unresolved or unavailable install transaction evidence blocks deployment. Review is not repair."
        }
    }
    fun buildDeploymentPlanForGame(gameId: String): ScopedDeploymentPlan =
        deploymentService.buildDeploymentPlanForGame(gameId)
    fun buildDeploymentPlanDebugSummary(gameId: String): String =
        deploymentService.buildDeploymentPlanDebugSummary(gameId)

    internal fun deploymentHealthJournalRevision(gameId: String): String =
        deploymentService.deploymentHealthJournalRevision(gameId)

    internal fun buildDeploymentHealth(
        profileId: String,
        gameId: String,
        contentIndexes: Map<String, ModContentIndex>? = null
    ): DeploymentHealth {
        val integrity = ManagedContentIntegrity
        val extra = integrity.revision(stateFile) + integrity.revision(gameConfigFile)
        val journalRevision = deploymentService.deploymentHealthJournalRevision(gameId)
        val inputs = deploymentService.captureTargetIntegrityInputs(gameId)
        val sources = modInspectionService.captureRecordedInstallEvidence(modsDir, stateFile)
        val before = integrity.inputDigest(inputs + sources.inputs, extra)
        val files = modInspectionService.recordedDeploymentFiles(sources, contentIndexes)
        val winners = try {
            files?.let { modLibraryService.resolveRecordedDeploymentWinners(sources.mods, it) }
        } catch (_: Exception) { null }
        val installRecovery = modLibraryService.inspectInstallRecovery()
        val facts = deploymentService.collectDeploymentHealthFacts(profileId, gameId, winners)
        val current = managedIntegrityInputDigest(gameId)
        return DeploymentHealthProjector.project(facts.copy(
            integrity = DeploymentIntegrityEvidence(),
            installRecoveryRequired = installRecovery.isNotEmpty(),
            installRecoveryFacts = installRecovery,
            contextStillCurrent = before == current && installRecovery == modLibraryService.inspectInstallRecovery() &&
                journalRevision == deploymentService.deploymentHealthJournalRevision(gameId)
        ))
    }

    private fun managedIntegrityInputDigest(gameId: String): String {
        val extra = ManagedContentIntegrity.revision(stateFile) + ManagedContentIntegrity.revision(gameConfigFile)
        return ManagedContentIntegrity.inputDigest(
            deploymentService.captureTargetIntegrityInputs(gameId) +
                modInspectionService.captureInstallIntegrityInputs(modsDir, stateFile), extra
        )
    }

    internal fun verifyManagedContent(
        gameId: String,
        cancelled: () -> Boolean
    ): ManagedIntegrityReport {
        val integrity = ManagedContentIntegrity
        return integrity.verify(
            capture = {
                deploymentService.captureTargetIntegrityInputs(gameId) +
                    modInspectionService.captureInstallIntegrityInputs(modsDir, stateFile)
            },
            extraRevision = { integrity.revision(stateFile) + integrity.revision(gameConfigFile) },
            cancelled = cancelled
        )
    }

    fun discoverPluginsFromCurrentMods(): List<PluginEntry> = pluginManagementService.discoverPluginsFromCurrentMods()
    fun saveDiscoveredPlugins(): List<PluginEntry> = pluginManagementService.saveDiscoveredPlugins()
    fun loadPlugins(): List<PluginEntry> = pluginManagementService.loadPlugins()
    fun getCurrentPlugins(): List<PluginEntry> = pluginManagementService.getCurrentPlugins()
    fun getCurrentPluginsWithPortFolder(portFolderPath: String?, gameId: String): List<PluginEntry> =
        pluginManagementService.getCurrentPluginsWithPortFolder(portFolderPath, gameId)
    fun applyOfficialPluginRules(gameId: String, plugins: List<PluginEntry>): List<PluginEntry> =
        pluginManagementService.applyOfficialPluginRules(gameId, plugins)
    fun clearPluginList() = pluginManagementService.clearPluginList()
    fun savePlugins(plugins: List<PluginEntry>) = pluginManagementService.savePlugins(plugins)
    fun saveCurrentPlugins(plugins: List<PluginEntry>) = pluginManagementService.saveCurrentPlugins(plugins)
    fun normalizePluginPriorities(plugins: List<PluginEntry>): List<PluginEntry> =
        pluginManagementService.normalizePluginPriorities(plugins)
    fun applySavedPluginConfiguration(gameId: String): PluginApplicationResult =
        pluginManagementService.applySavedPluginConfiguration(gameId)
    fun readExportedPluginsTxt(): String = pluginManagementService.readExportedPluginsTxt()
    fun readExportedLoadorderTxt(): String = pluginManagementService.readExportedLoadorderTxt()

    fun buildCurrentResolvedDataGraph(): ResolvedDataGraph =
        modInspectionService.buildCurrentResolvedDataGraph()
    fun buildResolvedDataGraphDebugSummary(): String =
        modInspectionService.buildResolvedDataGraphDebugSummary()

    fun normalizeModPriorities(mods: List<Mod>): List<Mod> = modLibraryService.normalizeModPriorities(mods)
    fun indexModContent(mod: Mod): ModContentIndex = modLibraryService.indexModContent(mod)
    fun evaluateModFlags(mod: Mod, contentIndex: ModContentIndex): Set<ModFlag> =
        modFlagEvaluator.evaluate(mod, contentIndex)
    fun indexCurrentModContent(): Map<String, ModContentIndex> = modLibraryService.indexCurrentModContent()
    fun prepareArchiveInstall(
        archive: File,
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE
    ): PreparedArchiveInstall {
        return modLibraryService.prepareArchiveInstall(
            archive = archive,
            cancellationSignal =
                cancellationSignal
        )
    }
    fun finalizePreparedArchiveInstall(
        prepared: PreparedArchiveInstall,
        selectedOptionIds: Set<String>,
        priority: Int,
        enabled: Boolean = true,
        sourceType: String = "imported_archive",
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE,
        installWarnings: MutableList<String> = mutableListOf()
    ): Mod {
        return modLibraryService
            .finalizePreparedArchiveInstall(
                prepared = prepared,
                selectedOptionIds =
                    selectedOptionIds,
                priority = priority,
                enabled = enabled,
                sourceType = sourceType,
                cancellationSignal =
                    cancellationSignal,
                installWarnings = installWarnings
            )
    }
    fun findExistingModName(name: String): String? = modLibraryService.findExistingModName(name)

    fun cancelPreparedArchiveInstall(prepared: PreparedArchiveInstall) =
        modLibraryService.cancelPreparedArchiveInstall(prepared)
    fun buildModFilePreview(mod: Mod): ModFilePreview =
        modInspectionService.buildModFilePreview(mod)

    fun scanDataFolderPlugins(gameId: String): List<PluginEntry> =
        pluginManagementService.scanDataFolderPlugins(gameId)
    fun applyModPriorityOrder(orderedModIds: List<String>) =
        modLibraryService.applyModPriorityOrder(orderedModIds)
    fun applyPluginPriorityOrder(orderedPluginPaths: List<String>) =
        pluginManagementService.applyPluginPriorityOrder(orderedPluginPaths)
    fun getPluginLoadAfter(): Map<String, List<String>> =
        pluginManagementService.getPluginLoadAfter()
    fun setPluginLoadAfter(normalizedPath: String, targets: List<String>): Map<String, List<String>> =
        pluginManagementService.setPluginLoadAfter(normalizedPath, targets)
    fun autoSortPlugins(gameId: String): List<PluginEntry> =
        pluginManagementService.autoSortPlugins(gameId)
    fun scanOverwriteFiles(gameId: String): OverwriteScanResult =
        modInspectionService.scanOverwriteFiles(gameId)
    fun deleteOverwriteFiles(gameId: String, paths: Collection<String>): OverwriteDeleteResult =
        modInspectionService.deleteOverwriteFiles(gameId, paths)
    fun hasDataBaseline(gameId: String): Boolean = modInspectionService.hasDataBaseline(gameId)
    fun rebuildDataBaseline(gameId: String): DataBaselineSnapshot =
        modInspectionService.rebuildDataBaseline(gameId)

    fun getDeploymentTargetDebugSummary(gameId: String): String =
        deploymentService.getDeploymentTargetDebugSummary(gameId)

    fun rebuildModFileIndex(modId: String): Boolean = modLibraryService.rebuildModFileIndex(modId)
    fun buildDeploymentPreflightForGame(gameId: String): DeploymentPreflightResult =
        deploymentService.buildDeploymentPreflightForGame(gameId)
    fun requireDeploymentPreflightForGame(gameId: String): DeploymentPreflightResult =
        deploymentService.requireDeploymentPreflightForGame(gameId)
    fun getDeploymentJournalDebugSummary(gameId: String): String =
        deploymentService.getDeploymentJournalDebugSummary(gameId)
    fun getDeploymentJournalStartupWarning(gameId: String): String? =
        deploymentService.getDeploymentJournalStartupWarning(gameId)
    fun markDeploymentJournalReviewed(gameId: String): Boolean =
        deploymentService.markDeploymentJournalReviewed(gameId)
    fun buildFullRedeployPlanForGame(gameId: String): ScopedDeploymentPlan =
        deploymentService.buildFullRedeployPlanForGame(gameId)
    fun buildFullRedeployPlanDebugSummary(gameId: String): String =
        deploymentService.buildFullRedeployPlanDebugSummary(gameId)

    fun registerDownloadedArchive(
        archiveFile: File,
        originalDisplayName: String,
        sourcePath: String? = null,
        sourceUrl: String? = null
    ): DownloadedArchiveRecord = downloadedArchiveService.registerDownloadedArchive(
        archiveFile = archiveFile,
        originalDisplayName = originalDisplayName,
        sourcePath = sourcePath,
        sourceUrl = sourceUrl
    )
    fun getDownloadedArchives(): List<DownloadedArchiveRecord> =
        downloadedArchiveService.getDownloadedArchives()
    fun getDownloadedArchiveById(archiveId: String?): DownloadedArchiveRecord? =
        downloadedArchiveService.getDownloadedArchiveById(archiveId)
    fun markDownloadedArchiveInstalled(archiveId: String?, installedModId: String) =
        downloadedArchiveService.markDownloadedArchiveInstalled(archiveId, installedModId)
    fun buildDownloadedArchiveSummary(): String =
        downloadedArchiveService.buildDownloadedArchiveSummary()

    internal fun buildStorageDiagnosticSummary(gameId: String): String {
        val base = appContext.getExternalFilesDir(null)
        val locations = mutableListOf(
            StorageWriteRequirement("Managed archive copies", archiveLibraryDir, "ML2 managed legacy archive location",
                details = "No new archive was selected for sizing; imports are temporary, not a permanent cache."),
            StorageWriteRequirement("Extraction and prepared sessions", tempDir, "ML2 managed profile temporary content",
                details = "Expanded archive size and selected installer content were not sized by this observation."),
            StorageWriteRequirement("Installed mods and installation staging", modsDir, "ML2 managed profile content",
                details = "A new staged copy needs selected content size; rename-only replacement backups are not new copies.")
        )
        if (base != null) locations.add(StorageWriteRequirement("Temporary import snapshots",
            ArchiveImportFileStore.snapshotDirectory(base), "ML2 managed temporary copies"))
        val (deployment, notes) = deploymentService.storageDiagnosticRequirements(gameId)
        locations.addAll(deployment)
        val platform = AndroidStorageCapacityProbe(appContext)
        val probe = StorageCapacityProbe { path ->
            if (base == null && path == archiveLibraryDir) StorageCapacityMeasurement(details = "External storage is unavailable.")
            else platform.read(path)
        }
        return StorageDiagnostics(System.currentTimeMillis(), StorageCapacity.assess(locations, probe),
            ManagedArchiveInventory.read(base, archiveLibraryDir), notes + listOfNotNull(
                if (base == null) "Temporary import location is unavailable." else null,
                "Archive inventory covers the managed legacy location across profiles, not selected source libraries or history records.",
                "Operation requirements remain unknown here. Deployment preflight sizes its plan; this read-only inspection never rebuilds source indexes."
            )).toSummary()
    }
    fun recoverInterruptedInstallReplacements():
            List<InstallReplacementRecoveryResult> =
        modLibraryService.recoverInterruptedInstallReplacements()
}
