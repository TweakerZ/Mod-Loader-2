package com.modloader.engine.plugins

/**
 * Maps the base-master filename of each Bethesda game to its display name, so a
 * plugin whose masters name another game's base file can be flagged as being for
 * the wrong game.
 */
object BethesdaGameFamilies {

    private val baseEsmToGame = mapOf(
        "skyrim.esm" to "Skyrim",
        "oblivion.esm" to "Oblivion",
        "fallout3.esm" to "Fallout 3",
        "falloutnv.esm" to "Fallout: New Vegas",
        "fallout4.esm" to "Fallout 4",
        "fallout76.esm" to "Fallout 76",
        "starfield.esm" to "Starfield"
    )

    private val gameBaseEsm = mapOf(
        "skyrim_le" to "skyrim.esm",
        "oblivion" to "oblivion.esm",
        "fallout_3" to "fallout3.esm",
        "fallout_nv" to "falloutnv.esm",
        "ttw" to "falloutnv.esm"
    )

    /**
     * Returns the display name of the game a plugin's masters belong to when
     * that is a different game than [gameId], or null when the masters belong to
     * the selected game (or name no known base file).
     */
    fun foreignGameFor(gameId: String, masters: List<String>): String? {
        val ownBase = gameBaseEsm[gameId] ?: return null

        for (master in masters) {
            val lower = master.lowercase()
            val game = baseEsmToGame[lower] ?: continue
            if (lower != ownBase) return game
        }

        return null
    }
}
