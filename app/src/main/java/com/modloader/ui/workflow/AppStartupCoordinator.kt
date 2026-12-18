package com.modloader.ui.workflow

import java.util.concurrent.atomic.AtomicBoolean

internal enum class StartupPhase {
    PREPARING,
    LOADING_SETTINGS,
    CHECKING_RECOVERY,
    SYNCING_PLUGINS,
    INDEXING_MODS
}

/** Coordinates the ordered startup sequence without owning Android lifecycle APIs. */
internal class AppStartupCoordinator<T>(
    private val runInBackground: (() -> Unit) -> Unit,
    private val loadSetupState: () -> Unit,
    private val migrateLegacyProfileStorage: () -> Unit,
    private val refreshGameOptions: () -> Unit,
    private val loadSelectedGameConfig: () -> Unit,
    private val migratePrioritySpacing: () -> Unit,
    private val ensureDataBaseline: () -> Unit,
    private val createRuntime: () -> T?,
    private val checkRecovery: (T) -> Unit,
    private val synchronizePlugins: (T?) -> Unit,
    private val refreshDashboard: () -> Unit,
    private val appendLog: (String) -> Unit,
    private val cleanTemporaryArchives: () -> Unit = {},
    private val onPhase: (StartupPhase) -> Unit = {},
    private val onComplete: () -> Unit = {}
) {
    private val initializationStarted = AtomicBoolean(false)

    fun initialize(beforeStart: () -> Unit = {}) {
        if (!initializationStarted.compareAndSet(false, true)) return
        beforeStart()
        runInBackground {
            try {
                onPhase(StartupPhase.PREPARING)
                cleanTemporaryArchives()
                onPhase(StartupPhase.LOADING_SETTINGS)
                loadSetupState()
                migrateLegacyProfileStorage()
                refreshGameOptions()
                loadSelectedGameConfig()
                migratePrioritySpacing()
                ensureDataBaseline()

                val runtime = createRuntime()
                onPhase(StartupPhase.CHECKING_RECOVERY)
                if (runtime != null) {
                    checkRecovery(runtime)
                }
                onPhase(StartupPhase.SYNCING_PLUGINS)
                synchronizePlugins(runtime)
                onPhase(StartupPhase.INDEXING_MODS)
                refreshDashboard()
            } finally {
                onComplete()
            }
        }

        appendLog("UI ready.")
    }
}
