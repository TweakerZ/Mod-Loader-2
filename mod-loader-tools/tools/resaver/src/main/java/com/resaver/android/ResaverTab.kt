package com.resaver.android

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.skyrimsuite.ui.SuiteAlertDialog
import com.skyrimsuite.ui.SuiteTextInputDialog

/** ReSaver as a tab: owns ResaverController plus the pickers/permission/lifecycle. */
@Composable
fun ResaverTab(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var launchRequest by remember { mutableStateOf(false) }
    var manualFallback by remember { mutableStateOf(false) }
    val holder = remember { mutableStateOf<ResaverController?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) holder.value?.handlePickedFolder(uri, manualFallback) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { holder.value?.onPermissionsResult() }

    val controller = remember {
        ResaverController(
            context = context.applicationContext,
            scope = scope,
            requestStorageAccess = { activity?.let(StoragePaths::requestAllFilesAccess) },
            openFolderPicker = { fallback ->
                manualFallback = fallback
                launchRequest = true
            },
            requestPermissions = { permissions -> permissionLauncher.launch(permissions) }
        ).also { holder.value = it }
    }

    LaunchedEffect(launchRequest) {
        if (launchRequest) {
            launchRequest = false
            runCatching { folderPicker.launch(null) }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(controller, lifecycleOwner) {
        controller.start()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) controller.resume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (controller.showScripts) {
        ScriptsScreen(
            rows = controller.report?.scripts.orEmpty(),
            selected = controller.selectedScripts,
            query = controller.scriptQuery,
            filterIndex = controller.scriptFilter,
            onQueryChange = { controller.updateScriptQuery(it) },
            onFilterChange = { controller.updateScriptFilter(it) },
            onToggle = { controller.toggleScript(it) },
            onClear = { controller.clearScripts() },
            onBack = { controller.updateShowScripts(false) }
        )
        return
    }

    ResaverScreen(
        storageGranted = controller.storageGranted,
        savesFolderPath = controller.savesFolderPath,
        saveFiles = controller.saveFiles,
        selectedSaveIndex = controller.selectedSaveIndex,
        summary = controller.summary,
        report = controller.report,
        options = controller.options,
        selectedScripts = controller.selectedScripts,
        saveBroken = controller.saveBroken,
        busy = controller.busy,
        statusText = controller.statusText,
        logText = controller.logText,
        onGrantStorage = { activity?.let(StoragePaths::requestAllFilesAccess) },
        onChooseFolder = { controller.requestChooseFolder() },
        onSelectSave = { controller.setSelectedSave(it) },
        onOptionsChange = { controller.updateOptions(it) },
        onOpenScripts = { controller.updateShowScripts(true) },
        onOpenSettings = { controller.updateShowSettings(true) },
        onReload = { controller.reloadSelected() },
        onCleanAndSave = { controller.confirmAndClean() },
        header = header,
        appTitle = appTitle
    )

    ResaverSheets(
        showSettings = controller.showSettings,
        savesFolderPath = controller.savesFolderPath,
        onChangeFolder = {
            controller.updateShowSettings(false)
            controller.requestChangeFolder()
        },
        onManualPath = {
            controller.updateShowSettings(false)
            controller.promptForManualPath()
        },
        onDismiss = { controller.updateShowSettings(false) },
        onRescan = {
            controller.updateShowSettings(false)
            controller.scanSaves()
        }
    )

    if (controller.manualPathDialog) {
        SuiteTextInputDialog(
            title = "Saves folder",
            body = "The system picker could not resolve a filesystem path. Enter the folder that holds your .ess saves.",
            initialValue = controller.savesFolderPath.orEmpty(),
            hint = "/storage/emulated/0/Skyrim/Saves",
            confirmLabel = "Use path",
            dismissLabel = "Cancel",
            onConfirm = { path ->
                controller.dismissManualPath()
                if (path.isNotEmpty()) controller.applySavesFolder(path)
            },
            onDismiss = { controller.dismissManualPath() }
        )
    }

    if (controller.cleanPromptSave != null) {
        SuiteAlertDialog(
            title = "Clean and save?",
            body = controller.cleanPromptBody,
            confirmLabel = "Clean and save",
            dismissLabel = "Cancel",
            destructive = true,
            onConfirm = { controller.confirmClean() },
            onDismiss = { controller.dismissCleanPrompt() }
        )
    }

    if (!controller.storageGranted && !controller.storagePromptDismissed) {
        SuiteAlertDialog(
            title = "All files access",
            body = "Saves live in a real folder on shared storage. ReSaver needs all files " +
                "access to read the .ess and to write the cleaned save back with a backup.\n\n" +
                "Grant it now and ReSaver will look for your saves folder automatically.",
            confirmLabel = "Grant access",
            dismissLabel = "Not now",
            onConfirm = {
                controller.dismissStoragePrompt()
                activity?.let(StoragePaths::requestAllFilesAccess)
            },
            onDismiss = { controller.dismissStoragePrompt() }
        )
    }
}