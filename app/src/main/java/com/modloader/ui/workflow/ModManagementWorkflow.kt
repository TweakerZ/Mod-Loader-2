package com.modloader.ui.workflow

import com.modloader.engine.ModEngine
import com.modloader.engine.UninstallResult
import com.modloader.engine.model.Mod

internal interface ModManagementEngine {
    fun getCurrentMods(): List<Mod>
    fun createEmptyMod(priority: Int, enabled: Boolean = true, baseName: String = "Empty Mod"): Mod
    fun saveCurrentMods(mods: List<Mod>)
    fun uninstallModAndApplyDiff(modId: String): UninstallResult
    fun applyModPriorityOrder(orderedModIds: List<String>)
    fun syncPlugins()
}

internal class ModManagementEngineAdapter(
    private val engine: ModEngine,
    private val syncPlugins: () -> Unit
) : ModManagementEngine {
    override fun getCurrentMods(): List<Mod> = engine.getCurrentMods()

    override fun createEmptyMod(priority: Int, enabled: Boolean, baseName: String): Mod =
        engine.createEmptyMod(priority, enabled, baseName)

    override fun saveCurrentMods(mods: List<Mod>) {
        engine.saveCurrentMods(mods)
    }

    override fun uninstallModAndApplyDiff(modId: String): UninstallResult {
        return engine.uninstallModAndApplyDiff(modId)
    }

    override fun applyModPriorityOrder(orderedModIds: List<String>) {
        engine.applyModPriorityOrder(orderedModIds)
    }

    override fun syncPlugins() {
        syncPlugins.invoke()
    }
}

internal class ModManagementWorkflow(
    private val withEngine: ((ModManagementEngine) -> Unit) -> Unit,
    private val appendLog: (String) -> Unit,
    private val appendError: (String, Throwable?) -> Unit,
    private val updateLastOperationStatus: (String) -> Unit,
    private val refreshDashboard: () -> Unit,
    private val showToast: (String) -> Unit = {}
) {
    fun addEmptyMod(requestedName: String) {
        val modName = requestedName.trim()
        if (modName.isEmpty()) {
            showToast("Enter a name for the empty mod.")
            return
        }
        withEngine { engine ->
            try {
                val mods = engine.getCurrentMods().sortedBy { it.priority }
                val mod = engine.createEmptyMod(
                    priority = mods.size + 1,
                    enabled = true,
                    baseName = modName
                )
                engine.saveCurrentMods(normalizePriorities(mods + mod))
                appendLog("Added empty mod: ${mod.name}")
                appendLog("Empty mod folder: ${mod.installPath}")
                updateLastOperationStatus("Added empty mod: ${mod.name}.")
                showToast("Added empty mod: ${mod.name}.")
                refreshDashboard()
            } catch (e: Exception) {
                appendError("Could not add empty mod: ${e.message}", e)
                updateLastOperationStatus("Could not add empty mod: ${e.message}")
                showToast("Could not add empty mod: ${e.message}")
            }
        }
    }

    fun toggleModEnabled(modId: String) {
        withEngine { engine ->
            val mods = engine.getCurrentMods().sortedBy { it.priority }.toMutableList()
            val index = mods.indexOfFirst { it.id == modId }

            if (index == -1) {
                appendError("Could not find mod: $modId", null)
                return@withEngine
            }

            mods[index] = mods[index].copy(enabled = !mods[index].enabled)
            engine.saveCurrentMods(normalizePriorities(mods))
            appendLog("Toggled enabled state for $modId")
            engine.syncPlugins()
            refreshDashboard()
        }
    }

    fun moveModUp(modId: String) {
        withEngine { engine ->
            val mods = engine.getCurrentMods().sortedBy { it.priority }.toMutableList()
            val index = mods.indexOfFirst { it.id == modId }

            if (index <= 0) {
                appendLog("Cannot move up: $modId")
                return@withEngine
            }

            val previous = mods[index - 1]
            mods[index - 1] = mods[index]
            mods[index] = previous

            engine.saveCurrentMods(normalizePriorities(mods))
            appendLog("Moved up: $modId")
            refreshDashboard()
        }
    }

    fun moveModDown(modId: String) {
        withEngine { engine ->
            val mods = engine.getCurrentMods().sortedBy { it.priority }.toMutableList()
            val index = mods.indexOfFirst { it.id == modId }

            if (index == -1 || index >= mods.lastIndex) {
                appendLog("Cannot move down: $modId")
                return@withEngine
            }

            val next = mods[index + 1]
            mods[index + 1] = mods[index]
            mods[index] = next

            engine.saveCurrentMods(normalizePriorities(mods))
            appendLog("Moved down: $modId")
            refreshDashboard()
        }
    }

    /**
     * Moves a mod to a one-based load position. Every mod at or after the
     * requested position shifts down by one, so position 5 becomes the mod's
     * new priority and the previous position 5 becomes position 6.
     */
    fun moveModToPosition(modId: String, requestedPosition: Int) {
        withEngine { engine ->
            val mods = engine.getCurrentMods().sortedBy { it.priority }.toMutableList()
            val index = mods.indexOfFirst { it.id == modId }

            if (index == -1) {
                appendLog("Could not find mod: $modId")
                return@withEngine
            }

            if (requestedPosition !in 1..mods.size) {
                appendLog(
                    "Invalid position $requestedPosition for $modId: " +
                        "valid range is 1..${mods.size}."
                )
                return@withEngine
            }

            val targetIndex = requestedPosition - 1
            if (targetIndex == index) {
                appendLog("Mod $modId is already at position ${targetIndex + 1}.")
                return@withEngine
            }

            val moved = mods.removeAt(index)
            mods.add(targetIndex, moved)

            engine.saveCurrentMods(normalizePriorities(mods))
            appendLog("Moved $modId to position ${targetIndex + 1}")
            refreshDashboard()
        }
    }

    /**
     * Enables or disables every installed mod at once, keeping the current
     * load order. Used by the Disable All / Enable All dashboard buttons.
     */
    fun setAllModsEnabled(enabled: Boolean) {
        withEngine { engine ->
            val mods = engine.getCurrentMods().sortedBy { it.priority }
            if (mods.all { it.enabled == enabled }) {
                appendLog(if (enabled) "All mods are already enabled." else "All mods are already disabled.")
                return@withEngine
            }

            val updated = mods.map { it.copy(enabled = enabled) }
            engine.saveCurrentMods(normalizePriorities(updated))
            appendLog(
                if (enabled) "Enabled all ${updated.size} mods."
                else "Disabled all ${updated.size} mods."
            )
            engine.syncPlugins()
            refreshDashboard()
            showToast(if (enabled) "Enabled all mods." else "Disabled all mods.")
        }
    }

    fun setModsEnabled(modIds: List<String>, enabled: Boolean) {
        withEngine { engine ->
            val selectedIds = modIds.toSet()
            if (selectedIds.isEmpty()) {
                appendLog("No mods were selected for a batch update.")
                return@withEngine
            }
            val mods = engine.getCurrentMods().sortedBy { it.priority }
            val matched = mods.count { it.id in selectedIds }
            if (matched == 0) {
                appendError("No selected mods are still installed.", null)
                return@withEngine
            }
            val updated = mods.map { mod ->
                if (mod.id in selectedIds) mod.copy(enabled = enabled) else mod
            }
            engine.saveCurrentMods(normalizePriorities(updated))
            appendLog(
                if (enabled) "Enabled $matched selected mods."
                else "Disabled $matched selected mods."
            )
            engine.syncPlugins()
            refreshDashboard()
            showToast(if (enabled) "Selected mods enabled." else "Selected mods disabled.")
        }
    }

    fun deleteInstalledMod(modId: String) {
        appendLog("----- Delete Installed Mod Workflow Start -----")
        appendLog("Requested delete for mod: $modId")

        withEngine { engine ->
            try {
                val modName = engine.getCurrentMods().firstOrNull { it.id == modId }?.name ?: modId
                val result = engine.uninstallModAndApplyDiff(modId)

                if (!result.removed) {
                    appendError("Could not remove mod: $modId", null)
                    appendLog("RESULT: FAIL")
                    updateLastOperationStatus("Delete mod failed: could not remove $modId.")
                    showToast("Delete failed: could not remove $modName.")
                    appendLog("----- Delete Installed Mod Workflow End -----")
                    return@withEngine
                }

                appendLog("Deleted mod: ${result.removedModId}")
                appendLog("Deleted installed mod files: ${result.deletedFileCount}")
                appendLog("Deploy again to remove this mod's files from the selected game Data folder.")

                engine.syncPlugins()

                appendLog("RESULT: PASS")
                updateLastOperationStatus("Delete mod succeeded: ${result.removedModId}")
                showToast("Deleted $modName.")
                refreshDashboard()
            } catch (e: Exception) {
                appendError("Delete installed mod workflow failed: ${e.message}", e)
                appendLog("RESULT: FAIL")
                updateLastOperationStatus("Delete mod failed: ${e.message}")
                showToast("Delete failed: ${e.message}")
            }

            appendLog("----- Delete Installed Mod Workflow End -----")
        }
    }

    fun applyModOrder(orderedModIds: List<String>) {
        withEngine { engine ->
            try {
                engine.applyModPriorityOrder(orderedModIds)
                appendLog("Applied dragged mod order.")
                refreshDashboard()
            } catch (e: Exception) {
                appendError("Could not apply dragged mod order: ${e.message}", e)
            }
        }
    }

    private fun normalizePriorities(mods: List<Mod>): List<Mod> {
        return mods.mapIndexed { index, mod ->
            mod.copy(priority = index + 1)
        }
    }
}
