package com.bodyslide.android

/**
 * One game Body Tool can build for.
 *
 * [projectRelativePath] is the BodySlide project folder relative to the game's
 * `Data` folder. Skyrim and Oblivion install BodySlide under
 * `CalienteTools/BodySlide`; the Fallout ports keep it under `Tools/BodySlide`.
 */
data class BodyGame(
    val id: String,
    val displayName: String,
    val shortName: String,
    val available: Boolean,
    val projectRelativePath: String
)

/**
 * The game list Body Tool offers. Mirrors the LOOT tool's catalog
 * (`com.loot.android.GameCatalog`) so both tools show the same games in the
 * same order.
 */
object BodyGameCatalog {

    const val SKYRIM_LE = "skyrim_le"
    const val OBLIVION = "oblivion"
    const val FALLOUT_3 = "fallout_3"
    const val FALLOUT_NV = "fallout_nv"
    const val TTW = "ttw"

    val all: List<BodyGame> = listOf(
        BodyGame(
            id = SKYRIM_LE,
            displayName = "Skyrim Legendary Edition",
            shortName = "Skyrim LE",
            available = true,
            projectRelativePath = "CalienteTools/BodySlide"
        ),
        BodyGame(
            id = OBLIVION,
            displayName = "Oblivion",
            shortName = "Oblivion",
            available = true,
            projectRelativePath = "CalienteTools/BodySlide"
        ),
        BodyGame(
            id = FALLOUT_3,
            displayName = "Fallout 3",
            shortName = "Fallout 3",
            available = true,
            projectRelativePath = "Tools/BodySlide"
        ),
        BodyGame(
            id = FALLOUT_NV,
            displayName = "Fallout: New Vegas",
            shortName = "Fallout NV",
            available = true,
            projectRelativePath = "Tools/BodySlide"
        ),
        BodyGame(
            id = TTW,
            displayName = "Tale of Two Wastelands",
            shortName = "TTW",
            available = false,
            projectRelativePath = "Tools/BodySlide"
        )
    )

    val default: BodyGame get() = all.first()

    fun find(gameId: String?): BodyGame? =
        all.firstOrNull { it.id.equals(gameId, ignoreCase = true) }

    fun availableOrNull(gameId: String?): BodyGame? =
        find(gameId)?.takeIf { it.available }

    fun availableOr(gameId: String?): BodyGame = availableOrNull(gameId) ?: default
}
