package com.modloader.ui.workflow

import com.modloader.engine.model.GameProfile

internal object ProfileConfigUiMapper {

    fun activeProfileName(profile: GameProfile?): String {
        return profile?.let(::displayName) ?: "No profile"
    }

    /** Profile name with its game in parentheses, e.g. `Default (Fallout: New Vegas)`. */
    fun displayName(profile: GameProfile): String {
        val game = profile.gameDisplayName.ifBlank { GameCatalog.displayName(profile.gameId) }
        return if (game.isBlank()) profile.profileName else "${profile.profileName} ($game)"
    }

    fun fromProfile(profile: GameProfile): ProfileConfigUiState {
        return ProfileConfigUiState(
            selectedGameId = profile.gameId,
            targetDataPath = profile.targetDataPath,
            targetRootPath = profile.targetRootPath,
            realDeployEnabled = profile.realDeployEnabled,
            dataPathReselectionRequired = profile.dataPathReselectionRequired,
            rootPathReselectionRequired = profile.rootPathReselectionRequired
        )
    }

    fun emptyState(): ProfileConfigUiState {
        return ProfileConfigUiState(
            selectedGameId = "No Game Selected",
            targetDataPath = "",
            targetRootPath = "",
            realDeployEnabled = false,
            dataPathReselectionRequired = false,
            rootPathReselectionRequired = false
        )
    }

    fun updatedProfileFromDashboard(
        profile: GameProfile,
        displayName: String,
        targetPathText: String,
        rootTargetPathText: String,
        realDeployEnabled: Boolean,
        dataPathReselectionRequired: Boolean,
        rootPathReselectionRequired: Boolean
    ): GameProfile {
        val dataPath = targetPathText.trim()
        val rootPath = rootTargetPathText.trim()

        return profile.copy(
            gameDisplayName = displayName,
            targetDataPath = dataPath,
            targetRootPath = rootPath,
            realDeployEnabled = realDeployEnabled,
            dataPathReselectionRequired = dataPathReselectionRequired && dataPath.isBlank(),
            rootPathReselectionRequired = rootPathReselectionRequired && rootPath.isBlank()
        )
    }
}

internal data class ProfileConfigUiState(
    val selectedGameId: String,
    val targetDataPath: String,
    val targetRootPath: String,
    val realDeployEnabled: Boolean,
    val dataPathReselectionRequired: Boolean,
    val rootPathReselectionRequired: Boolean
)
