package com.modloader.engine.overwrite

data class TargetDataFileEntry(
    val normalizedPath: String,
    val sizeBytes: Long?,
    val modifiedEpochMillis: Long?
)