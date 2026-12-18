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
import androidx.compose.ui.res.stringResource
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
import com.skyrimsuite.ui.SuiteChip
import com.skyrimsuite.ui.SuiteChipTone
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
    var gameSource by remember { mutableStateOf("") }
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
            gameSource = if (AppSettings.gameRoot(context) != null)
                context.getString(R.string.xt_source_settings)
            else context.getString(R.string.xt_source_ml2)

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
                    if (ok) "Engine files deleted, ${formatBytes(context, before)} freed"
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
        installPercent == null -> if (busy) stringResource(R.string.xt_busy_working) else ""
        installPercent!! < 0 -> stringResource(R.string.xt_busy_preparing)
        else -> stringResource(R.string.xt_busy_installing, installPercent!!)
    }

    val statusTitle = when {
        !engineReady -> stringResource(R.string.xt_status_engine_missing)
        nemesis == null -> stringResource(R.string.xt_status_nemesis_missing)
        gameRoot == null -> stringResource(R.string.xt_status_game_missing)
        else -> stringResource(R.string.xt_status_ready)
    }

    val statusBody = when {
        !engineReady -> stringResource(R.string.xt_status_engine_missing_body)
        nemesis == null -> stringResource(
            R.string.xt_status_nemesis_missing_body,
            ToolLocator.NEMESIS_EXE,
            "${modLoaderDir.absolutePath}/profiles"
        )
        gameRoot == null -> stringResource(R.string.xt_status_game_missing_body)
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
                label = stringResource(
                    if (nemesis != null) R.string.xt_chip_nemesis_found
                    else R.string.xt_status_nemesis_missing
                ),
                tone = if (nemesis != null) SuiteChipTone.Positive else SuiteChipTone.Warning
            )
        ),
        onSettings = { settingsOpen = true },
        primaryAction = SuiteBarAction(
            label = stringResource(R.string.xt_action_run),
            onClick = { runNemesis() },
            enabled = nemesis != null && !busy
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
                SuiteSectionHeader(title = stringResource(R.string.xt_section_tool), subtitle = nemesis!!.name)
                SuiteDetailRow(stringResource(R.string.xt_row_folder), nemesis!!.parentFile?.absolutePath ?: "")
                SuiteDetailRow(
                    stringResource(R.string.xt_row_writes_to),
                    gameRoot?.let { File(it, "Data").absolutePath }
                        ?: nemesis!!.parentFile?.absolutePath ?: ""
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
