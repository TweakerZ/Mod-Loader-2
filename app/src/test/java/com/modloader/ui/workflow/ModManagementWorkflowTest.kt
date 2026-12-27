package com.modloader.ui.workflow

import com.modloader.engine.UninstallResult
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModManagementWorkflowTest {
    @Test
    fun toggleModEnabledSortsAndNormalizesBeforeSaving() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("second", priority = 20, enabled = true),
                mod("first", priority = 10, enabled = true)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.toggleModEnabled("second")

        assertEquals(listOf("first", "second"), engine.savedMods.map { it.id })
        assertEquals(listOf(1, 2), engine.savedMods.map { it.priority })
        assertFalse(engine.savedMods.last().enabled)
        assertEquals(1, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("Toggled enabled state for second"))
    }

    @Test
    fun moveModUpSwapsAdjacentModsAndNormalizesPriorities() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 1),
                mod("second", priority = 2),
                mod("third", priority = 3)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.moveModUp("third")

        assertEquals(listOf("first", "third", "second"), engine.savedMods.map { it.id })
        assertEquals(listOf(1, 2, 3), engine.savedMods.map { it.priority })
        // Reordering changes mod priority only; the plugin list is unchanged.
        assertEquals(0, engine.syncCount)
        assertEquals(1, harness.refreshCount)
    }

    @Test
    fun invalidMoveDoesNotSaveSyncOrRefresh() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 1),
                mod("second", priority = 2)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.moveModUp("first")
        harness.workflow.moveModDown("second")

        assertTrue(engine.savedMods.isEmpty())
        assertEquals(0, engine.syncCount)
        assertEquals(0, harness.refreshCount)
        assertEquals(
            listOf("Cannot move up: first", "Cannot move down: second"),
            harness.logs
        )
    }

    @Test
    fun successfulDeletePreservesLogsStatusSyncAndRefresh() {
        val engine = FakeModManagementEngine(emptyList()).apply {
            uninstallResult = UninstallResult(
                removed = true,
                removedModId = "example",
                deletedFileCount = 7
            )
        }
        val harness = WorkflowHarness(engine)

        harness.workflow.deleteInstalledMod("example")

        assertEquals(listOf("example"), engine.uninstallRequests)
        assertEquals(1, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertEquals("Delete mod succeeded: example", harness.statuses.single())
        assertTrue(harness.logs.contains("Deleted installed mod files: 7"))
        assertTrue(harness.logs.contains("RESULT: PASS"))
        assertEquals(
            "----- Delete Installed Mod Workflow End -----",
            harness.logs.last()
        )
    }

    @Test
    fun unsuccessfulDeletePreservesFailureStatusAndSkipsSync() {
        val engine = FakeModManagementEngine(emptyList()).apply {
            uninstallResult = UninstallResult(
                removed = false,
                removedModId = "missing",
                deletedFileCount = 0
            )
        }
        val harness = WorkflowHarness(engine)

        harness.workflow.deleteInstalledMod("missing")

        assertEquals(0, engine.syncCount)
        assertEquals(0, harness.refreshCount)
        assertEquals(
            "Delete mod failed: could not remove missing.",
            harness.statuses.single()
        )
        assertEquals("Could not remove mod: missing", harness.errors.single().first)
        assertTrue(harness.logs.contains("RESULT: FAIL"))
    }

    @Test
    fun addEmptyModAppendsItAtTheEndAndSavesState() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 1),
                mod("second", priority = 2)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.addEmptyMod("Body Output")

        assertEquals(listOf(3), engine.createdMods.map { it.priority })
        assertEquals(listOf("first", "second", "Body Output"), engine.savedMods.map { it.id })
        assertEquals(listOf(1, 2, 3), engine.savedMods.map { it.priority })
        assertEquals(0, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.any { it.contains("Added empty mod: Body Output") })
        assertEquals("Added empty mod: Body Output.", harness.statuses.single())
    }

    @Test
    fun applyModOrderDelegatesThenSyncsAndRefreshes() {
        val engine = FakeModManagementEngine(emptyList())
        val harness = WorkflowHarness(engine)
        val order = listOf("third", "first", "second")

        harness.workflow.applyModOrder(order)

        assertEquals(order, engine.appliedOrder)
        assertEquals(0, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertEquals(listOf("Applied dragged mod order."), harness.logs)
    }

    @Test
    fun moveModToPositionInsertsAndShiftsFollowingMods() {
        val engine = FakeModManagementEngine(
            (1..6).map { mod("mod$it", priority = it) }
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.moveModToPosition("mod1", 5)

        assertEquals(
            listOf("mod2", "mod3", "mod4", "mod5", "mod1", "mod6"),
            engine.savedMods.map { it.id }
        )
        assertEquals(listOf(1, 2, 3, 4, 5, 6), engine.savedMods.map { it.priority })
        assertEquals(0, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("Moved mod1 to position 5"))
    }

    @Test
    fun moveModToPositionRejectsOutOfRangeAndUnchangedPositions() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 1),
                mod("second", priority = 2),
                mod("third", priority = 3)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.moveModToPosition("first", 0)
        harness.workflow.moveModToPosition("first", 4)
        harness.workflow.moveModToPosition("first", 1)
        harness.workflow.moveModToPosition("missing", 2)

        assertTrue(engine.savedMods.isEmpty())
        assertEquals(0, engine.syncCount)
        assertEquals(0, harness.refreshCount)
        assertEquals(
            listOf(
                "Invalid position 0 for first: valid range is 1..3.",
                "Invalid position 4 for first: valid range is 1..3.",
                "Mod first is already at position 1.",
                "Could not find mod: missing"
            ),
            harness.logs
        )
    }

    @Test
    fun setAllModsEnabledAppliesStateToEveryModAndNormalizes() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 10, enabled = false),
                mod("second", priority = 5, enabled = true),
                mod("third", priority = 7, enabled = false)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.setAllModsEnabled(true)

        assertEquals(listOf("second", "third", "first"), engine.savedMods.map { it.id })
        assertEquals(listOf(1, 2, 3), engine.savedMods.map { it.priority })
        assertTrue(engine.savedMods.all { it.enabled })
        assertEquals(1, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("Enabled all 3 mods."))
    }

    @Test
    fun setAllModsEnabledNoOpWhenAlreadyAtState() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 1, enabled = false),
                mod("second", priority = 2, enabled = false)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.setAllModsEnabled(false)

        assertTrue(engine.savedMods.isEmpty())
        assertEquals(0, engine.syncCount)
        assertEquals(0, harness.refreshCount)
        assertEquals(listOf("All mods are already disabled."), harness.logs)
    }

    @Test
    fun setModsEnabledAppliesOnlySelectedIdsAndKeepsOrder() {
        val engine = FakeModManagementEngine(
            listOf(
                mod("first", priority = 3, enabled = false),
                mod("second", priority = 1, enabled = true),
                mod("third", priority = 2, enabled = false)
            )
        )
        val harness = WorkflowHarness(engine)

        harness.workflow.setModsEnabled(listOf("first", "third"), true)

        assertEquals(listOf("second", "third", "first"), engine.savedMods.map { it.id })
        assertEquals(listOf(1, 2, 3), engine.savedMods.map { it.priority })
        assertTrue(engine.savedMods.first { it.id == "first" }.enabled)
        assertTrue(engine.savedMods.first { it.id == "second" }.enabled)
        assertTrue(engine.savedMods.first { it.id == "third" }.enabled)
        assertEquals(1, engine.syncCount)
        assertEquals(1, harness.refreshCount)
        assertTrue(harness.logs.contains("Enabled 2 selected mods."))
    }

    @Test
    fun setModsEnabledIgnoresEmptyOrVanishedSelections() {
        val engine = FakeModManagementEngine(listOf(mod("first", priority = 1)))
        val harness = WorkflowHarness(engine)

        harness.workflow.setModsEnabled(emptyList(), false)
        harness.workflow.setModsEnabled(listOf("missing"), false)

        assertTrue(engine.savedMods.isEmpty())
        assertEquals(0, engine.syncCount)
        assertEquals(0, harness.refreshCount)
        assertTrue(harness.logs.contains("No mods were selected for a batch update."))
        assertEquals("No selected mods are still installed.", harness.errors.single().first)
    }

    private class WorkflowHarness(engine: FakeModManagementEngine) {
        val logs = mutableListOf<String>()
        val errors = mutableListOf<Pair<String, Throwable?>>()
        val statuses = mutableListOf<String>()
        var refreshCount = 0

        val workflow = ModManagementWorkflow(
            withEngine = { action -> action(engine) },
            appendLog = { message -> logs.add(message) },
            appendError = { message, throwable -> errors.add(message to throwable) },
            updateLastOperationStatus = { status -> statuses.add(status) },
            refreshDashboard = { refreshCount++ }
        )
    }

    private class FakeModManagementEngine(
        initialMods: List<Mod>
    ) : ModManagementEngine {
        private var currentMods = initialMods
        var savedMods: List<Mod> = emptyList()
        var uninstallResult = UninstallResult(false, "", 0)
        val uninstallRequests = mutableListOf<String>()
        val createdMods = mutableListOf<Mod>()
        var appliedOrder: List<String> = emptyList()
        var syncCount = 0

        override fun getCurrentMods(): List<Mod> = currentMods

        override fun createEmptyMod(priority: Int, enabled: Boolean, baseName: String): Mod {
            val mod = Mod(
                id = baseName,
                name = baseName,
                installPath = "/mods/$baseName",
                enabled = enabled,
                priority = priority,
                modType = ModType.LOOSE
            )
            createdMods += mod
            return mod
        }

        override fun saveCurrentMods(mods: List<Mod>) {
            savedMods = mods
            currentMods = mods
        }

        override fun uninstallModAndApplyDiff(modId: String): UninstallResult {
            uninstallRequests.add(modId)
            return uninstallResult
        }

        override fun applyModPriorityOrder(orderedModIds: List<String>) {
            appliedOrder = orderedModIds
        }

        override fun syncPlugins() {
            syncCount++
        }
    }

    private fun mod(
        id: String,
        priority: Int,
        enabled: Boolean = true
    ): Mod {
        return Mod(
            id = id,
            name = id,
            installPath = "/mods/$id",
            enabled = enabled,
            priority = priority,
            modType = ModType.LOOSE
        )
    }
}
