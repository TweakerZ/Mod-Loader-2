package com.modloader.engine.index

import com.modloader.engine.model.DeployScope

data class ModFilePreviewEntry(
    val normalizedPath: String,
    val originalPath: String,
    val status: ModFilePreviewStatus,
    val reason: String,
    val deployScope: DeployScope,
    val isDeployable: Boolean,
    val winningModName: String? = null,
    /** For a winning file, the mods this file is deployed over. */
    val overwrittenByModNames: List<String> = emptyList()
)