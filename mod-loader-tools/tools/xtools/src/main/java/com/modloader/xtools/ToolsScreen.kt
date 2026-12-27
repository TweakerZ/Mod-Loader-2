package com.modloader.xtools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.modloader.xtools.core.AnimationMod
import com.modloader.xtools.core.AnimationTool
import com.modloader.xtools.core.AnimationToolKind
import com.modloader.xtools.core.AppSettings
import com.modloader.xtools.core.DependencyCheck
import com.modloader.xtools.core.DependencyChecker
import com.modloader.xtools.core.DependencyInput
import com.modloader.xtools.core.DependencyPurpose
import com.modloader.xtools.core.DependencyStatus
import com.modloader.xtools.core.DiagnosticReport
import com.modloader.xtools.core.DiagnosticStage
import com.modloader.xtools.core.Diagnostics
import com.modloader.xtools.core.EngineInstaller
import com.modloader.xtools.core.MergePlan
import com.modloader.xtools.core.MergeResult
import com.modloader.xtools.core.MergeSource
import com.modloader.xtools.core.ModRoots
import com.modloader.xtools.core.NemesisStage
import com.modloader.xtools.core.OutputMerger
import com.modloader.xtools.core.PendingStage
import com.modloader.xtools.core.PrefixCompact
import com.modloader.xtools.core.ToolLocator
import com.modloader.xtools.core.ToolSettings
import com.skyrimsuite.ui.SuiteAlertDialog
import com.skyrimsuite.ui.SuiteBarAction
import com.skyrimsuite.ui.SuiteCard
import com.skyrimsuite.ui.SuiteCheckRow
import com.skyrimsuite.ui.SuiteChip
import com.skyrimsuite.ui.SuiteChipTone
import com.skyrimsuite.ui.SuiteDangerButton
import com.skyrimsuite.ui.SuiteDetailRow
import com.skyrimsuite.ui.SuiteDropdown
import com.skyrimsuite.ui.SuiteLogDialog
import com.skyrimsuite.ui.SuitePathRow
import com.skyrimsuite.ui.SuitePermissionNotice
import com.skyrimsuite.ui.SuiteScreen
import com.skyrimsuite.ui.SuiteSecondaryButton
import com.skyrimsuite.ui.SuiteSectionHeader
import com.skyrimsuite.ui.SuiteSettingsSheet
import com.skyrimsuite.ui.SuiteStatusChip
import com.skyrimsuite.ui.SuiteToggleRow
import com.skyrimsuite.ui.rememberAppVersionName
import com.winlator.container.Container
import com.winlator.core.FileUtils
import com.winlator.core.WineUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val GAME_NAME = "Skyrim Legendary Edition"

/** Everything one detection pass reads on a worker thread. */
private data class Detection(
    val gameRoot: File?,
    val tools: List<AnimationTool>,
    val animationMods: List<AnimationMod>,
    val modFolders: Int,
    val mergeSources: List<MergeSource>,
    val emptyModFolders: List<File>,
    val outputFolder: File?,
    val profileKey: String,
    val profileName: String
)

@Composable
fun ToolsScreen(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val scope = rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }

    var gameRoot by remember { mutableStateOf<File?>(null) }
    var gameSource by remember { mutableStateOf("") }
    var modLoaderDir by remember { mutableStateOf(ModRoots.defaultModLoader) }
    var tools by remember { mutableStateOf<List<AnimationTool>>(emptyList()) }
    var animationMods by remember { mutableStateOf<List<AnimationMod>>(emptyList()) }
    var selectedTool by remember { mutableStateOf<AnimationTool?>(null) }
    var busy by remember { mutableStateOf(false) }
    var installPercent by remember { mutableStateOf<Int?>(null) }
    var storageGranted by remember { mutableStateOf(hasStorageAccess(context)) }
    var settingsOpen by remember { mutableStateOf(false) }
    var logOpen by remember { mutableStateOf(false) }
    var engineReady by remember { mutableStateOf(EngineInstaller.isRootfsReady(context)) }
    var engineBytes by remember { mutableStateOf(0L) }
    var clearAfterRun by remember { mutableStateOf(AppSettings.clearEngineAfterRun(context)) }
    var deleteOpen by remember { mutableStateOf(false) }
    var detecting by remember { mutableStateOf(false) }
    var lastDetectAt by remember { mutableStateOf(0L) }

    var launchChecks by remember { mutableStateOf<List<DependencyCheck>>(emptyList()) }
    var mergeChecks by remember { mutableStateOf<List<DependencyCheck>>(emptyList()) }
    var latestDiagnostic by remember { mutableStateOf<DiagnosticReport?>(null) }
    var diagnosticOpen by remember { mutableStateOf(false) }
    var mergeSources by remember { mutableStateOf<List<MergeSource>>(emptyList()) }
    var emptyModFolders by remember { mutableStateOf<List<File>>(emptyList()) }
    var profileKey by remember { mutableStateOf("") }
    var profileName by remember { mutableStateOf("") }
    var outputFolderPath by remember { mutableStateOf<String?>(null) }
    val stageLock = remember { Any() }
    var selectedMergePaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mergePreview by remember { mutableStateOf<MergePlan?>(null) }
    var mergeResult by remember { mutableStateOf<MergeResult?>(null) }
    var mergeConfirmOpen by remember { mutableStateOf(false) }

    fun say(line: String) {
        log.add(line)
        if (log.size > 400) log.removeAt(0)
        appendToFile(context, line)
    }

    fun selectedMergeSourceFiles(): List<File> =
        mergeSources.filter { selectedMergePaths.contains(it.root.absolutePath) }.map { it.root }

    fun currentOutputDir(): File? =
        outputFolderPath?.let(::File)?.takeIf { it.isDirectory }
            ?: gameRoot?.let { File(it, "Data") }

    fun savedProfileKey(): String =
        profileKey.ifBlank {
            ModRoots.publishedGame()
                ?.let { it.profileId.ifBlank { it.gameId } }
                .orEmpty()
                .ifBlank { "default" }
        }

    fun currentDependencyInput(): DependencyInput = DependencyInput(
        gameRoot = gameRoot,
        dataDir = gameRoot?.let { File(it, "Data") },
        rootfsDir = EngineInstaller.rootfsDir(context),
        engineReady = engineReady,
        selectedExe = selectedTool?.exe,
        selectedToolName = selectedTool?.kind?.label,
        animationModCount = animationMods.size,
        outputSources = selectedMergeSourceFiles(),
        storageGranted = storageGranted,
        mergeTargetDir = currentOutputDir()
    )

    fun refreshChecks() {
        val input = currentDependencyInput()
        launchChecks = DependencyChecker.evaluate(input, DependencyPurpose.LAUNCH).checks
        mergeChecks = DependencyChecker.evaluate(input, DependencyPurpose.MERGE).checks
    }

    suspend fun reclaimPendingStage(reason: String) {
        if (AppSettings.pendingStage(context) == null) return
        val result = withContext(Dispatchers.IO) {
            synchronized(stageLock) {
                val pending = AppSettings.pendingStage(context) ?: return@synchronized null
                runCatching {
                    val moved = NemesisStage.reclaim(pending.engineDir, pending.outputDir)
                    AppSettings.setPendingStage(context, null)
                    moved
                }
            }
        }
        result?.onSuccess { moved ->
            if (moved) {
                say("Recovered Nemesis temp cache after $reason")
            }
        }?.onFailure { t ->
            say("Could not recover Nemesis temp cache: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    suspend fun captureFailure(
        stage: DiagnosticStage,
        cause: String,
        paths: List<String> = emptyList(),
        extraHints: List<String> = emptyList()
    ): DiagnosticReport {
        val recent = log.toList().takeLast(30)
        val report = withContext(Dispatchers.IO) {
            Diagnostics.create(
                stage = stage,
                cause = cause,
                paths = paths,
                hints = extraHints,
                crashLogTail = CrashLog.peek(context),
                guestLogTail = CrashLog.tail(File(context.filesDir, "rootfs/tmp/guest.log"), 40),
                recentLog = recent
            )
        }
        latestDiagnostic = report
        diagnosticOpen = true
        say("FAILED [${stage.label}]: ${report.cause}")
        return report
    }

    fun reportFailure(
        stage: DiagnosticStage,
        cause: String,
        paths: List<String> = emptyList(),
        extraHints: List<String> = emptyList()
    ) {
        scope.launch { captureFailure(stage, cause, paths, extraHints) }
    }

    suspend fun captureBlocked(checks: List<DependencyCheck>, paths: List<String>) {
        val blocked = checks.filter { it.status == DependencyStatus.BLOCK }
        if (blocked.isEmpty()) return
        val cause = blocked.joinToString("; ") { "${it.title}: ${it.detail}" }
        val hints = blocked.flatMap {
            listOfNotNull(it.hint, "Resolve '${it.title}' in the Diagnostics card before continuing")
        }
        captureFailure(DiagnosticStage.DEPENDENCY, cause, paths, hints)
    }

    fun detect() {
        if (detecting) return
        detecting = true
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    val root = ModRoots.gameRoot(context)
                    val published = ModRoots.publishedGame()
                    val publishedProfileKey = published?.profileId
                        ?.takeIf { it.isNotBlank() }
                        ?: published?.gameId?.takeIf { it.isNotBlank() }
                        ?: "default"
                    val publishedProfileName = published?.profileName
                        ?.takeIf { it.isNotBlank() }
                        ?: published?.profileId.orEmpty()
                    val mods = ModRoots.mods(context)
                    val scan = ToolLocator.scanAll(mods, root)
                    val data = root?.let { File(it, "Data") }
                    val outputOverride = AppSettings.outputFolder(context, publishedProfileKey)
                    val mergeTarget = outputOverride ?: data
                    val candidates = scan.animationMods.map { it.dir } +
                        ModRoots.overwriteFolders(context)
                    Detection(
                        gameRoot = root,
                        tools = scan.tools,
                        animationMods = scan.animationMods,
                        modFolders = mods.size,
                        mergeSources = OutputMerger.findSources(candidates, mergeTarget),
                        emptyModFolders = ModRoots.emptyModFolders(mods),
                        outputFolder = outputOverride,
                        profileKey = publishedProfileKey,
                        profileName = publishedProfileName
                    )
                }
                gameRoot = found.gameRoot
                tools = found.tools
                animationMods = found.animationMods
                mergeSources = found.mergeSources
                emptyModFolders = found.emptyModFolders
                val previousProfileKey = profileKey
                profileKey = found.profileKey
                profileName = found.profileName
                outputFolderPath = found.outputFolder?.absolutePath
                if (previousProfileKey != found.profileKey) {
                    mergePreview = null
                }
                selectedMergePaths = found.mergeSources.map { it.root.absolutePath }.toSet()
                val previous = selectedTool?.exe?.absolutePath
                selectedTool = found.tools.firstOrNull { it.exe.absolutePath == previous }
                    ?: found.tools.firstOrNull { it.kind == AnimationToolKind.NEMESIS }
                    ?: found.tools.firstOrNull()
                mergePreview = null
                modLoaderDir = ModRoots.modLoader(context)
                engineReady = EngineInstaller.isRootfsReady(context)
                gameSource = if (AppSettings.gameRoot(context) != null)
                    context.getString(R.string.xt_source_settings)
                else context.getString(R.string.xt_source_ml2)

                say(
                    if (found.tools.isEmpty()) {
                        "No animation tool executable found in ${found.modFolders} mod folders"
                    } else {
                        "Animation tools: " + found.tools.joinToString { "${it.kind.label} (${it.exe.name})" }
                    }
                )
                say(
                    if (found.animationMods.isEmpty()) {
                        "Animation mods: 0 found in ${found.modFolders} mod folders"
                    } else {
                        "Animation mods: ${found.animationMods.size} detected"
                    }
                )
                found.animationMods.take(12).forEach { mod ->
                    say("  ${mod.name}: ${mod.signals.joinToString(", ")}")
                }
                if (found.animationMods.size > 12) {
                    say("  ...and ${found.animationMods.size - 12} more")
                }
                if (found.mergeSources.isNotEmpty()) {
                    say("Animation output folders: " + found.mergeSources.joinToString { it.root.absolutePath })
                }
                found.gameRoot?.let { say("Game folder: ${it.absolutePath}") }
                val outputTarget = found.outputFolder ?: found.gameRoot?.let { File(it, "Data") }
                outputTarget?.let { say("Mod output folder: ${it.absolutePath}") }
                if (found.profileName.isNotBlank() || found.profileKey.isNotBlank()) {
                    say("MOD Loader 2 profile: ${found.profileName.ifBlank { found.profileKey }}")
                }
                refreshChecks()
            } catch (t: Throwable) {
                captureFailure(
                    DiagnosticStage.DETECT,
                    t.message ?: t.javaClass.simpleName,
                    listOfNotNull(gameRoot?.absolutePath, modLoaderDir.absolutePath)
                )
            } finally {
                lastDetectAt = System.currentTimeMillis()
                detecting = false
            }
        }
    }

    /** Installs the engine on first use and returns the container to launch. */
    suspend fun ensureEngine(): Container? {
        // A previous run may have asked for the engine to be removed.
        try {
            withContext(Dispatchers.IO) { EngineInstaller.applyPendingClear(activity) }
        } catch (t: Throwable) {
            captureFailure(
                DiagnosticStage.ENGINE_INSTALL,
                "Could not apply pending engine clear: ${t.message ?: t.javaClass.simpleName}",
                listOf(EngineInstaller.rootfsDir(context).absolutePath)
            )
            return null
        }

        if (!EngineInstaller.isRootfsReady(activity)) {
            // Unpacking and rewriting the tree takes minutes; do not let the
            // screen sleep and the activity be suspended under it.
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            try {
                say("Installing engine files, first run only")
                installPercent = 0
                EngineInstaller.installRootfs(activity) { percent ->
                    installPercent = percent
                }
                installPercent = null
                say("Engine files installed")
            } catch (t: Throwable) {
                installPercent = null
                captureFailure(
                    DiagnosticStage.ENGINE_INSTALL,
                    t.message ?: t.javaClass.simpleName,
                    listOf(EngineInstaller.rootfsDir(context).absolutePath)
                )
                return null
            } finally {
                installPercent = null
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        engineReady = EngineInstaller.isRootfsReady(activity)
        engineBytes = withContext(Dispatchers.IO) { EngineInstaller.rootfsSize(activity) }
        val container = try {
            EngineInstaller.ensureContainer(activity)
        } catch (t: Throwable) {
            captureFailure(
                DiagnosticStage.ENGINE_CONTAINER,
                t.message ?: t.javaClass.simpleName,
                listOf(EngineInstaller.winePrefixDir(context).absolutePath)
            )
            return null
        }
        if (container == null) {
            captureFailure(
                DiagnosticStage.ENGINE_CONTAINER,
                "Could not create the engine container",
                listOf(EngineInstaller.winePrefixDir(context).absolutePath)
            )
        }
        return container
    }

    fun runTool() {
        val tool = selectedTool
        val checkResult = DependencyChecker.evaluate(currentDependencyInput(), DependencyPurpose.LAUNCH)
        launchChecks = checkResult.checks
        if (!checkResult.canProceed) {
            val paths = listOfNotNull(
                tool?.exe?.absolutePath,
                currentOutputDir()?.absolutePath
            )
            scope.launch { captureBlocked(checkResult.checks, paths) }
            return
        }
        checkResult.warnings.forEach { say("Check warning: ${it.title}: ${it.detail}") }
        if (tool == null) return

        val exe = tool.exe
        scope.launch {
            busy = true
            try {
                val container = ensureEngine() ?: return@launch
                val engineDir = exe.parentFile
                if (engineDir == null) {
                    captureFailure(
                        DiagnosticStage.LAUNCH,
                        "Tool executable has no parent folder",
                        listOf(exe.absolutePath)
                    )
                    return@launch
                }

                reclaimPendingStage("the previous run")

                val isNemesis = tool.kind == AnimationToolKind.NEMESIS
                val dataDir = gameRoot?.let { File(it, "Data") }
                val outputDir = currentOutputDir()
                var launchArgs = ""

                if (isNemesis) {
                    if (dataDir == null || outputDir == null) {
                        captureFailure(
                            DiagnosticStage.LAUNCH,
                            "Game Data or Mod output folder is missing",
                            listOfNotNull(dataDir?.absolutePath, outputDir?.absolutePath)
                        )
                        return@launch
                    }
                    val sameDir = NemesisStage.sameDirectory(outputDir, dataDir)
                    val dataDos = NemesisStage.normalizeWindowsDirectory(
                        WineUtils.unixToDOSPath(dataDir.absolutePath, container)
                    )
                    if (dataDos == null) {
                        captureFailure(
                            DiagnosticStage.LAUNCH,
                            "Game Data folder is not on a Wine drive: ${dataDir.absolutePath}",
                            listOf(dataDir.absolutePath),
                            listOf("Check the Wine drives and the Game folder in Advanced settings")
                        )
                        return@launch
                    }

                    if (!sameDir) {
                        val outputDos = NemesisStage.normalizeWindowsDirectory(
                            WineUtils.unixToDOSPath(outputDir.absolutePath, container)
                        )
                        if (outputDos == null) {
                            captureFailure(
                                DiagnosticStage.LAUNCH,
                                "Mod output folder is not on a Wine drive: ${outputDir.absolutePath}",
                                listOf(outputDir.absolutePath, dataDir.absolutePath),
                                listOf("Choose a Mod output folder under internal storage in Advanced settings")
                            )
                            return@launch
                        }
                        val stageArg = NemesisStage.stageArgument(outputDir, dataDir, outputDos)
                        if (stageArg == null) {
                            captureFailure(
                                DiagnosticStage.LAUNCH,
                                "Could not build the Nemesis stage argument for ${outputDir.absolutePath}",
                                listOf(outputDir.absolutePath, dataDir.absolutePath)
                            )
                            return@launch
                        }
                        launchArgs = stageArg
                    }

                    try {
                        val movedTemp = withContext(Dispatchers.IO) {
                            // Nemesis keeps its window geometry in its own ini. The
                            // default 528x750 leaves most of the desktop empty, so size
                            // it to the screen, minus the title bar and the footer.
                            val (width, height) = EngineInstaller.SCREEN_SIZE.split("x").map { it.toInt() }
                            ToolSettings.fitWindow(engineDir, width, height - 60, dataDos)
                            if (sameDir) {
                                false
                            } else {
                                AppSettings.setPendingStage(context, PendingStage(engineDir, outputDir))
                                NemesisStage.prepare(engineDir, outputDir)
                            }
                        }
                        if (!sameDir && !movedTemp) {
                            say("No existing Nemesis temp cache to stage")
                        }
                        say("Mod output folder: ${outputDir.absolutePath}")
                        if (!sameDir) say("Nemesis stage: ${outputDir.absolutePath}")
                    } catch (t: Throwable) {
                        reclaimPendingStage("a failed setup")
                        captureFailure(
                            DiagnosticStage.LAUNCH,
                            "Could not prepare Nemesis output folder: ${t.message ?: t.javaClass.simpleName}",
                            listOf(engineDir.absolutePath, outputDir.absolutePath)
                        )
                        return@launch
                    }
                }

                say("Starting ${exe.name}")
                EngineInstaller.launchTool(context, container.id, exe, launchArgs)
            } catch (t: Throwable) {
                if (tool.kind == AnimationToolKind.NEMESIS) {
                    reclaimPendingStage("a failed launch")
                }
                captureFailure(
                    DiagnosticStage.LAUNCH,
                    t.message ?: t.javaClass.simpleName,
                    listOfNotNull(exe.absolutePath, currentOutputDir()?.absolutePath)
                )
            } finally {
                busy = false
            }
        }
    }

    fun openDesktop() {
        scope.launch {
            busy = true
            try {
                val container = ensureEngine() ?: return@launch
                say("Opening the desktop")
                EngineInstaller.launchDesktop(context, container.id)
            } catch (t: Throwable) {
                captureFailure(
                    DiagnosticStage.LAUNCH,
                    t.message ?: t.javaClass.simpleName,
                    listOfNotNull(gameRoot?.absolutePath)
                )
            } finally {
                busy = false
            }
        }
    }

    /** Deletes the unpacked engine, prefix and container, and reports the space back. */
    fun deleteEngine() {
        scope.launch {
            busy = true
            val before = engineBytes
            try {
                val attempt = withContext(Dispatchers.IO) {
                    runCatching { EngineInstaller.removeRootfs(activity) }
                }
                val ok = attempt.getOrDefault(false)
                engineReady = EngineInstaller.isRootfsReady(activity)
                engineBytes = withContext(Dispatchers.IO) { EngineInstaller.rootfsSize(activity) }
                say(
                    if (ok) "Engine files deleted, ${formatBytes(context, before)} freed"
                    else "Could not delete the engine files"
                )
                if (!ok) {
                    captureFailure(
                        DiagnosticStage.ENGINE_INSTALL,
                        attempt.exceptionOrNull()?.message ?: "Could not delete the engine files",
                        listOf(EngineInstaller.rootfsDir(context).absolutePath)
                    )
                }
            } finally {
                busy = false
            }
        }
    }

    /**
     * The picker returns a document tree uri. Shared storage has a plain path
     * behind it, which is what the engine and the mod folders need.
     */
    fun pickedFolder(uri: Uri?): File? {
        if (uri == null) return null
        val path = runCatching { FileUtils.getFilePathFromUri(uri) }.getOrNull()
        if (path.isNullOrEmpty()) {
            say("That folder is not on the internal storage")
            return null
        }
        val dir = File(path)
        if (!dir.isDirectory) {
            say("That folder cannot be opened")
            return null
        }
        return dir
    }

    val gamePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickedFolder(uri)?.let { dir ->
            AppSettings.setGameRoot(context, dir)
            say("Game folder set to ${dir.absolutePath}")
            detect()
        }
    }

    val modLoaderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickedFolder(uri)?.let { dir ->
            AppSettings.setModLoaderRoot(context, dir)
            say("MOD Loader 2 folder set to ${dir.absolutePath}")
            detect()
        }
    }

    val outputPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickedFolder(uri)?.let { dir ->
            val key = savedProfileKey()
            AppSettings.setOutputFolder(context, key, dir)
            outputFolderPath = dir.absolutePath
            mergePreview = null
            say("Mod output folder set to ${dir.absolutePath} for profile $key")
            detect()
        }
    }

    fun toggleMergeSource(source: MergeSource, checked: Boolean) {
        selectedMergePaths = if (checked) {
            selectedMergePaths + source.root.absolutePath
        } else {
            selectedMergePaths - source.root.absolutePath
        }
        mergePreview = null
    }

    fun previewMerge() {
        val checkResult = DependencyChecker.evaluate(currentDependencyInput(), DependencyPurpose.MERGE)
        mergeChecks = checkResult.checks
        val targetDir = currentOutputDir()
        val sources = selectedMergeSourceFiles()
        val paths = listOfNotNull(targetDir?.absolutePath) + sources.map { it.absolutePath }
        if (!checkResult.canProceed || targetDir == null) {
            scope.launch { captureBlocked(checkResult.checks, paths) }
            return
        }
        scope.launch {
            val plan = withContext(Dispatchers.IO) {
                OutputMerger.plan(sources, targetDir)
            }
            mergePreview = plan
            say("Merge target: ${targetDir.absolutePath}")
            plan.warnings.forEach { say("Merge warning: $it") }
            if (plan.entries.isEmpty()) {
                say("Merge preview: no animation output files to merge")
            } else {
                say(
                    "Merge preview: ${plan.newFiles.size} new, ${plan.collisions.size} existing " +
                        "targets, ${plan.identicalFiles.size} unchanged"
                )
            }
        }
    }

    fun confirmMerge() {
        mergeConfirmOpen = false
        val plan = mergePreview ?: return
        val checkResult = DependencyChecker.evaluate(currentDependencyInput(), DependencyPurpose.MERGE)
        mergeChecks = checkResult.checks
        val paths = listOf(plan.targetData.absolutePath) + plan.entries.take(20).map { it.target.absolutePath }
        if (!checkResult.canProceed) {
            scope.launch { captureBlocked(checkResult.checks, paths) }
            return
        }
        scope.launch {
            busy = true
            try {
                val backupDir = File(
                    context.filesDir,
                    "xtools-backups/merge-" + System.currentTimeMillis()
                )
                val result = try {
                    withContext(Dispatchers.IO) { OutputMerger.execute(plan, backupDir) }
                } catch (t: Throwable) {
                    captureFailure(
                        DiagnosticStage.MERGE,
                        t.message ?: t.javaClass.simpleName,
                        paths
                    )
                    return@launch
                }
                mergeResult = result
                say(result.summary())
                if (result.failures.isNotEmpty()) {
                    val details = result.failures.joinToString("; ") {
                        "${it.relativePath}: ${it.reason}"
                    }
                    captureFailure(
                        DiagnosticStage.MERGE,
                        "${result.failures.size} file(s) failed to merge: $details",
                        listOf(
                            plan.targetData.absolutePath,
                            result.backupDir.absolutePath,
                            result.reportFile.absolutePath
                        ),
                        listOf("Check free storage space and write access to the target folder")
                    )
                } else {
                    say("Merge report: ${result.reportFile.absolutePath}")
                }
                mergePreview = null
            } finally {
                busy = false
            }
        }
    }

    fun copyDiagnostic(report: DiagnosticReport) {
        val text = report.render()
        val ok = runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("X-Tools diagnostic", text))
        }.isSuccess
        val message = if (ok) {
            context.getString(R.string.xt_diag_copied)
        } else {
            "Could not copy diagnostic report"
        }
        say(message)
        runCatching { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    fun saveDiagnostic(report: DiagnosticReport) {
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "xtools-diagnostics").apply { mkdirs() }
                    val file = File(dir, "diagnostic-" + System.currentTimeMillis() + ".txt")
                    file.writeText(report.render())
                    file
                }.getOrNull()
            }
            if (saved != null) {
                say(context.getString(R.string.xt_diag_saved, saved.absolutePath))
            } else {
                say("Could not save diagnostic report")
            }
        }
    }

    LaunchedEffect(Unit) {
        CrashLog.take(activity)?.let { text ->
            val head = text.lineSequence().take(24).joinToString("\n")
            say("Last crash:\n$head")
        }
        val guestLog = File(activity.filesDir, "rootfs/tmp/guest.log")
        val tail = runCatching { guestLog.takeIf { it.isFile }?.readLines()?.takeLast(30) }.getOrNull()
        if (!tail.isNullOrEmpty()) {
            say("Last engine output:")
            tail.forEach { say(it) }
        }
        storageGranted = hasStorageAccess(activity)
        // The engine's exit path restarts this app in a fresh process, so this
        // start may be the one that comes back from a run, without an ON_RESUME.
        // Move Nemesis's staged temp cache back before scanning, then apply a
        // clear requested by that run before the size is read and reclaim the
        // prefix's duplicate DLLs once the prefix exists.
        reclaimPendingStage("the previous engine run")
        detect()
        launch {
            engineBytes = withContext(Dispatchers.IO) {
                EngineInstaller.applyPendingClear(activity)
                EngineInstaller.rootfsSize(activity)
            }
            engineReady = EngineInstaller.isRootfsReady(activity)
            withContext(Dispatchers.IO) { PrefixCompact.compact(activity) }
        }
    }

    // The sheet reports a size and the stored toggle, so read both when it opens.
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            clearAfterRun = AppSettings.clearEngineAfterRun(context)
            engineBytes = withContext(Dispatchers.IO) { EngineInstaller.rootfsSize(activity) }
        }
    }

    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                storageGranted = hasStorageAccess(activity)
                // The first resume arrives just after startup detection starts.
                // Rescan only after a real pause, and never overlap a running scan.
                if (System.currentTimeMillis() - lastDetectAt >= 5_000L) {
                    scope.launch {
                        reclaimPendingStage("the previous engine run")
                        detect()
                    }
                }
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(
        gameRoot,
        selectedTool,
        engineReady,
        storageGranted,
        animationMods,
        mergeSources,
        selectedMergePaths,
        outputFolderPath,
        engineBytes
    ) {
        refreshChecks()
    }

    val busyText = when {
        installPercent == null -> if (busy) stringResource(R.string.xt_busy_working) else ""
        installPercent!! < 0 -> stringResource(R.string.xt_busy_preparing)
        else -> stringResource(R.string.xt_busy_installing, installPercent!!)
    }

    val statusTitle = when {
        gameRoot == null -> stringResource(R.string.xt_status_game_missing)
        selectedTool == null -> stringResource(R.string.xt_status_tool_missing)
        !engineReady -> stringResource(R.string.xt_status_engine_missing)
        else -> stringResource(R.string.xt_status_ready)
    }

    val statusBody = when {
        gameRoot == null -> stringResource(R.string.xt_status_game_missing_body)
        selectedTool == null -> stringResource(
            R.string.xt_status_tool_missing_body,
            ToolLocator.NEMESIS_EXE,
            "${modLoaderDir.absolutePath}/profiles"
        )
        !engineReady -> stringResource(R.string.xt_status_engine_missing_body)
        else -> stringResource(R.string.xt_status_ready_body)
    }

    SuiteScreen(
        title = appTitle ?: stringResource(R.string.app_name),
        subtitle = stringResource(R.string.xt_subtitle),
        chips = listOf(
            SuiteChip("Skyrim LE"),
            SuiteChip(
                label = stringResource(
                    if (storageGranted) R.string.xt_chip_storage_granted
                    else R.string.xt_chip_storage_missing
                ),
                tone = if (storageGranted) SuiteChipTone.Positive else SuiteChipTone.Warning
            ),
            SuiteChip(
                label = stringResource(
                    if (engineReady) R.string.xt_chip_engine_ready
                    else R.string.xt_status_engine_missing
                ),
                tone = if (engineReady) SuiteChipTone.Positive else SuiteChipTone.Warning
            ),
            SuiteChip(
                label = if (selectedTool != null) {
                    stringResource(R.string.xt_chip_tool_found, selectedTool!!.kind.label)
                } else {
                    stringResource(R.string.xt_status_tool_missing)
                },
                tone = if (selectedTool != null) SuiteChipTone.Positive else SuiteChipTone.Warning
            ),
            SuiteChip(
                label = stringResource(R.string.xt_chip_animation_mods, animationMods.size),
                tone = if (animationMods.isNotEmpty()) SuiteChipTone.Positive else SuiteChipTone.Warning
            )
        ),
        onSettings = { settingsOpen = true },
        primaryAction = SuiteBarAction(
            label = if (selectedTool != null && selectedTool!!.kind != AnimationToolKind.NEMESIS) {
                stringResource(R.string.xt_action_run_tool, selectedTool!!.kind.label)
            } else {
                stringResource(R.string.xt_action_run)
            },
            onClick = { runTool() },
            enabled = selectedTool != null && !busy
        ),
        secondaryActions = listOf(
            SuiteBarAction(label = stringResource(R.string.xt_action_desktop), onClick = { openDesktop() }, enabled = !busy),
            SuiteBarAction(label = stringResource(R.string.xt_action_logs), onClick = { logOpen = true })
        ),
        busy = busy,
        busyText = busyText,
        header = header
    ) {
        SuitePermissionNotice(
            granted = storageGranted,
            title = stringResource(R.string.xt_permission_title),
            body = stringResource(R.string.xt_permission_body),
            grantLabel = stringResource(R.string.xt_grant_access),
            onGrant = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val allFiles = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + context.packageName)
                    )
                    runCatching { context.startActivity(allFiles) }.onFailure {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + context.packageName)
                        )
                    )
                }
            }
        )

        SuiteCard {
            SuiteSectionHeader(title = stringResource(R.string.xt_game_selection))
            SuiteDetailRow(stringResource(R.string.xt_row_game), GAME_NAME)
            SuiteDetailRow(stringResource(R.string.xt_row_source), gameSource)
            if (profileName.isNotBlank()) {
                SuiteDetailRow(stringResource(R.string.xt_row_profile), profileName)
            }
        }

        SuiteCard {
            Text(text = statusTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                text = statusBody,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SuiteCard {
            SuiteSectionHeader(
                title = stringResource(R.string.xt_section_tool),
                subtitle = selectedTool?.exe?.name ?: stringResource(R.string.xt_not_found)
            )
            if (tools.isNotEmpty()) {
                SuiteDropdown(
                    title = stringResource(R.string.xt_select_tool),
                    options = tools.map { "${it.kind.label} · ${it.exe.name}" },
                    selectedIndex = tools.indexOfFirst {
                        it.exe.absolutePath == selectedTool?.exe?.absolutePath
                    }.takeIf { it >= 0 } ?: 0,
                    onSelect = { index ->
                        tools.getOrNull(index)?.let {
                            selectedTool = it
                            mergePreview = null
                        }
                    },
                    enabled = !busy
                )
                selectedTool?.let { tool ->
                    val writesTo = if (tool.kind == AnimationToolKind.NEMESIS) {
                        currentOutputDir()?.absolutePath ?: tool.exe.parentFile?.absolutePath ?: ""
                    } else {
                        gameRoot?.let { File(it, "Data").absolutePath }
                            ?: tool.exe.parentFile?.absolutePath ?: ""
                    }
                    SuiteDetailRow(stringResource(R.string.xt_row_folder), tool.exe.parentFile?.absolutePath ?: "")
                    SuiteDetailRow(stringResource(R.string.xt_row_writes_to), writesTo)
                }
            } else {
                Text(
                    text = stringResource(R.string.xt_tool_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SuiteCard {
            SuiteSectionHeader(
                title = stringResource(R.string.xt_section_animation_mods),
                subtitle = stringResource(R.string.xt_animation_mod_count, animationMods.size)
            )
            if (animationMods.isEmpty()) {
                Text(
                    text = stringResource(R.string.xt_animation_mods_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                animationMods.take(12).forEach { mod ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(mod.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = mod.signals.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (animationMods.size > 12) {
                    Text(
                        text = stringResource(
                            R.string.xt_animation_mods_more,
                            animationMods.size - 12
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SuiteCard {
            SuiteSectionHeader(
                title = stringResource(R.string.xt_diag_title),
                subtitle = stringResource(R.string.xt_diag_subtitle)
            )
            if (launchChecks.isEmpty()) {
                Text(
                    text = stringResource(R.string.xt_diag_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                launchChecks.forEach { check -> DependencyRow(check) }
            }
            latestDiagnostic?.let { report ->
                Text(
                    text = stringResource(R.string.xt_diag_last_failure, report.stage.label),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = report.cause,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SuiteSecondaryButton(
                    text = stringResource(R.string.xt_diag_copy),
                    onClick = { copyDiagnostic(report) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                SuiteSecondaryButton(
                    text = stringResource(R.string.xt_diag_save),
                    onClick = { saveDiagnostic(report) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                SuiteSecondaryButton(
                    text = stringResource(R.string.xt_diag_view),
                    onClick = { diagnosticOpen = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        val mergeBlockers = mergeChecks.filter { it.status == DependencyStatus.BLOCK }
        val selectedTargetDir = currentOutputDir()
        SuiteCard {
            SuiteSectionHeader(
                title = stringResource(R.string.xt_merge_title),
                subtitle = stringResource(R.string.xt_merge_subtitle)
            )
            selectedTargetDir?.let { target ->
                SuiteDetailRow(
                    stringResource(R.string.xt_merge_target_path),
                    target.absolutePath
                )
            } ?: SuiteDetailRow(
                stringResource(R.string.xt_merge_target_path),
                stringResource(R.string.xt_not_found)
            )
            if (emptyModFolders.isEmpty() && outputFolderPath == null) {
                Text(
                    text = stringResource(R.string.xt_merge_empty_mod_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (mergeSources.isEmpty()) {
                Text(
                    text = stringResource(R.string.xt_merge_no_sources),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                mergeSources.forEach { source ->
                    SuiteCheckRow(
                        title = source.label,
                        subtitle = source.root.absolutePath,
                        checked = selectedMergePaths.contains(source.root.absolutePath),
                        onCheckedChange = { checked -> toggleMergeSource(source, checked) },
                        enabled = !busy
                    )
                }
                if (mergeBlockers.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.xt_merge_blocked,
                            mergeBlockers.joinToString { it.title }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                SuiteSecondaryButton(
                    text = stringResource(R.string.xt_merge_preview),
                    onClick = { previewMerge() },
                    enabled = !busy && selectedMergePaths.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                )
                mergePreview?.let { plan ->
                    SuiteDetailRow(stringResource(R.string.xt_merge_new), plan.newFiles.size.toString())
                    SuiteDetailRow(
                        stringResource(R.string.xt_merge_collisions),
                        plan.collisions.size.toString()
                    )
                    SuiteDetailRow(
                        stringResource(R.string.xt_merge_identical),
                        plan.identicalFiles.size.toString()
                    )
                    SuiteDetailRow(
                        stringResource(R.string.xt_merge_size),
                        formatBytes(context, plan.totalBytes)
                    )
                    if (plan.entries.isEmpty()) {
                        Text(
                            text = stringResource(R.string.xt_merge_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    plan.collisions.take(8).forEach { entry ->
                        Text(
                            text = stringResource(R.string.xt_merge_collision_line, entry.relativePath),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (plan.collisions.size > 8) {
                        Text(
                            text = stringResource(
                                R.string.xt_merge_more_collisions,
                                plan.collisions.size - 8
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SuiteSecondaryButton(
                        text = stringResource(R.string.xt_merge_apply),
                        onClick = { mergeConfirmOpen = true },
                        enabled = !busy && plan.hasChanges,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            mergeResult?.let { result ->
                Text(
                    text = stringResource(R.string.xt_merge_last_result),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = result.summary(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(
                        R.string.xt_merge_report_path,
                        result.reportFile.absolutePath
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SuiteSettingsSheet(
            visible = settingsOpen,
            onDismiss = { settingsOpen = false },
            title = stringResource(R.string.xt_settings)
        ) {
            SuitePathRow(
                title = stringResource(R.string.xt_row_game_folder),
                path = gameRoot?.absolutePath,
                onChange = { gamePicker.launch(null) },
                supportingText = stringResource(R.string.xt_game_root_support)
            )
            SuitePathRow(
                title = stringResource(R.string.xt_mod_output_folder),
                path = currentOutputDir()?.absolutePath,
                onChange = { outputPicker.launch(null) },
                supportingText = stringResource(R.string.xt_mod_output_folder_support)
            )
            if (outputFolderPath != null) {
                SuiteSecondaryButton(
                    text = stringResource(R.string.xt_use_game_data_output),
                    onClick = {
                        AppSettings.setOutputFolder(context, savedProfileKey(), null)
                        outputFolderPath = null
                        mergePreview = null
                        say("Mod output folder reset to game Data")
                        detect()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SuitePathRow(
                title = stringResource(R.string.xt_ml2_folder),
                path = modLoaderDir.absolutePath,
                onChange = { modLoaderPicker.launch(null) },
                supportingText = stringResource(R.string.xt_ml2_folder_support)
            )
            SuiteSecondaryButton(
                text = stringResource(R.string.xt_use_detected),
                onClick = {
                    AppSettings.setGameRoot(context, null)
                    AppSettings.setModLoaderRoot(context, null)
                    say("Folder overrides cleared")
                    detect()
                },
                modifier = Modifier.fillMaxWidth()
            )

            SuiteSectionHeader(title = stringResource(R.string.xt_engine_files))
            SuiteDetailRow(stringResource(R.string.xt_row_unpacked), formatBytes(context, engineBytes))
            SuiteToggleRow(
                title = stringResource(R.string.xt_clear_after_run),
                subtitle = stringResource(R.string.xt_clear_after_run_body),
                checked = clearAfterRun,
                onCheckedChange = { checked ->
                    clearAfterRun = checked
                    AppSettings.setClearEngineAfterRun(context, checked)
                    say(if (checked) "Engine will be cleared after each run" else "Engine will be kept")
                },
                enabled = !busy
            )
            SuiteDangerButton(
                text = stringResource(R.string.xt_delete_engine),
                onClick = { deleteOpen = true },
                enabled = !busy && engineReady
            )
            Text(
                text = stringResource(R.string.xt_engine_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SuiteDetailRow(
                label = stringResource(R.string.version),
                value = rememberAppVersionName()
            )
        }

        if (deleteOpen) {
            SuiteAlertDialog(
                title = stringResource(R.string.xt_delete_title),
                body = stringResource(R.string.xt_delete_body, formatBytes(context, engineBytes)),
                confirmLabel = stringResource(R.string.xt_delete),
                onConfirm = {
                    deleteOpen = false
                    deleteEngine()
                },
                onDismiss = { deleteOpen = false },
                dismissLabel = stringResource(R.string.xt_cancel),
                destructive = true
            )
        }

        if (mergeConfirmOpen) {
            val plan = mergePreview
            if (plan != null) {
                val backupHint = File(context.filesDir, "xtools-backups").absolutePath
                SuiteAlertDialog(
                    title = stringResource(R.string.xt_merge_confirm_title),
                    body = stringResource(
                        R.string.xt_merge_confirm_body,
                        plan.newFiles.size,
                        plan.collisions.size,
                        formatBytes(context, plan.totalBytes),
                        backupHint
                    ),
                    confirmLabel = stringResource(R.string.xt_merge_confirm_action),
                    onConfirm = { confirmMerge() },
                    onDismiss = { mergeConfirmOpen = false },
                    dismissLabel = stringResource(R.string.xt_cancel),
                    destructive = plan.collisions.isNotEmpty()
                )
            }
        }

        if (diagnosticOpen) {
            latestDiagnostic?.let { report ->
                SuiteLogDialog(
                    title = stringResource(R.string.xt_diag_dialog_title),
                    log = report.render(),
                    closeLabel = stringResource(R.string.xt_close),
                    onDismiss = { diagnosticOpen = false }
                )
            }
        }

        if (logOpen) {
            SuiteLogDialog(
                title = stringResource(R.string.xt_log),
                log = log.joinToString("\n"),
                closeLabel = stringResource(R.string.xt_close),
                onDismiss = { logOpen = false }
            )
        }
    }
}

@Composable
private fun DependencyRow(check: DependencyCheck) {
    val tone = when (check.status) {
        DependencyStatus.PASS -> SuiteChipTone.Positive
        DependencyStatus.WARN -> SuiteChipTone.Warning
        DependencyStatus.BLOCK -> SuiteChipTone.Error
    }
    val label = when (check.status) {
        DependencyStatus.PASS -> stringResource(R.string.xt_diag_pass)
        DependencyStatus.WARN -> stringResource(R.string.xt_diag_warn)
        DependencyStatus.BLOCK -> stringResource(R.string.xt_diag_block)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        SuiteStatusChip(
            chip = SuiteChip(label = label, tone = tone),
            modifier = Modifier.width(96.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(check.title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = check.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            check.hint?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Keeps the same lines on disk, so a failure can be read over adb when the
 * phone itself cannot show it.
 */
private fun appendToFile(context: Context, line: String) {
    runCatching {
        val file = File(context.filesDir, "last-log.txt")
        if (file.length() > 256 * 1024) file.delete()
        file.appendText(line + "\n")
    }
}

private fun hasStorageAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

/** Sizes as the storage settings would show them, not as raw bytes. */
private fun formatBytes(context: Context, bytes: Long): String {
    if (bytes <= 0L) return context.getString(R.string.xt_nothing_unpacked)
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.ENGLISH, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.ENGLISH, "%.0f MB", mb)
    }
}
