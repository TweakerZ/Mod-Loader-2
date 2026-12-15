package com.modloader.xtools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.modloader.xtools.core.AppSettings
import com.modloader.xtools.core.EngineInstaller
import com.modloader.xtools.core.ModRoots
import com.modloader.xtools.core.PrefixCompact
import com.modloader.xtools.core.ToolLocator
import com.modloader.xtools.core.ToolSettings
import com.skyrimsuite.ui.SuiteAlertDialog
import com.skyrimsuite.ui.SuiteBarAction
import com.skyrimsuite.ui.SuiteCard
import com.skyrimsuite.ui.SuiteDangerButton
import com.skyrimsuite.ui.SuiteDetailRow
import com.skyrimsuite.ui.SuiteLogDialog
import com.skyrimsuite.ui.SuitePathRow
import com.skyrimsuite.ui.SuitePermissionNotice
import com.skyrimsuite.ui.SuiteScreen
import com.skyrimsuite.ui.SuiteSecondaryButton
import com.skyrimsuite.ui.SuiteSectionHeader
import com.skyrimsuite.ui.SuiteSettingsSheet
import com.skyrimsuite.ui.SuiteToggleRow
import com.winlator.container.Container
import com.winlator.core.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val GAME_NAME = "Skyrim Legendary Edition"

/** Everything one detection pass reads on a worker thread. */
private data class Detection(
    val gameRoot: File?,
    val nemesis: File?,
    val modFolders: Int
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
    var gameSource by remember { mutableStateOf("Set by MOD Loader 2") }
    var modLoaderDir by remember { mutableStateOf(ModRoots.defaultModLoader) }
    var nemesis by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var installPercent by remember { mutableStateOf<Int?>(null) }
    var storageGranted by remember { mutableStateOf(hasStorageAccess(context)) }
    var settingsOpen by remember { mutableStateOf(false) }
    var logOpen by remember { mutableStateOf(false) }
    var engineReady by remember { mutableStateOf(EngineInstaller.isRootfsReady(context)) }
    var engineBytes by remember { mutableStateOf(0L) }
    var clearAfterRun by remember { mutableStateOf(AppSettings.clearEngineAfterRun(context)) }
    var deleteOpen by remember { mutableStateOf(false) }

    fun say(line: String) {
        log.add(line)
        if (log.size > 400) log.removeAt(0)
        appendToFile(context, line)
    }

    fun detect() {
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val root = ModRoots.gameRoot(context)
                val mods = ModRoots.mods(context)
                Detection(
                    gameRoot = root,
                    nemesis = ToolLocator.findNemesis(mods, root),
                    modFolders = mods.size,
                )
            }
            gameRoot = found.gameRoot
            nemesis = found.nemesis
            modLoaderDir = ModRoots.modLoader(context)
            engineReady = EngineInstaller.isRootfsReady(context)
            gameSource = if (AppSettings.gameRoot(context) != null) "Set in advanced settings"
            else "Set by MOD Loader 2"

            say(
                when {
                    found.nemesis != null -> "Found ${found.nemesis.name}"
                    else -> "Nemesis not found in ${found.modFolders} mod folders"
                }
            )
            found.gameRoot?.let { say("Game folder: ${it.absolutePath}") }
        }
    }

    /** Installs the engine on first use and returns the container to launch. */
    suspend fun ensureEngine(): Container? {
        // A previous run may have asked for the engine to be removed.
        withContext(Dispatchers.IO) { EngineInstaller.applyPendingClear(activity) }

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
            }
            finally {
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        engineReady = EngineInstaller.isRootfsReady(activity)
        engineBytes = withContext(Dispatchers.IO) { EngineInstaller.rootfsSize(activity) }
        return EngineInstaller.ensureContainer(activity)
    }

    fun runNemesis() {
        val exe = nemesis ?: return
        scope.launch {
            busy = true
            try {
                val container = ensureEngine()
                if (container == null) {
                    say("Could not create the engine container")
                    return@launch
                }

                val engineDir = exe.parentFile ?: return@launch

                withContext(Dispatchers.IO) {
                    // Nemesis keeps its window geometry in its own ini. The
                    // default 528x750 leaves most of the desktop empty, so size
                    // it to the screen, minus the title bar and the footer.
                    val (width, height) = EngineInstaller.SCREEN_SIZE.split("x").map { it.toInt() }
                    ToolSettings.fitWindow(engineDir, width, height - 60)
                }

                say("Starting ${exe.name}")
                EngineInstaller.launchTool(context, container.id, exe)
            }
            catch (t: Throwable) {
                say("Could not start: ${t.message}")
            }
            finally {
                busy = false
            }
        }
    }

    fun openDesktop() {
        scope.launch {
            busy = true
            try {
                val container = ensureEngine()
                if (container == null) {
                    say("Could not create the engine container")
                    return@launch
                }
                say("Opening the desktop")
                EngineInstaller.launchDesktop(context, container.id)
            }
            catch (t: Throwable) {
                say("Could not open the desktop: ${t.message}")
            }
            finally {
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
                val ok = withContext(Dispatchers.IO) {
                    runCatching { EngineInstaller.removeRootfs(activity) }.getOrDefault(false)
                }
                engineReady = EngineInstaller.isRootfsReady(activity)
                engineBytes = withContext(Dispatchers.IO) { EngineInstaller.rootfsSize(activity) }
                say(
                    if (ok) "Engine files deleted, ${formatBytes(before)} freed"
                    else "Could not delete the engine files"
                )
            }
            finally {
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
        detect()
        // The engine's exit path restarts this app in a fresh process, so this
        // start may be the one that comes back from a run, without an ON_RESUME.
        // Nothing has to be collected: Nemesis writes straight into the game.
        // A clear requested by that run is applied before the size is read, then
        // the prefix's duplicate DLLs are reclaimed once the prefix exists.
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
                detect()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    val busyText = when {
        installPercent == null -> if (busy) "Working" else ""
        installPercent!! < 0 -> "Preparing engine files"
        else -> "Installing ${installPercent}%"
    }

    val statusTitle = when {
        !engineReady -> "Engine not unpacked"
        nemesis == null -> "Nemesis not found"
        gameRoot == null -> "Game folder not set"
        else -> "Ready"
    }

    val statusBody = when {
        !engineReady ->
            "The engine unpacks from the app's own files on the next run. With the clear " +
                "option on, this is the normal state between runs."
        nemesis == null ->
            "Expected ${ToolLocator.NEMESIS_EXE} in the game's Data folder or under " +
                "${modLoaderDir.absolutePath}/profiles. Point the folders in advanced settings."
        gameRoot == null ->
            "MOD Loader 2 has not given a game folder and none is set. Open advanced settings."
        else ->
            "Run Nemesis. It writes its output straight into the game folder, so a run is " +
                "finished when the engine closes."
    }

    SuiteScreen(
        title = appTitle ?: "X-Tools",
        subtitle = "Nemesis · behaviour engine",
        onSettings = { settingsOpen = true },
        primaryAction = SuiteBarAction(
            label = "Run Nemesis",
            onClick = { runNemesis() },
            enabled = nemesis != null && !busy
        ),
        secondaryActions = listOf(
            SuiteBarAction(label = "Desktop", onClick = { openDesktop() }, enabled = !busy),
            SuiteBarAction(label = "View logs", onClick = { logOpen = true })
        ),
        busy = busy,
        busyText = busyText,
        header = header
    ) {
        SuitePermissionNotice(
            granted = storageGranted,
            title = "Storage access needed",
            body = "The tools live in the MOD Loader 2 folders and their output is written next to the game. Grant all-files access and come back.",
            grantLabel = "Grant access",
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
            SuiteSectionHeader(title = "Game selection")
            SuiteDetailRow("Game", GAME_NAME)
            SuiteDetailRow("Source", gameSource)
            SuitePathRow(
                title = "Game folder",
                path = gameRoot?.absolutePath,
                onChange = null,
                placeholder = "Not found",
                supportingText = "MOD Loader 2 supplies this folder. Switch games there, then reopen X-Tools."
            )
        }

        SuiteCard {
            Text(text = statusTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                text = statusBody,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (nemesis != null) {
            SuiteCard {
                SuiteSectionHeader(title = "Tool", subtitle = nemesis!!.name)
                SuiteDetailRow("Folder", nemesis!!.parentFile?.absolutePath ?: "")
                SuiteDetailRow(
                    "Writes to",
                    gameRoot?.let { File(it, "Data").absolutePath }
                        ?: nemesis!!.parentFile?.absolutePath ?: ""
                )
            }
        }

        SuiteSettingsSheet(
            visible = settingsOpen,
            onDismiss = { settingsOpen = false },
            title = "Advanced settings"
        ) {
            SuitePathRow(
                title = "Game folder",
                path = gameRoot?.absolutePath,
                onChange = { gamePicker.launch(null) },
                supportingText = "Read from MOD Loader 2's profile state until changed here."
            )
            SuitePathRow(
                title = "MOD Loader 2 folder",
                path = modLoaderDir.absolutePath,
                onChange = { modLoaderPicker.launch(null) },
                supportingText = "Where the profiles and staged mods are read from."
            )
            SuiteSecondaryButton(
                text = "Use detected folders",
                onClick = {
                    AppSettings.setGameRoot(context, null)
                    AppSettings.setModLoaderRoot(context, null)
                    say("Folder overrides cleared")
                    detect()
                },
                modifier = Modifier.fillMaxWidth()
            )

            SuiteSectionHeader(title = "Engine files")
            SuiteDetailRow("Unpacked", formatBytes(engineBytes))
            SuiteToggleRow(
                title = "Clear after each run",
                subtitle = "Removes the unpacked engine, the Wine prefix and the container when a " +
                    "run ends. The next run unpacks again and rebuilds the prefix.",
                checked = clearAfterRun,
                onCheckedChange = { checked ->
                    clearAfterRun = checked
                    AppSettings.setClearEngineAfterRun(context, checked)
                    say(if (checked) "Engine will be cleared after each run" else "Engine will be kept")
                },
                enabled = !busy
            )
            SuiteDangerButton(
                text = "Delete engine files",
                onClick = { deleteOpen = true },
                enabled = !busy && engineReady
            )
            Text(
                text = "Nemesis writes into the game folder, so its output is kept. Wine settings " +
                    "and any game saves stored in the prefix are removed with it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (deleteOpen) {
            SuiteAlertDialog(
                title = "Delete engine files?",
                body = "This removes the unpacked engine, the Wine prefix and the container, about " +
                    "${formatBytes(engineBytes)}. Nemesis output in the game folder is kept. " +
                    "Wine settings and any game saves stored in the prefix are lost, and the next " +
                    "run unpacks the engine again.",
                confirmLabel = "Delete",
                onConfirm = {
                    deleteOpen = false
                    deleteEngine()
                },
                onDismiss = { deleteOpen = false },
                dismissLabel = "Cancel",
                destructive = true
            )
        }

        if (logOpen) {
            SuiteLogDialog(
                title = "Log",
                log = log.joinToString("\n"),
                closeLabel = "Close",
                onDismiss = { logOpen = false }
            )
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
private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Nothing unpacked"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.ENGLISH, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.ENGLISH, "%.0f MB", mb)
    }
}
