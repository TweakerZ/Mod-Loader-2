package com.fnis.android

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fnis.android.data.StoragePaths
import com.fnis.android.ui.AnimController
import com.fnis.android.ui.FnisScreen

/** Anim Tool as a tab: owns the controller plus the folder picker/lifecycle. */
@Composable
fun AnimTab(
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var pendingZip by remember { mutableStateOf(false) }
    var launchRequest by remember { mutableStateOf(false) }

    val controller = remember {
        AnimController(
            context = context.applicationContext,
            requestStorageAccess = { activity?.let(StoragePaths::requestAllFilesAccess) },
            openFolderPicker = { zip ->
                pendingZip = zip
                launchRequest = true
            }
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) controller.handlePickedFolder(uri, pendingZip) }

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

    FnisScreen(
        folderPath = controller.folderPath,
        storageGranted = controller.storageGranted,
        statusText = controller.statusText,
        summaryText = controller.summaryText,
        patches = controller.patches,
        pscd = controller.pscd,
        instantExecute = controller.instantExecute,
        ctdCalculation = controller.ctdCalculation,
        busy = controller.busy,
        logText = controller.logText,
        zipOutputPath = controller.zipOutputPath,
        gameSourceText = controller.gameSourceText,
        onPickFolder = {
            pendingZip = false
            launchRequest = true
        },
        onPickZipOutput = {
            pendingZip = true
            launchRequest = true
        },
        onGrantStorage = { activity?.let(StoragePaths::requestAllFilesAccess) },
        onPscdChange = { controller.updatePscd(it) },
        onInstantChange = { controller.updateInstantExecute(it) },
        onCtdChange = { controller.updateCtdCalculation(it) },
        onTogglePatch = { id, enabled -> controller.togglePatch(id, enabled) },
        onGenerate = { controller.runGeneration() },
        onExport = { controller.createModZip() },
        onClearLog = { controller.clearLog() },
        pathPromptTitle = controller.currentPathPromptTitle(),
        pathPromptInitial = controller.pathPromptInitial,
        onPathPromptConfirm = { path -> controller.confirmPathPrompt(path) },
        onPathPromptDismiss = { controller.dismissPathPrompt() },
        header = header,
        appTitle = appTitle
    )
}