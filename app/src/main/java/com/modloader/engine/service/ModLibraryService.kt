package com.modloader.engine.service

import com.modloader.engine.UninstallResult
import com.modloader.engine.conflict.ConflictResolver
import com.modloader.engine.data.InstalledModRecordRepository
import com.modloader.engine.data.ModStateRepository
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModContentIndexer
import com.modloader.engine.index.ModFileIndexRepository
import com.modloader.engine.index.ModFileIndexService
import com.modloader.engine.install.InstallerSelection
import com.modloader.engine.install.ModDisplayNameNormalizer
import com.modloader.engine.install.requireValidModName
import com.modloader.engine.install.ModInstaller
import com.modloader.engine.install.PreparedArchiveInstall
import com.modloader.engine.install.PreparedArchiveInstaller
import com.modloader.engine.model.DeployScope
import com.modloader.engine.model.FileRecord
import com.modloader.engine.model.InstalledModRecord
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModFile
import com.modloader.engine.model.ModType
import com.modloader.engine.rules.DeployFileClassifier
import com.modloader.engine.util.BoundedParallel
import java.io.File
import java.io.IOException
import com.modloader.engine.install.InstallReplacementRecovery
import com.modloader.engine.install.InstallReplacementRecoveryResult
import com.modloader.engine.install.InstallCancellationSignal

internal class ModLibraryService(
    private val tempDir: File,
    private val modsDir: File,
    private val stateFile: File,
    private val deploymentManifestFile: File,
    private val deployRootDir: File,
    private val gameConfigFile: File,
    private val pluginListFile: File,
    private val pluginsTxtFile: File,
    private val loadorderTxtFile: File
) {
    private val modInstaller = ModInstaller(tempDir, modsDir)
    private val resolver = ConflictResolver()
    private val stateRepository = ModStateRepository(stateFile)
    private val installedModRecordRepository = InstalledModRecordRepository()
    private val deployFileClassifier = DeployFileClassifier()
    private val modContentIndexer = ModContentIndexer()
    private val modFileIndexService = ModFileIndexService(
        ModFileIndexRepository(File(stateFile.parentFile, "mod_file_indexes"))
    )
    private val preparedArchiveInstaller = PreparedArchiveInstaller(
        tempDir = tempDir,
        modsDir = modsDir
    )

    private val installReplacementRecovery =
        InstallReplacementRecovery()

    fun buildModFromInstalledFolder(
        modDir: File,
        priority: Int,
        enabled: Boolean = true
    ): Mod {
        val record = installedModRecordRepository.loadRecord(modDir)
        val displayName = record?.displayName?.takeIf { it.isNotBlank() }
            ?: ModDisplayNameNormalizer.cleanDisplayName(
                sourceArchiveName = record?.sourceArchiveName,
                fallbackFolderName = modDir.name
            )

        return Mod(
            id = modDir.name,
            name = displayName,
            installPath = modDir.absolutePath,
            enabled = enabled,
            priority = priority,
            modType = detectModType(modDir)
        )
    }

    fun scanMod(mod: Mod): List<ModFile> {
        val index = modFileIndexService.getOrBuildIndex(mod)

        return index.entries.map { entry ->
            ModFile(
                modId = mod.id,
                sourceModName = mod.name,
                originalPath = entry.originalPath,
                normalizedPath = entry.normalizedPath,
                hash = entry.hash
            )
        }
    }


    fun scanMods(mods: List<Mod>): List<ModFile> {
        if (mods.isEmpty()) return emptyList()

        val scannedByMod = BoundedParallel.map(mods) { mod -> scanMod(mod) }
        return scannedByMod.flatMap { it }
    }


    fun resolve(mods: List<Mod>): List<FileRecord> {
        return resolveForScopes(
            mods = mods,
            deployScopes = setOf(DeployScope.DATA)
        )
    }


    private fun resolveForScopes(
        mods: List<Mod>,
        deployScopes: Set<DeployScope>
    ): List<FileRecord> {
        val enabledMods = mods
            .filter { it.enabled }
            .sortedBy { it.priority }

        if (enabledMods.isEmpty()) {
            return emptyList()
        }

        val modFiles = scanMods(enabledMods)
        return resolveFromModFiles(enabledMods, modFiles, deployScopes)
    }


    private fun resolveFromModFiles(
        enabledMods: List<Mod>,
        modFiles: List<ModFile>,
        deployScopes: Set<DeployScope>
    ): List<FileRecord> {
        val deployableModFiles = modFiles.filter { modFile ->
            deployFileClassifier.classify(modFile.normalizedPath) in deployScopes
        }

        return resolver.resolve(enabledMods, deployableModFiles)
    }


    fun saveMods(mods: List<Mod>) {
        stateRepository.saveMods(mods)
    }


    fun loadMods(): List<Mod> {
        val saved = stateRepository.loadMods()
        val rebased = rebaseInstallPaths(saved)
        if (rebased !== saved) {
            // Persist immediately: deployment and integrity checks read the state
            // file directly and require every install path to sit under the
            // current mods folder.
            stateRepository.saveMods(rebased)
        }
        return rebased
    }

    /**
     * A staging-folder move relocates each mod directory, but the saved state
     * can still name the previous root (a missed rewrite or a legacy import).
     * The saved id is the mod's folder name, so when that folder exists under
     * the current mods root it is the authoritative install path.
     */
    private fun rebaseInstallPaths(mods: List<Mod>): List<Mod> {
        if (mods.isEmpty()) return mods

        var changed = false
        val rebased = mods.map { mod ->
            val id = mod.id
            val folder = if (
                id.isNotBlank() && !id.contains('/') && !id.contains('\\')
            ) {
                File(modsDir, id)
            } else {
                null
            }

            if (folder != null &&
                folder.isDirectory &&
                File(mod.installPath).absolutePath != folder.absolutePath
            ) {
                changed = true
                mod.copy(installPath = folder.absolutePath)
            } else {
                mod
            }
        }

        return if (changed) rebased else mods
    }


    fun getInstalledModsFromFolders(): List<Mod> {
        val modDirs = modsDir.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

        return modDirs.mapIndexed { index, modDir ->
            buildModFromInstalledFolder(
                modDir = modDir,
                priority = index + 1,
                enabled = true
            )
        }
    }

    fun inspectInstallRecovery() = installReplacementRecovery.inspectAll(modsDir)

    fun recoverInterruptedInstallReplacements():
            List<InstallReplacementRecoveryResult> {
        return installReplacementRecovery.recoverAll(modsDir)
    }


    fun saveInstalledModsFromFolders(): List<Mod> {
        val mods = getInstalledModsFromFolders()
        saveMods(mods)
        return mods
    }


    fun getCurrentMods(): List<Mod> {
        val savedMods = loadMods().sortedBy { it.priority }
        return if (savedMods.isNotEmpty()) {
            savedMods
        } else {
            getInstalledModsFromFolders()
        }
    }

    fun getEnabledCurrentMods(): List<Mod> {
        return getCurrentMods()
            .filter { it.enabled }
            .sortedBy { it.priority }
    }


    fun saveCurrentMods(mods: List<Mod>) {
        saveMods(normalizeModPriorities(mods))
    }


    fun uninstallModAndApplyDiff(modId: String): UninstallResult {
        val currentMods = getCurrentMods().sortedBy { it.priority }
        val modToRemove = currentMods.firstOrNull { it.id == modId }
            ?: return UninstallResult(
                removed = false,
                removedModId = modId,
                deletedFileCount = 0
            )

        val remainingMods = currentMods
            .filterNot { it.id == modId }
            .mapIndexed { index, mod ->
                mod.copy(priority = index + 1)
            }

        saveCurrentMods(remainingMods)

        val modDir = File(modToRemove.installPath)
        val deletedFileCount = if (modDir.exists()) {
            modDir.walkTopDown().count { it.isFile }
        } else {
            0
        }

        modFileIndexService.deleteIndex(modToRemove)

        if (modDir.exists()) {
            modDir.deleteRecursively()
        }

        return UninstallResult(
            removed = true,
            removedModId = modId,
            deletedFileCount = deletedFileCount
        )
    }


    fun resetAllAppData(importsDir: File): Boolean {
        // importsDir is legacy cleanup for old builds that copied selected archives
        // into externalFilesDir/imports. New installs use temporary profile cache.
        return try {
            if (tempDir.exists()) tempDir.deleteRecursively()
            if (modsDir.exists()) modsDir.deleteRecursively()
            if (importsDir.exists()) importsDir.deleteRecursively()
            if (stateFile.exists()) stateFile.delete()
            if (gameConfigFile.exists()) {
                gameConfigFile.delete()
            }

            if (pluginListFile.exists()) {
                pluginListFile.delete()
            }

            if (pluginsTxtFile.exists()) {
                pluginsTxtFile.delete()
            }

            if (loadorderTxtFile.exists()) {
                loadorderTxtFile.delete()
            }
            if (deployRootDir.exists()) {
                deployRootDir.deleteRecursively()
            }

            if (deploymentManifestFile.exists()) {
                deploymentManifestFile.delete()
            }

            if (deploymentManifestFile.parentFile?.exists() == true) {
                deploymentManifestFile.parentFile?.listFiles()
                    ?.filter {
                        (it.name.startsWith("deployment_manifest") && it.extension == "json") ||
                                (it.name.startsWith("data_baseline") && it.extension == "json")
                    }
                    ?.forEach { it.delete() }
            }

            tempDir.mkdirs()
            modsDir.mkdirs()
            stateFile.parentFile?.mkdirs()

            true
        } catch (e: Exception) {
            false
        }
    }


    fun hasSavedState(): Boolean {
        return stateFile.exists() && stateFile.readText().isNotBlank()
    }


    fun getCurrentModSummary(): Triple<Int, Int, Boolean> {
        val mods = getCurrentMods()
        val installedCount = mods.size
        val enabledCount = mods.count { it.enabled }
        val hasSaved = hasSavedState()

        return Triple(installedCount, enabledCount, hasSaved)
    }


    private fun detectModType(modDir: File): ModType {
        val allPaths = modDir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(modDir).path.lowercase().replace("\\", "/") }
            .toList()

        val hasLooseGameFiles = allPaths.any {
            it.startsWith("data/") ||
                    it.startsWith("meshes/") ||
                    it.startsWith("textures/") ||
                    it.startsWith("scripts/") ||
                    it.startsWith("interface/")
        }

        val hasArchiveFiles = allPaths.any {
            it.endsWith(".esp") || it.endsWith(".esm") || it.endsWith(".bsa")
        }

        return when {
            hasLooseGameFiles && hasArchiveFiles -> ModType.MIXED
            hasLooseGameFiles -> ModType.LOOSE
            else -> ModType.ARCHIVE
        }
    }


    private fun writeInstalledModRecord(
        modDir: File,
        sourceType: String,
        sourceArchiveName: String?,
        chosenName: String? = null
    ) {
        val displayName = chosenName ?: ModDisplayNameNormalizer.cleanDisplayName(
            sourceArchiveName = sourceArchiveName,
            fallbackFolderName = modDir.name
        )

        val record = InstalledModRecord(
            modId = modDir.name,
            displayName = displayName,
            installPath = modDir.absolutePath,
            sourceType = sourceType,
            sourceArchiveName = sourceArchiveName,
            installedAtEpochMillis = System.currentTimeMillis()
        )

        installedModRecordRepository.saveRecord(modDir, record)
    }

    fun installArchiveWithRecord(
        archive: File,
        priority: Int,
        enabled: Boolean = true,
        sourceType: String = "imported_zip",
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE
    ): Mod {
        val extractedDir = modInstaller.installArchive(
            archive = archive,
            cancellationSignal = cancellationSignal
        )

        writeInstalledModRecord(
            modDir = extractedDir,
            sourceType = sourceType,
            sourceArchiveName = archive.name
        )

        return buildModFromInstalledFolder(
            extractedDir,
            priority,
            enabled
        )
    }


    fun registerExistingInstalledFolderWithRecord(
        modDir: File,
        priority: Int,
        enabled: Boolean = true,
        sourceType: String): Mod {
        writeInstalledModRecord(
            modDir = modDir,
            sourceType = sourceType,
            sourceArchiveName = null
        )
        return buildModFromInstalledFolder(modDir, priority, enabled)
    }


    fun createEmptyMod(
        priority: Int,
        enabled: Boolean = true,
        baseName: String = "Empty Mod"
    ): Mod {
        val requestedName = baseName.trim()
        requireValidModName(requestedName)
        if (!modsDir.exists() && !modsDir.mkdirs()) {
            throw IOException("Could not create the mods folder: ${modsDir.absolutePath}")
        }
        val taken = HashSet<String>()
        modsDir.listFiles()?.forEach { taken.add(it.name.lowercase()) }
        loadMods().forEach { taken.add(it.id.lowercase()) }

        var index = 1
        var candidate = requestedName
        while (candidate.lowercase() in taken || File(modsDir, candidate).exists()) {
            index++
            candidate = "$requestedName $index"
        }
        requireValidModName(candidate)
        val modDir = File(modsDir, candidate)
        if (!modDir.mkdirs()) {
            throw IOException("Could not create empty mod folder: ${modDir.absolutePath}")
        }
        writeInstalledModRecord(
            modDir = modDir,
            sourceType = "empty",
            sourceArchiveName = null,
            chosenName = candidate
        )
        return buildModFromInstalledFolder(modDir, priority, enabled).copy(
            modType = ModType.LOOSE
        )
    }

    fun loadInstalledModRecord(mod: Mod): InstalledModRecord? {
        val modDir = File(mod.installPath)
        return installedModRecordRepository.loadRecord(modDir)
    }


    fun loadInstalledModRecords(mods: List<Mod>): Map<String, InstalledModRecord> {
        val results = mutableMapOf<String, InstalledModRecord>()

        for (mod in mods) {
            val record = loadInstalledModRecord(mod)
            if (record != null) {
                results[mod.id] = record
            }
        }

        return results
    }


    fun getDeployScopeForPath(normalizedPath: String): DeployScope {
        return deployFileClassifier.classify(normalizedPath)
    }


    fun classifyModFiles(modFiles: List<ModFile>): Map<DeployScope, List<ModFile>> {
        return modFiles.groupBy { deployFileClassifier.classify(it.normalizedPath) }
    }


    fun filterDeployableModFiles(modFiles: List<ModFile>): List<ModFile> {
        return modFiles.filter {
            val scope = deployFileClassifier.classify(it.normalizedPath)
            deployFileClassifier.isDeployable(scope)
        }
    }


    /** Reuse the resolver with captured recorded indexes; health collection never rebuilds them. */
    fun resolveRecordedDeploymentWinners(
        mods: List<Mod>,
        recordedFiles: List<ModFile>
    ): Pair<List<FileRecord>, List<FileRecord>> {
        val enabled = mods.filter { it.enabled }.sortedBy { it.priority }
        val enabledIds = enabled.map { it.id }.toSet()
        val files = recordedFiles.filter { it.modId in enabledIds }
        return resolver.resolve(enabled, files.filter { deployFileClassifier.classify(it.normalizedPath) == DeployScope.DATA }) to
            resolver.resolve(enabled, files.filter { deployFileClassifier.classify(it.normalizedPath) == DeployScope.GAME_ROOT })
    }

    fun getCurrentDataWinningRecords(): List<FileRecord> {
        return resolveForScopes(
            mods = getEnabledCurrentMods(),
            deployScopes = setOf(DeployScope.DATA)
        )
    }


    fun getCurrentRootWinningRecords(): List<FileRecord> {
        return resolveForScopes(
            mods = getEnabledCurrentMods(),
            deployScopes = setOf(DeployScope.GAME_ROOT)
        )
    }


    /**
     * Resolves both deploy scopes from one scan/hash pass so deployment,
     * previews and conflict checks do not walk the library twice.
     */
    fun getCurrentWinningRecordsByScope(): Pair<List<FileRecord>, List<FileRecord>> {
        val enabledMods = getEnabledCurrentMods()
        if (enabledMods.isEmpty()) {
            return emptyList<FileRecord>() to emptyList()
        }

        val modFiles = scanMods(enabledMods)
        return resolveFromModFiles(enabledMods, modFiles, setOf(DeployScope.DATA)) to
            resolveFromModFiles(enabledMods, modFiles, setOf(DeployScope.GAME_ROOT))
    }


    fun getCurrentWinningRecords(): List<FileRecord> {
        return getCurrentDataWinningRecords()
    }


    fun normalizeModPriorities(mods: List<Mod>): List<Mod> {
        return mods.mapIndexed { index, mod ->
            mod.copy(priority = index + 1)
        }
    }

    fun indexModContent(mod: Mod): ModContentIndex {
        return modContentIndexer.indexMod(mod)
    }

    internal fun indexModContent(
        mod: Mod,
        scanned: List<com.modloader.engine.index.ModTreeFile>
    ): ModContentIndex {
        return modContentIndexer.indexMod(mod, scanned)
    }


    fun indexCurrentModContent(): Map<String, ModContentIndex> {
        val mods = getCurrentMods()
        if (mods.isEmpty()) return emptyMap()

        val indexed = BoundedParallel.map(mods) { mod ->
            mod.id to modContentIndexer.indexMod(mod)
        }
        return indexed.toMap(LinkedHashMap())
    }


    fun prepareArchiveInstall(
        archive: File,
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE
    ): PreparedArchiveInstall {
        return preparedArchiveInstaller.prepare(
            archive = archive,
            cancellationSignal = cancellationSignal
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
        val finalDir =
            preparedArchiveInstaller.finalizeInstall(
                prepared = prepared,
                selection =
                    InstallerSelection(selectedOptionIds),
                cancellationSignal =
                    cancellationSignal,
                warnings = installWarnings
            )

        writeInstalledModRecord(
            modDir = finalDir,
            sourceType = sourceType,
            sourceArchiveName = prepared.archiveName,
            chosenName = prepared.confirmation?.modName
        )

        val installedMod = buildModFromInstalledFolder(
            modDir = finalDir,
            priority = priority,
            enabled = enabled
        )

        // Hashing every installed file is deferred: the file index is built on
        // demand when a deploy or inspection first needs it, so the install
        // dialog closes as soon as the files are written.
        return installedMod
    }


    fun findExistingModName(name: String): String? = preparedArchiveInstaller.findExistingModName(name)

    fun cancelPreparedArchiveInstall(prepared: PreparedArchiveInstall) {
        preparedArchiveInstaller.cancel(prepared)
    }


    fun applyModPriorityOrder(orderedModIds: List<String>) {
        val current = getCurrentMods().sortedBy { it.priority }
        val byId = current.associateBy { it.id }

        val reordered = orderedModIds.mapNotNull { byId[it] }

        if (reordered.size != current.size) {
            throw IllegalArgumentException(
                "Could not apply mod order: expected ${current.size} mods but got ${reordered.size}."
            )
        }

        val currentIds = current.map { it.id }.toSet()
        val orderedIds = orderedModIds.toSet()

        if (currentIds != orderedIds) {
            throw IllegalArgumentException("Could not apply mod order: ordered mod IDs do not match current mods.")
        }

        saveCurrentMods(
            reordered.mapIndexed { index, mod ->
                mod.copy(priority = index + 1)
            }
        )
    }


    fun rebuildModFileIndex(modId: String): Boolean {
        val mod = getCurrentMods().firstOrNull { it.id == modId } ?: return false
        modFileIndexService.rebuildIndex(mod)
        return true
    }
}
