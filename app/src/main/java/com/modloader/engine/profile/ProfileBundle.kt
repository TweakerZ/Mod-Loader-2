package com.modloader.engine.profile

import com.modloader.engine.data.ModStateRepository
import com.modloader.engine.data.PluginListRepository
import com.modloader.engine.io.ProfileStoragePaths
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.plugins.PluginLoadAfterRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Portable profile metadata: settings, mod order, plugin order and load-after
 * rules. Mod files themselves are not embedded; the state writer reuses local
 * mod folders when they already exist for the same mod id.
 */
data class ProfileBundle(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtEpochMillis: Long,
    val profile: ProfileBundleSettings,
    val mods: List<ProfileBundleMod>,
    val plugins: List<ProfileBundlePlugin>,
    val pluginLoadAfter: Map<String, List<String>>
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}

data class ProfileBundleSettings(
    val profileName: String,
    val gameId: String,
    val gameDisplayName: String,
    val realDeployEnabled: Boolean,
    val targetDataPath: String = "",
    val targetRootPath: String = "",
    val iniPresetId: String? = null
)

data class ProfileBundleMod(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val priority: Int,
    val modType: String
)

data class ProfileBundlePlugin(
    val normalizedPath: String,
    val pluginName: String,
    val sourceModId: String,
    val sourceModName: String,
    val enabled: Boolean,
    val priority: Int,
    val pluginType: String,
    val masters: List<String> = emptyList()
)

object ProfileBundleCodec {
    fun encode(bundle: ProfileBundle): String {
        require(bundle.schemaVersion == ProfileBundle.SCHEMA_VERSION)
        val root = JSONObject().apply {
            put("schemaVersion", bundle.schemaVersion)
            put("exportedAtEpochMillis", bundle.exportedAtEpochMillis)
            put("profile", JSONObject().apply {
                put("profileName", bundle.profile.profileName)
                put("gameId", bundle.profile.gameId)
                put("gameDisplayName", bundle.profile.gameDisplayName)
                put("realDeployEnabled", bundle.profile.realDeployEnabled)
                put("targetDataPath", bundle.profile.targetDataPath)
                put("targetRootPath", bundle.profile.targetRootPath)
                put("iniPresetId", bundle.profile.iniPresetId ?: JSONObject.NULL)
            })
            put("mods", JSONArray().apply {
                bundle.mods.sortedBy { it.priority }.forEach { mod ->
                    put(JSONObject().apply {
                        put("id", mod.id)
                        put("name", mod.name)
                        put("enabled", mod.enabled)
                        put("priority", mod.priority)
                        put("modType", mod.modType)
                    })
                }
            })
            put("plugins", JSONArray().apply {
                bundle.plugins.sortedBy { it.priority }.forEach { plugin ->
                    put(JSONObject().apply {
                        put("normalizedPath", plugin.normalizedPath)
                        put("pluginName", plugin.pluginName)
                        put("sourceModId", plugin.sourceModId)
                        put("sourceModName", plugin.sourceModName)
                        put("enabled", plugin.enabled)
                        put("priority", plugin.priority)
                        put("pluginType", plugin.pluginType)
                        put("masters", JSONArray(plugin.masters))
                    })
                }
            })
            put("pluginLoadAfter", JSONObject().apply {
                bundle.pluginLoadAfter.forEach { (key, targets) ->
                    put(key, JSONArray(targets))
                }
            })
        }
        return root.toString(2)
    }

    fun decode(text: String): ProfileBundle {
        val root = JSONObject(text)
        val version = root.optInt("schemaVersion", -1)
        require(version == ProfileBundle.SCHEMA_VERSION) {
            "Unsupported profile bundle version: $version"
        }
        val profileJson = root.getJSONObject("profile")
        val gameId = profileJson.requiredString("gameId")
        val modsJson = root.optJSONArray("mods") ?: JSONArray()
        val mods = (0 until modsJson.length()).map { index ->
            val obj = modsJson.getJSONObject(index)
            val id = obj.requiredString("id")
            require(isSafeModId(id)) { "Profile bundle contains an unsafe mod id: $id" }
            ProfileBundleMod(
                id = id,
                name = obj.optString("name", id).ifBlank { id },
                enabled = obj.optBoolean("enabled", true),
                priority = obj.optInt("priority", index + 1),
                modType = obj.optString("modType", ModType.LOOSE.name)
            )
        }
        val pluginsJson = root.optJSONArray("plugins") ?: JSONArray()
        val plugins = (0 until pluginsJson.length()).map { index ->
            val obj = pluginsJson.getJSONObject(index)
            val pluginName = obj.requiredString("pluginName")
            ProfileBundlePlugin(
                normalizedPath = obj.optString("normalizedPath", pluginName.lowercase())
                    .ifBlank { pluginName.lowercase() },
                pluginName = pluginName,
                sourceModId = obj.optString("sourceModId", ""),
                sourceModName = obj.optString("sourceModName", ""),
                enabled = obj.optBoolean("enabled", true),
                priority = obj.optInt("priority", index + 1),
                pluginType = obj.optString("pluginType", "ESP"),
                masters = obj.optJSONArray("masters")?.let { masters ->
                    (0 until masters.length()).mapNotNull { masterIndex ->
                        masters.optString(masterIndex, "").takeIf { it.isNotBlank() }
                    }
                }.orEmpty()
            )
        }
        val loadAfterJson = root.optJSONObject("pluginLoadAfter") ?: JSONObject()
        val loadAfter = linkedMapOf<String, List<String>>()
        loadAfterJson.keys().forEach { key ->
            val array = loadAfterJson.optJSONArray(key) ?: return@forEach
            val targets = (0 until array.length()).mapNotNull { index ->
                array.optString(index, "").trim().takeIf { it.isNotBlank() }
            }.distinct()
            if (targets.isNotEmpty()) loadAfter[key] = targets
        }

        return ProfileBundle(
            exportedAtEpochMillis = root.optLong("exportedAtEpochMillis", 0L),
            profile = ProfileBundleSettings(
                profileName = profileJson.optString("profileName", "")
                    .trim()
                    .ifBlank { "Imported Profile" },
                gameId = gameId,
                gameDisplayName = profileJson.optString("gameDisplayName", gameId)
                    .ifBlank { gameId },
                realDeployEnabled = profileJson.optBoolean("realDeployEnabled", false),
                targetDataPath = profileJson.optString("targetDataPath", "").trim(),
                targetRootPath = profileJson.optString("targetRootPath", "").trim(),
                iniPresetId = profileJson.optString("iniPresetId")
                    .takeIf { it.isNotBlank() && it != "null" }
            ),
            mods = mods.sortedBy { it.priority }
                .mapIndexed { index, mod -> mod.copy(priority = index + 1) },
            plugins = plugins.sortedBy { it.priority }
                .mapIndexed { index, plugin -> plugin.copy(priority = index + 1) },
            pluginLoadAfter = loadAfter
        )
    }

    private fun JSONObject.requiredString(key: String): String =
        optString(key, "").trim().also { require(it.isNotBlank()) { "Profile bundle is missing $key" } }

    private fun isSafeModId(id: String): Boolean =
        id.isNotBlank() && id != "." && id != ".." && !id.contains('/') && !id.contains('\\')
}

data class ProfileImportStateResult(
    val modCount: Int,
    val pluginCount: Int,
    val copiedMods: Int,
    val missingMods: List<String>
)

/**
 * Writes an imported bundle into a new profile's private state and mod folders.
 * Local mod folders with the same id are copied from [sourceModsDir] when
 * available; otherwise the entry stays in the list and is reported as missing.
 */
internal class ProfileBundleStateWriter(
    private val profileStoragePaths: ProfileStoragePaths
) {
    fun write(
        externalBaseDir: File,
        profileId: String,
        bundle: ProfileBundle,
        sourceModsDir: File?
    ): ProfileImportStateResult {
        val stateDir = profileStoragePaths.getProfileStateDir(externalBaseDir, profileId)
        val modsDir = File(profileStoragePaths.getProfileInternalDir(profileId), "mods")
        require(stateDir.isDirectory || stateDir.mkdirs()) {
            "Could not create imported profile state directory."
        }
        require(modsDir.isDirectory || modsDir.mkdirs()) {
            "Could not create imported profile mod directory."
        }

        var copiedMods = 0
        val missingMods = mutableListOf<String>()
        val mods = bundle.mods.map { entry ->
            val target = File(modsDir, entry.id)
            val source = sourceModsDir?.let { File(it, entry.id) }
            if (!target.isDirectory && source?.isDirectory == true) {
                source.copyRecursively(target, overwrite = false)
                copiedMods++
            }
            if (!target.isDirectory) missingMods += entry.name
            Mod(
                id = entry.id,
                name = entry.name,
                installPath = target.absolutePath,
                enabled = entry.enabled,
                priority = entry.priority,
                modType = runCatching { ModType.valueOf(entry.modType) }
                    .getOrDefault(ModType.LOOSE)
            )
        }

        ModStateRepository(File(stateDir, "installed_mods.json")).saveMods(mods)
        PluginListRepository(File(stateDir, "plugins.json")).save(
            bundle.plugins.map { plugin ->
                PluginEntry(
                    normalizedPath = plugin.normalizedPath,
                    pluginName = plugin.pluginName,
                    sourceModId = plugin.sourceModId,
                    sourceModName = plugin.sourceModName,
                    enabled = plugin.enabled,
                    priority = plugin.priority,
                    pluginType = plugin.pluginType,
                    masters = plugin.masters
                )
            }
        )
        PluginLoadAfterRepository(File(stateDir, "plugin_load_after.json"))
            .save(bundle.pluginLoadAfter)

        return ProfileImportStateResult(
            modCount = mods.size,
            pluginCount = bundle.plugins.size,
            copiedMods = copiedMods,
            missingMods = missingMods
        )
    }
}