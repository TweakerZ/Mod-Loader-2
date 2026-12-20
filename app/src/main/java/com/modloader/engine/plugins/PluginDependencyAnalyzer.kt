package com.modloader.engine.plugins

import com.modloader.engine.model.PluginEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.PriorityQueue

/** Problems found while reasoning about plugin masters and load-after rules. */
data class PluginDependencyReport(
    val missingMasters: Map<String, List<String>> = emptyMap(),
    val cycles: List<List<String>> = emptyList(),
    val loadAfterViolations: List<String> = emptyList()
) {
    val hasIssues: Boolean
        get() = missingMasters.isNotEmpty() || cycles.isNotEmpty() || loadAfterViolations.isNotEmpty()

    fun toSummary(): String = buildString {
        if (missingMasters.isNotEmpty()) {
            appendLine("Missing masters:")
            missingMasters.forEach { (path, missing) ->
                val name = path.substringAfterLast('/')
                appendLine("  - $name needs ${missing.joinToString(", ")}")
            }
        }
        if (cycles.isNotEmpty()) {
            appendLine("Master/load-after cycles:")
            cycles.forEach { cycle ->
                appendLine("  - ${cycle.joinToString(" -> ")}")
            }
        }
        if (loadAfterViolations.isNotEmpty()) {
            appendLine("Load-after rule violations:")
            loadAfterViolations.forEach { appendLine("  - $it") }
        }
        if (!hasIssues) appendLine("No plugin dependency issues found.")
    }.trimEnd()
}

/**
 * Pure plugin-order analysis: missing masters, dependency cycles, load-after
 * rules and a deterministic one-click sort. Locked/official plugins are pinned
 * first in the game's official order; non-official plugins follow, ordered by
 * masters first and then by user load-after rules while preserving their
 * previous relative order when no rule constrains them.
 */
class PluginDependencyAnalyzer(
    private val gamePluginRules: GamePluginRules = GamePluginRules()
) {

    fun analyze(
        plugins: List<PluginEntry>,
        loadAfter: Map<String, List<String>> = emptyMap()
    ): PluginDependencyReport {
        val presentNames = pluginNames(plugins)
        val missing = plugins
            .filter { it.enabled && it.masters.isNotEmpty() }
            .mapNotNull { plugin ->
                val absent = plugin.masters.filter { it.trim().lowercase() !in presentNames }
                if (absent.isEmpty()) null else plugin.normalizedPath to absent
            }
            .toMap()

        val edges = linkedMapOf<String, MutableSet<String>>()
        plugins.forEach { plugin ->
            val name = pluginKey(plugin)
            val targets = edges.getOrPut(name) { linkedSetOf() }
            plugin.masters.forEach { master ->
                val masterKey = master.trim().lowercase()
                if (masterKey.isNotBlank() && masterKey in presentNames) targets += masterKey
            }
            loadAfterTargets(plugin, loadAfter).forEach { target ->
                if (target in presentNames) targets += target
            }
        }
        val cycles = findCycles(edges)

        val indexByName = plugins.withIndex().associate { (index, plugin) ->
            pluginKey(plugin) to index
        }
        val violations = mutableListOf<String>()
        plugins.forEach { plugin ->
            loadAfterTargets(plugin, loadAfter).forEach { target ->
                val targetIndex = indexByName[target]
                val pluginIndex = indexByName[pluginKey(plugin)] ?: return@forEach
                when {
                    targetIndex == null ->
                        violations += "${plugin.pluginName} should load after $target, which is not installed"
                    targetIndex >= pluginIndex ->
                        violations += "${plugin.pluginName} should load after $target"
                }
            }
        }

        return PluginDependencyReport(
            missingMasters = missing,
            cycles = cycles,
            loadAfterViolations = violations
        )
    }

    fun sort(
        gameId: String,
        plugins: List<PluginEntry>,
        loadAfter: Map<String, List<String>> = emptyMap()
    ): List<PluginEntry> {
        val officialOrdered = gamePluginRules.applyOfficialRules(gameId, plugins)
        val official = officialOrdered.filter {
            gamePluginRules.findRule(gameId, it.pluginName) != null
        }
        val movable = officialOrdered.filter {
            gamePluginRules.findRule(gameId, it.pluginName) == null
        }
        if (movable.isEmpty()) return officialOrdered

        return official + sortMovable(movable, loadAfter)
    }

    private fun sortMovable(
        plugins: List<PluginEntry>,
        loadAfter: Map<String, List<String>>
    ): List<PluginEntry> {
        val keyByIndex = plugins.map(::pluginKey)
        val indexByKey = keyByIndex.withIndex().associate { (index, key) -> key to index }
        val dependencies = mutableMapOf<Int, MutableSet<Int>>()
        val dependents = mutableMapOf<Int, MutableList<Int>>()

        plugins.forEachIndexed { index, plugin ->
            val prereqs = linkedSetOf<Int>()
            plugin.masters.forEach { master ->
                indexByKey[master.trim().lowercase()]?.let { if (it != index) prereqs += it }
            }
            loadAfterTargets(plugin, loadAfter).forEach { target ->
                indexByKey[target]?.let { if (it != index) prereqs += it }
            }
            dependencies[index] = prereqs
            prereqs.forEach { prereq ->
                dependents.getOrPut(prereq) { mutableListOf() } += index
            }
        }

        val remaining = dependencies.mapValues { it.value.size }.toMutableMap()
        val ready = PriorityQueue<Int>()
        plugins.indices.filter { remaining[it] == 0 }.forEach(ready::add)

        val ordered = mutableListOf<PluginEntry>()
        while (ready.isNotEmpty()) {
            val index = ready.poll() ?: break
            ordered += plugins[index]
            dependents[index].orEmpty().forEach { dependent ->
                val left = (remaining[dependent] ?: 1) - 1
                remaining[dependent] = left
                if (left == 0) ready += dependent
            }
        }

        // A cycle leaves plugins unplaced. Keep their previous relative order so
        // the sort is still deterministic and the analyzer can report the cycle.
        if (ordered.size < plugins.size) {
            val placed = ordered.toSet()
            plugins.filter { it !in placed }.forEach(ordered::add)
        }
        return ordered
    }

    private fun findCycles(edges: Map<String, Set<String>>): List<List<String>> {
        val state = mutableMapOf<String, Int>()
        val stack = mutableListOf<String>()
        val cycles = mutableListOf<List<String>>()
        val seenCycleKeys = mutableSetOf<String>()

        fun visit(node: String) {
            state[node] = 1
            stack += node
            edges[node].orEmpty().forEach { next ->
                when (state[next] ?: 0) {
                    0 -> visit(next)
                    1 -> {
                        val start = stack.indexOf(next).coerceAtLeast(0)
                        val cycle = stack.subList(start, stack.size).toList() + next
                        val signature = cycle.dropLast(1).map { it.lowercase() }.sorted().joinToString("|")
                        if (seenCycleKeys.add(signature)) cycles += cycle
                    }
                }
            }
            stack.removeAt(stack.lastIndex)
            state[node] = 2
        }

        edges.keys.forEach { if ((state[it] ?: 0) == 0) visit(it) }
        return cycles
    }

    private fun pluginKey(plugin: PluginEntry): String {
        val base = plugin.normalizedPath.substringAfterLast('/').ifBlank { plugin.pluginName }
        return base.trim().lowercase()
    }

    private fun pluginNames(plugins: List<PluginEntry>): Set<String> = buildSet {
        plugins.forEach { plugin ->
            add(pluginKey(plugin))
            add(plugin.pluginName.trim().lowercase())
        }
    }

    private fun loadAfterTargets(
        plugin: PluginEntry,
        loadAfter: Map<String, List<String>>
    ): List<String> {
        val direct = loadAfter[plugin.normalizedPath]
            ?: loadAfter[plugin.pluginName]
            ?: loadAfter.entries.firstOrNull { (key, _) ->
                key.substringAfterLast('/').equals(pluginKey(plugin), ignoreCase = true)
            }?.value
        return direct.orEmpty()
            .mapNotNull(::normalizeTarget)
            .distinct()
    }

    companion object {
        fun normalizeTarget(raw: String): String? {
            val cleaned = raw.trim().trim('"', '\'').replace('\\', '/')
            if (cleaned.isBlank()) return null
            return cleaned.substringAfterLast('/').trim().lowercase().takeIf { it.isNotBlank() }
        }

        fun parseRuleTargets(raw: String): List<String> =
            raw.split(',', '\n', ';')
                .mapNotNull(::normalizeTarget)
                .distinct()
    }
}

/** Per-profile user load-after metadata, keyed by plugin normalized path. */
class PluginLoadAfterRepository(private val file: File) {

    @Synchronized
    fun load(): Map<String, List<String>> {
        if (!file.exists()) return emptyMap()
        return try {
            val root = JSONObject(file.readText())
            val result = linkedMapOf<String, List<String>>()
            root.keys().forEach { key ->
                val array = root.optJSONArray(key) ?: return@forEach
                val values = (0 until array.length()).mapNotNull { index ->
                    PluginDependencyAnalyzer.normalizeTarget(array.optString(index))
                }.distinct()
                if (values.isNotEmpty()) result[key] = values
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun save(rules: Map<String, List<String>>) {
        val root = JSONObject()
        rules.forEach { (key, targets) ->
            val normalized = targets.mapNotNull(PluginDependencyAnalyzer::normalizeTarget).distinct()
            if (normalized.isNotEmpty()) {
                root.put(key, JSONArray().apply { normalized.forEach(::put) })
            }
        }
        file.parentFile?.mkdirs()
        file.writeText(root.toString(2))
    }

    @Synchronized
    fun setRule(pluginKey: String, targets: List<String>): Map<String, List<String>> {
        val updated = load().toMutableMap()
        val normalized = targets.mapNotNull(PluginDependencyAnalyzer::normalizeTarget).distinct()
        if (normalized.isEmpty()) updated.remove(pluginKey) else updated[pluginKey] = normalized
        save(updated)
        return updated
    }
}
