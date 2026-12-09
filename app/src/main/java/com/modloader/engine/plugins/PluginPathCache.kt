package com.modloader.engine.plugins

import java.io.File

/**
 * Process-wide cache of plugin files per mod folder.
 *
 * A mod folder is replaced by a staged-directory rename when ML2 installs or
 * updates it, which changes its modification time; that is the invalidation
 * key. [com.modloader.engine.index.ModContentIndexer] warms this while it walks
 * the library for the dashboard, so enable/disable/delete plugin syncs do not
 * repeat the whole search. Each entry keeps the resolved absolute path so the
 * TES4 header can be read without walking the folder again.
 */
internal object PluginPathCache {
    private const val MAX_ENTRIES = 512

    data class PluginPath(val normalizedPath: String, val absolutePath: String)

    private data class Cached(val stamp: Long, val paths: List<PluginPath>)

    private val entries = object : LinkedHashMap<String, Cached>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(root: File): List<PluginPath>? {
        val cached = entries[root.absolutePath] ?: return null
        if (cached.stamp != root.lastModified()) {
            entries.remove(root.absolutePath)
            return null
        }
        return cached.paths
    }

    @Synchronized
    fun put(rootPath: String, stamp: Long, paths: List<PluginPath>) {
        entries[rootPath] = Cached(stamp, paths)
    }
}
