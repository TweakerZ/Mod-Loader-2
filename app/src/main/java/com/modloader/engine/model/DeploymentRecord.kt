package com.modloader.engine.model

data class DeploymentRecord(
    val normalizedPath: String,
    val winningModId: String,
    val sourceFilePath: String,
    val winningModName: String,
    val hash: String,

    val hadPreExistingTargetFile: Boolean = false,
    val backupFilePath: String? = null,
    val backupCreatedAtEpochMillis: Long? = null,

    /**
     * Relative path under the deploy root with the mod's original case. Absent
     * in manifests written before case preservation, so it defaults to the
     * lowercase [normalizedPath] for those records.
     */
    val deployPath: String = normalizedPath
)