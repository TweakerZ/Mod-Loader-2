package com.loot.android

import java.util.PriorityQueue

data class MissingMaster(val plugin: String, val master: String)

data class OrderResolution(
    val order: List<String>,
    val warnings: List<String>,
    val cycles: List<List<String>>,
    val missingMasters: List<MissingMaster>,
    val ignoredRules: List<String>,
    val appliedUserRules: Int
)

/**
 * Deterministic post-sort pass for local user metadata. libloot still sorts
 * the bulk of the load order; this pass enforces local load-after rules,
 * group/priority hints, TES4 master ordering and locked official plugin order,
 * without ever writing outside the caller's lists.
 */
object PluginOrderResolver {

    fun resolve(
        gameId: String,
        baseOrder: List<String>,
        mastersByPlugin: Map<String, List<String>>,
        userMetadata: Map<String, UserPluginMetadata>
    ): OrderResolution {
        val canonical = LinkedHashMap<String, String>()
        baseOrder.forEach { raw ->
            val name = raw.trim()
            if (name.isNotEmpty()) canonical.putIfAbsent(name.lowercase(), name)
        }
        if (canonical.isEmpty()) {
            return OrderResolution(
                order = emptyList(),
                warnings = emptyList(),
                cycles = emptyList(),
                missingMasters = emptyList(),
                ignoredRules = emptyList(),
                appliedUserRules = 0
            )
        }

        val indexByLower = canonical.keys.withIndex().associate { it.value to it.index }
        val normalizedMetadata = userMetadata.entries.associate {
            it.key.trim().lowercase() to it.value.normalized()
        }
        val normalizedMasters = mastersByPlugin.entries.associate {
            it.key.trim().lowercase() to it.value
        }
        val lockedRules = OfficialPluginRules.lockedRules(gameId)
            .associateBy { it.pluginName.lowercase() }

        val warnings = mutableListOf<String>()
        val ignored = mutableListOf<String>()
        val cycles = mutableListOf<List<String>>()
        val missing = mutableListOf<MissingMaster>()

        fun addWarning(message: String) {
            if (message !in warnings) warnings += message
        }

        fun addIgnored(message: String) {
            if (message !in ignored) ignored += message
        }

        val adjacency = canonical.keys.associateWithTo(LinkedHashMap()) { linkedSetOf<String>() }
        val indegree = canonical.keys.associateWithTo(LinkedHashMap()) { 0 }

        fun addEdge(from: String, to: String) {
            if (from == to) return
            if (adjacency.getValue(from).add(to)) {
                indegree[to] = indegree.getValue(to) + 1
            }
        }

        // Locked official plugins keep their fixed relative order.
        val lockedPresent = canonical.keys
            .filter { lockedRules.containsKey(it) }
            .sortedWith(
                compareBy<String> { lockedRules.getValue(it).orderRank }
                    .thenBy { indexByLower.getValue(it) }
            )
        for (index in 0 until lockedPresent.size - 1) {
            addEdge(lockedPresent[index], lockedPresent[index + 1])
        }

        // TES4 masters always load before their dependents.
        for (lower in canonical.keys) {
            val pluginName = canonical.getValue(lower)
            val masters = normalizedMasters[lower].orEmpty()
            for (rawMaster in masters) {
                val master = rawMaster.trim()
                if (master.isEmpty() || master.equals(pluginName, ignoreCase = true)) continue
                val masterLower = master.lowercase()
                if (masterLower !in canonical) {
                    if (missing.none {
                            it.plugin.equals(pluginName, ignoreCase = true) &&
                                it.master.equals(master, ignoreCase = true)
                        }
                    ) {
                        missing += MissingMaster(pluginName, master)
                        addWarning("Missing master: $pluginName requires $master")
                    }
                    continue
                }
                addEdge(masterLower, lower)
            }
        }

        var appliedUserRules = 0

        // Local load-after rules are added in input order. Rules that would
        // create a cycle are skipped and reported instead of corrupting order.
        for (lower in canonical.keys) {
            val metadata = normalizedMetadata[lower] ?: continue
            val pluginName = canonical.getValue(lower)
            val lockedRule = lockedRules[lower]

            for (rawTarget in metadata.loadAfter) {
                val target = rawTarget.trim()
                if (target.isEmpty()) continue
                if (target.equals(pluginName, ignoreCase = true)) {
                    val cycle = listOf(pluginName)
                    if (cycle !in cycles) cycles += cycle
                    addWarning("Load-after cycle: $pluginName -> $pluginName")
                    addIgnored("$pluginName cannot load after itself")
                    continue
                }

                val targetLower = target.lowercase()
                val targetName = canonical[targetLower]
                if (targetName == null) {
                    addIgnored("$pluginName loads after $targetName (not installed)")
                    continue
                }

                if (lockedRule != null) {
                    val targetRule = lockedRules[targetLower]
                    val ignoredMessage = when {
                        targetRule == null ->
                            "$pluginName is a locked official plugin; load-after $targetName ignored"
                        targetRule.orderRank >= lockedRule.orderRank ->
                            "$pluginName keeps official order; conflicting load-after $targetName ignored"
                        else -> null
                    }
                    if (ignoredMessage != null) {
                        addIgnored(ignoredMessage)
                        addWarning(ignoredMessage)
                    } else {
                        // Already implied by the locked official chain.
                        appliedUserRules++
                    }
                    continue
                }

                val cyclePath = findPath(lower, targetLower, adjacency, indexByLower)
                if (cyclePath != null) {
                    val cycleNames = (cyclePath + lower).map { canonical.getValue(it) }
                    if (cycleNames !in cycles) cycles += cycleNames
                    addWarning("Load-after cycle: ${cycleNames.joinToString(" -> ")}")
                    addIgnored("$pluginName load after $targetName ignored (cycle)")
                    continue
                }

                addEdge(targetLower, lower)
                appliedUserRules++
            }
        }

        val order = topologicalOrder(
            canonical = canonical,
            adjacency = adjacency,
            indegree = indegree,
            indexByLower = indexByLower,
            metadataByLower = normalizedMetadata,
            lockedRules = lockedRules,
            onCycle = { cycleNames ->
                if (cycleNames !in cycles) cycles += cycleNames
                addWarning("Dependency cycle: ${cycleNames.joinToString(" -> ")}")
            }
        )

        return OrderResolution(
            order = order,
            warnings = warnings,
            cycles = cycles,
            missingMasters = missing,
            ignoredRules = ignored,
            appliedUserRules = appliedUserRules
        )
    }

    private data class GroupKey(val rank: Int, val name: String)

    private data class OrderKey(
        val locked: Int,
        val lockedRank: Int,
        val groupRank: Int,
        val groupName: String,
        val priority: Int,
        val originalIndex: Int
    )

    private fun topologicalOrder(
        canonical: LinkedHashMap<String, String>,
        adjacency: Map<String, Set<String>>,
        indegree: MutableMap<String, Int>,
        indexByLower: Map<String, Int>,
        metadataByLower: Map<String, UserPluginMetadata>,
        lockedRules: Map<String, OfficialPluginRule>,
        onCycle: (List<String>) -> Unit
    ): List<String> {
        fun keyFor(lower: String): OrderKey {
            val lockedRule = lockedRules[lower]
            if (lockedRule != null) {
                return OrderKey(
                    locked = 0,
                    lockedRank = lockedRule.orderRank,
                    groupRank = 0,
                    groupName = "",
                    priority = 0,
                    originalIndex = indexByLower.getValue(lower)
                )
            }
            val metadata = metadataByLower[lower]
            val group = groupKey(metadata?.group.orEmpty())
            return OrderKey(
                locked = 1,
                lockedRank = 0,
                groupRank = group.rank,
                groupName = group.name,
                priority = metadata?.priority ?: 0,
                originalIndex = indexByLower.getValue(lower)
            )
        }

        val comparator = Comparator<String> { a, b ->
            val ka = keyFor(a)
            val kb = keyFor(b)
            compareValuesBy(
                ka, kb,
                { it.locked },
                { it.lockedRank },
                { it.groupRank },
                { it.groupName },
                { it.priority },
                { it.originalIndex }
            )
        }

        val remainingIndegree = indegree.toMutableMap()
        val queue = PriorityQueue(comparator)
        canonical.keys.filter { remainingIndegree.getValue(it) == 0 }.forEach(queue::add)

        val result = mutableListOf<String>()
        val emitted = mutableSetOf<String>()
        while (queue.isNotEmpty()) {
            val next = queue.remove()
            if (!emitted.add(next)) continue
            result += canonical.getValue(next)
            adjacency[next].orEmpty()
                .sortedBy { indexByLower[it] ?: Int.MAX_VALUE }
                .forEach { neighbor ->
                    val updated = remainingIndegree.getValue(neighbor) - 1
                    remainingIndegree[neighbor] = updated
                    if (updated == 0) queue.add(neighbor)
                }
        }

        if (emitted.size < canonical.size) {
            val remaining = canonical.keys.filter { it !in emitted }
            val cycle = findCycleInSubgraph(remaining, adjacency, indexByLower)
            if (cycle != null) onCycle(cycle.map { canonical.getValue(it) })
            remaining.sortedWith(comparator).forEach { lower ->
                if (emitted.add(lower)) result += canonical.getValue(lower)
            }
        }

        return result
    }

    private fun groupKey(rawGroup: String): GroupKey {
        val group = rawGroup.trim().lowercase()
        return when (group) {
            "", "default" -> GroupKey(0, "")
            "early" -> GroupKey(-30, group)
            "base" -> GroupKey(-20, group)
            "dlc" -> GroupKey(-10, group)
            "patches" -> GroupKey(10, group)
            "late" -> GroupKey(20, group)
            else -> GroupKey(5, group)
        }
    }

    private fun findPath(
        from: String,
        to: String,
        adjacency: Map<String, Set<String>>,
        indexByLower: Map<String, Int>
    ): List<String>? {
        if (from == to) return listOf(from)
        val previous = LinkedHashMap<String, String>()
        val queue = ArrayDeque<String>()
        queue.add(from)
        previous[from] = from

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val neighbors = adjacency[node].orEmpty()
                .sortedBy { indexByLower[it] ?: Int.MAX_VALUE }
            for (next in neighbors) {
                if (previous.containsKey(next)) continue
                previous[next] = node
                if (next == to) {
                    val path = mutableListOf<String>()
                    var cursor = to
                    while (cursor != from) {
                        path += cursor
                        cursor = previous.getValue(cursor)
                    }
                    path += from
                    path.reverse()
                    return path
                }
                queue.add(next)
            }
        }
        return null
    }

    private fun findCycleInSubgraph(
        remaining: List<String>,
        adjacency: Map<String, Set<String>>,
        indexByLower: Map<String, Int>
    ): List<String>? {
        val remainingSet = remaining.toSet()
        val state = mutableMapOf<String, Int>()
        val stack = mutableListOf<String>()

        fun dfs(node: String): List<String>? {
            state[node] = 1
            stack += node
            val neighbors = adjacency[node].orEmpty()
                .filter { it in remainingSet }
                .sortedBy { indexByLower[it] ?: Int.MAX_VALUE }
            for (next in neighbors) {
                when (state[next] ?: 0) {
                    0 -> dfs(next)?.let { return it }
                    1 -> {
                        val start = stack.indexOf(next)
                        return stack.subList(start, stack.size).toList() + next
                    }
                }
            }
            stack.removeAt(stack.lastIndex)
            state[node] = 2
            return null
        }

        val sortedNodes = remaining.sortedBy { indexByLower[it] ?: Int.MAX_VALUE }
        for (node in sortedNodes) {
            if ((state[node] ?: 0) == 0) {
                dfs(node)?.let { return it }
            }
        }
        return null
    }
}
