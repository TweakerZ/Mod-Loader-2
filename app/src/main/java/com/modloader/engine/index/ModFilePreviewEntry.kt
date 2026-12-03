package com.modloader.engine.index

import com.modloader.engine.model.DeployScope

data class ModFilePreviewEntry(
    val normalizedPath: String,
    val originalPath: String,
    val status: ModFilePreviewStatus,
    val reason: String,
    val deployScope: DeployScope,
    val isDeployable: Boolean,
    val winningModName: String? = null
)