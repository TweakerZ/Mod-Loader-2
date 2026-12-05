package com.loot.android

/**
 * Games MOD Loader 2 knows about, mirroring
 * `com.modloader.engine.game.GamePlatforms`.
 *
 * `available` is false for games ML2 lists as "coming soon"; they appear in the
 * picker but cannot be selected yet.
 */
data class GamePlatform(
    val id: String,
    val displayName: String,
    val shortName: String,
    val available: Boolean,
    /** Folder under `<port>/save/AppData/Local` that holds the plugin lists. */
    val pluginsFolderName: String,
    /** libloot game id passed to the Python bridge; null while unavailable. */
    val lootGameId: String?,
    /** LOOT masterlist repository name; null while unavailable. */
    val masterlistSlug: String?,
    /**
     * Oblivion and the Fallout games read order from plugin file timestamps and
     * write only `Plugins.txt`.
     */
    val usesTimestamps: Boolean
)

object GameCatalog {

    val all: List<GamePlatform> = listOf(
        GamePlatform(
            id = "skyrim_le",
            displayName = "Skyrim Legendary Edition",
            shortName = "Skyrim LE",
            available = true,
            pluginsFolderName = "Skyrim",
            lootGameId = "skyrim_le",
            masterlistSlug = "skyrim",
            usesTimestamps = false
        ),
        GamePlatform(
            id = "oblivion",
            displayName = "Oblivion",
            shortName = "Oblivion",
            available = true,
            pluginsFolderName = "Oblivion",
            lootGameId = "oblivion",
            masterlistSlug = "oblivion",
            usesTimestamps = true
        ),
        GamePlatform(
            id = "fallout_3",
            displayName = "Fallout 3",
            shortName = "Fallout 3",
            available = false,
            pluginsFolderName = "Fallout3",
            lootGameId = null,
            masterlistSlug = null,
            usesTimestamps = true
        ),
        GamePlatform(
            id = "fallout_nv",
            displayName = "Fallout: New Vegas",
            shortName = "Fallout NV",
            available = false,
            pluginsFolderName = "FalloutNV",
            lootGameId = null,
            masterlistSlug = null,
            usesTimestamps = true
        ),
        GamePlatform(
            id = "ttw",
            displayName = "Tale of Two Wastelands",
            shortName = "TTW",
            available = false,
            pluginsFolderName = "FalloutNV",
            lootGameId = null,
            masterlistSlug = null,
            usesTimestamps = true
        )
    )

    val default: GamePlatform get() = all.first { it.id == "skyrim_le" }

    fun find(gameId: String?): GamePlatform? =
        all.firstOrNull { it.id.equals(gameId, ignoreCase = true) }

    fun availableOrNull(gameId: String?): GamePlatform? =
        find(gameId)?.takeIf { it.available }

    fun availableOr(gameId: String?): GamePlatform =
        availableOrNull(gameId) ?: default
}