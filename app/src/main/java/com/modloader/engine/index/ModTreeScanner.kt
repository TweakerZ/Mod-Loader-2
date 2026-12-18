package com.modloader.engine.index

import com.modloader.engine.util.PathUtils
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

internal data class ModTreeFile(
    val originalPath: String,
    val normalizedPath: String,
    val sizeBytes: Long,
    val modifiedEpochMillis: Long,
    val absolutePath: String
)

/**
 * Reads each mod file's metadata once with a single attribute lookup and
 * returns a deterministic, normalized-order view of the tree.
 */
internal object ModTreeScanner {
    fun scan(root: File): List<ModTreeFile>? {
        if (!root.exists() || !root.isDirectory) return null

        val files = mutableListOf<ModTreeFile>()

        root.walkTopDown()
            .onEnter { dir ->
                if (dir == root) return@onEnter true
                val name = dir.name.lowercase()
                name != "__macosx" && !name.startsWith(".")
            }
            .forEach { file ->
                val attributes = try {
                    Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                } catch (_: IOException) {
                    return@forEach
                } catch (_: SecurityException) {
                    return@forEach
                }

                if (!attributes.isRegularFile) return@forEach

                val originalPath = file
                    .relativeTo(root)
                    .path
                    .replace("\\", "/")

                val normalizedPath = PathUtils.normalize(originalPath) ?: return@forEach

                files.add(
                    ModTreeFile(
                        originalPath = originalPath,
                        normalizedPath = normalizedPath,
                        sizeBytes = attributes.size(),
                        modifiedEpochMillis = attributes.lastModifiedTime().toMillis(),
                        absolutePath = file.absolutePath
                    )
                )
            }

        files.sortWith(
            compareBy<ModTreeFile> { it.normalizedPath }
                .thenBy { it.originalPath }
        )
        return files
    }
}
