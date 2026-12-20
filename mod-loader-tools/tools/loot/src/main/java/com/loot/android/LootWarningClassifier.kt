package com.loot.android

enum class LootWarningKind { Dirty, MissingMaster, Error, Warning }

data class LootWarningItem(
    val plugin: String,
    val kind: LootWarningKind,
    val type: String,
    val text: String
) {
    fun displayText(): String =
        if (plugin.isBlank()) text else "$plugin: $text"
}

/** Pure classification of libloot messages and local dirty flags. */
object LootWarningClassifier {

    private val dirtyKeywords = listOf(
        "dirty",
        "itm",
        "deleted reference",
        "deleted navmesh",
        "clean with",
        "clean using",
        "should be cleaned"
    )

    private val missingMasterKeywords = listOf(
        "missing master",
        "requires master",
        "master is missing",
        "master missing"
    )

    private val warningKeywords = listOf(
        "warning",
        "error",
        "incompatible",
        "conflict",
        "requires",
        "missing",
        "obsolete",
        "redundant",
        "not compatible"
    )

    fun isDirtyMessage(message: LootMessage): Boolean {
        val text = message.text.lowercase()
        return dirtyKeywords.any { text.contains(it) }
    }

    fun isRelevant(message: LootMessage): Boolean {
        val type = normalizeType(message.type)
        if (type == "warn" || type == "warning" || type == "error") return true
        val text = message.text.lowercase()
        return dirtyKeywords.any { text.contains(it) } ||
            missingMasterKeywords.any { text.contains(it) } ||
            warningKeywords.any { text.contains(it) }
    }

    fun kindFor(message: LootMessage): LootWarningKind {
        val text = message.text.lowercase()
        if (dirtyKeywords.any { text.contains(it) }) return LootWarningKind.Dirty
        if (missingMasterKeywords.any { text.contains(it) } ||
            (text.contains("master") && (text.contains("missing") || text.contains("require")))
        ) {
            return LootWarningKind.MissingMaster
        }
        return if (normalizeType(message.type) == "error") {
            LootWarningKind.Error
        } else {
            LootWarningKind.Warning
        }
    }

    fun classify(
        messages: List<LootMessage>,
        userDirtyPlugins: Set<String> = emptySet()
    ): List<LootWarningItem> {
        val items = mutableListOf<LootWarningItem>()
        val seen = mutableSetOf<String>()
        val dirtyPluginsSeen = mutableSetOf<String>()

        messages.forEach { message ->
            if (!isRelevant(message)) return@forEach
            val text = message.text.trim()
            if (text.isEmpty()) return@forEach
            val kind = kindFor(message)
            val plugin = message.plugin.trim()
            val key = "${plugin.lowercase()}|${message.type.lowercase()}|${text.lowercase()}"
            if (seen.add(key)) {
                if (kind == LootWarningKind.Dirty && plugin.isNotEmpty()) {
                    dirtyPluginsSeen += plugin.lowercase()
                }
                items += LootWarningItem(
                    plugin = plugin,
                    kind = kind,
                    type = message.type.trim(),
                    text = text
                )
            }
        }

        userDirtyPlugins
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .forEach { plugin ->
                if (plugin.lowercase() in dirtyPluginsSeen) return@forEach
                val key = "${plugin.lowercase()}|user|dirty"
                if (seen.add(key)) {
                    items += LootWarningItem(
                        plugin = plugin,
                        kind = LootWarningKind.Dirty,
                        type = "user",
                        text = "Marked dirty in local user metadata"
                    )
                }
            }

        return items
    }

    fun missingMasterItem(missing: MissingMaster): LootWarningItem = LootWarningItem(
        plugin = missing.plugin,
        kind = LootWarningKind.MissingMaster,
        type = "master",
        text = "Missing master: ${missing.master}"
    )

    fun cycleItem(cycle: List<String>): LootWarningItem = LootWarningItem(
        plugin = "",
        kind = LootWarningKind.Error,
        type = "cycle",
        text = "Load-after cycle: ${cycle.joinToString(" -> ")}"
    )

    private fun normalizeType(type: String): String =
        type.trim().lowercase().substringAfterLast('.')
}
