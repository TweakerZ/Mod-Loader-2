package com.modloader.ui.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStartupCoordinatorTest {
    @Test
    fun `startup work runs in required order with progress phases and completion`() {
        val events = mutableListOf<String>()
        val coordinator = coordinator(events, runtime = "engine")

        coordinator.initialize()

        assertEquals(
            listOf(
                "background",
                "phase:PREPARING",
                "clean-archives",
                "phase:LOADING_SETTINGS",
                "load-setup",
                "migrate-storage",
                "refresh-games",
                "load-config",
                "migrate-priority",
                "baseline",
                "create-runtime",
                "phase:CHECKING_RECOVERY",
                "recovery:engine",
                "phase:SYNCING_PLUGINS",
                "sync:engine",
                "phase:INDEXING_MODS",
                "refresh",
                "complete",
                "log:UI ready."
            ),
            events
        )
    }

    @Test
    fun `missing runtime skips recovery but still synchronizes and refreshes state`() {
        val events = mutableListOf<String>()
        val coordinator = coordinator(events, runtime = null)

        coordinator.initialize()

        assertEquals(false, events.any { it.startsWith("recovery:") })
        assertEquals(true, events.contains("sync:null"))
        assertEquals(true, events.contains("refresh"))
        assertEquals(true, events.contains("complete"))
    }

    @Test
    fun `recreation while startup is queued does not reload or recover twice`() {
        val events = mutableListOf<String>()
        val phases = mutableListOf<StartupPhase>()
        var completed = 0
        var queued: (() -> Unit)? = null
        val coordinator = AppStartupCoordinator(
            runInBackground = { action ->
                check(queued == null)
                queued = action
            },
            loadSetupState = { events += "load" },
            migrateLegacyProfileStorage = {},
            refreshGameOptions = {},
            loadSelectedGameConfig = {},
            migratePrioritySpacing = {},
            ensureDataBaseline = {},
            createRuntime = { "engine" },
            checkRecovery = { events += "recover" },
            synchronizePlugins = { events += "sync" },
            refreshDashboard = { events += "refresh" },
            appendLog = { events += it },
            cleanTemporaryArchives = { events += "clean-archives" },
            onPhase = { phases += it },
            onComplete = { completed++ }
        )

        coordinator.initialize { events += "restore" }
        coordinator.initialize { error("must not restore old saved state over the live session") }
        assertEquals(listOf("restore", "UI ready."), events)
        assertEquals(0, completed)
        assertTrue(phases.isEmpty())

        checkNotNull(queued).invoke()
        coordinator.initialize()
        assertEquals(
            listOf(
                "restore", "UI ready.", "clean-archives", "load", "recover", "sync", "refresh"
            ),
            events
        )
        assertEquals(
            listOf(
                StartupPhase.PREPARING,
                StartupPhase.LOADING_SETTINGS,
                StartupPhase.CHECKING_RECOVERY,
                StartupPhase.SYNCING_PLUGINS,
                StartupPhase.INDEXING_MODS
            ),
            phases
        )
        assertEquals(1, completed)
    }

    @Test
    fun `completion runs when startup work fails`() {
        var completed = 0
        val coordinator = AppStartupCoordinator(
            runInBackground = { it() },
            loadSetupState = {},
            migrateLegacyProfileStorage = {},
            refreshGameOptions = {},
            loadSelectedGameConfig = {},
            migratePrioritySpacing = {},
            ensureDataBaseline = {},
            createRuntime = { null },
            checkRecovery = {},
            synchronizePlugins = {},
            refreshDashboard = { throw IllegalStateException("indexing failed") },
            appendLog = {},
            onComplete = { completed++ }
        )

        val failure = runCatching { coordinator.initialize() }

        assertTrue(failure.isFailure)
        assertEquals(1, completed)
    }

    private fun coordinator(
        events: MutableList<String>,
        runtime: String?
    ): AppStartupCoordinator<String> {
        return AppStartupCoordinator(
            runInBackground = { action ->
                events += "background"
                action()
            },
            loadSetupState = { events += "load-setup" },
            migrateLegacyProfileStorage = { events += "migrate-storage" },
            refreshGameOptions = { events += "refresh-games" },
            loadSelectedGameConfig = { events += "load-config" },
            migratePrioritySpacing = { events += "migrate-priority" },
            ensureDataBaseline = { events += "baseline" },
            createRuntime = {
                events += "create-runtime"
                runtime
            },
            checkRecovery = { value -> events += "recovery:$value" },
            synchronizePlugins = { value -> events += "sync:$value" },
            refreshDashboard = { events += "refresh" },
            appendLog = { message -> events += "log:$message" },
            cleanTemporaryArchives = { events += "clean-archives" },
            onPhase = { events += "phase:$it" },
            onComplete = { events += "complete" }
        )
    }
}
