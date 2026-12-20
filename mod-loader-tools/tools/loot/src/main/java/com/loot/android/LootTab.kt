package com.loot.android

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private enum class LootFilePick { PLUGINS, LOADORDER }

/**
 * LOOT as a tab: owns a [LootController] and wires the document pickers and
 * lifecycle that the controller no longer owns after leaving its Activity.
 */
@Composable
fun LootTab(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val controller = remember {
        LootController(
            context = context.applicationContext,
            scope = scope,
            requestStorageAccess = { activity?.let(StoragePaths::requestAllFilesAccess) }
        )
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) controller.handleGameFolderUri(uri) }

    val pendingPick = remember { mutableStateOf<LootFilePick?>(null) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingPick.value
        pendingPick.value = null
        if (uri != null && target != null) {
            when (target) {
                LootFilePick.PLUGINS -> controller.handlePluginsUri(uri)
                LootFilePick.LOADORDER -> controller.handleLoadorderUri(uri)
            }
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

    val game = controller.selectedGamePlatform()
    LootScreen(
        gameFolder = controller.gameFolder,
        pluginsPath = controller.pluginsPath,
        loadorderPath = controller.loadorderPath,
        storageGranted = controller.storageGranted,
        statusText = controller.statusText,
        pluginsFound = controller.pluginsFound,
        activeCount = controller.activeCount,
        loadorderCount = controller.loadorderCount,
        missingActive = controller.missingActive,
        busy = controller.busy,
        logText = controller.logText,
        logExpanded = controller.logExpanded,
        onPickGameFolder = { folderPicker.launch(null) },
        onPickPlugins = {
            pendingPick.value = LootFilePick.PLUGINS
            filePicker.launch(arrayOf("*/*"))
        },
        onPickLoadorder = {
            pendingPick.value = LootFilePick.LOADORDER
            filePicker.launch(arrayOf("*/*"))
        },
        onGrantStorage = { activity?.let(StoragePaths::requestAllFilesAccess) },
        onSort = { controller.startSort() },
        onViewLogs = { controller.showLogs() },
        onToggleLog = { controller.logExpanded = !controller.logExpanded },
        logDialogText = controller.logDialogText,
        onLogDialogDismiss = { controller.dismissLogDialog() },
        pathPromptTitle = controller.currentPathPromptTitle(),
        pathPromptInitial = controller.pathPromptInitial,
        onPathPromptConfirm = { path -> controller.confirmPathPrompt(path) },
        onPathPromptDismiss = { controller.dismissPathPrompt() },
        loaderGame = controller.loaderGame,
        setupPromptVisible = controller.setupPromptVisible,
        onDismissSetupPrompt = { controller.dismissSetupPrompt() },
        gameLabels = controller.gameLabels(),
        selectedGameIndex = controller.selectedGameIndex(),
        selectedGameName = game.displayName,
        selectedGameShortName = game.shortName,
        selectedGameUsesTimestamps = game.usesTimestamps,
        onSelectGame = { index -> controller.selectGame(GameCatalog.all[index]) },
        storagePromptVisible = controller.storagePromptVisible,
        onDismissStoragePrompt = { controller.dismissStoragePrompt() },
        sortWarnings = controller.sortWarnings,
        canUndo = controller.canUndo,
        onUndo = { controller.undoLastSort() },
        onViewReport = { controller.showSortReport() },
        canApplyToMl2 = controller.canApplyToMl2,
        onApplyToMl2 = { controller.applyLatestToMl2() },
        metadataPlugins = controller.metadataPlugins,
        metadataPlugin = controller.metadataPlugin,
        metadataLoadAfter = controller.metadataLoadAfter,
        metadataGroup = controller.metadataGroup,
        metadataPriority = controller.metadataPriority,
        metadataDirty = controller.metadataDirty,
        onSelectMetadataPlugin = { name -> controller.selectMetadataPlugin(name) },
        onMetadataLoadAfterChange = { value -> controller.metadataLoadAfter = value },
        onMetadataGroupChange = { value -> controller.metadataGroup = value },
        onMetadataPriorityChange = { value -> controller.metadataPriority = value },
        onMetadataDirtyChange = { checked -> controller.metadataDirty = checked },
        onSaveMetadata = { controller.saveMetadata() },
        logDialogTitle = controller.logDialogTitle,
        header = header,
        appTitle = appTitle
    )
}