package com.modloader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import com.modloader.engine.model.Mod
import com.modloader.engine.storage.AllFilesAccessManager
import com.modloader.ui.ModLoader2Screen
import com.modloader.ui.SecondScreenController
import com.modloader.ui.theme.Ml2Theme
import com.skyrimsuite.ui.SuiteAlertDialog
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var session: SessionViewModel
    private val allFilesAccessSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { session.refreshAccessState() }

    private val modArchivePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> session.importPickedArchives(uris) }

    /** Mod queued for an in-place update; consumed by [modUpdatePicker]. */
    private var pendingUpdateMod: Mod? = null

    private val profileBundlePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) session.importProfileBundle(uri)
    }

    private val modUpdatePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingUpdateMod
        pendingUpdateMod = null
        if (uri != null && target != null) {
            session.importPickedUpdateArchive(uri, target.id)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = ViewModelProvider(this)[SessionViewModel::class.java]
        session.initialize(savedInstanceState)
        val secondScreen = SecondScreenController(this)

        setContent {
            val actions = remember(session) {
                session.buildActions(
                    session::requestSupportReport,
                    ::requestAllFilesAccess,
                    ::openModArchivePicker,
                    ::openModUpdatePicker,
                    ::openProfileBundlePicker
                )
            }
            val state = session.dashboardState()
            // Presentation/windows are recreated for the current Activity; only
            // the user's enabled intent and plugin data belong to the session.
            SideEffect {
                secondScreen.update(state.plugins, state.activeProfileName)
            }
            DisposableEffect(secondScreen, state.secondScreenEnabled) {
                fun synchronize() {
                    if (state.secondScreenEnabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        secondScreen.start()
                    } else {
                        secondScreen.stop()
                    }
                }
                val observer = LifecycleEventObserver { _, _ -> synchronize() }
                lifecycle.addObserver(observer)
                synchronize()
                onDispose {
                    lifecycle.removeObserver(observer)
                    secondScreen.stop()
                }
            }
            LaunchedEffect(session.settingsRequested) {
                if (session.settingsRequested) {
                    session.consumeSettingsRequest()
                    requestAllFilesAccess()
                }
            }
            LaunchedEffect(session.pendingSupportReportFile) {
                session.consumeSupportReport()?.let(::shareLogs)
            }
            LaunchedEffect(state.toast) {
                state.toast?.let { toast ->
                    Toast.makeText(this@MainActivity, toast.message, Toast.LENGTH_SHORT).show()
                    session.consumeToast(toast.id)
                }
            }
            val deleteMod = session.pendingDeleteMod
            Ml2Theme {
                ModLoader2Screen(state = state, actions = actions)
                if (deleteMod != null) {
                    SuiteAlertDialog(
                        title = stringResource(R.string.delete_title),
                        body = stringResource(R.string.delete_body, deleteMod.name),
                        confirmLabel = stringResource(R.string.btn_delete),
                        dismissLabel = stringResource(R.string.btn_cancel),
                        destructive = true,
                        onConfirm = { session.confirmDelete(deleteMod) },
                        onDismiss = { session.cancelDelete() }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        session.saveAttentionState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        session.onResume()
    }

    private fun shareLogs(report: File) {
        try {
            val sendIntent = SupportReportFileProvider.createShareIntent(this, report)
            startActivity(Intent.createChooser(sendIntent, getString(R.string.share_logs)))
        } catch (error: RuntimeException) {
            session.logShareUnavailable(error)
        }
    }

    /**
     * Native system picker. Multiple archives can be chosen at once; each is staged and
     * extracted in turn, and the staged copy is deleted after preparation.
     */
    private fun openModArchivePicker() {
        modArchivePicker.launch(archiveMimeTypes)
    }

    /** Single-archive picker that replaces [mod]'s files in place. */
    private fun openModUpdatePicker(mod: Mod) {
        pendingUpdateMod = mod
        modUpdatePicker.launch(archiveMimeTypes)
    }

    private fun openProfileBundlePicker() {
        profileBundlePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }

    private val archiveMimeTypes = arrayOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-7z-compressed",
        "application/x-rar-compressed",
        "application/rar",
        "application/octet-stream"
    )

    private fun requestAllFilesAccess() {
        val manager = AllFilesAccessManager(applicationContext)
        val primary = manager.appSpecificSettingsIntent() ?: return
        try {
            allFilesAccessSettingsLauncher.launch(primary)
        } catch (_: ActivityNotFoundException) {
            val fallback = manager.fallbackSettingsIntent()
            if (fallback == null) {
                session.logSettingsUnavailable()
                return
            }
            try {
                allFilesAccessSettingsLauncher.launch(fallback)
            } catch (error: ActivityNotFoundException) {
                session.logSettingsUnavailable(error)
            }
        }
    }
}
