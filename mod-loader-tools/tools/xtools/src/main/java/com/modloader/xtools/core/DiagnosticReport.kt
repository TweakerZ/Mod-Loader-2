package com.modloader.xtools.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticStage(val label: String) {
    DETECT("Detect"),
    LAUNCH("Launch"),
    MERGE("Merge"),
    ENGINE_INSTALL("Engine install"),
    ENGINE_CONTAINER("Engine container"),
    DEPENDENCY("Dependency check")
}

data class DiagnosticReport(
    val stage: DiagnosticStage,
    val cause: String,
    val paths: List<String>,
    val hints: List<String>,
    val crashLogTail: String?,
    val guestLogTail: String?,
    val recentLog: List<String>,
    val timestamp: String
) {
    fun render(): String = buildString {
        appendLine("X-Tools diagnostic report")
        appendLine("Time: $timestamp")
        appendLine("Stage: ${stage.label}")
        appendLine("Cause: ${Diagnostics.redact(cause)}")
        if (paths.isNotEmpty()) {
            appendLine()
            appendLine("Relevant paths:")
            paths.forEach { appendLine("- ${Diagnostics.redact(it)}") }
        }
        if (hints.isNotEmpty()) {
            appendLine()
            appendLine("Suggested fixes:")
            hints.forEach { appendLine("- ${Diagnostics.redact(it)}") }
        }
        if (!crashLogTail.isNullOrBlank()) {
            appendLine()
            appendLine("Last crash log tail:")
            appendLine(Diagnostics.redact(crashLogTail).trim())
        }
        if (!guestLogTail.isNullOrBlank()) {
            appendLine()
            appendLine("Guest engine log tail:")
            appendLine(Diagnostics.redact(guestLogTail).trim())
        }
        if (recentLog.isNotEmpty()) {
            appendLine()
            appendLine("Recent X-Tools log:")
            appendLine(Diagnostics.redact(recentLog.joinToString("\n")))
        }
        appendLine()
        appendLine("End of report")
    }
}

/** Pure diagnostic formatting, redaction, log-tail and hint helpers. */
object Diagnostics {

    private val KEY_VALUE = Regex(
        """(?i)\b(password|passwd|pwd|token|secret|api[_-]?key|authorization|session|cookie)\b(\s*[:=]\s*)([^\s,;]+)"""
    )
    private val BEARER = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
    private val URL_CREDENTIALS = Regex("""(?i)(://)([^/\s:@]+):([^/\s@]+)@""")

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var result = BEARER.replace(text, "Bearer <redacted>")
        result = KEY_VALUE.replace(result) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}<redacted>"
        }
        result = URL_CREDENTIALS.replace(result, "$1<redacted>@")
        return result
    }

    fun create(
        stage: DiagnosticStage,
        cause: String,
        paths: List<String> = emptyList(),
        hints: List<String> = emptyList(),
        crashLogTail: String? = null,
        guestLogTail: String? = null,
        recentLog: List<String> = emptyList(),
        timestamp: String = now()
    ): DiagnosticReport {
        val cleanCause = redact(cause.ifBlank { "Unknown ${stage.label.lowercase(Locale.US)} failure" })
        val mergedHints = LinkedHashSet<String>()
        mergedHints.addAll(hintsFor(stage, cleanCause))
        mergedHints.addAll(hints)
        return DiagnosticReport(
            stage = stage,
            cause = cleanCause,
            paths = paths,
            hints = mergedHints.toList(),
            crashLogTail = crashLogTail?.let { redact(it) },
            guestLogTail = guestLogTail?.let { redact(it) },
            recentLog = recentLog.map { redact(it) },
            timestamp = timestamp
        )
    }

    fun fromDependencyResult(
        result: DependencyResult,
        paths: List<String> = emptyList(),
        crashLogTail: String? = null,
        guestLogTail: String? = null,
        recentLog: List<String> = emptyList()
    ): DiagnosticReport? {
        if (result.canProceed) return null
        val blocked = result.blocked
        val cause = blocked.joinToString("; ") { "${it.title}: ${it.detail}" }
        val hints = blocked.mapNotNull { it.hint } +
            blocked.map { "Resolve '${it.title}' in the Diagnostics card before continuing" }
        return create(
            stage = DiagnosticStage.DEPENDENCY,
            cause = cause,
            paths = paths,
            hints = hints,
            crashLogTail = crashLogTail,
            guestLogTail = guestLogTail,
            recentLog = recentLog
        )
    }

    fun hintsFor(stage: DiagnosticStage, cause: String): List<String> {
        val hints = ArrayList<String>()
        when (stage) {
            DiagnosticStage.DETECT -> {
                hints.add("Confirm storage access and that the MOD Loader 2 folder contains profiles and mods")
                hints.add("Use Advanced settings to set the game folder and MOD Loader 2 folder if detection missed them")
            }
            DiagnosticStage.LAUNCH -> {
                hints.add("Make sure the selected animation tool executable still exists in its mod folder")
                hints.add("If the engine is missing or corrupt, use Delete engine files in Advanced settings and run again")
            }
            DiagnosticStage.MERGE -> {
                hints.add("Run the animation tool first to generate its output folders, then preview the merge")
                hints.add("Overwrites are backed up under the app's xtools-backups folder; check free space before merging")
            }
            DiagnosticStage.ENGINE_INSTALL -> {
                hints.add("Check free storage and storage access, then retry the run to unpack the engine")
                hints.add("If the engine files are corrupt, use Delete engine files in Advanced settings")
            }
            DiagnosticStage.ENGINE_CONTAINER -> {
                hints.add("Use Delete engine files in Advanced settings to rebuild the Wine prefix and container")
            }
            DiagnosticStage.DEPENDENCY -> {
                hints.add("Resolve the blocked items in the Diagnostics card, then try again")
            }
        }

        val lower = cause.lowercase(Locale.US)
        fun addIf(vararg keys: String, hint: String) {
            if (keys.any { lower.contains(it) } && hint !in hints) hints.add(hint)
        }
        addIf("storage", "permission", "access", "eacces", hint = "Grant all-files access from the storage permission notice")
        addIf("rootfs", "engine", "unpack", "install", hint = "Keep enough free space for the engine and retry unpacking")
        addIf("prefix", "container", "wine", hint = "Delete engine files in Advanced settings to rebuild the Wine prefix and container")
        addIf("nemesis", "fnis", "exe", "not found", "no such file", hint = "Verify the tool executable is present in its staged mod folder")
        addIf("output", "animation", "no files", "empty", hint = "Run Nemesis/FNIS first and check that its output folder is available")
        addIf("space", "enospc", "disk", hint = "Free internal storage space before trying again")
        addIf("backup", "merge", "copy", "collision", hint = "Check the backup folder under the app's xtools-backups directory for the merge report")
        return hints
    }

    /** Returns the last [maxLines] lines of a text file, or null when absent. */
    fun tail(file: File, maxLines: Int = 40): String? {
        if (!file.isFile) return null
        return runCatching {
            val lines = file.useLines { it.toList() }
            if (lines.isEmpty()) null else lines.takeLast(maxLines.coerceAtLeast(1)).joinToString("\n")
        }.getOrNull()
    }

    fun now(timestamp: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
}
