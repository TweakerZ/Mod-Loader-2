package com.fnis.android.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fnis.android.R
import com.fnis.android.data.FnisDataRepository
import com.fnis.android.data.FnisSettings
import com.fnis.android.data.IniWriter
import com.fnis.android.data.LoaderGame
import com.fnis.android.data.LoaderGameIntent
import com.fnis.android.data.LoaderGameManifest
import com.fnis.android.data.LoaderGameRelay
import com.fnis.android.data.StoragePaths
import com.fnis.android.model.FnisIni
import com.fnis.android.service.FnisGeneratorService
import com.fnis.android.service.TemplateProcessor
import java.io.File

class AnimController(
    private val context: Context,
    private val requestStorageAccess: () -> Unit,
    private val openFolderPicker: (zipOutput: Boolean) -> Unit
) {

    private lateinit var service: FnisGeneratorService
    private lateinit var settings: FnisSettings

    /* Compose-observed state */
    internal var folderPath by mutableStateOf<String?>(null)
    internal var storageGranted by mutableStateOf(false)
    internal var statusText by mutableStateOf("")
    internal var summaryText by mutableStateOf("")
    internal var patches by mutableStateOf<List<PatchUi>>(emptyList())
    internal var pscd by mutableStateOf(false)
    internal var instantExecute by mutableStateOf(false)
    internal var ctdCalculation by mutableStateOf(false)
    internal var busy by mutableStateOf(false)
    internal var logText by mutableStateOf("")
    internal var zipOutputPath by mutableStateOf<String?>(null)
    private var pathPromptTarget by mutableStateOf<PickTarget?>(null)
    internal var pathPromptInitial by mutableStateOf("/storage/emulated/0/")
    internal var gameSourceText by mutableStateOf("")

    /* Local state */
    internal var selectedFolder: File? = null
    internal var currentIni: FnisIni? = null
    internal var loadedPath: String? = null
    internal var startupPromptDone = false
    internal var startupAccessRequested = false
    private val logBuffer = StringBuilder()

    private enum class PickTarget { DATA, ZIP_OUTPUT }

    private var pendingPick: PickTarget? = null

    fun start() {
        service = FnisGeneratorService(context)
        service.initialize()
        settings = FnisSettings(context)
        readPreferences()
        updateUiState()
        restoreSavedFolder()
        LoaderGameRelay.observe { refreshGameSelection() }
        if (StoragePaths.hasAllFilesAccess(context)) {
            LoaderGameIntent.request(context)
        }
    }

    fun resume() {
        refreshStorageStatus()
        refreshGameSelection()
    }

    fun stop() {
        LoaderGameRelay.clearObserver()
    }

    fun handlePickedFolder(uri: Uri, zipOutput: Boolean) {
        persistPermission(uri)
        val folder = StoragePaths.resolve(context, uri)
        if (folder == null) {
            logMessage(context.getString(R.string.msg_path_unresolved))
            showPathPrompt(if (zipOutput) PickTarget.ZIP_OUTPUT else PickTarget.DATA)
        } else {
            applyPath(if (zipOutput) PickTarget.ZIP_OUTPUT else PickTarget.DATA, folder)
        }
    }

    /** The freshest value from either channel, preferring the newer timestamp. */
    private fun latestGame(): LoaderGame? {
        val manifest = LoaderGameManifest.read()
        val relayed = LoaderGameRelay.latest
        return when {
            relayed == null -> manifest
            manifest == null -> relayed
            relayed.updatedAtMillis >= manifest.updatedAtMillis -> relayed
            else -> manifest
        }
    }

    /**
     * MOD Loader 2 owns the game selection, so it is re-read on every resume.
     * The broadcast value is used when it is newer than the manifest file.
     * Without a usable selection the app keeps its own saved folder and, on a
     * fresh start with nothing saved, asks for the Skyrim Data folder.
     */
    private fun refreshGameSelection() {
        if (!StoragePaths.hasAllFilesAccess(context)) {
            gameSourceText = context.getString(R.string.game_source_manual)
            requestStartupAccess()
            return
        }

        val loader = latestGame()
        if (loader == null) {
            gameSourceText = context.getString(R.string.game_source_manual)
            useSavedFolder()
            promptForGameFolder(context.getString(R.string.msg_loader_missing))
            return
        }

        val name = loader.displayName.ifBlank { loader.gameId }
        if (loader.gameId != LoaderGameManifest.SKYRIM_LE) {
            gameSourceText = context.getString(R.string.game_source_other, name)
            useSavedFolder()
            promptForGameFolder(context.getString(R.string.msg_loader_other_game, name))
            return
        }

        if (LoaderGameManifest.isStale(loader)) {
            gameSourceText = context.getString(R.string.game_source_stale, name)
            useSavedFolder()
            promptForGameFolder(context.getString(R.string.msg_loader_stale))
            return
        }

        val data = LoaderGameManifest.resolveDataFolder(loader)
        if (data == null) {
            gameSourceText = context.getString(R.string.game_source_unavailable, name)
            useSavedFolder()
            promptForGameFolder(context.getString(R.string.msg_loader_folder_missing))
            return
        }

        gameSourceText = context.getString(R.string.game_source_loader, name)
        startupPromptDone = true
        if (selectedFolder?.absolutePath != data.absolutePath) {
            logMessage(context.getString(R.string.msg_loader_applied, data.absolutePath))
            applyDataFolder(data)
        }
    }

    private fun useSavedFolder() {
        val saved = settings.dataPath ?: return
        if (loadedPath == saved) return
        val folder = File(saved)
        if (folder.isDirectory) {
            selectedFolder = folder
            folderPath = folder.absolutePath
            loadData(folder)
        } else {
            settings.dataPath = null
        }
    }

    private fun promptForGameFolder(reason: String) {
        if (startupPromptDone || busy) return
        if (selectedFolder != null || loadedPath != null) return
        startupPromptDone = true
        logMessage(reason)
        statusText = context.getString(R.string.status_waiting_game_folder)
        summaryText = reason
        Handler(Looper.getMainLooper()).post {
            pickDirectory(PickTarget.DATA)
        }
    }

    /**
     * A fresh install has no folder to look at yet, and the MOD Loader 2
     * manifest cannot be read without all-files access. Ask for that first,
     * then the folder prompt runs once access is granted.
     */
    private fun requestStartupAccess() {
        if (startupAccessRequested || startupPromptDone) return
        if (selectedFolder != null || loadedPath != null) return
        if (!settings.dataPath.isNullOrBlank()) return
        startupAccessRequested = true
        statusText = context.getString(R.string.status_waiting_access)
        summaryText = context.getString(R.string.msg_loader_need_access)
        logMessage(context.getString(R.string.msg_loader_need_access))
        Handler(Looper.getMainLooper()).post {
            requestStorageAccess()
        }
    }

    private fun readPreferences() {
        storageGranted = StoragePaths.hasAllFilesAccess(context)
        pscd = settings.pscd ?: false
        instantExecute = settings.instantExecute ?: false
        ctdCalculation = settings.loadCtdCalculation ?: true
        zipOutputPath = settings.zipOutputPath
    }

    private fun refreshStorageStatus() {
        storageGranted = StoragePaths.hasAllFilesAccess(context)
    }

    private fun persistPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Some providers only grant read access; the real path is what matters.
        }
    }

    private fun pickDirectory(target: PickTarget) {
        openFolderPicker(target == PickTarget.ZIP_OUTPUT)
    }

    private fun applyPath(target: PickTarget, picked: File) {
        when (target) {
            PickTarget.DATA -> applyDataFolder(picked)
            PickTarget.ZIP_OUTPUT -> applyZipOutputFolder(picked)
        }
    }

    private fun restoreSavedFolder() {
        val saved = settings.dataPath ?: return
        val folder = File(saved)
        if (folder.isDirectory) {
            selectedFolder = folder
            folderPath = folder.absolutePath
            updateUiState()
        } else {
            settings.dataPath = null
        }
    }

    private fun applyDataFolder(picked: File) {
        if (!picked.isDirectory) {
            logMessage(context.getString(R.string.msg_folder_missing, picked.path))
            return
        }

        // Users often pick the Skyrim root instead of Data.
        val dataDir = when {
            picked.name.equals("Data", ignoreCase = true) -> picked
            File(picked, "Data").isDirectory -> File(picked, "Data")
            else -> picked
        }

        selectedFolder = dataDir
        settings.dataPath = dataDir.absolutePath
        folderPath = dataDir.absolutePath
        logMessage(context.getString(R.string.msg_data_folder, dataDir.absolutePath))

        if (!StoragePaths.hasAllFilesAccess(context)) {
            storageGranted = false
            logMessage(context.getString(R.string.storage_missing))
            statusText = context.getString(R.string.status_waiting_access)
            summaryText = context.getString(R.string.storage_missing)
            requestStorageAccess()
            updateUiState()
            return
        }

        loadData(dataDir)
        updateUiState()
    }

    /**
     * The zip output folder is written to by real filesystem path, so it needs
     * the same all-files access the Data folder does.
     */
    private fun applyZipOutputFolder(picked: File) {
        if (!picked.isDirectory) {
            logMessage(context.getString(R.string.msg_folder_missing, picked.path))
            return
        }

        zipOutputPath = picked.absolutePath
        settings.zipOutputPath = picked.absolutePath
        logMessage(context.getString(R.string.msg_zip_output_folder, picked.absolutePath))

        if (!StoragePaths.hasAllFilesAccess(context)) {
            storageGranted = false
            logMessage(context.getString(R.string.storage_missing))
            requestStorageAccess()
        }
    }

    private fun loadData(dir: File) {
        statusText = context.getString(R.string.status_loading)
        summaryText = dir.absolutePath
        busy = true

        Thread {
            val report = try {
                FnisDataRepository.load(dir)
            } catch (e: Exception) {
                FnisDataRepository.LoadReport(
                    ok = false,
                    lines = emptyList(),
                    errors = listOf("Could not read FNIS data: ${e.message}")
                )
            }

            Handler(Looper.getMainLooper()).post {
                busy = false
                report.lines.forEach { line -> logMessage(line) }
                report.errors.forEach { line -> logMessage(context.getString(R.string.msg_warning, line)) }

                if (report.ok) {
                    loadedPath = dir.absolutePath
                    val loadedIni = FnisDataRepository.ini
                    currentIni = loadedIni.copy(
                        pscd = settings.pscd ?: loadedIni.pscd,
                        instantExecute = settings.instantExecute ?: loadedIni.instantExecute,
                        loadCtdCalculation = settings.loadCtdCalculation ?: loadedIni.loadCtdCalculation
                    )
                    pscd = currentIni?.pscd ?: false
                    instantExecute = currentIni?.instantExecute ?: false
                    ctdCalculation = currentIni?.loadCtdCalculation ?: true

                    statusText = context.getString(R.string.status_ready)
                    summaryText = buildString {
                        append(FnisDataRepository.patches.count { it.hidden == 0 && it.numBones == 0 })
                            .append(" patches · ")
                        append(FnisDataRepository.groups.size).append(" groups · ")
                        append(FnisDataRepository.templates.size).append(" templates")
                    }
                    logMessage(context.getString(R.string.msg_data_loaded, dir.absolutePath))
                    loadPatches()
                } else {
                    statusText = context.getString(R.string.status_error)
                    summaryText = report.errors.firstOrNull() ?: context.getString(R.string.msg_no_data_folder)
                    loadPatches()
                }
                updateUiState()
            }
        }.start()
    }

    private fun loadPatches() {
        patches = FnisDataRepository.patches
            .filter { it.hidden == 0 && it.numBones == 0 }
            .map { patch ->
                PatchUi(
                    id = patch.patchId,
                    description = patch.description,
                    ctd = patch.ctdContribution,
                    enabled = settings.isPatchEnabled(patch.patchId)
                )
            }
    }

    internal fun runGeneration() {
        if (!FnisDataRepository.loaded) {
            statusText = context.getString(R.string.status_waiting_access)
            summaryText = context.getString(R.string.storage_missing)
            logMessage(context.getString(R.string.msg_no_fnis_data))
            return
        }

        val ini = currentIni ?: FnisDataRepository.ini
        busy = true
        statusText = context.getString(R.string.status_generating)
        summaryText = ""

        val groups = FnisDataRepository.groups
        val selectablePatches = FnisDataRepository.patches.filter {
            it.hidden == 0 && it.numBones == 0
        }
        val patchSelection = patches
        val enabledIds = patchSelection.filter { it.enabled }.map { it.id }.toSet()
        val selectedPatches = selectablePatches.filter { it.patchId in enabledIds }
        val disabledIds = selectablePatches
            .filterNot { it.patchId in enabledIds }
            .map { it.patchId }
            .toSet()

        if (disabledIds.isNotEmpty()) {
            logMessage(
                context.getString(
                    R.string.msg_skipping_patches,
                    disabledIds.size,
                    disabledIds.sorted().joinToString(", ")
                )
            )
        }

        Thread {
            try {
                val processor = TemplateProcessor()
                val generated = service.generateBehaviorFiles(
                    ini,
                    groups,
                    emptyList(),
                    selectedPatches,
                    processor,
                    disabledIds
                ) { message ->
                    Handler(Looper.getMainLooper()).post {
                        statusText = message
                    }
                }

                Handler(Looper.getMainLooper()).post {
                    busy = false
                    statusText = context.getString(R.string.status_complete)
                    val skipped = generated.count {
                        it.contains("SKIPPED") || it.contains("CONVERSION FAILED")
                    }
                    summaryText = if (skipped > 0) {
                        context.getString(R.string.label_generated_skipped, skipped)
                    } else {
                        context.getString(R.string.label_generated_count, generated.size)
                    }
                    logMessage(context.getString(R.string.status_complete))
                    logMessage(context.getString(R.string.msg_generation_complete))
                    for (file in generated) {
                        logMessage(context.getString(R.string.label_generated_file, file))
                    }
                    logMessage(context.getString(R.string.msg_generation_kept_in_app))
                }
            } catch (e: Throwable) {
                // Throwable, not Exception: an OutOfMemoryError on a large
                // template would otherwise leave the screen busy forever.
                Handler(Looper.getMainLooper()).post {
                    busy = false
                    statusText = context.getString(R.string.status_error)
                    summaryText = e.message ?: ""
                    logMessage(context.getString(R.string.status_error) + ": " + e.message)
                }
            }
        }.start()
    }

    /**
     * Packs the last generation into a fixed-name mod archive inside the
     * selected output folder. A mod loader installs the archive like any other
     * mod, so the Skyrim Data folder is never written to directly.
     */
    internal fun createModZip() {
        val targetDir = zipOutputPath?.let(::File)
        if (targetDir == null || !targetDir.isDirectory) {
            logMessage(context.getString(R.string.msg_zip_output_missing))
            pickDirectory(PickTarget.ZIP_OUTPUT)
            return
        }

        val outputDir = service.getOutputDir()
        if (!outputDir.exists() || outputDir.listFiles()?.isEmpty() == true) {
            logMessage(context.getString(R.string.msg_no_export_files))
            return
        }

        busy = true
        statusText = context.getString(R.string.status_building_zip)
        summaryText = targetDir.absolutePath

        Thread {
            try {
                val result = service.buildModZip(targetDir)
                Handler(Looper.getMainLooper()).post {
                    busy = false
                    statusText = context.getString(R.string.status_complete)
                    summaryText = context.getString(R.string.label_zip_saved)
                    result.entries.forEach { entry ->
                        logMessage(context.getString(R.string.label_zip_entry, entry))
                    }
                    if (result.skipped.isNotEmpty()) {
                        logMessage(
                            context.getString(
                                R.string.msg_zip_skipped,
                                result.skipped.joinToString(", ")
                            )
                        )
                    }
                    logMessage(context.getString(R.string.msg_zip_saved, result.file.absolutePath))
                    logMessage(context.getString(R.string.msg_zip_install))
                }
            } catch (e: Throwable) {
                Handler(Looper.getMainLooper()).post {
                    busy = false
                    statusText = context.getString(R.string.status_error)
                    summaryText = e.message ?: ""
                    logMessage(context.getString(R.string.msg_zip_failed, e.message.orEmpty()))
                }
            }
        }.start()
    }

    private fun persistIni() {
        val dir = selectedFolder ?: return
        val ini = currentIni ?: return
        try {
            IniWriter.write(dir, ini)
        } catch (e: Exception) {
            logMessage(context.getString(R.string.msg_ini_write_failed, e.message.orEmpty()))
        }
    }

    private fun showPathPrompt(target: PickTarget) {
        pathPromptInitial = "/storage/emulated/0/"
        pathPromptTarget = target
    }

    private fun pathPromptTitle(target: PickTarget): String = context.getString(
        if (target == PickTarget.DATA) R.string.label_data_folder else R.string.label_zip_output
    )

    internal fun confirmPathPrompt(path: String) {
        val target = pathPromptTarget ?: return
        pathPromptTarget = null
        if (path.isNotBlank()) applyPath(target, File(path))
    }

    private fun updateUiState() {
        val hasFolder = selectedFolder != null
        if (!hasFolder) {
            statusText = context.getString(R.string.status_ready)
            summaryText = context.getString(R.string.summary_empty)
        }
    }

    private fun logMessage(message: String) {
        logBuffer.append(message).append('\n')
        logText = logBuffer.toString()
    }

    internal fun clearLog() {
        logBuffer.setLength(0)
        logText = ""
    }

    internal fun updatePscd(checked: Boolean) {
        pscd = checked
        currentIni = (currentIni ?: FnisIni()).copy(pscd = checked)
        settings.pscd = checked
        persistIni()
    }

    internal fun updateInstantExecute(checked: Boolean) {
        instantExecute = checked
        currentIni = (currentIni ?: FnisIni()).copy(instantExecute = checked)
        settings.instantExecute = checked
        persistIni()
    }

    internal fun updateCtdCalculation(checked: Boolean) {
        ctdCalculation = checked
        currentIni = (currentIni ?: FnisIni()).copy(loadCtdCalculation = checked)
        settings.loadCtdCalculation = checked
        persistIni()
    }

    internal fun togglePatch(id: String, enabled: Boolean) {
        settings.setPatchEnabled(id, enabled)
        patches = patches.map { if (it.id == id) it.copy(enabled = enabled) else it }
    }

    internal fun currentPathPromptTitle(): String? = pathPromptTarget?.let(::pathPromptTitle)

    internal fun dismissPathPrompt() {
        pathPromptTarget = null
    }
}
