package com.modloader.ui.workflow

import com.modloader.engine.model.Mod

internal class ModActionWorkflowController(
    private val runInBackground: (() -> Unit) -> Unit,
    private val onToggleModEnabled: (String) -> Unit,
    private val onMoveModUp: (String) -> Unit,
    private val onMoveModDown: (String) -> Unit,
    private val onMoveModToPosition: (String, Int) -> Unit,
    private val onSetAllModsEnabled: (Boolean) -> Unit,
    private val onSetModsEnabled: (List<String>, Boolean) -> Unit = { _, _ -> },
    private val onRequestDeleteMod: (Mod) -> Unit,
    private val onViewModFiles: (String) -> Unit,
    private val onApplyModOrder: (List<String>) -> Unit,
    private val onAddEmptyMod: (String) -> Unit = {}
) {

    fun addEmptyMod(name: String) {
        runInBackground {
            onAddEmptyMod(name)
        }
    }

    fun toggleMod(modId: String) {
        runInBackground {
            onToggleModEnabled(modId)
        }
    }

    fun moveModUp(modId: String) {
        runInBackground {
            onMoveModUp(modId)
        }
    }

    fun moveModDown(modId: String) {
        runInBackground {
            onMoveModDown(modId)
        }
    }

    fun moveModToPosition(modId: String, position: Int) {
        runInBackground {
            onMoveModToPosition(modId, position)
        }
    }

    fun disableAllMods() {
        runInBackground {
            onSetAllModsEnabled(false)
        }
    }

    fun enableAllMods() {
        runInBackground {
            onSetAllModsEnabled(true)
        }
    }

    fun setModsEnabled(modIds: List<String>, enabled: Boolean) {
        runInBackground {
            onSetModsEnabled(modIds, enabled)
        }
    }

    fun requestDeleteMod(mod: Mod) {
        onRequestDeleteMod(mod)
    }

    fun viewModFiles(modId: String) {
        runInBackground {
            onViewModFiles(modId)
        }
    }

    fun applyModOrder(orderedModIds: List<String>) {
        runInBackground {
            onApplyModOrder(orderedModIds)
        }
    }
}