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

    private val sessionLog = StringBuilder()
    internal var lastSortLog: String? = null
    private var pendingFileTarget: FileTarget? = null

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
    internal var busy by mutableStateOf(false)
    internal var logText by mutableStateOf("")
    internal var logExpanded by mutableStateOf(false)
    internal var logDialogText by mutableStateOf<String?>(null)
    private var pathPromptKind by mutableStateOf<PathPromptKind?>(null)
    internal var pathPromptInitial by mutableStateOf("")

    /* MOD Loader 2 selection */
    internal var loaderGame by mutableStateOf<LoaderGame?>(null)
    internal var loaderNote by mutableStateOf<String?>(null)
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
        refreshSummary()
        refreshPrompts()
        observeLoaderGames()
        requestCurrentGame()
    }

    fun resume() {
        refreshStorageStatus()
        refreshLoaderSelection()
        refreshSummary()
        refreshPrompts()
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
        loaderNote = loaderNoteFor(loaderGame)
        refreshSummary()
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

        loaderNote = loaderNoteFor(game)
    }

    /** Adopts an ML2 selection unless the user picked another game this session. */
    private fun adoptIfAllowed(game: LoaderGame) {
        val supported = GameCatalog.availableOrNull(game.gameId) ?: return
        if (gameChosenByUser && supported.id != selectedGameId) return

        if (selectedGameId != supported.id) {
            selectedGameId = supported.id
            prefs.edit().putString(PREF_GAME_ID, selectedGameId).apply()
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
        loaderNote = loaderNoteFor(game)
        refreshPrompts()
        refreshSummary()
    }

    private fun loaderNoteFor(game: LoaderGame?): String? {
        val manifestGame = GameCatalog.availableOrNull(game?.gameId)
        return when {
            game == null -> null
            !game.supported -> context.getString(
                R.string.loader_other_game,
                game.displayName.ifBlank { game.gameId }
            )
            gameChosenByUser && manifestGame?.id != selectedGameId -> context.getString(
                R.string.loader_different_game,
                game.displayName.ifBlank { game.gameId }
            )
            game.isStale -> context.getString(R.string.loader_stale, ageText(game.updatedAtMillis))
            else -> null
        }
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

    private fun ageText(updatedAtMillis: Long): String {
        if (updatedAtMillis <= 0L) return context.getString(R.string.age_unknown)
        val minutes = (System.currentTimeMillis() - updatedAtMillis).coerceAtLeast(0L) / 60_000L
        return when {
            minutes < 1L -> context.getString(R.string.age_just_now)
            minutes < 60L -> context.getString(R.string.age_minutes, minutes)
            minutes < 60L * 24L -> context.getString(R.string.age_hours, minutes / 60L)
            else -> context.getString(R.string.age_days, minutes / (60L * 24L))
        }
    }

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
            return
        }

        val rootPath = gameFolder ?: run {
            pluginsFound = 0
            activeCount = 0
            loadorderCount = 0
            missingActive = emptyList()
            return
        }
        val currentPlugins = pluginsPath
        val currentLoadorder = loadorderPath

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

                Summary(
                    pluginsFound = found.size,
                    activeCount = active.size,
                    loadorderCount = order.size,
                    missingActive = missing
                )
            }

            pluginsFound = summary.pluginsFound
            activeCount = summary.activeCount
            loadorderCount = summary.loadorderCount
            missingActive = summary.missingActive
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
            if (outcome.success) {
                statusText = context.getString(R.string.status_sorted)
                log(outcome.message)
                toast(outcome.message)
            } else {
                statusText = context.getString(R.string.status_failed)
                log("FAILED: ${outcome.message}")
                toast(outcome.message)
                if (outcome.log != null) {
                    lastSortLog = outcome.log
                    saveLastLog(outcome.log)
                }
            }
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
        return try {
            val found = PluginScanner.scanPlugins(dataDir)
            if (found.isEmpty()) {
                return SortOutcome(false, "No ESP/ESM/ESL plugins found in ${dataDir.path}")
            }

            val byLower = found.associateBy { it.name.lowercase() }
            val loadOrderNames = if (loadorderFile.isFile) {
                PluginScanner.readPluginNames(loadorderFile)
            } else {
                emptyList()
            }
            val activeNames = PluginScanner.readPluginNames(pluginsFile)

            val warnings = mutableListOf<String>()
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
                return SortOutcome(
                    false,
                    "None of the plugins in Plugins.txt exist in the Data folder"
                )
            }

            val lootGameId = game.lootGameId
                ?: return SortOutcome(false, "${game.displayName} is not supported yet")

            val masterlist = masterlistRepository.ensureMasterlist(game)
            val userlist = File(pluginsFile.parentFile, "userlist.yaml").takeIf { it.isFile }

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
                    userlistPath = userlist?.absolutePath
                )
            )

            if (!result.success) {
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
                    warnings = warnings
                )
                lastSortLog = log
                saveLastLog(log)
                return SortOutcome(
                    false,
                    "LOOT failed: ${result.error ?: "unknown error"}",
                    log
                )
            }

            if (result.sortedAll.isEmpty()) {
                return SortOutcome(false, "LOOT returned an empty load order")
            }

            var timestampedCount = 0
            if (game.usesTimestamps) {
                // Timestamp games read the order from the files themselves.
                // Apply it before the lists so a failure leaves the folder
                // untouched.
                timestampedCount = applyTimestampOrder(dataDir, result.sortedAll, byLower)
            }

            PluginScanner.writePluginNames(pluginsFile, result.sortedActive)
            if (!game.usesTimestamps) {
                PluginScanner.writePluginNames(loadorderFile, result.sortedAll)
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
                warnings = warnings
            )
            lastSortLog = log
            saveLastLog(log)

            SortOutcome(
                true,
                "Sorted ${result.sortedAll.size} plugins (${result.sortedActive.size} active)",
                log
            )
        } catch (failure: Throwable) {
            val message = failure.message ?: failure.javaClass.simpleName
            val log = "LOOT Android sort failed\n${failure.javaClass.name}: $message"
            lastSortLog = log
            saveLastLog(log)
            SortOutcome(false, message, log)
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
        warnings: List<String>
    ): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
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
            appendLine("Plugins.txt: ${pluginsFile.absolutePath}")
            if (game.usesTimestamps) {
                appendLine("loadorder.txt: not used by this game")
            } else {
                appendLine("loadorder.txt: ${loadorderFile.absolutePath}")
            }
            appendLine()
            appendLine("Plugins found: $foundCount")
            appendLine("Plugins loaded by libloot: ${result.loadedCount}")
            appendLine("Active plugins: ${result.sortedActive.size}")
            appendLine("Sorted plugins: ${result.sortedAll.size}")
            if (game.usesTimestamps) {
                appendLine("Timestamps applied: $timestampedCount")
            }

            if (warnings.isNotEmpty()) {
                appendLine()
                appendLine("Input warnings:")
                warnings.forEach { appendLine("  - $it") }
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
            result.sortedAll.forEachIndexed { index, name ->
                appendLine(String.format(Locale.ROOT, "%4d. %s", index + 1, name))
            }
        }
    }

    private fun updateBusy(value: Boolean) {
        busy = value
    }

    /* ---------- Logs ---------- */

    internal fun showLogs() {
        val log = lastSortLog ?: runCatching {
            File(context.filesDir, LAST_LOG_NAME).takeIf { it.isFile }?.readText()
        }.getOrNull()

        if (log.isNullOrBlank()) {
            toast(context.getString(R.string.dialog_logs_empty))
            return
        }

        logDialogText = log
    }

    private fun saveLastLog(log: String) {
        runCatching { File(context.filesDir, LAST_LOG_NAME).writeText(log) }
        logExpanded = true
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
            ?: "${suggestPath()}save/AppData/Local/${selectedGame.pluginsFolderName}"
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
        val missingActive: List<String>
    )

    private data class SortOutcome(
        val success: Boolean,
        val message: String,
        val log: String? = null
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