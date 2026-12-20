package com.loot.android

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Per-plugin user metadata stored locally under the app's files directory. */
data class UserPluginMetadata(
    val loadAfter: List<String> = emptyList(),
    val group: String = "",
    val priority: Int? = null,
    val dirty: Boolean = false
) {
    val isEmpty: Boolean
        get() = loadAfter.isEmpty() && group.isBlank() && priority == null && !dirty

    fun normalized(): UserPluginMetadata = copy(
        loadAfter = loadAfter
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() },
        group = group.trim()
    )
}

/** All local metadata documents, keyed by game id then plugin filename. */
data class LootUserMetadata(
    val games: Map<String, Map<String, UserPluginMetadata>> = emptyMap()
) {
    fun pluginsFor(gameId: String): Map<String, UserPluginMetadata> =
        games.entries.firstOrNull { it.key.equals(gameId, ignoreCase = true) }?.value.orEmpty()

    fun metadataFor(gameId: String, pluginName: String): UserPluginMetadata? =
        pluginsFor(gameId).entries
            .firstOrNull { it.key.equals(pluginName, ignoreCase = true) }
            ?.value

    fun withPlugin(gameId: String, pluginName: String, metadata: UserPluginMetadata): LootUserMetadata {
        val trimmedName = pluginName.trim()
        if (trimmedName.isEmpty()) return this

        val normalized = metadata.normalized()
        val gameKey = games.keys.firstOrNull { it.equals(gameId, ignoreCase = true) } ?: gameId.trim()
        val plugins = games[gameKey].orEmpty().toMutableMap()
        plugins.keys.filter { it.equals(trimmedName, ignoreCase = true) }.forEach(plugins::remove)

        if (!normalized.isEmpty) plugins[trimmedName] = normalized

        val updatedGames = games.toMutableMap()
        if (plugins.isEmpty()) updatedGames.remove(gameKey) else updatedGames[gameKey] = plugins
        return copy(games = updatedGames)
    }
}

/** JSON persistence for [LootUserMetadata]. Corrupt or missing files read as empty. */
class UserMetadataStore(private val file: File) {

    fun exists(): Boolean = file.isFile

    fun load(): LootUserMetadata {
        if (!file.isFile) return LootUserMetadata()

        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val gamesObject = root.optJSONObject("games") ?: return LootUserMetadata()
            val games = mutableMapOf<String, Map<String, UserPluginMetadata>>()

            val gameNames = gamesObject.keys()
            while (gameNames.hasNext()) {
                val gameName = gameNames.next()
                val pluginsObject = gamesObject.optJSONObject(gameName) ?: continue
                val plugins = mutableMapOf<String, UserPluginMetadata>()

                val pluginNames = pluginsObject.keys()
                while (pluginNames.hasNext()) {
                    val pluginName = pluginNames.next()
                    val pluginObject = pluginsObject.optJSONObject(pluginName) ?: continue
                    val metadata = parsePluginMetadata(pluginObject).normalized()
                    if (!metadata.isEmpty) plugins[pluginName] = metadata
                }

                if (plugins.isNotEmpty()) games[gameName] = plugins
            }

            LootUserMetadata(games)
        }.getOrDefault(LootUserMetadata())
    }

    fun save(document: LootUserMetadata) {
        val parent = file.absoluteFile.parentFile ?: File(".")
        if (!parent.isDirectory && !parent.mkdirs()) {
            throw java.io.IOException("Could not create ${parent.path}")
        }

        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)

        val gamesObject = JSONObject()
        document.games.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (gameId, plugins) ->
            val pluginsObject = JSONObject()
            plugins.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (pluginName, metadata) ->
                val pluginObject = JSONObject()
                val afterArray = JSONArray()
                metadata.loadAfter.forEach(afterArray::put)
                pluginObject.put("loadAfter", afterArray)
                pluginObject.put("group", metadata.group)
                if (metadata.priority != null) pluginObject.put("priority", metadata.priority)
                pluginObject.put("dirty", metadata.dirty)
                pluginsObject.put(pluginName, pluginObject)
            }
            gamesObject.put(gameId, pluginsObject)
        }
        root.put("games", gamesObject)

        val text = root.toString(2)
        val temp = File(parent, "${file.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            temp.delete()
        }
    }

    fun updatePlugin(gameId: String, pluginName: String, metadata: UserPluginMetadata): LootUserMetadata {
        val updated = load().withPlugin(gameId, pluginName, metadata)
        save(updated)
        return updated
    }

    fun metadataFor(gameId: String, pluginName: String): UserPluginMetadata? =
        load().metadataFor(gameId, pluginName)

    private fun parsePluginMetadata(obj: JSONObject): UserPluginMetadata {
        val after = mutableListOf<String>()
        val array = obj.optJSONArray("loadAfter")
        if (array != null) {
            for (index in 0 until array.length()) {
                val name = array.optString(index).trim()
                if (name.isNotEmpty()) after += name
            }
        }

        val priority = if (obj.has("priority") && !obj.isNull("priority")) {
            obj.optInt("priority")
        } else {
            null
        }

        return UserPluginMetadata(
            loadAfter = after,
            group = obj.optString("group").trim(),
            priority = priority,
            dirty = obj.optBoolean("dirty", false)
        )
    }

    companion object {
        const val FILE_NAME = "loot-user-metadata.json"
        const val SCHEMA_VERSION = 1
    }
}

/**
 * Builds a minimal LOOT userlist YAML from local load-after rules so libloot
 * can also consider them during sorting. Group/priority hints are applied by
 * [PluginOrderResolver] because they are local hints, not masterlist groups.
 */
object UserMetadataYaml {

    fun build(
        metadataByPlugin: Map<String, UserPluginMetadata>,
        presentPlugins: Set<String>? = null,
        skippedPlugins: Set<String> = emptySet()
    ): String? {
        val presentLower = presentPlugins?.mapTo(mutableSetOf()) { it.lowercase() }
        val skippedLower = skippedPlugins.mapTo(mutableSetOf()) { it.lowercase() }

        val entries = metadataByPlugin
            .mapValues { it.value.normalized() }
            .filterKeys { it.lowercase() !in skippedLower }
            .filterKeys { presentLower == null || it.lowercase() in presentLower }
            .mapValues { (pluginName, metadata) ->
                metadata.loadAfter
                    .filter { !it.equals(pluginName, ignoreCase = true) }
                    .filter { presentLower == null || it.lowercase() in presentLower }
                    .distinctBy { it.lowercase() }
            }
            .filterValues { it.isNotEmpty() }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)

        if (entries.isEmpty()) return null

        return buildString {
            appendLine("plugins:")
            entries.forEach { (pluginName, targets) ->
                appendLine("  - name: '${yamlQuote(pluginName)}'")
                appendLine("    after:")
                targets.forEach { target ->
                    appendLine("      - '${yamlQuote(target)}'")
                }
            }
        }
    }

    private fun yamlQuote(value: String): String = value.replace("'", "''")
}
