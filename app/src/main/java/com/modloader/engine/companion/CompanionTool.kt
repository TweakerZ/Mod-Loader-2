package com.modloader.engine.companion

/**
 * An APK tool from the Skyrim Android suite, used to address the current-game
 * broadcast. The tools no longer publish a launcher icon, so this catalog is
 * the single place that knows their package names and release details.
 */
data class CompanionTool(
    val id: String,
    val displayName: String,
    val description: String,
    val packageName: String,
    val knownActivity: String,
    /**
     * Tool-specific launch action declared by the app. Some tools predate the
     * shared suite action and still expose their own.
     */
    val launchAction: String? = null,
    val releaseUrl: String,
    /**
     * First version that exposes [CompanionToolCatalog.ACTION_OPEN]. Leave null
     * until that build ships.
     */
    val minimumHubVersionCode: Long? = null
)

object CompanionToolCatalog {
    const val ACTION_OPEN = "com.tweakerz.skyrimsuite.action.OPEN"

    val tools: List<CompanionTool> = listOf(
        CompanionTool(
            id = "anim",
            displayName = "Anim Tool",
            description = "Generates animation behaviour for FNIS and Nemesis mods.",
            packageName = "com.modloader.animtool",
            knownActivity = "com.fnis.android.ui.MainActivity",
            releaseUrl = "https://github.com/TweakerZ/skyrim-anim-tool/releases"
        ),
        CompanionTool(
            id = "body",
            displayName = "Body Tool",
            description = "Builds BodySlide and Outfit Studio projects.",
            packageName = "com.modloader.bodytool",
            knownActivity = "com.bodyslide.android.MainActivity",
            launchAction = "com.modloader.bodytool.LAUNCH",
            releaseUrl = "https://github.com/TweakerZ/skyrim-body-tool/releases"
        ),
        CompanionTool(
            id = "loot",
            displayName = "Loot",
            description = "Sorts plugin load order with LOOT.",
            packageName = "com.modloader.loot",
            knownActivity = "com.lootandroid.MainActivity",
            releaseUrl = "https://github.com/TweakerZ/loot-android/releases"
        ),
        CompanionTool(
            id = "resaver",
            displayName = "ReSaver",
            description = "Cleans stale script data from save files.",
            packageName = "com.skyrimandroid.resaver",
            knownActivity = "com.skyrimandroid.resaver.MainActivity",
            launchAction = "com.skyrimandroid.resaver.action.OPEN",
            releaseUrl = "https://github.com/TweakerZ/resaver-android/releases"
        )
    )

    fun byId(id: String): CompanionTool? = tools.firstOrNull { it.id == id }
}
