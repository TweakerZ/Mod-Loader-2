package com.modloader.engine.deploy

/**
 * Derives the deployed target path from a mod file's original and normalized
 * paths so the game folder receives the mod's own casing. The normalized path is
 * lowercase and may have a leading `Data/` folder stripped, so the original
 * components are aligned from the right and their spelling is preserved. Falls
 * back to [normalizedPath] when the two paths do not line up.
 */
internal fun deployPathFor(normalizedPath: String, originalPath: String): String {
    val normalized = normalizedPath.split('/')
    val original = originalPath.replace('\\', '/').split('/')
    val aligned = when {
        original.size == normalized.size -> original
        original.size == normalized.size + 1 &&
            original.first().equals("Data", ignoreCase = true) -> original.drop(1)
        else -> return normalizedPath
    }
    for (index in normalized.indices) {
        if (!aligned[index].equals(normalized[index], ignoreCase = true)) {
            return normalizedPath
        }
    }
    return aligned.joinToString("/")
}