package com.modloader.engine.plugins

import java.io.File

/**
 * Process-wide cache of plugin paths per mod folder.
 *
 * A mod folder is replaced by a staged-directory rename when ML2 installs or
 * updates it, which changes its modification time; that is the invalidation
 * key. [com.modloader.engine.index.ModContentIndexer] warms this while it walks
 * the library for the dashboard, so enable/disable/delete plugin syncs do not
 * repeat the whole search.
 */
internal object PluginPathCache {
    private const val MAX_ENTRIES = 512

    private data class Cached(val stamp: Long, val paths: List<String>)

    private val entries = object : java.util.LinkedHashMap<String, Cached>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(root: File): List<String>? {
        val cached = entries[root.absolutePath] ?: return null
        if (cached.stamp != root.lastModified()) {
            entries.remove(root.absolutePath)
            return null
        }
        return cached.paths
    }

    @Synchronized
    fun put(rootPath: String, stamp: Long, paths: List<String>) {
        entries[rootPath] = Cached(stamp, paths)
    }
}