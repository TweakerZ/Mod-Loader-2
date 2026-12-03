package com.modloader.engine

data class UninstallResult(
    val removed: Boolean,
    val removedModId: String,
    val deletedFileCount: Int
)
