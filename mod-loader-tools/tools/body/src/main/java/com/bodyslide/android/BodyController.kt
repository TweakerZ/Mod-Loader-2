package com.bodyslide.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BodyController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestStorageAccess: () -> Unit,
    private val openFolderPicker: (targetIndex: Int) -> Unit
) {

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private enum class PickTarget { PROJECT, GAME_DATA, OUTPUT }

    /** What the first-run setup dialog is asking for. */
    private enum class SetupKind { STORAGE, GAME, OUTPUT }

    private var pendingPick: PickTarget? = null

    private val sessionLog = StringBuilder()

    private var sliderSets: List<SliderSetEntry> = emptyList()
    private var filteredSets: List<SliderSetEntry> = emptyList()
    private var presets: List<PresetEntry> = emptyList()
    private var groups: List<String> = emptyList()
    private var groupMembers: Map<String, Set<String>> = emptyMap()

    // Preset-driven: the selected set's slider definitions (read-only) and the
    // selected preset's values. No manual slider editing.
    private var currentDefs: List<SliderDef> = emptyList()
    private var currentPreset: PresetValues? = null

    /** Parsed slider definitions and output key, keyed by file|set name. */
    private data class SetCacheEntry(val outputKey: String?, val defs: List<SliderDef>)
    private val setCache = mutableMapOf<String, SetCacheEntry>()
    private val metadataCache = ConcurrentHashMap<String, SetMetadata>()

    private var diagnosticsGeneration = 0
    private var meshGeneration = 0
    private var meshInspectionGeneration = 0

    /** Last thing the build was doing, written into a crash report if it dies. */
    @Volatile
    private var buildContext: String = ""

    /* Compose-observed state */
    internal var projectPath by mutableStateOf<String?>(null)
    internal var gameDataPath by mutableStateOf<String?>(null)
    internal var outputPath by mutableStateOf<String?>(null)
    /** Display name and origin of the current game folder. */
    internal var gameName by mutableStateOf<String?>(null)
    internal var gameSource by mutableStateOf<GameSource?>(null)
    /** The game the user (or MOD Loader 2) selected; drives project detection. */
    internal var selectedGameId by mutableStateOf(BodyGameCatalog.default.id)
    /** True once the user picked a game in this session, so ML2 cannot override it. */
    internal var gameChosenByUser = false

    internal val selectedGame: BodyGame
        get() = BodyGameCatalog.availableOr(selectedGameId)
    /** Last project path Body Tool filled in itself; a manual pick is never overwritten. */
    private var projectAuto by mutableStateOf(false)
    /** First-run prompt asking for a game or output folder, if any. */
    internal var setupPrompt by mutableStateOf<SetupPromptUi?>(null)
    private var setupKind by mutableStateOf<SetupKind?>(null)
    internal var storageGranted by mutableStateOf(false)
    internal var statusText by mutableStateOf("")
    internal var progressText by mutableStateOf("")
    internal var busy by mutableStateOf(false)
    internal var setCount by mutableStateOf(0)
    internal var presetCount by mutableStateOf(0)
    internal var groupOptions by mutableStateOf<List<String>>(emptyList())
    internal var outfitOptions by mutableStateOf<List<String>>(emptyList())
    internal var presetOptions by mutableStateOf<List<String>>(emptyList())
    internal var selectedGroup by mutableStateOf(0)
    internal var selectedOutfit by mutableStateOf(0)
    internal var selectedPreset by mutableStateOf(0)
    internal var presetHeader by mutableStateOf<String?>(null)
    internal var presetRows by mutableStateOf<List<PresetValueRow>>(emptyList())
    internal var modName by mutableStateOf("")
    internal var packageZip by mutableStateOf(true)
    internal var logText by mutableStateOf("")
    internal var logExpanded by mutableStateOf(false)
    internal var logDialogText by mutableStateOf<String?>(null)
    private var pathPromptTarget by mutableStateOf<PickTarget?>(null)
    internal var pathPromptInitial by mutableStateOf("/storage/emulated/0/")
    internal var confirmDialog by mutableStateOf<ConfirmDialogUi?>(null)
    private var pendingConfirm by mutableStateOf<(() -> Unit)?>(null)
    internal var conflictGroups by mutableStateOf<List<ConflictGroupUi>?>(null)
    private var conflictResolver by mutableStateOf<((Map<String, String>) -> Unit)?>(null)
    internal var diagnosticsUi by mutableStateOf<BodyDiagnosticsUi?>(null)
    internal var diagnosticsBusy by mutableStateOf(false)
    internal var showDiagnosticsDialog by mutableStateOf(false)
    internal var showConflictReportDialog by mutableStateOf(false)
    internal var outfitSummaryUi by mutableStateOf<OutfitSetSummaryUi?>(null)
    internal var meshFiles by mutableStateOf<List<MeshFileInfo>>(emptyList())
    internal var meshFilesBusy by mutableStateOf(false)
    internal var selectedMeshIndex by mutableStateOf(0)
    internal var meshInspectionUi by mutableStateOf<MeshInspectionUi?>(null)
    internal var meshInspectionBusy by mutableStateOf(false)

    fun start() {
        installCrashLogger()

        statusText = context.getString(R.string.status_ready)
        groupOptions = listOf(context.getString(R.string.filter_all))
        outfitOptions = listOf(context.getString(R.string.no_items))
        presetOptions = listOf(context.getString(R.string.preset_none))
        packageZip = prefs.getBoolean(PREF_PACKAGE_ZIP, true)
        modName = prefs.getString(PREF_MOD_NAME, null).orEmpty()

        migratePrefs()
        restoreGameSelection()
        updatePathViews()
        refreshStorageStatus()
        File(context.filesDir, PROGRESS_FILE).takeIf { it.isFile }?.let { progress ->
            val where = runCatching { progress.readText() }.getOrNull().orEmpty()
            if (where.isNotBlank()) log("Previous build stopped at $where")
            progress.delete()
        }
        File(context.filesDir, CRASH_FILE).takeIf { it.isFile }?.let { crash ->
            log("Previous session crashed. Saved report:")
            runCatching { crash.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                sessionLog.appendLine(it.takeLast(4000))
                logText = sessionLog.toString()
            }
            crash.delete()
        }
        log("App started. ${context.getString(R.string.app_subtitle)}")
        log("Core: ${NativeBridge.coreInfo()}")
        refreshSummary()
        refreshMeshFiles()

        syncGameFromLoader()
        if (!storageGranted) {
            // Without all-files access the MOD Loader 2 manifest is unreadable,
            // so ask for that before anything else.
            statusText = context.getString(R.string.status_setup_needed)
            showStorageSetupPrompt()
        } else if (gameDataPath == null) {
            statusText = context.getString(R.string.status_setup_needed)
            showGameSetupPrompt()
        } else {
            maybeScanProject()
            if (outputPath == null) showOutputSetupPrompt()
        }
        observeLoader()
    }

    fun resume() {
        val hadStorage = storageGranted
        refreshStorageStatus()
        // MOD Loader 2 can switch games while Body Tool is in the background.
        if (syncGameFromLoader()) {
            if (setupKind == SetupKind.GAME) clearSetup()
            maybeScanProject()
        }
        // Just came back from the all-files grant: continue setup now that the
        // manifest is readable and the game folder may be auto-detected.
        if (storageGranted && !hadStorage) {
            if (gameDataPath == null) {
                statusText = context.getString(R.string.status_setup_needed)
                showGameSetupPrompt()
            } else if (outputPath == null) {
                maybeScanProject()
                showOutputSetupPrompt()
            }
        }
    }

    private fun observeLoader() {
        // Listen for ML2's push and ask for the current value; the manifest file
        // remains the fallback when the broadcast never arrives.
        LoaderGameRelay.listener = ::onLoaderGame
        requestLoaderGame()
    }

    fun stop() {
        LoaderGameRelay.listener = null
    }

    // -----------------------------------------------------------------------
    // Path selection
    // -----------------------------------------------------------------------

    private fun pickDirectory(target: PickTarget) {
        openFolderPicker(target.ordinal)
    }

    internal fun handlePickedDirectory(targetIndex: Int, uri: Uri) =
        handlePickedDirectory(PickTarget.entries[targetIndex], uri)

    private fun handlePickedDirectory(target: PickTarget, uri: Uri) {
        StoragePaths.persistPermission(context, uri)
        val resolved = StoragePaths.resolve(context, uri)
        if (resolved != null && resolved.isDirectory) {
            applyPath(target, resolved.absolutePath)
        } else {
            promptForManualPath(target)
        }
    }

    private fun promptForManualPath(target: PickTarget) {
        pathPromptInitial = "/storage/emulated/0/"
        pathPromptTarget = target
    }

    private fun pathPromptTitle(target: PickTarget): String = context.getString(
        when (target) {
            PickTarget.PROJECT -> R.string.label_project_path
            PickTarget.GAME_DATA -> R.string.label_game_data
            PickTarget.OUTPUT -> R.string.label_output_path
        }
    )

    internal fun confirmPathPrompt(path: String) {
        val target = pathPromptTarget ?: return
        pathPromptTarget = null
        if (path.isNotBlank()) applyPath(target, path)
    }

    private fun applyPath(target: PickTarget, path: String) {
        var file = File(path)
        if (!file.exists() || !file.isDirectory) {
            toast("Folder does not exist: $path")
            log("Invalid folder: $path")
            return
        }
        when (target) {
            PickTarget.GAME_DATA -> {
                // Static-port convenience: accept the port root and store the
                // Data folder it contains.
                if (!file.name.equals("Data", ignoreCase = true)) {
                    ProjectScanner.childDir(file, "Data")?.let { file = it }
                }
                adoptGameFolder(file, GameSource.MANUAL, selectedGame)
                clearSetup()
                maybeScanProject()
                if (outputPath == null) showOutputSetupPrompt()
            }
            PickTarget.PROJECT -> {
                prefs.edit().putString(projectKey(selectedGameId), file.absolutePath).apply()
                // A manual project is kept when the game folder changes later.
                prefs.edit().putBoolean(projectAutoKey(selectedGameId), false).apply()
                projectAuto = false
                log("${labelFor(target)}: ${file.absolutePath}")
                updatePathViews()
                maybeScanProject()
            }
            PickTarget.OUTPUT -> {
                prefs.edit().putString(PREF_OUTPUT_PATH, file.absolutePath).apply()
                log("${labelFor(target)}: ${file.absolutePath}")
                updatePathViews()
                clearSetup()
                refreshMeshFiles()
            }
        }
        refreshSummary()
    }

    private fun labelFor(target: PickTarget): String = when (target) {
        PickTarget.PROJECT -> context.getString(R.string.label_project_path)
        PickTarget.GAME_DATA -> context.getString(R.string.label_game_data)
        PickTarget.OUTPUT -> context.getString(R.string.label_output_path)
    }

    private fun gameDataKey(gameId: String) = "${PREF_GAME_DATA_PATH}_$gameId"
    private fun projectKey(gameId: String) = "${PREF_PROJECT_PATH}_$gameId"
    private fun projectAutoKey(gameId: String) = "${PREF_PROJECT_AUTO}_$gameId"

    /**
     * Moves the pre-selector single-game prefs (always Skyrim LE) onto the
     * per-game keys. Runs once; afterwards [PREF_GAME_ID] is present.
     */
    private fun migratePrefs() {
        if (prefs.contains(PREF_GAME_ID)) return

        val editor = prefs.edit().putString(PREF_GAME_ID, BodyGameCatalog.default.id)
        val legacyData = prefs.getString(PREF_GAME_DATA_PATH, null)
        if (legacyData != null) {
            editor.putString(gameDataKey(BodyGameCatalog.default.id), legacyData)
        }
        val legacyProject = prefs.getString(PREF_PROJECT_PATH, null)
        if (legacyProject != null) {
            editor.putString(projectKey(BodyGameCatalog.default.id), legacyProject)
        }
        editor.putBoolean(
            projectAutoKey(BodyGameCatalog.default.id),
            prefs.getBoolean(PREF_PROJECT_AUTO, false)
        )
        editor.apply()
    }

    private fun restoreGameSelection() {
        selectedGameId = BodyGameCatalog.availableOr(prefs.getString(PREF_GAME_ID, null)).id
    }

    private fun updatePathViews() {
        val id = selectedGameId
        projectPath = prefs.getString(projectKey(id), null)
        gameDataPath = prefs.getString(gameDataKey(id), null)
        outputPath = prefs.getString(PREF_OUTPUT_PATH, null)
        projectAuto = prefs.getBoolean(projectAutoKey(id), false)
        // Until the MOD Loader 2 manifest is read, a saved folder is a manual pick.
        if (gameDataPath != null && gameName == null) {
            gameName = selectedGame.displayName
            gameSource = GameSource.MANUAL
        }
    }

    // -----------------------------------------------------------------------
    // Game selection (same list as the LOOT tool)
    // -----------------------------------------------------------------------

    internal fun gameLabels(): List<String> = BodyGameCatalog.all.map { it.displayName }

    internal fun selectedGameIndex(): Int =
        BodyGameCatalog.all.indexOfFirst { it.id == selectedGameId }.coerceAtLeast(0)

    /**
     * Switches the target game. The game folder, BodySlide project and output
     * are stored per game, so switching restores what that game last used.
     */
    internal fun selectGame(game: BodyGame) {
        if (!game.available) {
            toast(context.getString(R.string.game_not_supported, game.displayName))
            return
        }
        if (game.id == selectedGameId) return

        gameChosenByUser = true
        selectedGameId = game.id
        prefs.edit().putString(PREF_GAME_ID, game.id).apply()
        log("${context.getString(R.string.label_game)}: ${game.displayName}")

        gameName = null
        gameSource = null
        updatePathViews()
        clearSetup()
        maybeScanProject()
        refreshSummary()
    }

    private fun saveModPrefs() {
        prefs.edit()
            .putString(PREF_MOD_NAME, modName.trim())
            .putBoolean(PREF_PACKAGE_ZIP, packageZip)
            .apply()
    }

    private fun refreshStorageStatus() {
        storageGranted = StoragePaths.hasAllFilesAccess(context)
    }

    // -----------------------------------------------------------------------
    // Game selection (MOD Loader 2 companion contract)
    // -----------------------------------------------------------------------

    /** Latest manifest read, used to explain why a game folder is missing. */
    private var loaderGame by mutableStateOf<CompanionGame?>(null)

    /**
     * Reads `<shared storage>/ModLoader2/current-game.json` and adopts the game
     * folder it names, so every suite tool works on the same game. Returns true
     * when the game folder changed.
     *
     * ML2 owns the file; this only reads it. When it is absent or names another
     * game, the saved or manually picked folder stays in place and the UI falls
     * back to the folder picker.
     */
    private fun syncGameFromLoader(): Boolean {
        val game = CompanionGame.read()
        loaderGame = game
        return applyLoaderGame(game)
    }

    /** Adopts a manifest or pushed game record; returns true when the folder changed. */
    private fun applyLoaderGame(game: CompanionGame?): Boolean {
        if (game == null) {
            if (gameDataPath == null && storageGranted) log(context.getString(R.string.game_loader_missing))
            return false
        }
        val supported = BodyGameCatalog.availableOrNull(game.gameId) ?: run {
            log(context.getString(R.string.game_loader_not_supported, game.displayName))
            return false
        }
        if (gameChosenByUser && supported.id != selectedGameId) {
            log(context.getString(R.string.game_loader_different, game.displayName))
            return false
        }
        if (selectedGameId != supported.id) {
            selectedGameId = supported.id
            prefs.edit().putString(PREF_GAME_ID, supported.id).apply()
        }
        val data = dataDirFor(game) ?: run {
            log("MOD Loader 2 game folder has no Data: ${game.gameRoot}")
            return false
        }

        val unchanged = gameDataPath == data.absolutePath &&
            projectPath != null &&
            gameSource == GameSource.LOADER
        if (unchanged) return false

        adoptGameFolder(data, GameSource.LOADER, supported)
        log(context.getString(R.string.game_from_loader, supported.displayName))
        return true
    }

    /** MOD Loader 2 pushed its current game while the screen is running. */
    private fun onLoaderGame(game: CompanionGame) {
        loaderGame = game
        if (applyLoaderGame(game)) {
            if (setupKind == SetupKind.GAME) clearSetup()
            maybeScanProject()
        }
    }

    /**
     * Asks MOD Loader 2 to re-broadcast, so the value arrives even if the game
     * did not change since the app was closed. ML2 replies to every companion.
     */
    private fun requestLoaderGame() {
        runCatching {
            context.sendBroadcast(
                Intent(CompanionGame.ACTION_REQUEST_CURRENT_GAME)
                    .setPackage(CompanionGame.LOADER_PACKAGE)
            )
        }
    }

    /** The Data folder for a manifest record, falling back to `<root>/Data`. */
    private fun dataDirFor(game: CompanionGame): File? {
        val data = game.dataPath.takeIf { it.isNotBlank() }?.let(::File)
        if (data != null && data.isDirectory) return data
        return ProjectScanner.childDir(File(game.gameRoot), "Data")
    }

    /** The game root shown on the main screen, i.e. Data's parent when possible. */
    internal fun gameRootOf(dataPath: String?): String? {
        val path = dataPath ?: return null
        val file = File(path)
        return if (file.name.equals("Data", ignoreCase = true)) {
            file.parentFile?.absolutePath ?: path
        } else {
            path
        }
    }

    /**
     * Stores a game folder and fills in the standard BodySlide project under it.
     * A project the user picked themselves is never overwritten. The folder,
     * project and source are remembered per game so switching games restores
     * what that game last used.
     */
    private fun adoptGameFolder(dataDir: File, source: GameSource, game: BodyGame) {
        gameDataPath = dataDir.absolutePath
        gameName = game.displayName
        gameSource = source
        val editor = prefs.edit()
            .putString(gameDataKey(game.id), dataDir.absolutePath)
            .putString(PREF_GAME_ID, game.id)

        val standard = File(dataDir, game.projectRelativePath)
        if (projectPath.isNullOrBlank() || projectAuto) {
            projectPath = standard.absolutePath
            projectAuto = true
            editor.putString(projectKey(game.id), standard.absolutePath)
            editor.putBoolean(projectAutoKey(game.id), true)
        }
        editor.apply()

        log("${context.getString(R.string.label_game)}: ${dataDir.absolutePath} (${sourceLabel(source)})")
        log("${context.getString(R.string.label_project_path)}: $projectPath")
    }

    private fun sourceLabel(source: GameSource): String = when (source) {
        GameSource.LOADER -> context.getString(R.string.game_source_loader)
        GameSource.MANUAL -> context.getString(R.string.game_source_manual)
    }

    private fun showGameSetupPrompt() {
        val loader = loaderGame
        val body = when {
            loader == null -> context.getString(R.string.setup_missing_body)
            BodyGameCatalog.availableOrNull(loader.gameId) == null ->
                context.getString(
                    R.string.setup_wrong_game_body,
                    loader.displayName.ifBlank { loader.gameId }
                )
            else -> context.getString(R.string.setup_no_data_body, loader.gameRoot)
        }
        setupKind = SetupKind.GAME
        setupPrompt = SetupPromptUi(
            title = context.getString(R.string.setup_title),
            body = body,
            confirmLabel = context.getString(R.string.setup_choose_game),
            dismissLabel = context.getString(R.string.setup_later)
        )
    }

    private fun showStorageSetupPrompt() {
        setupKind = SetupKind.STORAGE
        setupPrompt = SetupPromptUi(
            title = context.getString(R.string.setup_storage_title),
            body = context.getString(R.string.setup_storage_body),
            confirmLabel = context.getString(R.string.btn_grant_storage),
            dismissLabel = context.getString(R.string.setup_later)
        )
    }

    private fun showOutputSetupPrompt() {
        setupKind = SetupKind.OUTPUT
        setupPrompt = SetupPromptUi(
            title = context.getString(R.string.setup_output_title),
            body = context.getString(R.string.setup_output_body),
            confirmLabel = context.getString(R.string.setup_choose_output),
            dismissLabel = context.getString(R.string.setup_later)
        )
    }

    internal fun confirmSetup() {
        val kind = setupKind ?: return
        clearSetup()
        when (kind) {
            SetupKind.STORAGE -> {
                requestStorageAccess()
            }
            SetupKind.GAME -> pickDirectory(PickTarget.GAME_DATA)
            SetupKind.OUTPUT -> pickDirectory(PickTarget.OUTPUT)
        }
    }

    internal fun dismissSetup() {
        log("Setup postponed.")
        clearSetup()
    }

    private fun clearSetup() {
        setupPrompt = null
        setupKind = null
    }

    // -----------------------------------------------------------------------
    // Scanning
    // -----------------------------------------------------------------------

    private fun maybeScanProject() {
        outputPath?.let { out ->
            runCatching {
                File(out).listFiles { f -> f.isFile && f.name.endsWith(".zip.part") }
                    ?.forEach { it.delete() }
            }
        }
        val current = projectPath ?: return
        val root = File(current)
        if (!root.isDirectory) return

        statusText = context.getString(R.string.status_scanning)
        diagnosticsGeneration++
        diagnosticsUi = null
        diagnosticsBusy = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ScanResult(
                    sets = ProjectScanner.findSliderSets(root),
                    presets = ProjectScanner.findPresets(root),
                    groups = ProjectScanner.findGroups(root),
                    groupMembers = ProjectScanner.findGroupMembers(root)
                )
            }
            setCache.clear()
            metadataCache.clear()
            sliderSets = result.sets
            presets = result.presets
            groups = result.groups
            groupMembers = result.groupMembers

            groupOptions = mutableListOf(context.getString(R.string.filter_all)).apply { addAll(groups) }
            presetOptions = mutableListOf(context.getString(R.string.preset_none)).apply {
                addAll(presets.map { it.name })
            }
            selectedGroup = 0
            selectedPreset = 0

            log("Scan: ${sliderSets.size} slider sets, ${presets.size} presets, ${groups.size} groups in ${root.absolutePath}")
            statusText = context.getString(R.string.status_ready)
            refreshSummary()
            populateOutfitList()
            refreshMeshFiles()
            refreshDiagnostics()
        }
    }

    private data class ScanResult(
        val sets: List<SliderSetEntry>,
        val presets: List<PresetEntry>,
        val groups: List<String>,
        val groupMembers: Map<String, Set<String>>
    )

    internal fun populateOutfitList() {
        val groupName = if (selectedGroup > 0) groups.getOrNull(selectedGroup - 1) else null
        val members = groupName?.let { groupMembers[it] }

        filteredSets = if (members != null) {
            val filtered = sliderSets.filter { it.name in members }
            if (filtered.isEmpty()) sliderSets else filtered
        } else {
            sliderSets
        }

        outfitOptions = if (filteredSets.isEmpty()) {
            listOf(context.getString(R.string.no_items))
        } else {
            filteredSets.map { it.name }
        }
        selectedOutfit = 0
        loadSelectedSet()
    }

    // -----------------------------------------------------------------------
    // Selection loading (preset-only, no slider editing)
    // -----------------------------------------------------------------------

    private fun selectedOutfitEntry(): SliderSetEntry? {
        if (filteredSets.isEmpty()) return null
        return filteredSets.getOrNull(selectedOutfit)
    }

    private fun selectedPresetEntry(): PresetEntry? {
        val idx = selectedPreset - 1
        if (idx < 0) return null
        return presets.getOrNull(idx)
    }

    internal fun loadSelectedSet() {
        val outfit = selectedOutfitEntry()
        if (outfit == null) {
            currentDefs = emptyList()
            outfitSummaryUi = null
            renderPresetValues()
            refreshSummary()
            return
        }

        scope.launch {
            val (defs, meta) = withContext(Dispatchers.IO) {
                parseDefs(outfit) to resolveSetMetadata(outfit)
            }
            currentDefs = defs
            outfitSummaryUi = buildOutfitSummaryUi(OutfitInspector.summarizeSet(outfit, meta, defs))
            renderPresetValues()
            refreshSummary()

            if (modName.isBlank()) modName = outfit.name
            log("Loaded set '${outfit.name}' (${defs.size} sliders) from ${outfit.file.name}")
            if (defs.isEmpty()) {
                log("WARNING: no slider definitions could be read from ${outfit.file.name}; builds will use only set defaults.")
            }

            val nativeInfo = withContext(Dispatchers.IO) {
                NativeBridge.parseSliderSet(outfit.file.absolutePath, outfit.name)
            }
            log("Native parse: $nativeInfo")
        }
    }

    internal fun loadSelectedPreset() {
        val preset = selectedPresetEntry()
        if (preset == null) {
            currentPreset = null
            renderPresetValues()
            refreshSummary()
            return
        }
        scope.launch {
            val parsed = withContext(Dispatchers.IO) { BodySlideParser.parsePreset(preset.file, preset.name) }
            currentPreset = parsed
            renderPresetValues()
            refreshSummary()
            log("Applied preset '${preset.name}' (${(parsed?.big?.size ?: 0) + (parsed?.small?.size ?: 0)} values)")
        }
    }

    /**
     * Composes native build values for a set from its definitions plus a preset.
     *
     * The preset is passed explicitly (not read from [currentPreset]) so a build
     * always uses exactly the preset the user selected, even if the preview parse
     * was still running when Build was tapped.
     */
    private fun composeValues(
        defs: List<SliderDef>,
        preset: PresetValues?
    ): Triple<Array<String>, FloatArray, FloatArray> =
        composeSliderValues(defs, preset?.big, preset?.small)

    private fun renderPresetValues() {
        val outfit = selectedOutfitEntry()

        if (outfit == null || currentDefs.isEmpty()) {
            presetHeader = null
            presetRows = emptyList()
            return
        }

        val presetName = selectedPresetEntry()?.name ?: context.getString(R.string.preset_none)
        presetHeader = "${outfit.name}  ·  preset: $presetName"

        val values = composeValues(currentDefs, currentPreset)
        val visible = currentDefs.filter { !it.hidden }.ifEmpty { currentDefs }
        presetRows = visible.map { def ->
            val index = currentDefs.indexOf(def)
            val big = values.second.getOrElse(index) { 0f }.toInt()
            val small = values.third.getOrElse(index) { 0f }.toInt()

            val labelText = buildString {
                append(def.name)
                if (def.zap) append("  [zap]")
                if (def.invert) append("  [inv]")
                if (def.clamp) append("  [clamp]")
                if (def.uv) append("  [uv]")
            }
            PresetValueRow(
                label = labelText,
                value = if (big == small) "$big" else "$big / $small"
            )
        }
    }

    private fun refreshSummary() {
        setCount = sliderSets.size
        presetCount = presets.size
    }

    // -----------------------------------------------------------------------
    // Build with conflict resolution + progress
    // -----------------------------------------------------------------------

    private data class ConflictGroup(val outputKey: String, val members: List<SliderSetEntry>)

    internal fun runBuild(batch: Boolean) {
        val project = projectPath
        val output = outputPath
        val outfit = selectedOutfitEntry()

        if (project.isNullOrBlank()) { toast("Select the BodySlide project folder first"); return }
        if (output.isNullOrBlank()) { toast("Select a mod output folder first"); return }
        if (!batch && outfit == null) { toast("Select an outfit/slider set first"); return }

        if (busy) return
        saveModPrefs()

        val targets = if (batch) filteredSets else listOfNotNull(outfit)
        if (targets.isEmpty()) { toast("Nothing to build"); return }

        val presetName = selectedPresetEntry()?.name
        if (presetName == null) {
            showConfirm(
                title = context.getString(R.string.label_preset),
                body = "No preset selected. The build will use each set's default values. Continue?",
                confirmLabel = context.getString(R.string.btn_continue),
                onConfirm = { prepareBuild(targets) }
            )
        } else {
            prepareBuild(targets)
        }
    }

    private fun prepareBuild(targets: List<SliderSetEntry>) {
        statusText = context.getString(R.string.status_building)
        log(if (targets.size > 1) "Batch build requested (${targets.size} sets)" else "Build requested: ${targets.first().name}")
        updateBusy(true)
        showProgress(0, targets.size, context.getString(R.string.progress_preparing))

        scope.launch {
            try {
                // Parsing every target is I/O + XML work; keep it off the UI
                // thread or a 400+ set batch trips the input-dispatch ANR.
                val conflicts = withContext(Dispatchers.IO) { findConflicts(targets) }
                updateBusy(false)
                if (conflicts.isEmpty()) {
                    log(context.getString(R.string.conflict_summary_free, targets.size))
                    startBuild(targets, emptyMap())
                } else {
                    statusText = context.getString(R.string.status_ready)
                    log(context.getString(R.string.conflict_summary, conflicts.size, targets.size - countLosers(conflicts)))
                    val preview = conflicts.take(20).joinToString("; ") { g ->
                        "${g.outputKey} <- ${g.members.joinToString("/") { it.name }}"
                    } + if (conflicts.size > 20) "; … (${conflicts.size} total)" else ""
                    log("Output conflicts: $preview")
                    showConflictDialog(conflicts) { choices -> startBuild(targets, choices) }
                }
            } catch (t: Throwable) {
                updateBusy(false)
                statusText = context.getString(R.string.status_failed)
                log("Conflict check FAILED: ${t.message}")
                toast("Conflict check failed: ${t.message}")
            }
        }
    }

    private fun startBuild(targets: List<SliderSetEntry>, choices: Map<String, String>) {
        val project = projectPath!!
        val output = outputPath!!
        val zipWanted = packageZip
        val dataRoot = dataRootFor(project)
        val presetEntry = selectedPresetEntry()

        updateBusy(true)
        showProgress(0, targets.size, context.getString(R.string.progress_preparing))

        scope.launch {
            try {
                // Resolving conflicts means parsing every target's slider set.
                // Doing that on the UI thread blocked input for long enough to
                // ANR on 400+ set batches.
                val resolved = withContext(Dispatchers.IO) { applyConflictChoices(targets, choices) }
                if (resolved.isEmpty()) {
                    toast("Nothing to build after conflict resolution")
                    return@launch
                }

                val buildModName = modName.trim().ifBlank { resolved.first().name }
                val preview = if (resolved.size <= 20) {
                    resolved.joinToString(", ") { it.name }
                } else {
                    resolved.take(20).joinToString(", ") { it.name } + ", … (${resolved.size} total)"
                }

                log("Data root (ShapeData): $dataRoot")
                log("Mod output: $output")
                log("Mod name: $buildModName  |  Package as zip: $zipWanted")
                log("Preset: ${presetEntry?.name ?: "(none — using set defaults)"}")
                log("Building ${resolved.size} set(s): $preview")

                showProgress(0, resolved.size, context.getString(R.string.progress_preparing))

                val summary = withContext(Dispatchers.IO) {
                    // Parse the selected preset here, on the build thread, so the
                    // values used for every target are guaranteed to be loaded.
                    val preset = presetEntry?.let { BodySlideParser.parsePreset(it.file, it.name) }
                    buildAndPackage(
                        targets = resolved,
                        dataRoot = dataRoot,
                        outputDir = output,
                        modName = buildModName,
                        packageZip = zipWanted,
                        preset = preset,
                        presetName = presetEntry?.name,
                        onProgress = { done, total, name -> Handler(Looper.getMainLooper()).post { showProgress(done, total, name) } }
                    )
                }
                statusText = context.getString(R.string.status_done)
                log("RESULT:\n$summary")
                toast("Build complete")
            } catch (t: Throwable) {
                statusText = context.getString(R.string.status_failed)
                log("Build FAILED: ${t.message}")
                toast("Build failed: ${t.message}")
            } finally {
                updateBusy(false)
                logExpanded = true
                refreshSummary()
            }
        }
    }

    private fun countLosers(conflicts: List<ConflictGroup>): Int =
        conflicts.sumOf { it.members.size - 1 }

    /** Sets that write the same output file are grouped so the user can pick a winner. */
    private fun findConflicts(targets: List<SliderSetEntry>): List<ConflictGroup> {
        val byKey = linkedMapOf<String, MutableList<SliderSetEntry>>()
        for (t in targets) {
            val key = outputKeyFor(t) ?: continue
            byKey.getOrPut(key) { mutableListOf() } += t
        }
        return byKey.entries
            .filter { it.value.size > 1 }
            .map { ConflictGroup(it.key, it.value) }
    }

    private fun applyConflictChoices(targets: List<SliderSetEntry>, choices: Map<String, String>): List<SliderSetEntry> {
        val byKey = linkedMapOf<String, MutableList<SliderSetEntry>>()
        for (t in targets) {
            val key = outputKeyFor(t) ?: t.name
            byKey.getOrPut(key) { mutableListOf() } += t
        }
        val result = mutableListOf<SliderSetEntry>()
        for ((key, members) in byKey) {
            if (members.size == 1) {
                result += members[0]
            } else {
                val chosen = choices[key]
                result += members.firstOrNull { it.name == chosen } ?: members[0]
            }
        }
        return result
    }

    private fun outputKeyFor(entry: SliderSetEntry): String? = cachedSet(entry).outputKey

    private fun showConfirm(
        title: String,
        body: String,
        confirmLabel: String,
        onConfirm: () -> Unit
    ) {
        confirmDialog = ConfirmDialogUi(
            title = title,
            body = body,
            confirmLabel = confirmLabel,
            dismissLabel = context.getString(R.string.dialog_cancel)
        )
        pendingConfirm = onConfirm
    }

    private fun showConflictDialog(
        conflicts: List<ConflictGroup>,
        onResolved: (Map<String, String>) -> Unit
    ) {
        conflictResolver = onResolved
        conflictGroups = conflicts.map { group ->
            ConflictGroupUi(
                outputKey = group.outputKey,
                members = group.members.map { it.name }
            )
        }
    }

    internal fun resolveConflicts(choices: Map<String, String>) {
        val resolver = conflictResolver
        clearConflict()
        resolver?.invoke(choices)
    }

    internal fun clearConflict() {
        conflictGroups = null
        conflictResolver = null
    }

    // -----------------------------------------------------------------------
    // Diagnostics, pre-build conflict report, and Outfit Studio-lite
    // -----------------------------------------------------------------------

    internal fun runDiagnostics() {
        val root = projectPath?.let(::File)
        if (root == null || !root.isDirectory) {
            toast(context.getString(R.string.diag_no_project))
            return
        }
        val setsSnapshot = sliderSets
        val presetsSnapshot = presets
        val groupsSnapshot = groups
        val membersSnapshot = groupMembers
        val generation = ++diagnosticsGeneration
        diagnosticsBusy = true
        scope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    BodyDiagnosticsAnalyzer.analyze(
                        projectRoot = root,
                        sets = setsSnapshot,
                        presets = presetsSnapshot,
                        groups = groupsSnapshot,
                        groupMembers = membersSnapshot,
                        metadataProvider = { entry -> resolveSetMetadata(entry) },
                        presetValueCountProvider = { preset ->
                            BodyDiagnosticsParser.parsePresetValueCount(preset.file, preset.name)
                        }
                    )
                }
                if (generation != diagnosticsGeneration) return@launch
                diagnosticsUi = buildDiagnosticsUi(report)
                log(
                    context.getString(
                        R.string.diagnostics_log_summary,
                        report.errorCount,
                        report.warningCount,
                        report.conflicts.size
                    )
                )
            } catch (t: Throwable) {
                if (generation == diagnosticsGeneration) {
                    log("Diagnostics FAILED: ${t.message}")
                }
            } finally {
                if (generation == diagnosticsGeneration) diagnosticsBusy = false
            }
        }
    }

    internal fun refreshDiagnostics() = runDiagnostics()

    internal fun openDiagnosticsDialog() {
        if (diagnosticsUi == null && !diagnosticsBusy && projectPath != null) runDiagnostics()
        showDiagnosticsDialog = true
    }

    internal fun dismissDiagnosticsDialog() {
        showDiagnosticsDialog = false
    }

    internal fun openConflictReport() {
        if (diagnosticsUi == null && !diagnosticsBusy && projectPath != null) runDiagnostics()
        showConflictReportDialog = true
    }

    internal fun dismissConflictReport() {
        showConflictReportDialog = false
    }

    private fun buildDiagnosticsUi(report: BodyDiagnosticsReport): BodyDiagnosticsUi {
        val issueRows = report.issues.map { issue ->
            val title: String
            val detail: String
            when (issue.kind) {
                DiagnosticKind.MISSING_SHAPE_DATA -> {
                    title = context.getString(R.string.diag_issue_missing_shapedata_title)
                    detail = context.getString(
                        R.string.diag_issue_missing_shapedata_detail,
                        issue.filePath.orEmpty()
                    )
                }
                DiagnosticKind.EMPTY_SLIDER_SET -> {
                    title = context.getString(R.string.diag_issue_empty_set_title, issue.setName.orEmpty())
                    detail = context.getString(
                        R.string.diag_issue_empty_set_detail,
                        issue.filePath.orEmpty()
                    )
                }
                DiagnosticKind.ZERO_PARSED_SLIDERS -> {
                    title = context.getString(R.string.diag_issue_zero_parsed_title, issue.setName.orEmpty())
                    detail = context.getString(
                        R.string.diag_issue_zero_parsed_detail,
                        issue.count,
                        issue.filePath.orEmpty()
                    )
                }
                DiagnosticKind.PARSE_FAILED -> {
                    title = context.getString(R.string.diag_issue_parse_failed_title, issue.setName.orEmpty())
                    detail = context.getString(
                        R.string.diag_issue_parse_failed_detail,
                        issue.detail.ifBlank { issue.filePath.orEmpty() }
                    )
                }
                DiagnosticKind.DUPLICATE_OUTPUT -> {
                    title = context.getString(
                        R.string.diag_issue_duplicate_title,
                        issue.outputKey.orEmpty()
                    )
                    detail = context.getString(
                        R.string.diag_issue_duplicate_detail,
                        issue.sets.joinToString(", ")
                    )
                }
                DiagnosticKind.MISSING_GROUP_MEMBER -> {
                    title = context.getString(
                        R.string.diag_issue_missing_member_title,
                        issue.setName.orEmpty()
                    )
                    detail = context.getString(
                        R.string.diag_issue_missing_member_detail,
                        issue.sets.joinToString(", ")
                    )
                }
                DiagnosticKind.EMPTY_GROUP -> {
                    title = context.getString(R.string.diag_issue_empty_group_title, issue.setName.orEmpty())
                    detail = ""
                }
                DiagnosticKind.ZAP_DEFAULTS -> {
                    title = context.getString(
                        R.string.diag_issue_zap_title,
                        issue.setName.orEmpty(),
                        issue.count
                    )
                    detail = context.getString(
                        R.string.diag_issue_zap_detail,
                        issue.secondaryCount,
                        issue.count
                    )
                }
                DiagnosticKind.PRESET_EMPTY -> {
                    title = context.getString(R.string.diag_issue_preset_empty_title, issue.setName.orEmpty())
                    detail = context.getString(
                        R.string.diag_issue_preset_empty_detail,
                        issue.filePath.orEmpty()
                    )
                }
                DiagnosticKind.PRESET_PARSE_FAILED -> {
                    title = context.getString(R.string.diag_issue_preset_parse_title, issue.setName.orEmpty())
                    detail = context.getString(
                        R.string.diag_issue_preset_parse_detail,
                        issue.filePath.orEmpty()
                    )
                }
            }
            DiagnosticIssueUi(title = title, detail = detail, severity = issue.severity)
        }
        val conflicts = report.conflicts.map { conflict ->
            ConflictGroupUi(
                outputKey = conflict.outputKey,
                members = conflict.members.map { it.name }
            )
        }
        return BodyDiagnosticsUi(
            summary = context.getString(
                R.string.diagnostics_summary,
                report.errorCount,
                report.warningCount,
                report.infoCount
            ),
            examinedSets = report.examinedSets,
            examinedPresets = report.examinedPresets,
            examinedGroups = report.examinedGroups,
            parsedSets = report.setSummaries.count { it.ok && it.sliderCount > 0 },
            zapSliders = report.zapSummary.zapSliders,
            zapDefaulted = report.zapSummary.zapDefaulted,
            conflictsCount = report.conflicts.size,
            shapeDataPresent = report.shapeDataPresent,
            shapeDataPath = report.shapeDataDirectory,
            issues = issueRows,
            conflicts = conflicts
        )
    }

    private fun buildOutfitSummaryUi(summary: OutfitSetSummary): OutfitSetSummaryUi =
        OutfitSetSummaryUi(
            name = summary.name,
            source = context.getString(
                if (summary.source == "native") R.string.diag_source_native
                else R.string.diag_source_kotlin
            ),
            sliderCount = summary.sliderCount,
            hiddenSliderCount = summary.hiddenSliderCount,
            zapSliderCount = summary.zapSliderCount,
            zapDefaultedCount = summary.zapDefaultedCount,
            shapeCount = summary.shapeCount,
            shapeNames = summary.shapeNames,
            outputKey = summary.outputKey,
            ok = summary.ok,
            error = summary.error
        )

    private fun buildInspectionUi(inspection: MeshInspection): MeshInspectionUi {
        val shapes = inspection.shapes.map { shape ->
            val details = listOfNotNull(
                shape.vertices?.let { context.getString(R.string.mesh_vertices, it) },
                shape.triangles?.let { context.getString(R.string.mesh_triangles, it) }
            ).joinToString(" · ")
            InspectedShapeUi(name = shape.name, detail = details)
        }
        return MeshInspectionUi(
            ok = inspection.ok,
            path = inspection.path,
            sizeText = OutfitInspector.formatSize(inspection.sizeBytes),
            source = context.getString(
                if (inspection.source == "native") R.string.mesh_source_native
                else R.string.mesh_source_kotlin
            ),
            error = inspection.error,
            shapeCount = inspection.shapeCount,
            shapes = shapes,
            bones = inspection.bones,
            meshes = inspection.meshes
        )
    }

    internal fun refreshMeshFiles() {
        val out = outputPath
        val generation = ++meshGeneration
        meshInspectionGeneration++
        meshInspectionBusy = false
        meshInspectionUi = null
        if (out.isNullOrBlank()) {
            meshFiles = emptyList()
            selectedMeshIndex = 0
            meshFilesBusy = false
            return
        }
        meshFilesBusy = true
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                OutfitInspector.listOutputNifs(File(out))
            }
            if (generation != meshGeneration) return@launch
            meshFiles = files
            meshFilesBusy = false
            selectedMeshIndex = 0
        }
    }

    internal fun setMeshIndex(index: Int) {
        selectedMeshIndex = index.coerceAtLeast(0)
        meshInspectionGeneration++
        meshInspectionBusy = false
        meshInspectionUi = null
    }

    internal fun inspectSelectedMesh() {
        val entry = meshFiles.getOrNull(selectedMeshIndex)
        if (entry == null) {
            toast(context.getString(R.string.mesh_none_selected))
            return
        }
        if (meshInspectionBusy) return
        val generation = ++meshInspectionGeneration
        meshInspectionBusy = true
        meshInspectionUi = null
        scope.launch {
            val inspection = withContext(Dispatchers.IO) {
                val file = File(entry.absolutePath)
                val raw = runCatching {
                    NativeBridge.inspectNif(entry.absolutePath)
                }.getOrNull()
                val parsed = raw?.let { NativeBodyParsers.parseMeshInspection(it, file) }
                if (parsed != null && parsed.ok) {
                    parsed
                } else {
                    val error = parsed?.error
                        ?: if (raw == null) "Native inspect unavailable" else "Could not read inspect response"
                    OutfitInspector.fallbackInspection(
                        file = file,
                        error = error,
                        source = parsed?.source ?: "kotlin"
                    )
                }
            }
            if (generation != meshInspectionGeneration) return@launch
            meshInspectionBusy = false
            meshInspectionUi = buildInspectionUi(inspection)
            log(
                "Mesh inspection: ${entry.relativePath} -> " +
                    if (inspection.ok) "${inspection.shapeCount} shape(s)"
                    else inspection.error.orEmpty()
            )
        }
    }

    // -----------------------------------------------------------------------
    // Packaging
    // -----------------------------------------------------------------------

    private fun dataRootFor(project: String): String {
        val root = File(project)
        val shapeData = ProjectScanner.shapeDataDir(root)
        return (shapeData ?: root).absolutePath
    }

    private fun buildAndPackage(
        targets: List<SliderSetEntry>,
        dataRoot: String,
        outputDir: String,
        modName: String,
        packageZip: Boolean,
        preset: PresetValues?,
        presetName: String?,
        onProgress: (done: Int, total: Int, name: String) -> Unit
    ): String {
        val staging = File(context.cacheDir, "bs-staging")
        staging.deleteRecursively()
        staging.mkdirs()

        val report = StringBuilder()
        report.appendLine(
            "Preset: " + (presetName ?: "(none)") +
                if (preset == null) "" else " (${preset.big.size} big / ${preset.small.size} small values)"
        )
        if (presetName != null && preset == null) {
            report.appendLine("WARNING: preset '$presetName' could not be parsed; using set defaults.")
        }

        var builtSets = 0
        var failedSets = 0
        var fileCount = 0
        var aborted: String? = null
        val total = targets.size
        // Per-shape native logs are useful for one-off builds but turn a 400-set
        // batch into thousands of lines; only warnings survive at that size.
        val verbose = total <= 10

        val finalZip = if (packageZip) File(outputDir, "${sanitizeFileName(modName)}.zip") else null
        // Write to .part and rename at the end: a process kill mid-batch must
        // not truncate a previously good mod zip.
        val partZip = finalZip?.let { File(it.absolutePath + ".part") }
        partZip?.parentFile?.mkdirs()
        val outRoot = File(outputDir)
        val zos = partZip?.let { ZipOutputStream(BufferedOutputStream(FileOutputStream(it))) }
        val writtenDirs = HashSet<String>()

        try {
            for ((index, entry) in targets.withIndex()) {
                buildContext = "set ${index + 1}/$total: ${entry.name}"
                if (index % 20 == 0) saveBuildProgress("set ${index + 1}/$total: ${entry.name}")
                if (index % 4 == 0 || index == total - 1) {
                    onProgress(index + 1, total, entry.name)
                }
                val setStaging = File(staging, "set$index")
                setStaging.mkdirs()
                try {
                    val values = buildValuesFor(entry, preset)
                    val resultJson = NativeBridge.buildOutfit(
                        dataRoot = dataRoot,
                        ospPath = entry.file.absolutePath,
                        setName = entry.name,
                        outputDir = setStaging.absolutePath,
                        genWeights = true,
                        sliderNames = values.first,
                        bigValues = values.second,
                        smallValues = values.third
                    )
                    val obj = runCatching { JSONObject(resultJson) }.getOrNull()
                    if (obj == null || !obj.optBoolean("ok")) {
                        failedSets++
                        val err = obj?.optString("error")?.takeIf { it.isNotBlank() } ?: "unknown error"
                        report.appendLine("• ${entry.name}: FAILED ($err)")
                        continue
                    }

                    var count = 0
                    val files = obj.optJSONArray("files")
                    if (files != null) {
                        for (i in 0 until files.length()) {
                            val f = files.getJSONObject(i)
                            val gamePath = f.optString("gamePath").replace('\\', '/').trimStart('/')
                            val src = File(f.optString("stagingPath"))
                            if (!src.isFile || gamePath.isEmpty()) continue

                            if (zos != null) {
                                addZipDirs(zos, writtenDirs, gamePath)
                                zos.putNextEntry(ZipEntry(gamePath))
                                src.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            } else {
                                val dest = File(outRoot, gamePath)
                                dest.parentFile?.mkdirs()
                                src.copyTo(dest, overwrite = true)
                            }
                            count++
                            fileCount++
                        }
                    }

                    builtSets++
                    report.appendLine("• ${entry.name}: $count NIF(s)")
                    obj.optJSONArray("log")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val line = arr.optString(i)
                            if (verbose || line.startsWith("Warning:") || line.startsWith("Failed")) {
                                report.appendLine("  ${entry.name}: $line")
                            }
                        }
                    }
                } catch (t: Throwable) {
                    // One bad set must not throw away the whole batch: keep the
                    // meshes already written and report the failure.
                    failedSets++
                    val detail = t.message?.let { ": $it" } ?: ""
                    report.appendLine("• ${entry.name}: FAILED (${t::class.java.simpleName}$detail)")
                    if (t is OutOfMemoryError) aborted = "out of memory"
                } finally {
                    // Free this set's meshes right away; a 400+ set batch would
                    // otherwise fill the cache partition before packaging starts.
                    setStaging.deleteRecursively()
                }
                if (aborted != null) break
            }
        } catch (t: Throwable) {
            if (fileCount == 0) partZip?.delete()
            throw t
        } finally {
            buildContext = ""
            if (zos != null) runCatching { zos.close() }
            staging.deleteRecursively()
        }

        if (fileCount == 0) {
            partZip?.delete()
            report.appendLine()
            report.appendLine("No meshes were produced. Check that ShapeData and the set's morph data exist.")
            if (aborted != null) report.appendLine("ABORTED: $aborted.")
            clearBuildProgress()
            return report.toString()
        }

        if (partZip != null && finalZip != null) {
            finalZip.delete()
            if (!partZip.renameTo(finalZip)) {
                report.appendLine("Could not move ${partZip.name} to ${finalZip.name}; the finished zip is at ${partZip.absolutePath}")
            }
        }

        report.appendLine()
        if (finalZip != null) {
            report.appendLine(context.getString(R.string.mod_zip_created, finalZip.absolutePath))
            report.appendLine("($fileCount files from $builtSets set(s)${if (failedSets > 0) ", $failedSets failed" else ""})")
        } else {
            report.appendLine(context.getString(R.string.mod_files_written, fileCount, outRoot.absolutePath))
        }
        if (aborted != null) {
            report.appendLine("ABORTED: $aborted after $builtSets set(s); the output contains every completed mesh.")
        }
        clearBuildProgress()
        return report.toString()
    }

    /** Adds missing parent directory entries before a file entry. */
    private fun addZipDirs(zos: ZipOutputStream, written: MutableSet<String>, entryName: String) {
        var idx = entryName.indexOf('/')
        while (idx > 0) {
            val dir = entryName.substring(0, idx + 1)
            if (written.add(dir)) {
                zos.putNextEntry(ZipEntry(dir))
                zos.closeEntry()
            }
            idx = entryName.indexOf('/', idx + 1)
        }
    }

    /**
     * Slider definitions for a set.
     *
     * The native parser is authoritative: it is the same parser the build uses,
     * so the names sent back in the value arrays always match the sliders the
     * build looks up. The Kotlin XML parser is only a fallback for the case
     * where the native core could not read the file.
     *
     * Results are cached per set: a batch build asks for the same set's
     * definitions when resolving conflicts and again when building.
     */
    private fun parseDefs(entry: SliderSetEntry): List<SliderDef> = cachedSet(entry).defs

    private fun metadataKey(entry: SliderSetEntry): String =
        entry.file.absolutePath + "|" + entry.name

    /**
     * Parses set metadata with the native parser when available, falling back to
     * the pure Kotlin XML reader. Cached so diagnostics and conflict reports do
     * not re-read the same set.
     */
    private fun resolveSetMetadata(entry: SliderSetEntry): SetMetadata {
        val key = metadataKey(entry)
        metadataCache[key]?.let { return it }
        val nativeText = runCatching {
            NativeBridge.parseSliderSet(entry.file.absolutePath, entry.name)
        }.getOrNull()
        val native = nativeText?.let { NativeBodyParsers.parseSetMetadata(it, entry) }
        val meta = native ?: BodyDiagnosticsParser.parseSliderSet(entry.file, entry.name)
        if (metadataCache.size > 1500) metadataCache.clear()
        metadataCache[key] = meta
        return meta
    }

    private fun cachedSet(entry: SliderSetEntry): SetCacheEntry {
        val key = metadataKey(entry)
        setCache[key]?.let { return it }

        val jsonText = runCatching {
            NativeBridge.parseSliderSet(entry.file.absolutePath, entry.name)
        }.getOrNull()
        val json = jsonText?.let { runCatching { JSONObject(it) }.getOrNull() }
        val parsed = json?.optBoolean("ok") == true

        val defs = when {
            parsed -> defsFromJson(json!!)
            else -> emptyList()
        }.ifEmpty {
            BodySlideParser.parseSlidersForSet(entry.file, entry.name)
        }

        val nativeMeta = if (parsed) {
            NativeBodyParsers.parseSetMetadata(jsonText!!, entry)
        } else {
            null
        }
        val fallbackMeta = nativeMeta ?: BodyDiagnosticsParser.parseSliderSet(entry.file, entry.name)
        if (metadataCache[key] == null) metadataCache[key] = fallbackMeta

        val outputKey = if (parsed) {
            outputKeyFromJson(json!!, entry)
        } else {
            BodyConflicts.outputKeyFor(fallbackMeta)
        }

        val cached = SetCacheEntry(outputKey, defs)
        if (setCache.size > 1500) setCache.clear()
        setCache[key] = cached
        return cached
    }

    private fun defsFromJson(root: JSONObject): List<SliderDef> {
        val arr = root.optJSONArray("sliders") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name")
            if (name.isBlank()) return@mapNotNull null
            SliderDef(
                name = name,
                invert = o.optBoolean("invert"),
                zap = o.optBoolean("zap"),
                hidden = o.optBoolean("hidden"),
                clamp = o.optBoolean("clamp"),
                uv = o.optBoolean("uv"),
                defaultBig = o.optDouble("defaultBig", 0.0).toInt(),
                defaultSmall = o.optDouble("defaultSmall", 0.0).toInt()
            )
        }
    }

    private fun outputKeyFromJson(json: JSONObject, entry: SliderSetEntry): String? {
        val outPath = json.optString("outputPath").trim('/', '\\')
        val outFile = json.optString("outputFile").ifBlank { entry.name }
        val genWeights = json.optBoolean("genWeights", false)
        val full = if (outPath.isEmpty()) outFile else "$outPath/$outFile"
        return full.lowercase(Locale.ROOT) + if (genWeights) "|gw" else ""
    }

    /** Build values for a set: its definitions plus the given preset, no manual edits. */
    private fun buildValuesFor(
        entry: SliderSetEntry,
        preset: PresetValues?
    ): Triple<Array<String>, FloatArray, FloatArray> {
        val selected = selectedOutfitEntry()
        val defs = if (selected != null && selected.file == entry.file && selected.name == entry.name && currentDefs.isNotEmpty()) {
            currentDefs
        } else {
            parseDefs(entry)
        }
        return composeValues(defs, preset)
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return cleaned.ifBlank { "BodySlide Build" }
    }

    // -----------------------------------------------------------------------
    // Progress / busy
    // -----------------------------------------------------------------------

    private fun showProgress(done: Int, total: Int, name: String) {
        progressText = context.getString(R.string.progress_text, done.coerceAtMost(total), total, name)
    }

    private fun hideProgress() {
        progressText = ""
    }

    private fun updateBusy(value: Boolean) {
        busy = value
        if (!value) hideProgress()
    }

    // -----------------------------------------------------------------------
    // Logs / utils
    // -----------------------------------------------------------------------

    internal fun showLogsDialog() {
        logExpanded = true
        logDialogText = sessionLog.toString().ifBlank { context.getString(R.string.logs_empty) }
    }

    /**
     * Persists the last uncaught exception plus the build step that was running,
     * so a native/Java crash in a long batch leaves something to inspect after
     * the process dies.
     */
    private fun saveBuildProgress(text: String) {
        runCatching { File(context.filesDir, PROGRESS_FILE).writeText(text) }
    }

    private fun clearBuildProgress() {
        runCatching { File(context.filesDir, PROGRESS_FILE).delete() }
    }

    private fun installCrashLogger() {
        val fallback = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter()
                error.printStackTrace(PrintWriter(trace))
                val rt = Runtime.getRuntime()
                val heap = "heap ${(rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)}" +
                    "/${rt.maxMemory() / (1024 * 1024)} MB"
                File(context.filesDir, CRASH_FILE).writeText(
                    buildString {
                        appendLine("${Date()}  thread=${thread.name}  $heap")
                        if (buildContext.isNotBlank()) appendLine("last build step: $buildContext")
                        appendLine(trace.toString())
                    }
                )
            }
            fallback?.uncaughtException(thread, error)
        }
    }

    private fun log(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        sessionLog.appendLine("[$ts] $message")
        // Keep the in-memory log bounded: a long 400+ set batch can otherwise
        // copy megabytes into Compose state on every line.
        if (sessionLog.length > LOG_MAX_CHARS) {
            sessionLog.delete(0, sessionLog.length - LOG_KEEP_CHARS)
        }
        logText = sessionLog.toString()
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val CRASH_FILE = "crash-last.txt"
        private const val PROGRESS_FILE = "build-progress.txt"
        private const val LOG_MAX_CHARS = 200_000
        private const val LOG_KEEP_CHARS = 150_000
        private const val PREFS = "bodyslide_android"
        private const val PREF_GAME_ID = "game_id"
        private const val PREF_PROJECT_PATH = "project_path"
        private const val PREF_GAME_DATA_PATH = "game_data_path"
        private const val PREF_OUTPUT_PATH = "output_path"
        private const val PREF_PROJECT_AUTO = "project_auto"
        private const val PREF_MOD_NAME = "mod_name"
        private const val PREF_PACKAGE_ZIP = "package_zip"
        private const val OUTPUT_KEY_VIEW = 1
        private const val WINNER_VIEW = 2
    }

    internal fun pickProject() = pickDirectory(PickTarget.PROJECT)
    internal fun pickGameData() = pickDirectory(PickTarget.GAME_DATA)
    internal fun pickOutput() = pickDirectory(PickTarget.OUTPUT)

    internal fun selectGameByIndex(index: Int) {
        BodyGameCatalog.all.getOrNull(index)?.let(::selectGame)
    }

    internal fun setGroupIndex(index: Int) {
        selectedGroup = index
        populateOutfitList()
    }

    internal fun setOutfitIndex(index: Int) {
        selectedOutfit = index
        loadSelectedSet()
    }

    internal fun setPresetIndex(index: Int) {
        selectedPreset = index
        loadSelectedPreset()
    }

    internal fun updateModName(name: String) { modName = name }
    internal fun updatePackageZip(value: Boolean) { packageZip = value }
    internal fun toggleLog() { logExpanded = !logExpanded }
    internal fun dismissLogDialog() { logDialogText = null }

    internal fun confirmPendingDialog() {
        val action = pendingConfirm
        confirmDialog = null
        pendingConfirm = null
        action?.invoke()
    }

    internal fun dismissPendingDialog() {
        confirmDialog = null
        pendingConfirm = null
    }

    internal fun gameRoot(): String? = gameRootOf(gameDataPath)
    internal fun currentPathPromptTitle(): String? = pathPromptTarget?.let(::pathPromptTitle)
    internal fun dismissPathPrompt() { pathPromptTarget = null }
}
