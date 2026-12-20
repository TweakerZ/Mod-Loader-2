package com.modloader.ui.workflow

import com.modloader.engine.model.PluginEntry
import com.modloader.ui.MainActivityUiState
import java.util.concurrent.atomic.AtomicLong

internal class DashboardRefreshCoordinator(
    private val state: MainActivityUiState,
    private val buildResult: ((DashboardRefreshResult) -> Unit) -> DashboardRefreshResult?,
    private val runOnUiThread: (() -> Unit) -> Unit,
    private val appendLog: (String) -> Unit,
    /**
     * Runs the (potentially slow) refresh build. Production passes a background
     * dispatcher so an install never waits for content indexing; tests use the
     * default synchronous dispatcher.
     */
    private val dispatch: ((() -> Unit) -> Unit) = { it() }
) {
    private val refreshRevision = AtomicLong()

    /**
     * Schedules a refresh. The mod and plugin lists are published as soon as the
     * engine has read them (before content indexing and health collection), so a
     * freshly installed mod appears immediately. Returns true once the refresh
     * has been dispatched, not once it has finished.
     */
    fun refresh(): Boolean {
        val revision = refreshRevision.incrementAndGet()
        val context = state.deploymentHealthContextKey()
        dispatch {
            if (revision != refreshRevision.get()) return@dispatch
            runBuild(revision, context)
        }
        return true
    }

    /**
     * Runs the refresh on the calling (background) thread and returns only after
     * content indexing and health collection have finished. Used by mod-list
     * actions so their busy indicator covers the indexing work instead of
     * leaving later taps queued behind it.
     */
    fun refreshBlocking(): Boolean {
        val revision = refreshRevision.incrementAndGet()
        val context = state.deploymentHealthContextKey()
        return runBuild(revision, context)
    }

    private fun runBuild(revision: Long, context: List<String>): Boolean {
        val result = buildResult { base ->
            runOnUiThread {
                if (revision != refreshRevision.get() ||
                    context != state.deploymentHealthContextKey()
                ) {
                    return@runOnUiThread
                }
                publishBase(base)
            }
        } ?: return false
        runOnUiThread {
            if (revision != refreshRevision.get() ||
                context != state.deploymentHealthContextKey()
            ) {
                return@runOnUiThread
            }
            publish(result)
        }
        return true
    }

    /**
     * Publishes the cheap part of a refresh: the mod and plugin lists and the
     * summary. Content indexes, flags, overlaps and deployment health are left
     * untouched until the full result arrives.
     */
    private fun publishBase(result: DashboardRefreshResult) {
        state.visibleMods = result.mods
        state.visiblePlugins = result.plugins
        state.pendingEspPlugins = mergePendingEspPlugins(
            state.pendingEspPlugins,
            result.plugins,
            state.pendingEspHasChanges
        )
        state.summaryText = result.summaryText
        state.pluginMasters = result.pluginMasters
        state.pluginMissingMasters = result.pluginMissingMasters
        state.modForeignGames = result.modForeignGames
        state.pluginLoadAfter = result.pluginLoadAfter
        state.pluginDependencyReport = result.pluginDependencyReport
    }

    private fun publish(result: DashboardRefreshResult) {
        state.deploymentHealth = result.deploymentHealth
        state.deploymentHealthContext = state.deploymentHealthContextKey()
        state.visibleMods = result.mods
        state.visiblePlugins = result.plugins
        state.pendingEspPlugins = mergePendingEspPlugins(
            state.pendingEspPlugins,
            result.plugins,
            state.pendingEspHasChanges
        )
        state.visibleModContentIndexes = result.modContentIndexes
        state.visibleModFlags = result.modFlags
        state.visibleModOverlaps = result.modOverlaps
        state.fileConflicts = result.fileConflicts
        state.summaryText = result.summaryText
        state.pluginMasters = result.pluginMasters
        state.pluginMissingMasters = result.pluginMissingMasters
        state.modForeignGames = result.modForeignGames
        state.pluginLoadAfter = result.pluginLoadAfter
        state.pluginDependencyReport = result.pluginDependencyReport
        appendLog("Dashboard refreshed.")
    }

    /**
     * Keeps the ESP card in sync after installs, deployments, removals and other
     * dashboard refreshes. When there are no unsaved edits the pending list is
     * replaced outright; otherwise unsaved enabled/order edits are preserved for
     * plugins that still exist and newly discovered plugins are appended.
     */
    private fun mergePendingEspPlugins(
        current: List<PluginEntry>,
        incoming: List<PluginEntry>,
        hasPendingChanges: Boolean
    ): List<PluginEntry> {
        if (!hasPendingChanges || current.isEmpty()) return incoming

        val incomingByPath = incoming.associateBy { it.normalizedPath }
        val merged = current.mapNotNull { pending ->
            incomingByPath[pending.normalizedPath]?.let { fresh ->
                pending.copy(
                    pluginName = fresh.pluginName,
                    sourceModId = fresh.sourceModId,
                    sourceModName = fresh.sourceModName,
                    pluginType = fresh.pluginType,
                    sourceType = fresh.sourceType,
                    locked = fresh.locked,
                    filePresentInDataFolder = fresh.filePresentInDataFolder,
                    masters = fresh.masters
                )
            }
        }.toMutableList()

        val knownPaths = current.mapTo(HashSet()) { it.normalizedPath }
        merged += incoming.filterNot { it.normalizedPath in knownPaths }
        return merged
    }
}
