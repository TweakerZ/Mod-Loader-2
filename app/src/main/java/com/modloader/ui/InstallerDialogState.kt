package com.modloader.ui

import com.modloader.engine.install.ExistingModAction
import com.modloader.engine.install.InstallCancellationSignal
import com.modloader.engine.install.ManualLayoutInventory
import com.modloader.engine.install.ManualLayoutProposal

/** Session-only choices. Never restored as a live installer after process death. */
data class InstallerDialogState(
    val modName: String = "",
    val busy: Boolean = false,
    val page: InstallerPage = InstallerPage.NAME,
    /** Index of the currently shown FOMOD install step within visibleSteps. */
    val currentStepIndex: Int = 0,
    /** Shown as a warning banner on the name page when a mod with this name already exists. */
    val existingModWarning: Boolean = false,
    val proposal: ManualLayoutProposal? = null,
    val expanded: Set<String> = emptySet(),
    val selectedFolder: String? = null,
    val rows: List<ManualInstallerRow> = emptyList(),
    val error: String? = null,
    val layoutError: String? = null,
    val recognized: Boolean = false,
    val showUnrecognized: Boolean = false,
    val showExisting: Boolean = false,
    val allowUnrecognized: Boolean = false,
    val existingAction: ExistingModAction = ExistingModAction.ASK,
    /** Destination folders a file can be moved into (relative to the mod root). */
    val destinationFolders: List<String> = emptyList()
)

enum class InstallerPage { NAME, OPTIONS, FILES }

data class ManualInstallerRow(
    val path: String,
    val directory: Boolean,
    val depth: Int,
    val included: Boolean,
    val partial: Boolean,
    val enabled: Boolean,
    /** Destination override when the user moved or renamed this file, else null. */
    val destination: String? = null
)

sealed interface InstallerDialogAction {
    data class Name(val value: String) : InstallerDialogAction
    data object ChooseFiles : InstallerDialogAction
    data object Back : InstallerDialogAction
    data object StepBack : InstallerDialogAction
    data object StepNext : InstallerDialogAction
    data class Expand(val path: String) : InstallerDialogAction
    data class SelectFolder(val path: String) : InstallerDialogAction
    data class Include(val path: String, val included: Boolean) : InstallerDialogAction
    data class Root(val path: String) : InstallerDialogAction
    data class Rename(val path: String, val newName: String) : InstallerDialogAction
    data class MoveUp(val path: String) : InstallerDialogAction
    data class MoveTo(val path: String, val targetDirectory: String) : InstallerDialogAction
    data class NewFolder(val folderPath: String) : InstallerDialogAction
    data object Install : InstallerDialogAction
    data object InstallAnyway : InstallerDialogAction
    data class Existing(val action: ExistingModAction) : InstallerDialogAction
    data object DismissConfirmation : InstallerDialogAction
}

/** Pure projection, calculated with validation on the session worker, not in composition. */
internal fun manualInstallerRows(
    inventory: ManualLayoutInventory,
    proposal: ManualLayoutProposal,
    expanded: Set<String>,
    signal: InstallCancellationSignal = InstallCancellationSignal.NONE
): List<ManualInstallerRow> {
    val partial = hashSetOf<String>()
    proposal.excludedPaths.forEach { excluded ->
        var parent = excluded.substringBeforeLast('/', "")
        while (parent.isNotEmpty()) {
            partial.add(parent)
            parent = parent.substringBeforeLast('/', "")
        }
    }
    return inventory.entries.mapNotNull { entry ->
        signal.throwIfCancellationRequested()
        val prefix = proposal.rootPath.takeIf { it.isNotEmpty() }?.plus("/") ?: ""
        if (!entry.path.startsWith(prefix) || entry.path == proposal.rootPath) return@mapNotNull null
        val relative = entry.path.removePrefix(prefix)
        var ancestor = entry.path.substringBeforeLast('/', "")
        var visible = true
        var excludedParent = false
        while (ancestor.isNotEmpty() && ancestor != proposal.rootPath) {
            if (ancestor !in expanded) visible = false
            if (ancestor in proposal.excludedPaths) excludedParent = true
            ancestor = ancestor.substringBeforeLast('/', "")
        }
        if (!visible) null else ManualInstallerRow(entry.path, entry.directory,
            relative.count { it == '/' }, !excludedParent && entry.path !in proposal.excludedPaths,
            entry.path in partial, !excludedParent,
            destination = if (entry.directory) null else proposal.destinations[entry.path])
    }
}
