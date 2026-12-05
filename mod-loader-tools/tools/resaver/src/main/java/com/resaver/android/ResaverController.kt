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
import com.skyrimsuite.ui.SuiteAlertDialog
import com.skyrimsuite.ui.SuiteTextInputDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ResaverController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestStorageAccess: () -> Unit,
    private val openFolderPicker: (manualFallback: Boolean) -> Unit,
    private val requestPermissions: (Array<String>) -> Unit
) {

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    internal var savesFolderPath by mutableStateOf<String?>(null)
    internal var storageGranted by mutableStateOf(false)
    internal var saveFiles by mutableStateOf<List<File>>(emptyList())
    internal var selectedSaveIndex by mutableStateOf(0)
    internal var summary by mutableStateOf<SaveSummary?>(null)
    internal var report by mutableStateOf<ScanReport?>(null)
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

    internal var manualPathDialog by mutableStateOf(false)
    internal var cleanPromptSave by mutableStateOf<SaveFile?>(null)
    internal var cleanPromptBody by mutableStateOf("")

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
        statusText = "Reading ${file.name}…"
        log("Reading ${file.name} (${file.length() / 1024} KB)")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val save = SaveFile.load(file)
                    val scan = save.scan()
                    Pair(save, scan)
                }
            }
            busy = false
            result.onSuccess { (save, scan) ->
                loaded = save
                summary = save.summary()
                report = scan
                saveBroken = save.ess.isBroken
                selectedScripts = emptySet()
                scriptQuery = ""
                scriptFilter = 0
                val s = summary!!
                statusText = "${s.playerName.ifBlank { file.name }} · level ${s.level}"
                log(
                    "Loaded ${s.scriptCount} scripts, ${s.instanceCount} instances, " +
                        "${s.threadCount} threads, ${s.formCount} changeforms."
                )
                log(
                    "Preview: ${scan.undefinedElements} undefined, ${scan.unattachedInstances} unattached, " +
                        "${scan.nonexistentInstances} non-existent, ${scan.formlistNullrefs} nullrefs."
                )
                if (save.ess.isBroken) {
                    log("Warning: the save reported a truncation/parse error. Cleaning is disabled.")
                }
            }.onFailure { ex ->
                loaded = null
                summary = null
                report = null
                saveBroken = false
                statusText = "Could not read ${file.name}."
                log("ERROR: ${ex.message ?: ex.javaClass.simpleName}")
            }
        }
    }

    /* --------------------------------------------------------------------- */
    /* Cleaning                                                              */
    /* --------------------------------------------------------------------- */

    internal fun confirmAndClean() {
        val save = loaded ?: return
        val scan = report ?: return
        val steps = mutableListOf<String>()
        if (options.undefined) steps += "undefined elements (${scan.undefinedElements})"
        if (options.unattached) steps += "unattached instances (${scan.unattachedInstances})"
        if (options.nonexistent) steps += "non-existent created (${scan.nonexistentInstances})"
        if (options.formlists) steps += "formlist nullrefs (${scan.formlistNullrefs})"
        if (options.namedScripts && selectedScripts.isNotEmpty()) {
            steps += "selected scripts (${selectedScripts.size})"
        }

        if (steps.isEmpty()) {
            toast("Nothing selected to clean.")
            return
        }

        cleanPromptBody =
            "The save is rewritten in place after a timestamped backup is made.\n\n" +
                "Will clean:\n• " + steps.joinToString("\n• ") +
                "\n\nClose Skyrim before writing the save."
        cleanPromptSave = save
    }

    internal fun cleanAndSave(save: SaveFile) {
        busy = true
        statusText = "Cleaning ${save.file.name}…"
        val opts = options
        val names = selectedScripts
        log("Cleaning: undefined=${opts.undefined}, unattached=${opts.unattached}, " +
            "nonexistent=${opts.nonexistent}, formlists=${opts.formlists}, named=${names.size}")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val outcome = save.clean(opts, names)
                    val backup = if (outcome.changed) save.write().BACKUP_FILE else null
                    Triple(outcome, backup, save.scan())
                }
            }
            busy = false
            result.onSuccess { (outcome, backup, scan) ->
                report = scan
                summary = save.summary()
                selectedScripts = emptySet()
                if (!outcome.changed) {
                    statusText = "Nothing was removed."
                    log("No changes were necessary.")
                    return@onSuccess
                }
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
                if (backup != null) log("Backup: ${backup.fileName}")
                log("New size: ${save.file.length() / 1024} KB")
            }.onFailure { ex ->
                statusText = "Cleaning failed."
                log("ERROR: ${ex.message ?: ex.javaClass.simpleName}")
                log("The original save was not modified.")
            }
        }
    }

    /* --------------------------------------------------------------------- */
    /* Small helpers                                                         */
    /* --------------------------------------------------------------------- */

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
    internal fun dismissCleanPrompt() { cleanPromptSave = null }
    internal fun dismissStoragePrompt() { storagePromptDismissed = true }

    internal fun reloadSelected() {
        saveFiles.getOrNull(selectedSaveIndex)?.let { loadSave(it) }
    }

    internal fun confirmClean() {
        val save = cleanPromptSave ?: return
        cleanPromptSave = null
        cleanAndSave(save)
    }
}
