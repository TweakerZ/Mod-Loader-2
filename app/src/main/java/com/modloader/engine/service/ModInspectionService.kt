package com.modloader.engine.service

import com.modloader.engine.baseline.DataBaselineFileRecord
import com.modloader.engine.baseline.DataBaselineRepository
import com.modloader.engine.baseline.DataBaselineSnapshot
import com.modloader.engine.data.DeploymentManifestRepository
import com.modloader.engine.integrity.IntegrityInput
import com.modloader.engine.integrity.ManagedContentIntegrity
import com.modloader.engine.model.ModType
import com.modloader.engine.model.ModFile
import com.modloader.engine.util.PathUtils
import org.json.JSONArray
import java.nio.file.Files
import com.modloader.engine.index.ModContentCategory
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModFileFolderSummary
import com.modloader.engine.index.ModFileIndexRepository
import com.modloader.engine.index.ModFileIndexService
import com.modloader.engine.index.ModFilePreview
import com.modloader.engine.index.ModFilePreviewEntry
import com.modloader.engine.index.ModFilePreviewStatus
import com.modloader.engine.index.ModOverlapAnalyzer
import com.modloader.engine.deploy.ResolvedDeploymentTarget
import com.modloader.engine.model.DeployScope
import com.modloader.engine.model.FileRecord
import com.modloader.engine.model.InstalledModRecord
import com.modloader.engine.model.Mod
import com.modloader.engine.overwrite.OverwriteEntry
import com.modloader.engine.overwrite.OverwriteDeleteResult
import com.modloader.engine.overwrite.OverwriteScanResult
import com.modloader.engine.overwrite.OverwriteScanner
import com.modloader.engine.overwrite.TargetDataFileEntry
import com.modloader.engine.resolve.ResolvedDataGraph
import com.modloader.engine.resolve.ResolvedDataGraphBuilder
import com.modloader.engine.resolve.ResolvedFileIdentity
import com.modloader.engine.util.BoundedParallel
import java.io.File

internal data class RecordedInstallEvidence(
    val mods: List<Mod>,
    val inputs: List<IntegrityInput>,
    val deploymentStateKnown: Boolean
)

internal class ModInspectionService(
    modFileIndexDir: File,
    private val currentMods: () -> List<Mod>,
    private val indexContent: (Mod) -> ModContentIndex,
    private val installedRecords: (List<Mod>) -> Map<String, InstalledModRecord>,
    private val dataWinningRecords: () -> List<FileRecord>,
    private val rootWinningRecords: () -> List<FileRecord>,
    private val resolvedDataTarget: (String) -> ResolvedDeploymentTarget,
    private val currentWinningRecords: (() -> Pair<List<FileRecord>, List<FileRecord>>)? = null,
    private val indexContentFromScan: ((Mod, List<com.modloader.engine.index.ModTreeFile>) -> ModContentIndex)? = null
) {
    private val modFileIndexService = ModFileIndexService(
        ModFileIndexRepository(modFileIndexDir)
    )
    private val overwriteScanner = OverwriteScanner()
    private val integrityIndexRepository = ModFileIndexRepository(modFileIndexDir)

    fun captureInstallIntegrityInputs(modsDir: File, stateFile: File): List<IntegrityInput> =
        captureRecordedInstallEvidence(modsDir, stateFile).inputs

    fun captureRecordedInstallEvidence(modsDir: File, stateFile: File): RecordedInstallEvidence {
        val integrity = ManagedContentIntegrity
        return try {
            require(!Files.isSymbolicLink(modsDir.toPath())) { "Aliased managed storage root" }
            val array = JSONArray(integrity.readEvidence(stateFile))
            require(array.length() <= 1_000) { "Recorded install limit exceeded" }
            var remainingFiles = integrity.MAX_RECORDED_FILES
            val ids = mutableSetOf<String>()
            val roots = mutableSetOf<String>()
            val mods = mutableListOf<Mod>()
            var deploymentStateKnown = true
            val inputs = (0 until array.length()).map { index ->
                val record = array.getJSONObject(index)
                val id = record.getString("id")
                val path = record.getString("installPath")
                require(id.isNotBlank() && ids.add(id)) { "Invalid or duplicate mod identity" }
                val root = File(path)
                val managedPath = modsDir.canonicalFile.toPath()
                val canonical = root.canonicalFile.toPath()
                require(root.isAbsolute && canonical != managedPath && canonical.startsWith(managedPath) &&
                    root.absoluteFile.toPath().normalize().startsWith(modsDir.absoluteFile.toPath().normalize()) &&
                    roots.add(canonical.toString())) { "Unsafe or duplicate managed install path" }
                var component = root.toPath()
                while (component != modsDir.toPath() && component.parent != null) {
                    require(!Files.isSymbolicLink(component)) { "Aliased managed install path" }
                    component = component.parent
                }
                val priority = record.opt("priority") as? Number
                if (record.opt("enabled") !is Boolean || priority == null ||
                    priority.toLong() !in 0..Int.MAX_VALUE.toLong()) deploymentStateKnown = false
                val mod = Mod(id, record.getString("name"), path, record.optBoolean("enabled", false),
                    priority?.toInt() ?: 0, ModType.ARCHIVE)
                mods += mod
                integrity.capture("Installed mod", id, root, integrityIndexRepository.getIndexFile(mod)) {
                    val records = integrity.indexRecords(it, id, path)
                    require(records.size <= remainingFiles) { "Aggregate recorded install file limit exceeded" }
                    remainingFiles -= records.size
                    records
                }
            }
            RecordedInstallEvidence(mods, inputs, deploymentStateKnown)
        } catch (failure: Exception) {
            RecordedInstallEvidence(emptyList(), listOf(IntegrityInput(
                "Installed mods", "Recorded install paths", null, stateFile, integrity.revision(stateFile),
                emptyList(), integrity.evidenceProblem(stateFile, failure)
            )), false)
        }
    }

    fun recordedDeploymentFiles(
        sources: RecordedInstallEvidence,
        contentIndexes: Map<String, ModContentIndex>?
    ): List<ModFile>? = try {
        require(sources.deploymentStateKnown) { "Recorded deployment source state unavailable" }
        val modsById = sources.mods.associateBy { it.id }
        sources.inputs.filter { modsById[it.identity]?.enabled == true }.flatMap { input ->
            require(input.unavailable == null && input.root?.canonicalPath == input.canonicalRootPath) {
                "Recorded index unavailable or install root changed"
            }
            val currentPaths = contentIndexes?.get(input.identity)?.entries?.map { it.originalPath }?.toSet()
            require(currentPaths != null && currentPaths == input.records.map { it.path }.toSet()) {
                "Recorded source file set is stale or unavailable"
            }
            input.records.map { entry ->
                val file = ManagedContentIntegrity.resolveRecordedFile(input, entry)
                val attributes = Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)
                // Match the index writer's API: Android NIO timestamps can be coarser.
                require(attributes.isRegularFile && entry.sizeBytes == attributes.size() &&
                    entry.modifiedEpochMillis == file.lastModified()) { "Recorded source signature is stale or unavailable" }
                require(ManagedContentIntegrity.hasRecordedHash(entry.hash)) { "Recorded source hash unavailable" }
                val mod = checkNotNull(modsById[input.identity])
                ModFile(mod.id, mod.name, entry.path, checkNotNull(PathUtils.normalize(entry.path)), entry.hash)
            }
        }
    } catch (_: Exception) { null }

    private fun getCurrentMods(): List<Mod> = currentMods()
    private fun indexModContent(mod: Mod): ModContentIndex = indexContent(mod)
    private fun loadInstalledModRecords(mods: List<Mod>): Map<String, InstalledModRecord> =
        installedRecords(mods)
    private fun getCurrentDataWinningRecords(): List<FileRecord> = dataWinningRecords()
    private fun getCurrentRootWinningRecords(): List<FileRecord> = rootWinningRecords()
    private fun resolveCurrentWinningRecords(): Pair<List<FileRecord>, List<FileRecord>> =
        currentWinningRecords?.invoke() ?: (getCurrentDataWinningRecords() to getCurrentRootWinningRecords())
    private fun getResolvedDataTarget(gameId: String): ResolvedDeploymentTarget =
        resolvedDataTarget(gameId)

    fun buildCurrentResolvedDataGraph(): ResolvedDataGraph {
        val mods = getCurrentMods().sortedBy { it.priority }

        val perMod = BoundedParallel.map(mods) { mod ->
            val scanned = com.modloader.engine.index.ModTreeScanner
                .scan(File(mod.installPath))
                .orEmpty()
            val contentIndex = indexContentFromScan?.invoke(mod, scanned) ?: indexModContent(mod)
            val snapshot = modFileIndexService.getOrBuildIndex(mod, scanned)

            val identitiesByPath = snapshot.entries.associate { entry ->
                entry.normalizedPath to ResolvedFileIdentity(
                    contentHash = entry.hash,
                    fileSizeBytes = entry.sizeBytes.takeIf { it >= 0L },
                    modifiedEpochMillis = entry.modifiedEpochMillis.takeIf { it >= 0L }
                )
            }

            Triple(mod.id, contentIndex, identitiesByPath)
        }

        val contentIndexesByModId = perMod.associate { (modId, contentIndex) ->
            modId to contentIndex
        }
        val fileIdentitiesByModId = perMod.associate { (modId, _, identities) ->
            modId to identities
        }

        val installedRecordsByModId = loadInstalledModRecords(mods)

        return ResolvedDataGraphBuilder().build(
            mods = mods,
            contentIndexesByModId = contentIndexesByModId,
            fileIdentitiesByModId = fileIdentitiesByModId,
            installedRecordsByModId = installedRecordsByModId
        )
    }

    fun buildResolvedDataGraphDebugSummary(): String {
        return buildCurrentResolvedDataGraph().toDebugSummary()
    }

    fun buildModFilePreview(mod: Mod): ModFilePreview {
        val index = indexModContent(mod)

        val (dataWinners, rootWinners) = resolveCurrentWinningRecords()
        val winningRecords = dataWinners + rootWinners
        val winningByPath = winningRecords.associateBy { it.normalizedPath }

        val conflictsByPath = runCatching {
            val enabledMods = currentMods().filter { it.enabled }
            val indexes = enabledMods.associate { candidate ->
                candidate.id to indexContent(candidate)
            }
            ModOverlapAnalyzer.analyzeConflicts(enabledMods, indexes)
                .associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())

        val entries = index.entries.map { entry ->
            val winner = winningByPath[entry.normalizedPath]

            val status = when {
                entry.category == ModContentCategory.PLUGIN -> ModFilePreviewStatus.PLUGIN
                entry.category == ModContentCategory.ARCHIVE -> ModFilePreviewStatus.ARCHIVE
                entry.category == ModContentCategory.CONFIG -> ModFilePreviewStatus.CONFIG
                entry.category == ModContentCategory.SETUP_ONLY -> ModFilePreviewStatus.SETUP_ONLY
                entry.category == ModContentCategory.DOCUMENTATION -> ModFilePreviewStatus.DOCUMENTATION
                entry.category == ModContentCategory.OPTIONAL_MODULE -> ModFilePreviewStatus.OPTIONAL
                entry.category == ModContentCategory.IGNORED -> ModFilePreviewStatus.IGNORED
                entry.category == ModContentCategory.UNKNOWN -> ModFilePreviewStatus.UNKNOWN

                entry.isDeployable && winner == null ->
                    ModFilePreviewStatus.NOT_DEPLOYED

                entry.isDeployable && winner != null && winner.winningModId == mod.id ->
                    ModFilePreviewStatus.WINNING

                entry.isDeployable && winner != null && winner.winningModId != mod.id ->
                    ModFilePreviewStatus.OVERWRITTEN

                else -> ModFilePreviewStatus.UNKNOWN
            }

            val conflict = conflictsByPath[entry.normalizedPath]
            ModFilePreviewEntry(
                normalizedPath = entry.normalizedPath,
                originalPath = entry.originalPath,
                status = status,
                reason = entry.reason,
                deployScope = entry.deployScope,
                isDeployable = entry.isDeployable,
                winningModName = winner?.winningModName,
                overwrittenByModNames = if (status == ModFilePreviewStatus.WINNING) {
                    conflict?.losers?.map { it.modName }.orEmpty()
                } else {
                    emptyList()
                }
            )
        }

        val sortedEntries = entries.sortedBy { it.normalizedPath }

        return ModFilePreview(
            modId = mod.id,
            modName = mod.name,
            entries = sortedEntries,
            folderSummaries = buildFolderSummaries(sortedEntries)
        )
    }

    fun scanOverwriteFiles(gameId: String): OverwriteScanResult {
        val target = getResolvedDataTarget(gameId)
        if (!target.canDeploy) {
            return OverwriteScanResult(
                baselineExists = false,
                entries = emptyList(),
                message = buildString {
                    append("Data target is unavailable. Overwrite scanning did not read another target's state.")
                    if (!target.unavailableReason.isNullOrBlank()) {
                        append(" ${target.unavailableReason}")
                    }
                }
            )
        }

        val baselineRepository = getDataBaselineRepository(target)
        val baseline = baselineRepository.load()

        if (baseline == null) {
            return OverwriteScanResult(
                baselineExists = false,
                entries = emptyList(),
                message = "No Data baseline exists yet. Index the current target Data folder first."
            )
        }

        val currentTargetFiles = scanTargetDataFiles(target)
        val baselineByPath = baseline.files.associateBy { it.normalizedPath }
        val deployedPaths = DeploymentManifestRepository(target.manifestFile)
            .load()
            .map { it.normalizedPath }
            .toSet()

        val entries = currentTargetFiles
            .filterNot { it.normalizedPath in deployedPaths }
            .filterNot { shouldIgnoreOverwritePath(it.normalizedPath) }
            .mapNotNull { currentFile ->
                val baselineFile = baselineByPath[currentFile.normalizedPath]

                when {
                    baselineFile == null -> {
                        OverwriteEntry(
                            normalizedPath = currentFile.normalizedPath,
                            reason = getOverwriteReason(currentFile.normalizedPath),
                            sizeBytes = currentFile.sizeBytes,
                            modifiedEpochMillis = currentFile.modifiedEpochMillis,
                            status = "NEW"
                        )
                    }

                    hasBaselineFileChanged(baselineFile, currentFile) -> {
                        OverwriteEntry(
                            normalizedPath = currentFile.normalizedPath,
                            reason = "File changed after baseline was created",
                            sizeBytes = currentFile.sizeBytes,
                            modifiedEpochMillis = currentFile.modifiedEpochMillis,
                            status = "CHANGED"
                        )
                    }

                    else -> null
                }
            }
            .sortedBy { it.normalizedPath }

        return OverwriteScanResult(
            baselineExists = true,
            entries = entries,
            message = if (entries.isEmpty()) {
                "Overwrite is clean. No new or changed untracked files detected."
            } else {
                "Detected ${entries.size} overwrite candidate files."
            }
        )
    }

    /**
     * Deletes overwrite candidate files under the resolved Data target. A path is
     * removed only when it resolves inside the target and is not managed by ML2,
     * so a managed (deployed) file can never be deleted through this path. Empty
     * parent folders left behind are pruned up to, but not including, the Data
     * root. Callers pass paths from a current overwrite scan.
     */
    fun deleteOverwriteFiles(
        gameId: String,
        requestedPaths: Collection<String>
    ): OverwriteDeleteResult {
        val target = getResolvedDataTarget(gameId)
        if (!target.canDeploy) {
            return OverwriteDeleteResult(
                deletedCount = 0,
                refusedCount = requestedPaths.size,
                message = "Data target is unavailable. No overwrite files were deleted."
            )
        }

        val root = target.requireDeployDirectory()
        val managedPaths = DeploymentManifestRepository(target.manifestFile)
            .load()
            .mapTo(hashSetOf()) { it.normalizedPath }

        var deleted = 0
        val refused = mutableListOf<String>()
        for (requested in requestedPaths) {
            val normalized = PathUtils.normalize(requested)
            if (normalized == null || normalized != requested || normalized in managedPaths) {
                refused += requested
                continue
            }
            val file = resolveTargetFile(root, normalized)
            if (file == null || !file.isFile) {
                refused += requested
                continue
            }
            if (file.delete()) {
                deleted++
                pruneEmptyParents(file.parentFile, root)
            } else {
                refused += requested
            }
        }

        return OverwriteDeleteResult(
            deletedCount = deleted,
            refusedCount = refused.size,
            message = buildString {
                append("Deleted $deleted overwrite file(s).")
                if (refused.isNotEmpty()) {
                    append(" Skipped ${refused.size} path(s) that are managed, missing, or unsafe.")
                }
            }
        )
    }

    /** Resolves a normalized, lowercase relative path to the real file, matching case per component. */
    private fun resolveTargetFile(root: File, normalizedPath: String): File? {
        var current = root
        for (part in normalizedPath.split('/')) {
            if (part.isEmpty() || part == "." || part == "..") return null
            val match = current.listFiles()
                ?.firstOrNull { it.name.equals(part, ignoreCase = true) }
                ?: return null
            current = match
        }
        val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val canonicalFile = runCatching { current.canonicalFile }.getOrNull() ?: return null
        if (canonicalFile != canonicalRoot && !canonicalFile.toPath().startsWith(canonicalRoot.toPath())) {
            return null
        }
        return current
    }

    private fun pruneEmptyParents(start: File?, root: File) {
        val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: return
        var current = start
        while (current != null && runCatching { current.canonicalFile }.getOrNull() != canonicalRoot) {
            val children = current.listFiles() ?: return
            if (children.isNotEmpty()) return
            if (!current.delete()) return
            current = current.parentFile
        }
    }


    private fun buildFolderSummaries(
        entries: List<ModFilePreviewEntry>
    ): List<ModFileFolderSummary> {
        val grouped = entries.groupBy { entry ->
            val path = entry.normalizedPath
            if (path.contains("/")) {
                path.substringBefore("/") + "/"
            } else {
                path
            }
        }

        return grouped.map { (topLevelPath, groupEntries) ->
            val winningCount = groupEntries.count { it.status == ModFilePreviewStatus.WINNING }
            val overwrittenCount = groupEntries.count { it.status == ModFilePreviewStatus.OVERWRITTEN }
            val notDeployedCount = groupEntries.count { it.status == ModFilePreviewStatus.NOT_DEPLOYED }
            val pluginCount = groupEntries.count { it.status == ModFilePreviewStatus.PLUGIN }
            val archiveCount = groupEntries.count { it.status == ModFilePreviewStatus.ARCHIVE }
            val configCount = groupEntries.count { it.status == ModFilePreviewStatus.CONFIG }
            val setupCount = groupEntries.count { it.status == ModFilePreviewStatus.SETUP_ONLY }
            val documentationCount = groupEntries.count { it.status == ModFilePreviewStatus.DOCUMENTATION }
            val optionalCount = groupEntries.count { it.status == ModFilePreviewStatus.OPTIONAL }
            val ignoredCount = groupEntries.count { it.status == ModFilePreviewStatus.IGNORED }
            val unknownCount = groupEntries.count { it.status == ModFilePreviewStatus.UNKNOWN }
            val dataFileCount = groupEntries.count {
                it.isDeployable && it.deployScope == DeployScope.DATA
            }

            val gameRootFileCount = groupEntries.count {
                it.isDeployable && it.deployScope == DeployScope.GAME_ROOT
            }

            val overwritingModNames = groupEntries
                .filter { it.status == ModFilePreviewStatus.OVERWRITTEN }
                .mapNotNull { it.winningModName }
                .distinct()
                .sortedBy { it.lowercase() }

            val dominantStatus = when {
                overwrittenCount > 0 -> ModFilePreviewStatus.OVERWRITTEN
                winningCount > 0 -> ModFilePreviewStatus.WINNING
                pluginCount > 0 -> ModFilePreviewStatus.PLUGIN
                archiveCount > 0 -> ModFilePreviewStatus.ARCHIVE
                configCount > 0 -> ModFilePreviewStatus.CONFIG
                optionalCount > 0 -> ModFilePreviewStatus.OPTIONAL
                setupCount > 0 -> ModFilePreviewStatus.SETUP_ONLY
                documentationCount > 0 -> ModFilePreviewStatus.DOCUMENTATION
                ignoredCount > 0 -> ModFilePreviewStatus.IGNORED
                notDeployedCount > 0 -> ModFilePreviewStatus.NOT_DEPLOYED
                else -> ModFilePreviewStatus.UNKNOWN
            }

            ModFileFolderSummary(
                displayName = topLevelPath,
                normalizedPath = topLevelPath.removeSuffix("/"),
                isTopLevelFile = !topLevelPath.endsWith("/"),
                totalCount = groupEntries.size,
                dataFileCount = dataFileCount,
                gameRootFileCount = gameRootFileCount,
                winningCount = winningCount,
                overwrittenCount = overwrittenCount,
                notDeployedCount = notDeployedCount,
                pluginCount = pluginCount,
                archiveCount = archiveCount,
                configCount = configCount,
                setupCount = setupCount,
                documentationCount = documentationCount,
                optionalCount = optionalCount,
                ignoredCount = ignoredCount,
                unknownCount = unknownCount,
                dominantStatus = dominantStatus,
                overwritingModNames = overwritingModNames
            )
        }.sortedWith(
            compareBy<ModFileFolderSummary> { it.isTopLevelFile }
                .thenBy { it.displayName.lowercase() }
        )
    }

    private fun getDataBaselineRepository(
        target: ResolvedDeploymentTarget
    ): DataBaselineRepository {
        return DataBaselineRepository(
            checkNotNull(target.baselineFile) {
                "Resolved Data target does not provide a baseline file."
            }
        )
    }

    fun hasDataBaseline(gameId: String): Boolean {
        val target = getResolvedDataTarget(gameId)
        return target.canDeploy && getDataBaselineRepository(target).exists()
    }

    fun rebuildDataBaseline(gameId: String): DataBaselineSnapshot {
        val target = getResolvedDataTarget(gameId)
        check(target.canDeploy) {
            buildString {
                append("Data target is unavailable. Refusing to rebuild a baseline using another target's state.")
                if (!target.unavailableReason.isNullOrBlank()) {
                    append(" ${target.unavailableReason}")
                }
            }
        }

        val targetFiles = scanTargetDataFiles(target)
        val deployedPaths = DeploymentManifestRepository(target.manifestFile)
            .load()
            .map { it.normalizedPath }
            .toSet()

        val baselineFiles = targetFiles
            .filterNot { it.normalizedPath in deployedPaths }
            .filterNot { shouldIgnoreOverwritePath(it.normalizedPath) }
            .map {
                DataBaselineFileRecord(
                    normalizedPath = it.normalizedPath,
                    sizeBytes = it.sizeBytes,
                    modifiedEpochMillis = it.modifiedEpochMillis
                )
            }
            .sortedBy { it.normalizedPath }

        val snapshot = DataBaselineSnapshot(
            gameId = gameId,
            createdAtEpochMillis = System.currentTimeMillis(),
            targetDescription = target.identity.target,
            files = baselineFiles
        )

        getDataBaselineRepository(target).save(snapshot)
        return snapshot
    }

    private fun scanTargetDataFiles(
        target: ResolvedDeploymentTarget
    ): List<TargetDataFileEntry> {
        return overwriteScanner.scanLocalDataFolder(
            target.requireDeployDirectory()
        )
    }

    private fun hasBaselineFileChanged(
        baseline: DataBaselineFileRecord,
        current: TargetDataFileEntry
    ): Boolean {
        if (baseline.sizeBytes != null && current.sizeBytes != null && baseline.sizeBytes != current.sizeBytes) {
            return true
        }

        return baseline.modifiedEpochMillis != null &&
                current.modifiedEpochMillis != null &&
                baseline.modifiedEpochMillis != current.modifiedEpochMillis
    }

    private fun shouldIgnoreOverwritePath(normalizedPath: String): Boolean {
        val lower = normalizedPath.lowercase()

        return lower == "plugins.txt" ||
                lower == "loadorder.txt" ||
                lower.endsWith(".bak") ||
                lower.endsWith(".tmp") ||
                lower.endsWith(".old")
    }

    private fun getOverwriteReason(normalizedPath: String): String {
        val lower = normalizedPath.lowercase()

        return when {
            lower.endsWith(".log") ->
                "Generated log file"

            lower.startsWith("skse/plugins/") ||
                    lower.startsWith("skse/plugins/") ||
                    lower.startsWith("nvse/plugins/") ||
                    lower.startsWith("obse/plugins/") ||
                    lower.startsWith("fose/plugins/") ||
                    lower.startsWith("f4se/plugins/") ->
                "Script extender generated file"

            lower.contains("cache") ->
                "Possible generated cache file"

            lower.endsWith(".ini") ->
                "Generated or externally modified config file"

            lower.endsWith(".esp") ||
                    lower.endsWith(".esm") ||
                    lower.endsWith(".esl") ->
                "New plugin file found outside Mod Loader 2 deployment"

            else ->
                "File was created or changed after the Data baseline was indexed"
        }
    }
}
