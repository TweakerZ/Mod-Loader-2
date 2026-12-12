package com.modloader.engine.overwrite

/** Outcome of deleting overwrite candidate files from the resolved Data target. */
data class OverwriteDeleteResult(
    val deletedCount: Int,
    val refusedCount: Int,
    val message: String
)
