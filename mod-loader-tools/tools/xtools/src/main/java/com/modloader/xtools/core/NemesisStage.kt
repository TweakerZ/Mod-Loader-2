package com.modloader.xtools.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Nemesis writes through its `-stage` directory when asked, but keeps its
 * working `temp_behaviors` cache under that directory as well. The cache is
 * moved to the selected output only while the tool runs, then returned to the
 * engine folder so the output stays a clean loose mod and the next run reuses
 * the compiled cache.
 */
object NemesisStage {

    private const val STAGE_PARENT = "nemesis_engine"
    private const val TEMP_BEHAVIORS = "temp_behaviors"
    private val INVALID_DOS_CHARS = setOf(':', '*', '?', '<', '>', '|')

    fun normalizeWindowsDirectory(path: String?): String? {
        val value = path?.trim().orEmpty()
        if (value.length < 3) return null
        val letter = value[0]
        if (!(letter in 'A'..'Z' || letter in 'a'..'z') || value[1] != ':') return null
        if (value[2] != '\\' && value[2] != '/') return null
        if (value.any { it == '\n' || it == '\r' || it == '"' || it == '\u0000' }) return null

        val segments = value.substring(2).replace('/', '\\').split('\\').filter { it.isNotEmpty() }
        if (segments.any { part ->
                part == "." || part == ".." || part.any { it in INVALID_DOS_CHARS }
            }
        ) return null

        val drive = letter.uppercase(Locale.US) + ":"
        return if (segments.isEmpty()) "$drive\\" else drive + "\\" + segments.joinToString("\\")
    }

    fun sameDirectory(first: File?, second: File?): Boolean {
        if (first == null || second == null) return false
        val a = runCatching { first.canonicalFile }.getOrNull()
            ?: first.toPath().normalize().toFile().absoluteFile
        val b = runCatching { second.canonicalFile }.getOrNull()
            ?: second.toPath().normalize().toFile().absoluteFile
        return a == b
    }

    fun stageArgument(
        outputDir: File?,
        dataDir: File?,
        windowsOutputPath: String?
    ): String? {
        if (outputDir == null || dataDir == null || sameDirectory(outputDir, dataDir)) return null
        val normalized = normalizeWindowsDirectory(windowsOutputPath) ?: return null
        // Windows reads a backslash before the closing quote as an escape.
        val quotedPath = if (normalized.endsWith(":\\")) normalized + "\\" else normalized
        return "-stage=\"$quotedPath\""
    }

    fun engineTempDir(engineDir: File): File = File(engineDir, TEMP_BEHAVIORS)

    fun stageParentDir(outputDir: File): File = File(outputDir, STAGE_PARENT)

    fun stageTempDir(outputDir: File): File =
        File(stageParentDir(outputDir), TEMP_BEHAVIORS)

    @Synchronized
    fun prepare(engineDir: File, outputDir: File): Boolean {
        val source = engineTempDir(engineDir)
        if (!source.isDirectory) return false
        val dest = stageTempDir(outputDir)
        val parent = dest.parentFile ?: throw IOException("Missing stage directory for $dest")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Could not create ${parent.absolutePath}")
        }
        if (dest.exists()) deleteTree(dest)
        relocate(source, dest)
        return true
    }

    @Synchronized
    fun reclaim(engineDir: File, outputDir: File): Boolean {
        val stageTemp = stageTempDir(outputDir)
        val engineTemp = engineTempDir(engineDir)
        var moved = false

        if (stageTemp.isDirectory) {
            if (engineTemp.exists()) deleteTree(engineTemp)
            engineTemp.parentFile?.let { parent ->
                if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                    throw IOException("Could not create ${parent.absolutePath}")
                }
            }
            relocate(stageTemp, engineTemp)
            moved = true
        }

        val stageParent = stageParentDir(outputDir)
        if (stageParent.isDirectory && stageParent.list().isNullOrEmpty()) stageParent.delete()
        return moved
    }

    internal fun relocate(
        source: File,
        dest: File,
        mover: (File, File) -> Unit = { from, to -> Files.move(from.toPath(), to.toPath()) }
    ) {
        if (!source.exists()) throw IOException("Source does not exist: ${source.absolutePath}")
        dest.parentFile?.let { parent ->
            if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                throw IOException("Could not create ${parent.absolutePath}")
            }
        }
        try {
            mover(source, dest)
        } catch (_: Exception) {
            if (dest.exists()) deleteTree(dest)
            copyTree(source, dest)
            deleteTree(source)
        }
    }

    private fun copyTree(source: File, dest: File) {
        if (source.isDirectory) {
            if (!dest.isDirectory && !dest.mkdirs() && !dest.isDirectory) {
                throw IOException("Could not create ${dest.absolutePath}")
            }
            source.listFiles()?.forEach { child ->
                copyTree(child, File(dest, child.name))
            }
        } else {
            dest.parentFile?.let { parent ->
                if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                    throw IOException("Could not create ${parent.absolutePath}")
                }
            }
            Files.copy(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun deleteTree(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteTree(it) }
        }
        if (file.exists() && !file.delete()) {
            throw IOException("Could not delete ${file.absolutePath}")
        }
    }
}
