package com.modloader.engine.overwrite

data class OverwriteScanResult(
    val baselineExists: Boolean,
    val entries: List<OverwriteEntry>,
    val message: String
)