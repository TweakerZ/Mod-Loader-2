package com.loot.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LootController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestStorageAccess: () -> Unit
) {

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val masterlistRepository by lazy { MasterlistRepository(context) }
    private val userMetadataStore by lazy {
        UserMetadataStore(File(context.filesDir, UserMetadataStore.FILE_NAME))
    }
    private val undoStore by lazy {
        SortUndoStore(File(File(context.filesDir, SortUndoStore.DIR_NAME), SortUndoStore.FILE_NAME))
    }

    private val sessionLog = StringBuilder()
    internal var lastSortLog: String? = null
    internal var lastSortReport: String? = null
    private var pendingFileTarget: FileTarget? = null
    private var lastSortedOrder: LatestSortedOrder? = null
    private var metadataEditorGameId: String? = null
    private var undoAvailabilityToken = 0
    private var ml2AvailabilityToken = 0
    private val rulesUserlistFile: File
        get() = File(context.filesDir, "loot-userlist-${selectedGameId}.yaml")

    /* Compose-observed state */
    internal var selectedGameId by mutableStateOf(GameCatalog.default.id)
    internal var gameFolder by mutableStateOf<String?>(null)
    internal var pluginsPath by mutableStateOf<String?>(null)
    internal var loadorderPath by mutableStateOf<String?>(null)
    internal var storageGranted by mutableStateOf(false)
    internal var statusText by mutableStateOf("")
    internal var pluginsFound by mutableStateOf(0)
    internal var activeCount by mutableStateOf(0)
    internal var loadorderCount by mutableStateOf(0)
    internal var missingActive by mutableStateOf<List<String>>(emptyList())
    internal var sortWarnings by mutableStateOf<List<String>>(emptyList())
    internal var canUndo by mutableStateOf(false)
    internal var canApplyToMl2 by mutableStateOf(false)
    internal var busy by mutableStateOf(false)
    internal var logText by mutableStateOf("")
    internal var logExpanded by mutableStateOf(false)
    internal var logDialogText by mutableStateOf<String?>(null)
    internal var logDialogTitle by mutableStateOf<String?>(null)
    private var pathPromptKind by mutableStateOf<PathPromptKind?>(null)
    internal var pathPromptInitial by mutableStateOf("")

    /* Local plugin metadata editor */
    internal var metadataPlugins by mutableStateOf<List<String>>(emptyList())
    internal var metadataPlugin by mutableStateOf<String?>(null)
    internal var metadataLoadAfter by mutableStateOf("")
    internal var metadataGroup by mutableStateOf("")
    internal var metadataPriority by mutableStateOf("")
    internal var metadataDirty by mutableStateOf(false)

    /* MOD Loader 2 selection */
    internal var loaderGame by mutableStateOf<LoaderGame?>(null)
    internal var loaderPluginsFolder: File? = null
    internal var setupPromptVisible by mutableStateOf(false)
    internal var setupPromptDismissed = false
    internal var storagePromptVisible by mutableStateOf(false)
    internal var storagePromptDismissed = false
    internal var gameChosenByUser = false

    private val selectedGame: GamePlatform
        get() = GameCatalog.availableOr(selectedGameId)

    private enum class FileTarget { PLUGINS, LOADORDER }

    private enum class PathPromptKind { GAME_FOLDER, PLUGINS, LOADORDER }

    fun start() {
        statusText = context.getString(R.string.status_ready)
        migratePrefs()
        restoreSelections()
        refreshStorageStatus()
        refreshLoaderSelection()
        resetMetadataEditor()
        refreshSummary()
        refreshPrompts()
        refreshUndoAvailability()
        observeLoaderGames()
        requestCurrentGame()
    }

    fun resume() {
        refreshStorageStatus()
        refreshLoaderSelection()
        refreshSummary()
        refreshPrompts()
        refreshUndoAvailability()
    }

    fun onPermissionResult() {
        refreshStorageStatus()
        refreshPrompts()
    }

    fun handleGameFolderUri(uri: Uri) {
        persistPermission(uri)
        val folder = StoragePaths.resolve(context, uri)
        if (folder == null) showPathPrompt(PathPromptKind.GAME_FOLDER) else applyGameFolder(folder)
    }

    fun handlePluginsUri(uri: Uri) {
        persistPermission(uri)
        val file = StoragePaths.resolve(context, uri)
        if (file == null) showPathPrompt(PathPromptKind.PLUGINS) else applyFile(FileTarget.PLUGINS, file)
    }

    fun handleLoadorderUri(uri: Uri) {
        persistPermission(uri)
        val file = StoragePaths.resolve(context, uri)
        if (file == null) showPathPrompt(PathPromptKind.LOADORDER) else applyFile(FileTarget.LOADORDER, file)
    }

    /* ---------- Selection state ---------- */

    private fun restoreSelections() {
        selectedGameId = GameCatalog.availableOr(prefs.getString(PREF_GAME_ID, null)).id
        updatePathViews()
    }

    /* ---------- Game selection ---------- */

    private fun migratePrefs() {
        if (prefs.contains(PREF_GAME_ID)) return

        val editor = prefs.edit().putString(PREF_GAME_ID, GameCatalog.default.id)
        prefs.getString(LEGACY_GAME_ROOT, null)?.let {
            editor.putString(rootKey(GameCatalog.default.id), it)
        }
        prefs.getString(LEGACY_PLUGINS_PATH, null)?.let {
            editor.putString(pluginsKey(GameCatalog.default.id), it)
        }
        prefs.getString(LEGACY_LOADORDER_PATH, null)?.let {
            editor.putString(loadorderKey(GameCatalog.default.id), it)
        }
        editor.apply()
    }

    internal fun selectGame(game: GamePlatform) {
        if (!game.available) {
            toast(context.getString(R.string.game_not_supported, game.displayName))
            return
        }
        if (game.id == selectedGameId) return

        gameChosenByUser = true
        selectedGameId = game.id
        loaderPluginsFolder = null
        prefs.edit().putString(PREF_GAME_ID, game.id).apply()
        log("Game: ${game.displayName}")
        resetMetadataEditor()

        val root = storedRoot(game.id)
        if (root != null) {
            applyStoredRoot(game, root)
        } else {
            gameFolder = null
            pluginsPath = null
            loadorderPath = null
            setupPromptDismissed = false
        }

        refreshPrompts()
        refreshSummary()
        refreshUndoAvailability()
        refreshMl2ApplyAvailability()
    }

    private fun applyStoredRoot(game: GamePlatform, root: File) {
        val primary = loaderGame
            ?.takeIf { it.gameId.equals(game.id, ignoreCase = true) }
            ?.pluginsFolderFile
            ?.takeIf { it.isAbsolute && isUnder(root, it) }
        loaderPluginsFolder = primary

        prefs.edit().putString(rootKey(game.id), root.absolutePath).apply()
        gameFolder = root.absolutePath
        autoDetectLocalFiles(game, root, primary)
    }

    private fun storedRoot(gameId: String): File? =
        prefs.getString(rootKey(gameId), null)?.let(::File)?.takeIf { it.isDirectory }

    private fun updatePathViews() {
        val id = selectedGameId
        gameFolder = prefs.getString(rootKey(id), null)
        pluginsPath = prefs.getString(pluginsKey(id), null)
        loadorderPath = prefs.getString(loadorderKey(id), null)
    }

    private fun rootKey(gameId: String) = "${PREF_GAME_ROOT}_$gameId"
    private fun pluginsKey(gameId: String) = "${PREF_PLUGINS_PATH}_$gameId"
    private fun loadorderKey(gameId: String) = "${PREF_LOADORDER_PATH}_$gameId"

    /* ---------- Prompts ---------- */

    private fun refreshPrompts() {
        if (!storageGranted) {
            storagePromptVisible = !storagePromptDismissed
            setupPromptVisible = false
            return
        }

        storagePromptVisible = false
        setupPromptVisible = !setupPromptDismissed && gameFolder == null
    }

    internal fun dismissStoragePrompt() {
        storagePromptDismissed = true
        storagePromptVisible = false
    }

    /* ---------- MOD Loader 2 selection ---------- */

    private fun refreshLoaderSelection() {
        val game = LoaderManifest.read()
        loaderGame = game
        loaderPluginsFolder = null

        if (game != null) {
            adoptIfAllowed(game)
        }
    }

    /** Adopts an ML2 selection unless the user picked another game this session. */
    private fun adoptIfAllowed(game: LoaderGame) {
        val supported = GameCatalog.availableOrNull(game.gameId) ?: return
        if (gameChosenByUser && supported.id != selectedGameId) return

        if (selectedGameId != supported.id) {
            selectedGameId = supported.id
            prefs.edit().putString(PREF_GAME_ID, selectedGameId).apply()
            resetMetadataEditor()
        }
        adoptLoaderGame(game)
    }

    private fun observeLoaderGames() {
        scope.launch {
            LoaderGameBus.games.collect { game -> applyLoaderGame(game) }
        }
    }

    private fun requestCurrentGame() {
        val request = Intent(LoaderManifest.REQUEST_CURRENT_GAME_ACTION)
            .setPackage(LoaderManifest.LOADER_PACKAGE)
        context.sendBroadcast(request)
    }

    /** Applies a `CURRENT_GAME` broadcast; same fields as the manifest. */
    private fun applyLoaderGame(game: LoaderGame) {
        loaderGame = game
        loaderPluginsFolder = null
        adoptIfAllowed(game)
        refreshPrompts()
        refreshSummary()
        refreshUndoAvailability()
        refreshMl2ApplyAvailability()
    }

    /**
     * ML2 owns the game choice, so its folder replaces whatever was picked
     * before. Paths are validated against the game root: a manifest can outlive
     * a moved or deleted install.
     */
    private fun adoptLoaderGame(game: LoaderGame) {
        val root = game.root
        if (!root.isDirectory) return

        val manifestGame = GameCatalog.availableOr(game.gameId)
        if (manifestGame.id != selectedGameId) return

        val primary = game.pluginsFolderFile?.takeIf { it.isAbsolute && isUnder(root, it) }
        loaderPluginsFolder = primary

        val folder = PluginFolders.resolve(root, manifestGame, primary)
        val changed = gameFolder != root.absolutePath
        prefs.edit()
            .putString(rootKey(manifestGame.id), root.absolutePath)
            .putString(pluginsKey(manifestGame.id), File(folder, PluginFolders.PLUGINS_FILE).absolutePath)
            .putString(loadorderKey(manifestGame.id), File(folder, PluginFolders.LOADORDER_FILE).absolutePath)
            .putString(PREF_GAME_ID, manifestGame.id)
            .apply()
        gameFolder = root.absolutePath
        updatePathViews()

        if (changed) log("MOD Loader 2 game folder: ${root.absolutePath}")
    }

    internal fun dismissSetupPrompt() {
        setupPromptDismissed = true
        setupPromptVisible = false
    }

    private fun loaderPluginsFor(root: File): File? =
        loaderPluginsFolder?.takeIf { it.isAbsolute && isUnder(root, it) }

    private fun pluginFolder(root: File): File =
        PluginFolders.resolve(root, selectedGame, loaderPluginsFor(root))

    private fun applyGameFolder(picked: File) {
        if (!picked.isDirectory) {
            toast("Folder does not exist: ${picked.path}")
            return
        }

        val root = resolveGameRoot(picked)
        val game = selectedGame

        prefs.edit().putString(rootKey(game.id), root.absolutePath).apply()
        gameFolder = root.absolutePath
        log("Game folder: ${root.absolutePath}")

        val dataDir = File(root, "Data")
        if (!dataDir.isDirectory) {
            toast("Warning: ${dataDir.path} does not exist")
            log("Warning: Data folder not found at ${dataDir.path}")
        }

        autoDetectLocalFiles(game, root, loaderPluginsFor(root))
        setupPromptDismissed = true
        setupPromptVisible = false
        refreshSummary()
        refreshUndoAvailability()
        refreshMl2ApplyAvailability()
    }

    /**
     * Works out the folder that contains Data, because users may pick the
     * install root, the Data folder, or a launcher "port" folder which only
     * contains save/.
     */
    private fun resolveGameRoot(picked: File): File {
        if (File(picked, "Data").isDirectory) return picked

        val parent = picked.parentFile
        if (parent != null && File(parent, "Data").isDirectory) return parent

        return picked
    }

    private fun autoDetectLocalFiles(game: GamePlatform, root: File, primary: File? = null) {
        // DML static ports commonly keep the launcher folder at
        // <root>/port/save/AppData/Local/<game>, while other ports write
        // directly under <root>/save. MOD Loader 2's plugins folder wins when
        // it is present.
        val localFolder = PluginFolders.resolve(root, game, primary)

        maybeAdoptDiscoveredFile(
            File(localFolder, PluginFolders.PLUGINS_FILE),
            pluginsKey(game.id),
            root
        )
        maybeAdoptDiscoveredFile(
            File(localFolder, PluginFolders.LOADORDER_FILE),
            loadorderKey(game.id),
            root
        )
    }

    /**
     * Stores the folder-derived path even when the file does not exist yet, so
     * a fresh port still shows the selection it will use.
     */
    private fun maybeAdoptDiscoveredFile(discovered: File, prefKey: String, root: File) {
        val current = prefs.getString(prefKey, null)?.let(::File)
        val currentIsUsable = current != null && current.isFile && isUnder(root, current)

        if (currentIsUsable) return

        prefs.edit().putString(prefKey, discovered.absolutePath).apply()
        updatePathViews()
        if (discovered.isFile) log("Found ${discovered.name}: ${discovered.absolutePath}")
    }

    private fun applyFile(target: FileTarget, file: File) {
        if (!file.isFile) {
            toast("File does not exist: ${file.path}")
            return
        }

        when (target) {
            FileTarget.PLUGINS -> {
                prefs.edit().putString(pluginsKey(selectedGameId), file.absolutePath).apply()
                val siblingLoadOrder = File(file.parentFile, PluginFolders.LOADORDER_FILE)
                if (siblingLoadOrder.isFile &&
                    prefs.getString(loadorderKey(selectedGameId), null).isNullOrBlank()
                ) {
                    prefs.edit()
                        .putString(loadorderKey(selectedGameId), siblingLoadOrder.absolutePath)
                        .apply()
                }
            }

            FileTarget.LOADORDER -> {
                prefs.edit().putString(loadorderKey(selectedGameId), file.absolutePath).apply()
                val siblingPlugins = File(file.parentFile, PluginFolders.PLUGINS_FILE)
                if (siblingPlugins.isFile &&
                    prefs.getString(pluginsKey(selectedGameId), null).isNullOrBlank()
                ) {
                    prefs.edit()
                        .putString(pluginsKey(selectedGameId), siblingPlugins.absolutePath)
                        .apply()
                }
            }
        }

        updatePathViews()
        log("${labelFor(target)}: ${file.absolutePath}")
        refreshSummary()
    }

    /* ---------- Storage ---------- */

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
            // Some providers only grant read access; the path mapping is what
            // matters, because all reads and writes happen through File.
        }
    }

    /* ---------- Summary ---------- */

    private fun refreshSummary() {
        if (!storageGranted) {
            pluginsFound = 0
            activeCount = 0
            loadorderCount = 0
            missingActive = emptyList()
            updateMetadataPluginList(emptyList())
            return
        }

        val rootPath = gameFolder ?: run {
            pluginsFound = 0
            activeCount = 0
            loadorderCount = 0
            missingActive = emptyList()
            updateMetadataPluginList(emptyList())
            return
        }
        val currentPlugins = pluginsPath
        val currentLoadorder = loadorderPath
        val summaryGameId = selectedGameId

        scope.launch {
            val summary = withContext(Dispatchers.IO) {
                val root = File(rootPath)
                val dataDir = File(root, "Data")
                val found = PluginScanner.scanPlugins(dataDir)
                val folder = pluginFolder(root)
                val active = PluginFolders.readNames(
                    folder,
                    PluginFolders.PLUGINS_FILE,
                    currentPlugins?.let(::File)
                )
                val order = PluginFolders.readNames(
                    folder,
                    PluginFolders.LOADORDER_FILE,
                    currentLoadorder?.let(::File)
                )

                val foundKeys = found.map { it.name.lowercase() }.toSet()
                val missing = active.filter { it.lowercase() !in foundKeys }
                val metadataNames = userMetadataStore.load().pluginsFor(summaryGameId).keys
                val pluginNames = (found.map { it.name } + metadataNames)
                    .distinctBy { it.lowercase() }
                    .sortedBy { it.lowercase() }

                Summary(
                    pluginsFound = found.size,
                    activeCount = active.size,
                    loadorderCount = order.size,
                    missingActive = missing,
                    metadataPlugins = pluginNames
                )
            }

            if (summaryGameId != selectedGameId) return@launch
            pluginsFound = summary.pluginsFound
            activeCount = summary.activeCount
            loadorderCount = summary.loadorderCount
            missingActive = summary.missingActive
            updateMetadataPluginList(summary.metadataPlugins)
        }
    }

    private fun updateMetadataPluginList(names: List<String>) {
        metadataPlugins = names
        val gameId = selectedGameId
        val current = metadataPlugin
        val selected = current?.takeIf { name -> names.any { it.equals(name, ignoreCase = true) } }
            ?: names.firstOrNull()
        if (selected != metadataPlugin || metadataEditorGameId != gameId) {
            metadataPlugin = selected
            loadMetadataEditor(selected)
        } else if (selected == null && metadataEditorGameId != gameId) {
            loadMetadataEditor(null)
        }
    }

    private fun resetMetadataEditor() {
        metadataEditorGameId = null
        metadataPlugin = null
        metadataLoadAfter = ""
        metadataGroup = ""
        metadataPriority = ""
        metadataDirty = false
    }

    private fun loadMetadataEditor(pluginName: String?) {
        metadataEditorGameId = selectedGameId
        if (pluginName.isNullOrBlank()) {
            metadataLoadAfter = ""
            metadataGroup = ""
            metadataPriority = ""
            metadataDirty = false
            return
        }
        val gameId = selectedGameId
        scope.launch {
            val metadata = withContext(Dispatchers.IO) {
                userMetadataStore.metadataFor(gameId, pluginName)
            }
            if (gameId != selectedGameId ||
                metadataPlugin?.equals(pluginName, ignoreCase = true) != true
            ) {
                return@launch
            }
            metadataLoadAfter = metadata?.loadAfter.orEmpty().joinToString(", ")
            metadataGroup = metadata?.group.orEmpty()
            metadataPriority = metadata?.priority?.toString().orEmpty()
            metadataDirty = metadata?.dirty ?: false
        }
    }

    internal fun selectMetadataPlugin(name: String) {
        metadataPlugin = name
        loadMetadataEditor(name)
    }

    internal fun saveMetadata() {
        val pluginName = metadataPlugin?.trim().orEmpty()
        if (pluginName.isEmpty()) {
            toast(context.getString(R.string.metadata_no_plugin))
            return
        }
        val priorityText = metadataPriority.trim()
        val priority = if (priorityText.isEmpty()) {
            null
        } else {
            priorityText.toIntOrNull()
        }
        if (priorityText.isNotEmpty() && priority == null) {
            toast(context.getString(R.string.metadata_invalid_priority))
            return
        }

        val loadAfter = metadataLoadAfter
            .split(',', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        val metadata = UserPluginMetadata(
            loadAfter = loadAfter,
            group = metadataGroup,
            priority = priority,
            dirty = metadataDirty
        ).normalized()
        val gameId = selectedGameId

        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    userMetadataStore.updatePlugin(gameId, pluginName, metadata)
                }
            }
            if (result.isSuccess) {
                metadataLoadAfter = metadata.loadAfter.joinToString(", ")
                metadataGroup = metadata.group
                metadataPriority = metadata.priority?.toString().orEmpty()
                log("Saved metadata for $pluginName")
                toast(context.getString(R.string.metadata_saved_for, pluginName))
                refreshSummary()
            } else {
                val reason = result.exceptionOrNull()?.message ?: "unknown error"
                toast(context.getString(R.string.metadata_save_failed, reason))
            }
        }
    }

    /* ---------- Sorting ---------- */

    internal fun startSort() {
        if (!StoragePaths.hasAllFilesAccess(context)) {
            toast("Grant all-files access first: libloot needs real filesystem paths")
            requestStorageAccess()
            return
        }

        val root = gameFolder?.let(::File)

        if (root == null || !root.isDirectory) {
            toast("Choose the game folder first")
            return
        }
        val game = selectedGame
        val dataDir = File(root, "Data")
        if (!dataDir.isDirectory) {
            toast("Data folder not found: ${dataDir.path}")
            return
        }
        val folder = pluginFolder(root)
        val pluginsFile = File(folder, PluginFolders.PLUGINS_FILE)
        val loadorderFile = File(folder, PluginFolders.LOADORDER_FILE)
        if (!pluginsFile.isFile) {
            toast("Plugins.txt not found in ${folder.path}")
            return
        }
        if (!game.usesTimestamps && !loadorderFile.isFile) {
            toast("loadorder.txt not found in ${folder.path}")
            return
        }

        updateBusy(true)
        statusText = context.getString(R.string.status_sorting)
        log("Starting LOOT sort")
        log("Game: ${game.displayName}")
        log("Data: ${dataDir.absolutePath}")
        log("Plugins.txt: ${pluginsFile.absolutePath}")
        log("loadorder.txt: ${loadorderFile.absolutePath}")

        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                performSort(root, game, dataDir, pluginsFile, loadorderFile)
            }

            updateBusy(false)
            lastSortReport = outcome.log ?: outcome.message
            val log = outcome.log
            if (log != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        File(context.filesDir, LAST_LOG_NAME).writeText(log, Charsets.UTF_8)
                    }
                }
                lastSortLog = log
                logExpanded = true
            }
            sortWarnings = outcome.warnings
            if (outcome.success) {
                statusText = context.getString(R.string.status_sorted)
                log(outcome.message)
                toast(outcome.message)
            } else {
                statusText = context.getString(R.string.status_failed)
                log("FAILED: ${outcome.message}")
                toast(outcome.message)
            }
            refreshUndoAvailability()
            refreshMl2ApplyAvailability()
            refreshSummary()
        }
    }

    private fun performSort(
        root: File,
        game: GamePlatform,
        dataDir: File,
        pluginsFile: File,
        loadorderFile: File
    ): SortOutcome {
        var stage = "prepare"
        val warnings = mutableListOf<String>()
        return try {
            stage = "scan plugins"
            val found = PluginScanner.scanPlugins(dataDir)
            if (found.isEmpty()) {
                val message = "No ESP/ESM/ESL plugins found in ${dataDir.path}"
                return SortOutcome(
                    false,
                    message,
                    failureReport(stage, message, game, root, dataDir, pluginsFile, loadorderFile),
                    emptyList(),
                    stage
                )
            }

            val byLower = found.associateBy { it.name.lowercase() }
            val loadOrderNames = if (loadorderFile.isFile) {
                PluginScanner.readPluginNames(loadorderFile)
            } else {
                emptyList()
            }
            val activeNames = PluginScanner.readPluginNames(pluginsFile)

            val complete = LinkedHashMap<String, String>()

            fun addName(name: String) {
                val actual = byLower[name.lowercase()]
                if (actual == null) {
                    val warning = "Not installed: $name"
                    if (warning !in warnings) warnings += warning
                } else {
                    complete.putIfAbsent(actual.name.lowercase(), actual.name)
                }
            }

            loadOrderNames.forEach(::addName)
            activeNames.forEach(::addName)
            found.forEach { complete.putIfAbsent(it.name.lowercase(), it.name) }

            val allPlugins = complete.values.toList()
            val activePlugins = activeNames
                .mapNotNull { byLower[it.lowercase()]?.name }
                .distinctBy { it.lowercase() }

            if (activeNames.isNotEmpty() && activePlugins.isEmpty()) {
                val message = "None of the plugins in Plugins.txt exist in the Data folder"
                return SortOutcome(
                    false,
                    message,
                    failureReport(stage, message, game, root, dataDir, pluginsFile, loadorderFile),
                    warnings.toList(),
                    stage
                )
            }

            val lootGameId = game.lootGameId
                ?: return SortOutcome(
                    false,
                    "${game.displayName} is not supported yet",
                    failureReport(
                        "resolve game",
                        "${game.displayName} is not supported yet",
                        game,
                        root,
                        dataDir,
                        pluginsFile,
                        loadorderFile
                    ),
                    warnings.toList(),
                    "resolve game"
                )

            stage = "read plugin headers"
            val headerMasters = found.associate { it.name to PluginHeaderReader.readMasters(it) }
            val userMetadataMap = userMetadataStore.load().pluginsFor(game.id)

            stage = "validate local metadata"
            val preview = PluginOrderResolver.resolve(game.id, allPlugins, headerMasters, userMetadataMap)
            val generatedRulesFile = rulesUserlistFile
            val rulesUserlistPath = if (preview.cycles.isEmpty()) {
                val yaml = UserMetadataYaml.build(userMetadataMap, presentPlugins = allPlugins.toSet())
                if (yaml != null) {
                    generatedRulesFile.writeText(yaml, Charsets.UTF_8)
                    generatedRulesFile.absolutePath
                } else {
                    generatedRulesFile.delete()
                    null
                }
            } else {
                generatedRulesFile.delete()
                null
            }

            stage = "load masterlist"
            val masterlist = masterlistRepository.ensureMasterlist(game)
            val userlist = File(pluginsFile.parentFile, "userlist.yaml").takeIf { it.isFile }

            stage = "libloot sort"
            val result = LootBridge.sort(
                context,
                LootSortRequest(
                    gameId = lootGameId,
                    gameRoot = root.absolutePath,
                    dataDir = dataDir.absolutePath,
                    localPath = pluginsFile.parentFile?.absolutePath ?: root.absolutePath,
                    allPlugins = allPlugins,
                    activePlugins = activePlugins,
                    masterlistPath = masterlist.absolutePath,
                    userlistPath = userlist?.absolutePath,
                    rulesUserlistPath = rulesUserlistPath
                )
            )

            if (!result.success) {
                warnings += collectWarningsFor(result.messages, userMetadataMap, null)
                val reason = result.error ?: "unknown error"
                val log = buildReport(
                    result = result,
                    game = game,
                    root = root,
                    dataDir = dataDir,
                    pluginsFile = pluginsFile,
                    loadorderFile = loadorderFile,
                    masterlist = masterlist,
                    userlist = userlist,
                    foundCount = found.size,
                    timestampedCount = 0,
                    warnings = warnings.distinct(),
                    sortedAll = result.sortedAll,
                    sortedActive = result.sortedActive,
                    resolution = null,
                    rulesUserlist = rulesUserlistPath,
                    stage = "libloot sort",
                    failureReason = reason
                )
                return SortOutcome(
                    false,
                    "LOOT failed at libloot sort: $reason",
                    log,
                    warnings.distinct(),
                    "libloot sort"
                )
            }

            if (result.sortedAll.isEmpty()) {
                val message = "LOOT returned an empty load order"
                val log = failureReport(
                    "libloot sort",
                    message,
                    game,
                    root,
                    dataDir,
                    pluginsFile,
                    loadorderFile,
                    warnings.toList()
                )
                return SortOutcome(false, message, log, warnings.toList(), "libloot sort")
            }

            stage = "resolve user ordering"
            val mergedMasters = LinkedHashMap<String, List<String>>()
            headerMasters.forEach { (name, masters) -> mergedMasters[name] = masters }
            result.masters.forEach { (name, masters) ->
                val existingKey = mergedMasters.keys.firstOrNull { it.equals(name, ignoreCase = true) }
                if (existingKey == null || masters.isNotEmpty()) {
                    if (existingKey != null && existingKey != name) mergedMasters.remove(existingKey)
                    mergedMasters[name] = masters
                }
            }
            val resolution = PluginOrderResolver.resolve(
                gameId = game.id,
                baseOrder = result.sortedAll,
                mastersByPlugin = mergedMasters,
                userMetadata = userMetadataMap
            )
            val finalSortedAll = resolution.order.ifEmpty { result.sortedAll }
            val activeKeys = activePlugins.map { it.lowercase() }.toSet()
            val finalSortedActive = finalSortedAll.filter { it.lowercase() in activeKeys }
            warnings += collectWarningsFor(result.messages, userMetadataMap, resolution)

            stage = "capture undo snapshot"
            val previousReport = runCatching {
                File(context.filesDir, LAST_LOG_NAME).takeIf { it.isFile }?.readText(Charsets.UTF_8)
            }.getOrNull()
            val snapshot = SortUndoFiles.capture(
                gameId = game.id,
                root = root,
                usesTimestamps = game.usesTimestamps,
                pluginsFile = pluginsFile,
                loadorderFile = if (game.usesTimestamps) null else loadorderFile,
                pluginFiles = found,
                previousReport = previousReport
            )
            undoStore.save(snapshot)

            var timestampedCount = 0
            if (game.usesTimestamps) {
                // Timestamp games read the order from the files themselves.
                // Apply it before the lists so a failure leaves the folder
                // untouched.
                stage = "apply plugin timestamps"
                timestampedCount = applyTimestampOrder(dataDir, finalSortedAll, byLower)
            }

            stage = "write Plugins.txt"
            PluginScanner.writePluginNames(pluginsFile, finalSortedActive)
            if (!game.usesTimestamps) {
                stage = "write loadorder.txt"
                PluginScanner.writePluginNames(loadorderFile, finalSortedAll)
            }

            val log = buildReport(
                result = result,
                game = game,
                root = root,
                dataDir = dataDir,
                pluginsFile = pluginsFile,
                loadorderFile = loadorderFile,
                masterlist = masterlist,
                userlist = userlist,
                foundCount = found.size,
                timestampedCount = timestampedCount,
                warnings = warnings.distinct(),
                sortedAll = finalSortedAll,
                sortedActive = finalSortedActive,
                resolution = resolution,
                rulesUserlist = rulesUserlistPath,
                stage = null,
                failureReason = null
            )
            lastSortedOrder = LatestSortedOrder(
                gameId = game.id,
                rootPath = root.absolutePath,
                active = finalSortedActive,
                all = finalSortedAll,
                usesTimestamps = game.usesTimestamps
            )

            SortOutcome(
                true,
                "Sorted ${finalSortedAll.size} plugins (${finalSortedActive.size} active)",
                log,
                warnings.distinct(),
                null
            )
        } catch (failure: Throwable) {
            val reason = failure.message ?: failure.javaClass.simpleName
            val log = failureReport(
                stage,
                reason,
                game,
                root,
                dataDir,
                pluginsFile,
                loadorderFile,
                warnings.distinct()
            )
            SortOutcome(
                false,
                "LOOT failed at $stage: $reason",
                log,
                warnings.distinct(),
                stage
            )
        }
    }

    private fun collectWarningsFor(
        messages: List<LootMessage>,
        userMetadata: Map<String, UserPluginMetadata>,
        resolution: OrderResolution?
    ): List<String> {
        val dirtyPlugins = userMetadata
            .filterValues { it.dirty }
            .keys
            .toSet()
        val warnings = mutableListOf<String>()
        LootWarningClassifier.classify(messages, dirtyPlugins).forEach { item ->
            val line = item.displayText()
            if (line !in warnings) warnings += line
        }
        resolution?.warnings?.forEach { line ->
            if (line !in warnings) warnings += line
        }
        return warnings
    }

    private fun failureReport(
        stage: String,
        reason: String,
        game: GamePlatform,
        root: File,
        dataDir: File,
        pluginsFile: File,
        loadorderFile: File,
        warnings: List<String> = emptyList()
    ): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        return buildString {
            appendLine("LOOT Android — sort failed")
            appendLine("Time: $timestamp")
            appendLine("Game: ${game.displayName}")
            appendLine("Stage: $stage")
            appendLine("Reason: $reason")
            appendLine("Game folder: ${root.absolutePath}")
            appendLine("Data folder: ${dataDir.absolutePath}")
            appendLine("Plugins.txt: ${pluginsFile.absolutePath}")
            if (!game.usesTimestamps) {
                appendLine("loadorder.txt: ${loadorderFile.absolutePath}")
            }
            if (warnings.isNotEmpty()) {
                appendLine()
                appendLine("Warnings:")
                warnings.forEach { appendLine("  - $it") }
            }
        }
    }

    /**
     * Writes the sorted order into the plugin files' modification times, one
     * minute apart. Oblivion and the Fallout games load plugins in that order.
     */
    private fun applyTimestampOrder(
        dataDir: File,
        sortedNames: List<String>,
        byLower: Map<String, File>
    ): Int {
        val files = sortedNames
            .mapNotNull { byLower[it.lowercase()] }
            .distinctBy { it.absolutePath }
        if (files.isEmpty()) return 0

        if (!dataDir.isDirectory) {
            throw IOException("Data folder does not exist: ${dataDir.path}")
        }

        val interval = 60_000L
        val first = (System.currentTimeMillis() - interval * files.size).coerceAtLeast(0L)
        files.forEachIndexed { index, file ->
            if (!file.setLastModified(first + interval * index)) {
                throw IOException("Could not set the timestamp on ${file.name}")
            }
        }
        return files.size
    }

    private fun buildReport(
        result: LootSortResult,
        game: GamePlatform,
        root: File,
        dataDir: File,
        pluginsFile: File,
        loadorderFile: File,
        masterlist: File,
        userlist: File?,
        foundCount: Int,
        timestampedCount: Int,
        warnings: List<String>,
        sortedAll: List<String> = result.sortedAll,
        sortedActive: List<String> = result.sortedActive,
        resolution: OrderResolution? = null,
        rulesUserlist: String? = null,
        stage: String? = null,
        failureReason: String? = null
    ): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        val activeKeys = sortedActive.mapTo(mutableSetOf()) { it.lowercase() }
        return buildString {
            appendLine("LOOT Android — sort report")
            appendLine("Time: $timestamp")
            appendLine("Game: ${game.displayName}")
            appendLine("Order: ${if (game.usesTimestamps) "file timestamps" else "text files"}")
            appendLine("libloot: ${result.liblootVersion ?: "unknown"}")
            appendLine("Game folder: ${root.absolutePath}")
            appendLine("Data folder: ${dataDir.absolutePath}")
            appendLine("Masterlist: ${masterlist.absolutePath}")
            appendLine("Userlist: ${userlist?.absolutePath ?: "(none)"}")
            appendLine("Local rules userlist: ${rulesUserlist ?: "(none)"}")
            appendLine("Local metadata: ${File(context.filesDir, UserMetadataStore.FILE_NAME).absolutePath}")
            appendLine("Plugins.txt: ${pluginsFile.absolutePath}")
            if (game.usesTimestamps) {
                appendLine("loadorder.txt: not used by this game")
            } else {
                appendLine("loadorder.txt: ${loadorderFile.absolutePath}")
            }
            if (stage != null || failureReason != null) {
                appendLine()
                if (stage != null) appendLine("Failure stage: $stage")
                if (failureReason != null) appendLine("Failure reason: $failureReason")
            }
            appendLine()
            appendLine("Plugins found: $foundCount")
            appendLine("Plugins loaded by libloot: ${result.loadedCount}")
            appendLine("Active plugins: ${sortedActive.size}")
            appendLine("Sorted plugins: ${sortedAll.size}")
            if (game.usesTimestamps) {
                appendLine("Timestamps applied: $timestampedCount")
            }

            if (warnings.isNotEmpty()) {
                appendLine()
                appendLine("Warnings (${warnings.size}):")
                warnings.forEach { appendLine("  - $it") }
            }

            if (resolution != null) {
                appendLine()
                appendLine("Local ordering rules:")
                appendLine("  Applied load-after rules: ${resolution.appliedUserRules}")
                if (resolution.missingMasters.isNotEmpty()) {
                    appendLine("  Missing masters:")
                    resolution.missingMasters.forEach {
                        appendLine("    - ${it.plugin} requires ${it.master}")
                    }
                }
                if (resolution.cycles.isNotEmpty()) {
                    appendLine("  Load-after cycles:")
                    resolution.cycles.forEach {
                        appendLine("    - ${it.joinToString(" -> ")}")
                    }
                }
                if (resolution.ignoredRules.isNotEmpty()) {
                    appendLine("  Ignored rules:")
                    resolution.ignoredRules.forEach { appendLine("    - $it") }
                }
            }

            if (result.missingHeaders.isNotEmpty()) {
                appendLine()
                appendLine("Could not read plugin headers (left at the end):")
                result.missingHeaders.forEach { appendLine("  - $it") }
            }

            appendLine()
            appendLine("LOOT messages:")
            if (result.messages.isEmpty()) {
                appendLine("  (none)")
            } else {
                result.messages.forEach { message ->
                    val source = if (message.plugin.isBlank()) "general" else message.plugin
                    appendLine("  [${message.type}] $source: ${message.text}")
                }
            }

            if (result.generalMessages.isNotEmpty()) {
                appendLine()
                appendLine("libloot log:")
                result.generalMessages.forEach { appendLine("  $it") }
            }

            if (result.error != null) {
                appendLine()
                appendLine("Error: ${result.error}")
            }

            appendLine()
            appendLine("Sorted load order:")
            if (sortedAll.isEmpty()) {
                appendLine("  (none)")
            } else {
                sortedAll.forEachIndexed { index, name ->
                    val active = if (name.lowercase() in activeKeys) " [active]" else ""
                    appendLine(String.format(Locale.ROOT, "%4d. %s%s", index + 1, name, active))
                }
            }
        }
    }

    private fun updateBusy(value: Boolean) {
        busy = value
    }

    /* ---------- Logs and reports ---------- */

    internal fun showLogs() {
        val cached = lastSortLog
        if (!cached.isNullOrBlank()) {
            logDialogTitle = context.getString(R.string.dialog_logs_title)
            logDialogText = cached
            return
        }

        scope.launch {
            val log = withContext(Dispatchers.IO) {
                runCatching {
                    File(context.filesDir, LAST_LOG_NAME)
                        .takeIf { it.isFile }
                        ?.readText(Charsets.UTF_8)
                }.getOrNull()
            }
            if (log.isNullOrBlank()) {
                toast(context.getString(R.string.dialog_logs_empty))
                return@launch
            }
            logDialogTitle = context.getString(R.string.dialog_logs_title)
            logDialogText = log
        }
    }

    internal fun showSortReport() {
        val cached = lastSortReport
        if (!cached.isNullOrBlank()) {
            logDialogTitle = context.getString(R.string.dialog_report_title)
            logDialogText = cached
            return
        }

        scope.launch {
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    File(context.filesDir, LAST_LOG_NAME)
                        .takeIf { it.isFile }
                        ?.readText(Charsets.UTF_8)
                }.getOrNull()
            }
            if (report.isNullOrBlank()) {
                toast(context.getString(R.string.dialog_report_empty))
                return@launch
            }
            logDialogTitle = context.getString(R.string.dialog_report_title)
            logDialogText = report
        }
    }

    internal fun dismissLogDialog() {
        logDialogText = null
        logDialogTitle = null
    }

    /* ---------- Undo last sort ---------- */

    private fun refreshUndoAvailability() {
        val gameId = selectedGameId
        val folder = gameFolder
        val token = ++undoAvailabilityToken
        scope.launch {
            val available = withContext(Dispatchers.IO) {
                val snapshot = runCatching { undoStore.load() }.getOrNull()
                    ?: return@withContext false
                val root = folder?.let(::File) ?: return@withContext false
                snapshot.gameId.equals(gameId, ignoreCase = true) &&
                    SortUndoFiles.samePath(root, File(snapshot.rootPath))
            }
            if (token == undoAvailabilityToken) canUndo = available
        }
    }

    internal fun undoLastSort() {
        if (busy) return
        val gameId = selectedGameId
        val root = gameFolder?.let(::File)
        if (root == null || !root.isDirectory) {
            toast(context.getString(R.string.undo_unavailable))
            return
        }

        updateBusy(true)
        statusText = context.getString(R.string.status_undoing)
        log("Undoing last sort")

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val snapshot = undoStore.load()
                        ?: throw IOException("No undo snapshot is available")
                    if (!snapshot.gameId.equals(gameId, ignoreCase = true) ||
                        !SortUndoFiles.samePath(root, File(snapshot.rootPath))
                    ) {
                        throw IOException("The last sort belongs to another game or folder")
                    }
                    val restored = SortUndoFiles.restore(snapshot, root)
                    undoStore.clear()
                    runCatching {
                        val logFile = File(context.filesDir, LAST_LOG_NAME)
                        val previous = snapshot.previousReport
                        if (previous != null) {
                            logFile.writeText(previous, Charsets.UTF_8)
                        } else if (logFile.exists()) {
                            logFile.delete()
                        }
                    }
                    snapshot to restored
                }
            }

            updateBusy(false)
            result.onSuccess { (snapshot, restored) ->
                val previous = snapshot.previousReport
                lastSortedOrder = null
                sortWarnings = emptyList()
                lastSortReport = previous
                lastSortLog = previous
                log(
                    "Undo restored ${restored.restoredFiles.size} file(s) and " +
                        "${restored.restoredTimestamps} timestamp(s)"
                )
                statusText = context.getString(R.string.status_undone)
                toast(context.getString(R.string.undo_success))
            }.onFailure { failure ->
                val reason = failure.message ?: failure.javaClass.simpleName
                statusText = context.getString(R.string.status_undo_failed)
                log("Undo failed: $reason")
                toast(context.getString(R.string.undo_failed, reason))
            }
            refreshUndoAvailability()
            refreshMl2ApplyAvailability()
            refreshSummary()
        }
    }

    /* ---------- Apply latest sorted order to MOD Loader 2 ---------- */

    private fun refreshMl2ApplyAvailability() {
        val gameId = selectedGameId
        val root = gameFolder?.let(::File)
        val loader = loaderGame
        val sorted = lastSortedOrder
        val token = ++ml2AvailabilityToken
        scope.launch {
            val available = withContext(Dispatchers.IO) {
                ml2TargetFor(gameId, root, loader, sorted) != null
            }
            if (token == ml2AvailabilityToken) canApplyToMl2 = available
        }
    }

    private fun ml2TargetFor(
        gameId: String,
        root: File?,
        loader: LoaderGame?,
        sorted: LatestSortedOrder?
    ): Ml2Target? {
        if (root == null || loader == null || sorted == null) return null
        val game = GameCatalog.availableOrNull(gameId) ?: return null
        if (!sorted.gameId.equals(game.id, ignoreCase = true)) return null
        if (sorted.usesTimestamps != game.usesTimestamps) return null
        if (!SortUndoFiles.samePath(root, File(sorted.rootPath))) return null

        return Ml2DirectApply.resolveTarget(
            loaderGameId = loader.gameId,
            loaderRootPath = loader.gameRoot,
            loaderPortPath = loader.portPath,
            loaderPluginsFolder = loader.pluginsFolder,
            selectedGameId = game.id,
            selectedRoot = root,
            game = game
        )
    }

    internal fun applyLatestToMl2() {
        if (busy) return
        val game = selectedGame
        val gameId = game.id
        val root = gameFolder?.let(::File)
        val loader = loaderGame
        val sorted = lastSortedOrder
        if (root == null || loader == null || sorted == null) {
            toast(context.getString(R.string.ml2_apply_unavailable))
            return
        }

        val unavailable = context.getString(R.string.ml2_apply_unavailable)
        updateBusy(true)
        statusText = context.getString(R.string.status_applying_ml2)
        log("Applying sorted order to MOD Loader 2")

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val target = ml2TargetFor(gameId, root, loader, sorted)
                    ?: return@withContext Ml2ApplyResult(false, unavailable)
                performMl2Apply(target, sorted, gameId)
            }
            updateBusy(false)
            if (result.success) {
                statusText = context.getString(R.string.status_ml2_applied)
                log(result.message)
                if (result.report.isNotBlank()) log(result.report.trimEnd())
                toast(result.message)
            } else {
                statusText = context.getString(R.string.status_ml2_apply_failed)
                log("Apply to MOD Loader 2 failed: ${result.message}")
                toast(result.message)
            }
            refreshMl2ApplyAvailability()
        }
    }

    private fun performMl2Apply(
        target: Ml2Target,
        sorted: LatestSortedOrder,
        expectedGameId: String
    ): Ml2ApplyResult {
        if (!target.gameId.equals(expectedGameId, ignoreCase = true) ||
            !sorted.gameId.equals(expectedGameId, ignoreCase = true)
        ) {
            return Ml2ApplyResult(false, "The sorted order belongs to another game")
        }
        if (!SortUndoFiles.samePath(target.root, File(sorted.rootPath))) {
            return Ml2ApplyResult(false, "The sorted order belongs to another game folder")
        }
        return Ml2DirectApply.apply(target, sorted.active, sorted.all, sorted.usesTimestamps)
    }

    private fun log(message: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        sessionLog.append("[$timestamp] ").append(message).append('\n')
        logText = sessionLog.toString()
    }

    /* ---------- Manual path fallback ---------- */

    private fun showPathPrompt(kind: PathPromptKind) {
        pathPromptInitial = when (kind) {
            PathPromptKind.GAME_FOLDER -> suggestPath()
            PathPromptKind.PLUGINS -> suggestPath(FileTarget.PLUGINS)
            PathPromptKind.LOADORDER -> suggestPath(FileTarget.LOADORDER)
        }
        pathPromptKind = kind
    }

    private fun pathPromptTitle(kind: PathPromptKind): String = context.getString(
        when (kind) {
            PathPromptKind.GAME_FOLDER -> R.string.label_game_folder
            PathPromptKind.PLUGINS -> R.string.label_plugins_file
            PathPromptKind.LOADORDER -> R.string.label_loadorder_file
        }
    )

    internal fun confirmPathPrompt(path: String) {
        val kind = pathPromptKind ?: return
        pathPromptKind = null
        if (path.isBlank()) return
        when (kind) {
            PathPromptKind.GAME_FOLDER -> applyGameFolder(File(path))
            PathPromptKind.PLUGINS -> applyFile(FileTarget.PLUGINS, File(path))
            PathPromptKind.LOADORDER -> applyFile(FileTarget.LOADORDER, File(path))
        }
    }

    private fun suggestPath(): String = "/storage/emulated/0/"

    private fun suggestPath(target: FileTarget): String {
        val root = gameFolder?.let(::File)
        val folder = root?.let { pluginFolder(it).absolutePath }
            ?: "${suggestPath()}${selectedGame.pluginsRelativePath}"
        return when (target) {
            FileTarget.PLUGINS -> "$folder/${PluginFolders.PLUGINS_FILE}"
            FileTarget.LOADORDER -> "$folder/${PluginFolders.LOADORDER_FILE}"
        }
    }

    private fun labelFor(target: FileTarget): String {
        return when (target) {
            FileTarget.PLUGINS -> "Plugins.txt"
            FileTarget.LOADORDER -> "loadorder.txt"
        }
    }

    private fun isUnder(root: File, file: File): Boolean {
        return try {
            val rootPath = root.canonicalPath.trimEnd(File.separatorChar)
            file.canonicalPath.startsWith("$rootPath${File.separator}")
        } catch (_: Exception) {
            false
        }
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private data class Summary(
        val pluginsFound: Int,
        val activeCount: Int,
        val loadorderCount: Int,
        val missingActive: List<String>,
        val metadataPlugins: List<String> = emptyList()
    )

    private data class SortOutcome(
        val success: Boolean,
        val message: String,
        val log: String? = null,
        val warnings: List<String> = emptyList(),
        val stage: String? = null
    )

    private data class LatestSortedOrder(
        val gameId: String,
        val rootPath: String,
        val active: List<String>,
        val all: List<String>,
        val usesTimestamps: Boolean
    )

    companion object {
        private const val PREFS = "loot_prefs"
        private const val PREF_GAME_ID = "game_id"
        private const val PREF_GAME_ROOT = "game_root"
        private const val PREF_PLUGINS_PATH = "plugins_path"
        private const val PREF_LOADORDER_PATH = "loadorder_path"
        private const val LEGACY_GAME_ROOT = "game_root"
        private const val LEGACY_PLUGINS_PATH = "plugins_path"
        private const val LEGACY_LOADORDER_PATH = "loadorder_path"
        private const val LAST_LOG_NAME = "loot-last-sort.log"
    }

    internal fun currentPathPromptTitle(): String? = pathPromptKind?.let(::pathPromptTitle)

    internal fun dismissPathPrompt() {
        pathPromptKind = null
    }

    internal fun gameLabels(): List<String> = GameCatalog.all.map { game ->
        if (game.available) game.displayName
        else context.getString(R.string.game_coming_soon, game.displayName)
    }

    internal fun selectedGameIndex(): Int =
        GameCatalog.all.indexOfFirst { it.id == selectedGameId }.coerceAtLeast(0)

    internal fun selectedGamePlatform(): GamePlatform = selectedGame
}