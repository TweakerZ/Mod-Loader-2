package com.modloader.xtools.core

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Where MOD Loader 2 keeps things on shared storage: the mod folders it stages
 * the tools in, and the game folder it deploys to. Both can be overridden from
 * the advanced settings sheet; the profile state is the default.
 */
object ModRoots {

    val shared: File = File("/storage/emulated/0")
    val defaultModLoader: File = File(shared, "ModLoader2")

    fun modLoader(context: Context): File =
        AppSettings.modLoaderRoot(context) ?: defaultModLoader

    /**
     * Mod folders for the active MOD Loader 2 profile when the manifest names
     * its mods folder, otherwise every profile as a legacy fallback.
     */
    fun mods(context: Context): List<File> {
        activeModsFolder(context)?.let { active ->
            return active.listFiles().orEmpty().filter { it.isDirectory }.toList()
        }
        val profiles = File(modLoader(context), "profiles")
        if (!profiles.isDirectory) return emptyList()
        return profiles.listFiles().orEmpty()
            .filter { it.isDirectory }
            .flatMap { profile ->
                File(profile, "mods").listFiles().orEmpty().filter { it.isDirectory }.toList()
            }
    }

    fun activeModsFolder(context: Context): File? =
        publishedGame()
            ?.modsFolderPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.isDirectory }

    /** Mod folders that contain no visible files yet; safe to use as loose output. */
    fun emptyModFolders(context: Context): List<File> =
        emptyModFolders(mods(context))

    fun emptyModFolders(candidates: List<File>): List<File> =
        candidates
            .filter(::isEmptyModFolder)
            .sortedBy { it.name.lowercase() }

    fun isEmptyModFolder(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return isEmptyFolderTree(dir)
    }

    private fun isEmptyFolderTree(dir: File): Boolean {
        val children = dir.listFiles() ?: return false
        return children.all { child ->
            when {
                child.name.startsWith(".") -> true
                child.isDirectory -> isEmptyFolderTree(child)
                else -> false
            }
        }
    }

    /** Per-profile overwrite folders where some tools and managers stage output. */
    fun overwriteFolders(context: Context): List<File> {
        val profiles = File(modLoader(context), "profiles")
        if (!profiles.isDirectory) return emptyList()
        return profiles.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { profile -> File(profile, "overwrite").takeIf { it.isDirectory } }
    }

    data class PublishedGame(
        val gameId: String,
        val displayName: String,
        val gameRoot: File,
        val dataPath: String,
        val profileId: String = "",
        val profileName: String = "",
        val modsFolderPath: String = ""
    )

    /**
     * Reads MOD Loader 2's shared current-game manifest. This is the same
     * file the other companion tools use and is authoritative for the active
     * game folder even when ML2's staging folder is elsewhere.
     */
    fun publishedGame(
        sharedStorageRoot: File = Environment.getExternalStorageDirectory()
    ): PublishedGame? {
        val file = File(File(sharedStorageRoot, ".modloader2"), "current-game.json")
        if (!file.isFile) return null
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        if (json.optInt("schemaVersion", 0) != 1) return null
        if (json.optString("loaderPackage") != "com.modloader") return null
        val rootPath = json.optString("gameRootPath").trim()
        val gameId = json.optString("gameId").trim()
        if (rootPath.isEmpty() || gameId.isEmpty()) return null
        val root = File(rootPath)
        if (!root.isDirectory) return null
        return PublishedGame(
            gameId = gameId,
            displayName = json.optString("gameDisplayName").trim().ifBlank { gameId },
            gameRoot = root,
            dataPath = json.optString("dataPath").trim(),
            profileId = json.optString("profileId").trim(),
            profileName = json.optString("profileName").trim(),
            modsFolderPath = json.optString("modsFolderPath").trim()
        )
    }

    /**
     * The game folder MOD Loader 2 deploys to, the folder set in the advanced
     * settings, or the legacy ML2 profile state fallback.
     */
    fun gameRoot(context: Context): File? {
        AppSettings.gameRoot(context)?.let { return it }
        publishedGame()?.let { return it.gameRoot }
        return legacyProfileGameRoot(context)
    }

    private fun legacyProfileGameRoot(context: Context): File? {
        val stateDir = File(modLoader(context), "state")
        val profiles = readProfiles(stateDir) ?: return null
        val activeId = readActiveProfileId(stateDir)

        val ordered = ArrayList<JSONObject>()
        if (!activeId.isNullOrEmpty()) {
            for (i in 0 until profiles.length()) {
                val entry = profiles.optJSONObject(i) ?: continue
                if (entry.optString("profileId") == activeId) ordered.add(entry)
            }
        }
        for (i in 0 until profiles.length()) profiles.optJSONObject(i)?.let { ordered.add(it) }

        for (entry in ordered) {
            val root = entry.optString("targetRootPath")
            if (root.isNotEmpty() && File(root).isDirectory) return File(root)

            val data = entry.optString("targetDataPath")
            if (data.isNotEmpty()) {
                val dataDir = File(data)
                if (dataDir.isDirectory) return dataDir.parentFile ?: dataDir
            }
        }
        return null
    }

    private fun readActiveProfileId(stateDir: File): String? {
        val file = File(stateDir, "app_setup.json")
        if (!file.isFile) return null
        return runCatching { JSONObject(file.readText()).optString("activeProfileId") }.getOrNull()
    }

    private fun readProfiles(stateDir: File): JSONArray? {
        val file = File(stateDir, "profiles.json")
        if (!file.isFile) return null
        return runCatching { JSONArray(file.readText()) }.getOrNull()
    }
}