package com.bodyslide.android

import java.util.Locale

data class ConflictMember(
    val name: String,
    val filePath: String
)

data class OutputConflict(
    val outputKey: String,
    val members: List<ConflictMember>
)

/** Pure output-key and duplicate-output detection shared by diagnostics and tests. */
object BodyConflicts {

    fun outputKeyFor(meta: SetMetadata): String? {
        if (!meta.ok) return null
        val outPath = meta.outputPath.replace('\\', '/').trim('/', ' ')
        val outFile = meta.outputFile.trim().replace('\\', '/').ifBlank { meta.name }
        val full = if (outPath.isEmpty()) outFile else "$outPath/$outFile"
        return full.lowercase(Locale.ROOT) + if (meta.genWeights) "|gw" else ""
    }

    /** Groups sets by output key; only keys written by more than one set are conflicts. */
    fun findConflicts(entries: List<Pair<String, SetMetadata>>): List<OutputConflict> {
        val byKey = linkedMapOf<String, MutableList<ConflictMember>>()
        for ((name, meta) in entries) {
            val key = outputKeyFor(meta) ?: continue
            byKey.getOrPut(key) { mutableListOf() } += ConflictMember(name, meta.sourcePath)
        }
        return byKey.entries
            .filter { it.value.size > 1 }
            .sortedBy { it.key.lowercase(Locale.ROOT) }
            .map { OutputConflict(it.key, it.value.toList()) }
    }
}
