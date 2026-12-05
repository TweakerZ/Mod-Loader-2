package com.modloader.engine.game

/**
 * One game Mod Loader 2 can address. [available] is false while a game is
 * advertised in the UI but not yet fully supported ("coming soon").
 */
data class GamePlatform(
    val id: String,
    val displayName: String,
    val available: Boolean,
    /**
     * Folder under `<port>/save/AppData/Local` that holds the plugin lists.
     * Oblivion and Skyrim share the parent and differ only by this name.
     */
    val portPluginsFolderName: String
)

/**
 * Single source of truth for the games ML2 recognises. The engine, the folder
 * validator and the UI all read this so a game id is added in one place.
 */
object GamePlatforms {
    const val SKYRIM_LE = "skyrim_le"
    const val OBLIVION = "oblivion"
    const val FALLOUT_3 = "fallout_3"
    const val FALLOUT_NV = "fallout_nv"
    const val TTW = "ttw"

    const val DEFAULT_GAME_ID = SKYRIM_LE

    val all: List<GamePlatform> = listOf(
        GamePlatform(
            id = SKYRIM_LE,
            displayName = "Skyrim Legendary Edition",
            available = true,
            portPluginsFolderName = "Skyrim"
        ),
        GamePlatform(
            id = OBLIVION,
            displayName = "Oblivion",
            available = true,
            portPluginsFolderName = "Oblivion"
        ),
        GamePlatform(
            id = FALLOUT_3,
            displayName = "Fallout 3",
            available = false,
            portPluginsFolderName = "Fallout3"
        ),
        GamePlatform(
            id = FALLOUT_NV,
            displayName = "Fallout: New Vegas",
            available = false,
            portPluginsFolderName = "FalloutNV"
        ),
        GamePlatform(
            id = TTW,
            displayName = "Tale of Two Wastelands",
            available = false,
            portPluginsFolderName = "FalloutNV"
        )
    )

    val ids: List<String> = all.map { it.id }
    val availableIds: List<String> = all.filter { it.available }.map { it.id }

    fun find(gameId: String): GamePlatform? = all.firstOrNull { it.id == gameId }

    fun displayName(gameId: String): String = find(gameId)?.displayName ?: gameId

    fun isAvailable(gameId: String): Boolean = find(gameId)?.available == true

    fun portPluginsFolderName(gameId: String): String =
        find(gameId)?.portPluginsFolderName ?: "Skyrim"

    fun supportedOrDefault(gameId: String): String =
        gameId.takeIf { find(it) != null } ?: DEFAULT_GAME_ID
}
