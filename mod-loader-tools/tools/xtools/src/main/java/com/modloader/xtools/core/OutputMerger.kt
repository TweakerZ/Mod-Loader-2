package com.modloader.xtools.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MergeSource(
    val root: File,
    val label: String = root.name
)

data class MergeEntry(
    val relativePath: String,
    val source: File,
    val target: File,
    val size: Long,
    val overwritten: Boolean,
    val identical: Boolean
)

data class MergePlan(
    val targetData: File,
    val entries: List<MergeEntry>,
    val warnings: List<String>,
    val backupRoot: File? = null
) {
    val newFiles: List<MergeEntry> get() = entries.filter { !it.overwritten }
    val collisions: List<MergeEntry> get() = entries.filter { it.overwritten }
    val identicalFiles: List<MergeEntry> get() = entries.filter { it.identical }
    val pendingEntries: List<MergeEntry> get() = entries.filter { !it.identical }
    val totalBytes: Long get() = entries.sumOf { it.size }
    val hasChanges: Boolean get() = pendingEntries.isNotEmpty()
}

data class MergeFailure(val relativePath: String, val reason: String)

data class MergeResult(
    val plan: MergePlan,
    val backupDir: File,
    val copied: List<String>,
    val overwritten: List<String>,
    val skippedIdentical: List<String>,
    val failures: List<MergeFailure>,
    val reportFile: File,
    val reportText: String
) {
    val succeeded: Boolean get() = failures.isEmpty()

    fun summary(): String = buildString {
        append("Merged ${copied.size} new file(s) into ${plan.targetData.absolutePath}")
        if (overwritten.isNotEmpty()) append(", ${overwritten.size} overwritten")
        if (skippedIdentical.isNotEmpty()) append(", ${skippedIdentical.size} unchanged")
        if (failures.isNotEmpty()) append(", ${failures.size} failed")
        append(". Backup: ${backupDir.absolutePath}")
    }
}

/**
 * Pure merge planning/execution for generated animation output folders.
 *
 * Planning never touches the target Data folder. Execution only copies files
 * after the caller confirms the plan; overwritten targets are copied into the
 * app-private backup folder first, and unrelated files are never deleted.
 */
object OutputMerger {

    private val BEHAVIOR_FILES = setOf(
        "animationdatasinglefile.txt",
        "animationsetdatasinglefile.txt"
    )

    private val EXCLUDED_EXTENSIONS = setOf(
        "exe", "dll", "ini", "log", "zip", "7z", "rar", "jar", "py",
        "bat", "cmd", "so", "tmp", "bak"
    )

    private val SKIP_DIRS = setOf(
        "textures", "sound", "music", "video", "interface", "scripts",
        "seq", "strings", "shaders", ".git"
    )

    private const val MAX_SCAN_DEPTH = 6
    private const val BUFFER = 64 * 1024

    /** Only generated animation/behavior paths may be copied into Data. */
    fun isMergeableOutputPath(relativePath: String): Boolean {
        val normalized = relativePath.replace('\\', '/').trim().trimStart('/')
        if (normalized.isEmpty()) return false
        val parts = normalized.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return false
        val lower = normalized.lowercase(Locale.US)
        val name = lower.substringAfterLast('/')
        val ext = if (name.contains('.')) name.substringAfterLast('.') else ""
        if (name.startsWith(".") || name == "thumbs.db") return false
        if (ext in EXCLUDED_EXTENSIONS) return false

        if (lower.startsWith("meshes/animations/")) return true
        if (lower.startsWith("meshes/actors/character/animations/")) return true
        if (lower.startsWith("meshes/actors/character/behaviors/")) return true
        if (lower.startsWith("meshes/actors/character/behavior/")) return true
        if (lower.startsWith("behaviors/")) return true
        if (lower.startsWith("meshes/") && name.startsWith("fnis_")) return true
        if (lower.startsWith("meshes/") && name in BEHAVIOR_FILES) return true
        if (lower.startsWith("meshes/") && ext == "hkx" &&
            (lower.contains("/animations/") || lower.contains("/behaviors/") ||
                lower.contains("/behavior/"))
        ) {
            return true
        }
        if (!lower.contains('/')) {
            if (ext == "hkx") return true
            if (name.startsWith("fnis_")) return true
            if (name in BEHAVIOR_FILES) return true
        }
        return false
    }

    /**
     * Computes a dry-run plan. Target collisions are reported with [MergeEntry.overwritten].
     */
    fun plan(
        sources: List<File>,
        targetData: File,
        backupRoot: File? = null
    ): MergePlan {
        val warnings = ArrayList<String>()
        if (!targetData.isDirectory) {
            return MergePlan(
                targetData = targetData,
                entries = emptyList(),
                warnings = listOf("Target Data folder does not exist: ${targetData.absolutePath}"),
                backupRoot = backupRoot
            )
        }

        val targetPath = targetData.toPath().normalize()
        val planned = LinkedHashMap<String, File>()
        val seenSources = HashSet<String>()

        for (rawSource in sources) {
            if (!rawSource.isDirectory) {
                warnings.add("Output folder not found: ${rawSource.absolutePath}")
                continue
            }
            val sourcePath = rawSource.toPath().normalize()
            val sourceKey = runCatching { rawSource.canonicalPath }.getOrDefault(rawSource.absolutePath)
            if (!seenSources.add(sourceKey)) continue

            if (sourcePath == targetPath || sourcePath.startsWith(targetPath)) {
                warnings.add("Skipped ${rawSource.absolutePath}: it is inside the target Data folder")
                continue
            }
            if (targetPath.startsWith(sourcePath)) {
                warnings.add("Skipped ${rawSource.absolutePath}: it contains the target Data folder")
                continue
            }

            collectFiles(rawSource) { file, relative ->
                if (!isMergeableOutputPath(relative)) return@collectFiles
                planned[relative]?.let { previous ->
                    warnings.add(
                        "Duplicate output $relative; using ${file.absolutePath} instead of ${previous.absolutePath}"
                    )
                }
                planned[relative] = file
            }
        }

        val entries = planned.entries.sortedBy { it.key }.map { (relative, source) ->
            val target = File(targetData, relative)
            val overwritten = target.exists()
            val identical = overwritten && target.isFile && sameContent(source, target)
            MergeEntry(
                relativePath = relative,
                source = source,
                target = target,
                size = source.length(),
                overwritten = overwritten,
                identical = identical
            )
        }

        return MergePlan(
            targetData = targetData,
            entries = entries,
            warnings = warnings,
            backupRoot = backupRoot
        )
    }

    /**
     * Finds staging folders that look like generated animation output sources.
     * The target Data folder and its ancestors/descendants are never returned.
     */
    fun findSources(candidates: List<File>, targetData: File?): List<MergeSource> {
        val result = LinkedHashMap<String, MergeSource>()
        val targetPath = targetData?.toPath()?.normalize()

        fun addCandidate(dir: File) {
            if (!dir.isDirectory) return
            val path = dir.toPath().normalize()
            if (targetPath != null && (path == targetPath || path.startsWith(targetPath) ||
                    targetPath.startsWith(path))
            ) {
                return
            }
            val key = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (result.containsKey(key)) return
            if (!hasMergeableOutputs(dir)) return
            result[key] = MergeSource(dir, dir.name)
        }

        for (candidate in candidates) {
            if (!candidate.isDirectory) continue
            addCandidate(candidate)
            val children = candidate.listFiles()?.filter { it.isDirectory }.orEmpty()
            for (child in children) {
                val lower = child.name.lowercase(Locale.US)
                val outputLike = lower.contains("output") || lower.contains("overwrite") ||
                    lower.contains("generated") || lower.contains("nemesis") ||
                    lower.contains("fnis") || lower.contains("creature") ||
                    File(child, "meshes").isDirectory || File(child, "behaviors").isDirectory
                if (outputLike) addCandidate(child)
            }
        }

        return result.values.sortedBy { it.root.absolutePath.lowercase(Locale.US) }
    }

    /**
     * Applies a confirmed plan. Existing targets are backed up under [backupDir]
     * before being overwritten; identical files are skipped and reported.
     */
    fun execute(
        plan: MergePlan,
        backupDir: File,
        timestamp: Long = System.currentTimeMillis()
    ): MergeResult {
        val copied = ArrayList<String>()
        val overwritten = ArrayList<String>()
        val skipped = ArrayList<String>()
        val failures = ArrayList<MergeFailure>()

        runCatching { backupDir.mkdirs() }

        if (!plan.targetData.isDirectory) {
            failures.add(MergeFailure("", "Target Data folder does not exist: ${plan.targetData.absolutePath}"))
        } else {
            for (entry in plan.entries) {
                try {
                    if (entry.identical) {
                        skipped.add(entry.relativePath)
                        continue
                    }
                    if (!entry.source.isFile) error("Source file is missing")
                    if (entry.target.exists()) {
                        val backup = File(backupDir, entry.relativePath)
                        backup.parentFile?.mkdirs()
                        copyFile(entry.target, backup)
                    }
                    entry.target.parentFile?.mkdirs()
                    copyFile(entry.source, entry.target)
                    if (entry.overwritten) overwritten.add(entry.relativePath) else copied.add(entry.relativePath)
                } catch (t: Throwable) {
                    failures.add(MergeFailure(entry.relativePath, t.message ?: t.javaClass.simpleName))
                }
            }
        }

        val reportText = buildReport(
            plan, backupDir, copied, overwritten, skipped, failures, timestamp
        )
        val reportFile = File(backupDir, "merge-report.txt")
        runCatching {
            backupDir.mkdirs()
            reportFile.writeText(reportText)
        }

        return MergeResult(
            plan = plan,
            backupDir = backupDir,
            copied = copied,
            overwritten = overwritten,
            skippedIdentical = skipped,
            failures = failures,
            reportFile = reportFile,
            reportText = reportText
        )
    }

    private fun buildReport(
        plan: MergePlan,
        backupDir: File,
        copied: List<String>,
        overwritten: List<String>,
        skipped: List<String>,
        failures: List<MergeFailure>,
        timestamp: Long
    ): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
        return buildString {
            appendLine("X-Tools animation output merge report")
            appendLine("Time: $stamp")
            appendLine("Target Data: ${plan.targetData.absolutePath}")
            appendLine("Backup folder: ${backupDir.absolutePath}")
            appendLine("Planned: ${plan.entries.size}, new: ${copied.size}, overwritten: ${overwritten.size}, " +
                "unchanged: ${skipped.size}, failed: ${failures.size}")
            if (plan.warnings.isNotEmpty()) {
                appendLine()
                appendLine("Warnings:")
                plan.warnings.forEach { appendLine("- $it") }
            }
            if (copied.isNotEmpty()) {
                appendLine()
                appendLine("New files:")
                copied.forEach { appendLine("+ $it") }
            }
            if (overwritten.isNotEmpty()) {
                appendLine()
                appendLine("Overwritten files (backed up):")
                overwritten.forEach { appendLine("~ $it") }
            }
            if (skipped.isNotEmpty()) {
                appendLine()
                appendLine("Skipped identical files:")
                skipped.forEach { appendLine("= $it") }
            }
            if (failures.isNotEmpty()) {
                appendLine()
                appendLine("Failures:")
                failures.forEach { appendLine("! ${it.relativePath}: ${it.reason}") }
            }
        }
    }

    private fun collectFiles(root: File, onFile: (File, String) -> Unit) {
        val rootPath = root.toPath()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty()) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val path = child.toPath()
                if (Files.isSymbolicLink(path)) continue
                if (child.isDirectory) {
                    if (depth < MAX_SCAN_DEPTH &&
                        child.name.lowercase(Locale.US) !in SKIP_DIRS
                    ) {
                        queue.add(child to depth + 1)
                    }
                } else if (child.isFile) {
                    val relative = rootPath.relativize(path).toString()
                        .replace(File.separatorChar, '/')
                    onFile(child, relative)
                }
            }
        }
    }

    private fun hasMergeableOutputs(root: File): Boolean {
        val rootPath = root.toPath()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty()) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val path = child.toPath()
                if (Files.isSymbolicLink(path)) continue
                if (child.isDirectory) {
                    if (depth < MAX_SCAN_DEPTH &&
                        child.name.lowercase(Locale.US) !in SKIP_DIRS
                    ) {
                        queue.add(child to depth + 1)
                    }
                } else if (child.isFile) {
                    val relative = rootPath.relativize(path).toString()
                        .replace(File.separatorChar, '/')
                    if (isMergeableOutputPath(relative)) return true
                }
            }
        }
        return false
    }

    private fun copyFile(source: File, target: File) {
        BufferedInputStream(FileInputStream(source)).use { input ->
            BufferedOutputStream(FileOutputStream(target)).use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
    }

    private fun sameContent(a: File, b: File): Boolean {
        if (!a.isFile || !b.isFile || a.length() != b.length()) return false
        return try {
            BufferedInputStream(FileInputStream(a)).use { first ->
                BufferedInputStream(FileInputStream(b)).use { second ->
                    val one = ByteArray(BUFFER)
                    val two = ByteArray(BUFFER)
                    while (true) {
                        val read = first.read(one)
                        if (read <= 0) return true
                        var offset = 0
                        while (offset < read) {
                            val step = second.read(two, offset, read - offset)
                            if (step <= 0) return false
                            offset += step
                        }
                        if (!java.util.Arrays.equals(one, 0, read, two, 0, read)) {
                            return false
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    true
                }
            }
        } catch (t: Throwable) {
            false
        }
    }
}
