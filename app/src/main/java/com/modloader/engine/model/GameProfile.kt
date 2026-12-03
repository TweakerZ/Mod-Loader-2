package com.modloader.engine.model

data class GameProfile(
    val profileId: String,
    val profileName: String,
    val gameId: String,
    val gameDisplayName: String,
    val targetDataPath: String,
    val realDeployEnabled: Boolean,
    val targetRootPath: String = "",
    val dataPathReselectionRequired: Boolean = false,
    val rootPathReselectionRequired: Boolean = false,
    val iniPresetId: String? = null,
    /** Last recorded deployment for this profile, if any. */
    val lastDeployedAtMillis: Long? = null
)
