package com.bodyslide.android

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

/** Body Tool as a tab: owns BodyController plus the folder picker/lifecycle. */
@Composable
fun BodyTab(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var pendingTarget by remember { mutableStateOf(0) }
    var launchRequest by remember { mutableStateOf(false) }

    val controller = remember {
        BodyController(
            context = context.applicationContext,
            scope = scope,
            requestStorageAccess = { activity?.let(StoragePaths::requestAllFilesAccess) },
            openFolderPicker = { target ->
                pendingTarget = target
                launchRequest = true
            }
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) controller.handlePickedDirectory(pendingTarget, uri) }

    LaunchedEffect(launchRequest) {
        if (launchRequest) {
            launchRequest = false
            runCatching { picker.launch(null) }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(controller, lifecycleOwner) {
        controller.start()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) controller.resume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            controller.stop()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BodySlideScreen(
        projectPath = controller.projectPath,
        gameDataPath = controller.gameDataPath,
        outputPath = controller.outputPath,
        gameName = controller.gameName,
        gameSource = controller.gameSource,
        gameLabels = controller.gameLabels(),
        selectedGameIndex = controller.selectedGameIndex(),
        selectedGameName = controller.selectedGame.displayName,
        selectedGameShortName = controller.selectedGame.shortName,
        onSelectGame = { controller.selectGameByIndex(it) },
        setupPrompt = controller.setupPrompt,
        onSetupConfirm = { controller.confirmSetup() },
        onSetupDismiss = { controller.dismissSetup() },
        storageGranted = controller.storageGranted,
        statusText = controller.statusText,
        progressText = controller.progressText,
        busy = controller.busy,
        setCount = controller.setCount,
        presetCount = controller.presetCount,
        groupOptions = controller.groupOptions,
        groupIndex = controller.selectedGroup,
        onGroupSelect = { controller.setGroupIndex(it) },
        outfitOptions = controller.outfitOptions,
        outfitIndex = controller.selectedOutfit,
        onOutfitSelect = { controller.setOutfitIndex(it) },
        presetOptions = controller.presetOptions,
        presetIndex = controller.selectedPreset,
        onPresetSelect = { controller.setPresetIndex(it) },
        presetHeader = controller.presetHeader,
        presetRows = controller.presetRows,
        modName = controller.modName,
        onModNameChange = { controller.updateModName(it) },
        packageZip = controller.packageZip,
        onPackageZipChange = { controller.updatePackageZip(it) },
        logText = controller.logText,
        logExpanded = controller.logExpanded,
        onToggleLog = { controller.toggleLog() },
        onPickProject = { controller.pickProject() },
        onPickGameData = { controller.pickGameData() },
        onPickOutput = { controller.pickOutput() },
        onGrantStorage = { activity?.let(StoragePaths::requestAllFilesAccess) },
        onBuild = { controller.runBuild(batch = false) },
        onBatchBuild = { controller.runBuild(batch = true) },
        onViewLogs = { controller.showLogsDialog() },
        confirmDialog = controller.confirmDialog,
        onConfirmDialogConfirm = { controller.confirmPendingDialog() },
        onConfirmDialogDismiss = { controller.dismissPendingDialog() },
        logDialogText = controller.logDialogText,
        onLogDialogDismiss = { controller.dismissLogDialog() },
        pathPromptTitle = controller.currentPathPromptTitle(),
        pathPromptInitial = controller.pathPromptInitial,
        onPathPromptConfirm = { path -> controller.confirmPathPrompt(path) },
        onPathPromptDismiss = { controller.dismissPathPrompt() },
        conflictGroups = controller.conflictGroups,
        onConflictConfirm = { choices -> controller.resolveConflicts(choices) },
        onConflictContinue = { controller.resolveConflicts(emptyMap()) },
        onConflictCancel = { controller.clearConflict() },
        header = header,
        appTitle = appTitle,
        diagnostics = controller.diagnosticsUi,
        diagnosticsBusy = controller.diagnosticsBusy,
        diagnosticsDialogVisible = controller.showDiagnosticsDialog,
        conflictReportVisible = controller.showConflictReportDialog,
        onRunDiagnostics = { controller.runDiagnostics() },
        onOpenDiagnostics = { controller.openDiagnosticsDialog() },
        onDismissDiagnostics = { controller.dismissDiagnosticsDialog() },
        onOpenConflictReport = { controller.openConflictReport() },
        onDismissConflictReport = { controller.dismissConflictReport() },
        outfitSummary = controller.outfitSummaryUi,
        meshFiles = controller.meshFiles,
        meshFilesBusy = controller.meshFilesBusy,
        selectedMeshIndex = controller.selectedMeshIndex,
        onMeshSelect = { controller.setMeshIndex(it) },
        onRefreshMeshes = { controller.refreshMeshFiles() },
        onInspectMesh = { controller.inspectSelectedMesh() },
        meshInspectionBusy = controller.meshInspectionBusy,
        meshInspection = controller.meshInspectionUi
    )
}