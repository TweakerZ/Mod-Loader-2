package com.modloader.ui.workflow

import com.modloader.engine.game.GamePlatforms

/**
 * UI-facing view of the game catalog. All games are listed so profiles show the
 * game they belong to; only [availableGameIds] can be selected, the rest render
 * as "coming soon".
 */
internal object GameCatalog {
    const val DEFAULT_GAME_ID = GamePlatforms.DEFAULT_GAME_ID

    /** Every game ML2 knows about, selectable or not. */
    val supportedGameIds: List<String> = GamePlatforms.ids

    /** Games that can currently be selected for a new profile. */
    val availableGameIds: List<String> = GamePlatforms.availableIds

    fun displayName(gameId: String): String = GamePlatforms.displayName(gameId)

    fun isAvailable(gameId: String): Boolean = GamePlatforms.isAvailable(gameId)

    fun supportedOrDefault(gameId: String): String = GamePlatforms.supportedOrDefault(gameId)
}
