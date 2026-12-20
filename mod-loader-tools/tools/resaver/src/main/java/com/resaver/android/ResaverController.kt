package com.resaver.android

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class LoadProbe(
    val info: SaveVersionInfo,
    val save: SaveFile?,
    val scan: ScanReport?,
    val error: String?
)

internal data class RestoreOverwriteRequest(
    val backup: BackupRecord,
    val destination: File
)

private data class CleanRun(
    val outcome: CleanOutcome,
    val siblingBackup: File?,
    val scan: ScanReport,
    val appBackup: BackupRecord,
    val backups: List<BackupRecord>
)

class ResaverController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestStorageAccess: () -> Unit,
    private val openFolderPicker: (manualFallback: Boolean) -> Unit,
    private val requestPermissions: (Array<String>) -> Unit
) {

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val backupStore by lazy {
        SaveBackupStore(File(context.filesDir, SaveBackupStore.BACKUP_DIR_NAME))
    }

    internal var savesFolderPath by mutableStateOf<String?>(null)
    internal var storageGranted by mutableStateOf(false)
    internal var saveFiles by mutableStateOf<List<File>>(emptyList())
    internal var selectedSaveIndex by mutableStateOf(0)
    internal var summary by mutableStateOf<SaveSummary?>(null)
    internal var report by mutableStateOf<ScanReport?>(null)
    internal var formatInfo by mutableStateOf<SaveVersionInfo?>(null)
    internal var options by mutableStateOf(CleanOptions())
    internal var selectedScripts by mutableStateOf<Set<String>>(emptySet())
    internal var showScripts by mutableStateOf(false)
    internal var showSettings by mutableStateOf(false)
    internal var scriptQuery by mutableStateOf("")
    internal var scriptFilter by mutableStateOf(0)
    internal var busy by mutableStateOf(false)
    internal var statusText by mutableStateOf("")
    internal var logText by mutableStateOf("")
    internal var saveBroken by mutableStateOf(false)

    internal var backups by mutableStateOf<List<BackupRecord>>(emptyList())
    internal var showBackups by mutableStateOf(false)
    internal var restorePrompt by mutableStateOf<BackupRecord?>(null)
    internal var restoreDestinationPrompt by mutableStateOf<BackupRecord?>(null)
    internal var restoreOverwritePrompt by mutableStateOf<RestoreOverwriteRequest?>(null)

    internal var manualPathDialog by mutableStateOf(false)
    internal var cleanReport by mutableStateOf<CleanReport?>(null)
    private var cleanReportSave: SaveFile? = null

    // Dismissed once per launch, so a refusal does not turn into a nag.
    internal var storagePromptDismissed by mutableStateOf(false)
    private var detectingFolder by mutableStateOf(false)

    private var loaded: SaveFile? = null
    private var pendingPick = false
    private val sessionLog = StringBuilder()

    fun start() {
        savesFolderPath = prefs.getString(PREF_SAVES_PATH, null)
        statusText = context.getString(R.string.status_ready)
        maybeRequestLegacyPermission()
        refreshBackups()
    }

    fun resume() {
        refreshStorageStatus()
    }

    fun onPermissionsResult() {
        refreshStorageStatus()
    }

    fun handlePickedFolder(uri: Uri, manualFallback: Boolean) {
        StoragePaths.persistPermission(context, uri)
        val resolved = StoragePaths.resolve(context, uri)
        if (resolved != null && resolved.isDirectory) {
            applySavesFolder(resolved.absolutePath)
        } else if (manualFallback) {
            promptForManualPath()
        }
    }


    /* --------------------------------------------------------------------- */
    /* Storage                                                               */
    /* --------------------------------------------------------------------- */

    internal fun refreshStorageStatus() {
        val granted = StoragePaths.hasAllFilesAccess(context)
        val wasGranted = storageGranted
        storageGranted = granted

        if (!granted) {
            if (savesFolderPath != null) {
                statusText = "All files access is required to read saves."
            }
            return
        }

        if (!wasGranted || savesFolderPath == null) {
            // Access is new (or a folder was never picked): look for the saves
            // folder before asking the user to choose one.
            locateSavesFolder()
        } else if (saveFiles.isEmpty()) {
            scanSaves()
        }
    }

    /**
     * Finds the saves folder on shared storage. Falls back to the folder
     * picker when nothing is found.
     */
    internal fun locateSavesFolder() {
        if (detectingFolder) return

        val stored = savesFolderPath?.let { File(it) }
        if (stored != null && stored.isDirectory) {
            scanSaves()
            return
        }

        detectingFolder = true
        statusText = "Looking for your Skyrim saves…"
        scope.launch {
            val found = withContext(Dispatchers.IO) { StoragePaths.detectSavesFolder() }
            detectingFolder = false
            if (found != null) {
                log("Found saves folder: ${found.absolutePath}")
                applySavesFolder(found.absolutePath)
            } else {
                savesFolderPath = null
                statusText = "No saves folder found — choose one to continue."
                log("No saves folder found automatically.")
            }
        }
    }

    internal fun maybeRequestLegacyPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray())
        }
    }

    /* --------------------------------------------------------------------- */
    /* Folder selection                                                      */
    /* --------------------------------------------------------------------- */

    internal fun promptForManualPath() {
        manualPathDialog = true
    }

    internal fun applySavesFolder(path: String) {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) {
            toast("Folder does not exist: $path")
            log("Invalid folder: $path")
            return
        }
        savesFolderPath = dir.absolutePath
        prefs.edit().putString(PREF_SAVES_PATH, dir.absolutePath).apply()
        log("Saves folder: ${dir.absolutePath}")
        scanSaves()
    }

    /* --------------------------------------------------------------------- */
    /* Loading                                                               */
    /* --------------------------------------------------------------------- */

    internal fun scanSaves() {
        val dir = savesFolderPath?.let { File(it) } ?: return
        if (!storageGranted) {
            statusText = "All files access is required to read saves."
            return
        }
        statusText = "Scanning ${dir.name}…"
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                dir.listFiles { f ->
                    f.isFile && SaveFile.isSaveName(f.name)
                }?.sortedByDescending { it.lastModified() } ?: emptyList()
            }
            saveFiles = found
            if (found.isEmpty()) {
                summary = null
                report = null
                formatInfo = null
                loaded = null
                saveBroken = false
                statusText = "No .ess saves found in ${dir.name}."
                log("No saves in ${dir.absolutePath}")
                return@launch
            }

            log("Found ${found.size} save(s) in ${dir.name}.")
            val keepName = summary?.fileName
            val index = found.indexOfFirst { it.name == keepName }.takeIf { it >= 0 } ?: 0
            selectedSaveIndex = index
            loadSave(found[index])
        }
    }

    internal fun loadSave(file: File) {
        if (!storageGranted) {
            statusText = "Grant all files access first."
            return
        }
        busy = true
        statusText = context.getString(R.string.status_reading, file.name)
        log("Reading ${file.name} (${file.length() / 1024} KB)")
        scope.launch {
            val probe = withContext(Dispatchers.IO) {
                val analyzed = SaveFormatAnalyzer.analyze(file)
                if (!analyzed.canClean) {
                    LoadProbe(analyzed, null, null, analyzed.reason)
                } else {
                    runCatching {
                        val save = SaveFile.load(file)
                        val scan = save.scan()
                        val enriched = analyzed.copy(
                            formVersion = save.ess.formVersion.toInt() and 0xFF,
                            versionString = save.ess.versionString,
                            compression = save.ess.header.compression.name
                        )
                        LoadProbe(enriched, save, scan, null)
                    }.getOrElse { ex ->
                        LoadProbe(analyzed, null, null, ex.message ?: ex.javaClass.simpleName)
                    }
                }
            }
            busy = false
            formatInfo = probe.info
            val save = probe.save
            val scan = probe.scan
            if (save != null && scan != null) {
                loaded = save
                summary = save.summary()
                report = scan
                saveBroken = save.ess.isBroken
                selectedScripts = emptySet()
                scriptQuery = ""
                scriptFilter = 0
                val s = summary!!
                statusText = if (saveBroken) {
                    "${s.playerName.ifBlank { file.name }} · level ${s.level} · damaged"
                } else {
                    "${s.playerName.ifBlank { file.name }} · level ${s.level} · ${probe.info.formatShortLabel}"
                }
                log(
                    "Loaded ${s.scriptCount} scripts, ${s.instanceCount} instances, " +
                        "${s.threadCount} threads, ${s.formCount} changeforms."
                )
                log(
                    "Format: ${probe.info.gameLabel} (${probe.info.formatShortLabel}, " +
                        "form ${probe.info.formVersion ?: "?"}, ${probe.info.compression ?: "?"})."
                )
                log(
                    "Preview: ${scan.undefinedElements} undefined, ${scan.unattachedInstances} unattached, " +
                        "${scan.nonexistentInstances} non-existent, ${scan.formlistNullrefs} nullrefs."
                )
                if (save.ess.isBroken) {
                    log("Warning: the save reported a truncation/parse error. Cleaning is disabled.")
                }
            } else {
                loaded = null
                summary = null
                report = null
                saveBroken = false
                if (!probe.info.canClean) {
                    statusText = context.getString(R.string.status_blocked_format, probe.info.formatShortLabel)
                    log("Blocked: ${probe.info.reason}")
                } else {
                    statusText = context.getString(R.string.status_could_not_read, file.name)
                    log("ERROR: ${probe.error ?: "Unknown read failure"}")
                }
            }
        }
    }

    /* --------------------------------------------------------------------- */
    /* Cleaning                                                              */
    /* --------------------------------------------------------------------- */

    internal fun confirmAndClean() {
        if (busy) return
        val save = loaded ?: return
        val scan = report ?: return
        val info = formatInfo
        if (info != null && !info.canClean) {
            statusText = context.getString(R.string.status_blocked_format, info.formatShortLabel)
            toast(context.getString(R.string.status_blocked_format, info.formatShortLabel))
            return
        }
        if (saveBroken) {
            return
        }
        val steps = describeSteps(scan, options, selectedScripts)
        if (steps.isEmpty()) {
            toast(context.getString(R.string.status_nothing_selected))
            return
        }

        val opts = options
        val names = selectedScripts
        busy = true
        statusText = context.getString(R.string.status_analyzing, save.file.name)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val freshInfo = SaveFormatAnalyzer.analyze(save.file).copy(
                        formVersion = save.ess.formVersion.toInt() and 0xFF,
                        versionString = save.ess.versionString,
                        compression = save.ess.header.compression.name
                    )
                    freshInfo to CleanReportFormatter.build(
                        CleanReportInput(
                            format = freshInfo,
                            summary = save.summary(),
                            scan = scan,
                            options = opts,
                            selectedScripts = names,
                            backupCount = backups.size
                        )
                    )
                }
            }
            busy = false
            result.onSuccess { (freshInfo, reportResult) ->
                formatInfo = freshInfo
                if (!freshInfo.canClean) {
                    val message = context.getString(R.string.status_blocked_format, freshInfo.formatShortLabel)
                    statusText = message
                    toast(message)
                    log("Cleaning blocked: ${freshInfo.reason}")
                    return@onSuccess
                }
                cleanReportSave = save
                cleanReport = reportResult
            }.onFailure { ex ->
                statusText = context.getString(R.string.status_could_not_read, save.file.name)
                log("ERROR analyzing before clean: ${ex.message ?: ex.javaClass.simpleName}")
            }
        }
    }

    internal fun cleanAndSave(save: SaveFile) {
        if (busy) return
        val info = formatInfo
        if (info != null && !info.canClean) {
            val message = context.getString(R.string.status_blocked_format, info.formatShortLabel)
            statusText = message
            toast(message)
            return
        }
        busy = true
        statusText = context.getString(R.string.status_cleaning, save.file.name)
        val opts = options
        val names = selectedScripts
        log("Cleaning: undefined=${opts.undefined}, unattached=${opts.unattached}, " +
            "nonexistent=${opts.nonexistent}, formlists=${opts.formlists}, named=${names.size}")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val appBackup = backupStore.createBackup(save.file)
                    val outcome = save.clean(opts, names)
                    val siblingBackup = if (outcome.changed) save.write().BACKUP_FILE?.toFile() else null
                    val scan = save.scan()
                    val updatedBackups = runCatching { backupStore.listBackups() }.getOrDefault(emptyList())
                    CleanRun(outcome, siblingBackup, scan, appBackup, updatedBackups)
                }
            }
            busy = false
            result.onSuccess { run ->
                report = run.scan
                summary = save.summary()
                selectedScripts = emptySet()
                backups = run.backups
                formatInfo = formatInfo?.copy(
                    fileSizeBytes = save.file.length(),
                    lastModifiedMillis = save.file.lastModified().takeIf { it > 0L }
                )
                log("App backup: ${run.appBackup.backupRelativePath} (${run.appBackup.sizeBytes} bytes)")
                if (!run.outcome.changed) {
                    statusText = "Nothing was removed."
                    log("No changes were necessary.")
                    return@onSuccess
                }
                val outcome = run.outcome
                val parts = mutableListOf<String>()
                if (outcome.removedScripts > 0) parts += "${outcome.removedScripts} scripts"
                if (outcome.removedInstances > 0) parts += "${outcome.removedInstances} instances"
                if (outcome.removedReferences > 0) parts += "${outcome.removedReferences} references"
                if (outcome.removedStructs > 0) parts += "${outcome.removedStructs} structs"
                if (outcome.terminatedThreads > 0) parts += "${outcome.terminatedThreads} threads"
                if (outcome.formlistNullrefs > 0) parts += "${outcome.formlistNullrefs} nullrefs"
                val summaryLine = if (parts.isEmpty()) "no elements" else parts.joinToString(", ")
                statusText = "Cleaned and saved."
                log("Removed $summaryLine.")
                if (run.siblingBackup != null) log("Backup: ${run.siblingBackup.name}")
                log("New size: ${save.file.length() / 1024} KB")
            }.onFailure { ex ->
                statusText = "Cleaning failed."
                log("ERROR: ${ex.message ?: ex.javaClass.simpleName}")
                log("The original save was not modified.")
                refreshBackups()
            }
        }
    }

    internal fun confirmClean() {
        val save = cleanReportSave
        cleanReport = null
        cleanReportSave = null
        if (save != null) cleanAndSave(save)
    }

    internal fun dismissCleanReport() {
        cleanReport = null
        cleanReportSave = null
    }

    /* --------------------------------------------------------------------- */
    /* Backups                                                               */
    /* --------------------------------------------------------------------- */

    internal fun refreshBackups() {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { backupStore.listBackups() }
            }
            result.onSuccess { backups = it }
                .onFailure { ex ->
                    log("Could not read backups: ${ex.message ?: ex.javaClass.simpleName}")
                }
        }
    }

    internal fun openBackups() {
        showBackups = true
        refreshBackups()
    }

    internal fun dismissBackups() {
        showBackups = false
    }

    internal fun chooseBackupForRestore(record: BackupRecord) {
        showBackups = false
        restorePrompt = record
    }

    internal fun dismissRestorePrompt() {
        restorePrompt = null
        showBackups = true
    }

    internal fun promptRestoreDestination() {
        val record = restorePrompt ?: return
        restorePrompt = null
        restoreDestinationPrompt = record
    }

    internal fun restoreDestinationSuggestion(): String {
        val record = restoreDestinationPrompt ?: return ""
        val folder = savesFolderPath?.let { File(it) }
        return if (folder != null && folder.isDirectory) {
            File(folder, record.originalName).absolutePath
        } else {
            record.originalPath
        }
    }

    internal fun dismissRestoreDestination() {
        restoreDestinationPrompt = null
        showBackups = true
    }

    internal fun confirmRestoreDestination(path: String) {
        val record = restoreDestinationPrompt ?: return
        val trimmed = path.trim()
        if (trimmed.isEmpty()) {
            toast(context.getString(R.string.toast_destination_required))
            return
        }
        val destination = File(trimmed)
        if (destination.isDirectory) {
            toast(context.getString(R.string.toast_destination_is_directory))
            return
        }
        restoreDestinationPrompt = null
        if (destination.exists()) {
            restoreOverwritePrompt = RestoreOverwriteRequest(record, destination)
        } else {
            restoreBackup(record, destination, overwrite = false)
        }
    }

    internal fun dismissRestoreOverwritePrompt() {
        restoreOverwritePrompt = null
        showBackups = true
    }

    internal fun confirmRestoreOverwritePrompt() {
        val request = restoreOverwritePrompt ?: return
        restoreOverwritePrompt = null
        restoreBackup(request.backup, request.destination, overwrite = true)
    }

    internal fun restoreOverwriteOriginal() {
        val record = restorePrompt ?: return
        restorePrompt = null
        restoreBackup(record, File(record.originalPath), overwrite = true)
    }

    private fun restoreBackup(record: BackupRecord, destination: File, overwrite: Boolean) {
        if (busy) return
        if (!overwrite && destination.exists()) {
            restoreOverwritePrompt = RestoreOverwriteRequest(record, destination)
            return
        }
        busy = true
        statusText = context.getString(R.string.status_restoring, record.originalName)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val restored = backupStore.restore(record, destination, overwrite)
                    val updated = runCatching { backupStore.listBackups() }.getOrDefault(backups)
                    restored to updated
                }
            }
            busy = false
            result.onSuccess { (restored, updated) ->
                backups = updated
                log("Restored backup ${record.id} to ${restored.absolutePath}")
                statusText = context.getString(R.string.status_restored, restored.name)
                toast(context.getString(R.string.toast_restored, restored.name))
                val current = loaded?.file
                val restoredLoaded = current != null && runCatching {
                    current.canonicalFile == restored.canonicalFile
                }.getOrDefault(false)
                val inSavesFolder = savesFolderPath?.let { folder ->
                    runCatching {
                        restored.canonicalFile.parentFile == File(folder).canonicalFile
                    }.getOrDefault(false)
                } ?: false
                if (restoredLoaded) {
                    loadSave(restored)
                } else if (inSavesFolder) {
                    scanSaves()
                }
            }.onFailure { ex ->
                statusText = context.getString(R.string.status_restore_failed)
                log("ERROR restoring backup: ${ex.message ?: ex.javaClass.simpleName}")
                toast(ex.message ?: context.getString(R.string.status_restore_failed))
            }
        }
    }

    /* --------------------------------------------------------------------- */
    /* Small helpers                                                         */
    /* --------------------------------------------------------------------- */

    private fun describeSteps(
        scan: ScanReport,
        opts: CleanOptions,
        names: Set<String>
    ): List<String> = buildList {
        if (opts.undefined) add("undefined elements (${scan.undefinedElements})")
        if (opts.unattached) add("unattached instances (${scan.unattachedInstances})")
        if (opts.nonexistent) add("non-existent created (${scan.nonexistentInstances})")
        if (opts.formlists) add("formlist nullrefs (${scan.formlistNullrefs})")
        if (opts.namedScripts && names.isNotEmpty()) add("selected scripts (${names.size})")
    }

    private fun log(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        sessionLog.append(stamp).append("  ").append(line).append('\n')
        if (sessionLog.length > 32_000) {
            sessionLog.delete(0, sessionLog.length - 24_000)
        }
        logText = sessionLog.toString()
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val PREFS = "resaver"
        private const val PREF_SAVES_PATH = "saves_path"
    }

    internal fun setSelectedSave(index: Int) {
        selectedSaveIndex = index
        saveFiles.getOrNull(index)?.let { loadSave(it) }
    }

    internal fun updateOptions(value: CleanOptions) { options = value }
    internal fun updateScriptQuery(value: String) { scriptQuery = value }
    internal fun updateScriptFilter(value: Int) { scriptFilter = value }

    internal fun toggleScript(name: String) {
        selectedScripts = if (name in selectedScripts) selectedScripts - name else selectedScripts + name
    }

    internal fun clearScripts() { selectedScripts = emptySet() }
    internal fun updateShowScripts(value: Boolean) { showScripts = value }
    internal fun updateShowSettings(value: Boolean) { showSettings = value }
    internal fun requestChooseFolder() { openFolderPicker(false) }
    internal fun requestChangeFolder() { openFolderPicker(true) }
    internal fun dismissManualPath() { manualPathDialog = false }
    internal fun dismissStoragePrompt() { storagePromptDismissed = true }

    internal fun reloadSelected() {
        saveFiles.getOrNull(selectedSaveIndex)?.let { loadSave(it) }
    }
}
