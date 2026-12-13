package com.modloader.engine.model

data class FileRecord(
    val normalizedPath: String,
    val winningModId: String,
    val winningModName: String,
    val sourceFilePath: String,
    val hash: String,
    /**
     * Relative path under the deploy root that preserves the mod's original
     * case. [normalizedPath] stays lowercase and remains the identity key used
     * for conflict resolution, diffs and the deployment manifest.
     */
    val deployPath: String = normalizedPath
)