package com.resaver.android

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CleanReportInput(
    val format: SaveVersionInfo?,
    val summary: SaveSummary?,
    val scan: ScanReport?,
    val options: CleanOptions,
    val selectedScripts: Set<String>,
    val backupCount: Int
)

data class CleanReport(
    val saveName: String,
    val body: String,
    val canClean: Boolean
)

/**
 * Formats the pre-clean report shown before a save is modified. Every number
 * is either taken from the loaded SaveEngine graph or from the header probe;
 * missing data is labelled as unavailable instead of guessed.
 */
object CleanReportFormatter {

    fun build(input: CleanReportInput): CleanReport {
        val format = input.format
        val summary = input.summary
        val scan = input.scan
        val name = format?.fileName ?: summary?.fileName ?: "Unknown save"
        val builder = StringBuilder()

        builder.appendLine("File: $name")
        val sizeLine = when {
            format != null -> {
                val mb = format.fileSizeBytes / 1048576.0
                "Size: ${String.format(Locale.US, "%.2f MB", mb)} (${format.fileSizeBytes} bytes)"
            }
            summary != null -> "Size: ${String.format(Locale.US, "%.2f MB", summary.sizeMb)}"
            else -> "Size: unavailable"
        }
        builder.appendLine(sizeLine)
        format?.lastModifiedMillis?.let {
            builder.appendLine("Modified: ${formatDateTime(it)}")
        }

        builder.appendLine()
        builder.appendLine("Header")
        builder.appendLine("Magic: ${format?.magic ?: "Not detected"}")
        builder.appendLine("Save version: ${format?.formatVersion?.toString() ?: "Not detected"}")
        builder.appendLine("Header size: ${format?.headerSize?.let { "$it bytes" } ?: "Not detected"}")
        builder.appendLine("Game: ${format?.gameLabel ?: summary?.game ?: "Unknown"}")
        builder.appendLine("Form version: ${format?.formVersion?.toString() ?: "Not available"}")
        builder.appendLine("Version string: ${format?.versionString ?: "Not available"}")
        builder.appendLine("Compression: ${format?.compression ?: summary?.compressed ?: "Not decoded"}")
        builder.appendLine(
            "Compatibility: ${
                if (format != null) {
                    if (format.canClean) "Supported" else "BLOCKED"
                } else {
                    "Not checked"
                }
            }${format?.let { " — ${it.reason}" } ?: ""}"
        )

        builder.appendLine()
        builder.appendLine("Parsed contents")
        if (summary == null) {
            builder.appendLine("Save details have not been loaded.")
        } else {
            builder.appendLine("Player: ${summary.playerName.ifBlank { "Unnamed save" }}")
            builder.appendLine("Location: ${summary.location.ifBlank { "Unknown" }}")
            builder.appendLine("Level: ${summary.level}")
            builder.appendLine("Save slot: #${summary.saveNumber}")
            builder.appendLine("Plugins: ${summary.pluginCount}")
            builder.appendLine("Change forms: ${summary.formCount}")
            builder.appendLine("Scripts: ${summary.scriptCount}")
            builder.appendLine("Script instances: ${summary.instanceCount}")
            builder.appendLine("References: ${summary.referenceCount}")
            builder.appendLine("Active threads: ${summary.threadCount}")
        }

        builder.appendLine()
        builder.appendLine("Issues found")
        if (scan == null) {
            builder.appendLine("Scan has not been run.")
        } else {
            builder.appendLine("Undefined elements: ${scan.undefinedElements}")
            builder.appendLine("Undefined threads: ${scan.undefinedThreads}")
            builder.appendLine("Unattached instances: ${scan.unattachedInstances}")
            builder.appendLine("Non-existent created forms: ${scan.nonexistentInstances}")
            builder.appendLine("Formlist nullrefs: ${scan.formlistNullrefs} in ${scan.formlistsAffected} lists")
            val flagged = scan.scripts.filter { it.flagged }
            builder.appendLine("Flagged scripts: ${flagged.size} of ${scan.scripts.size}")
            flagged.take(8).forEach { script ->
                val details = buildList {
                    if (script.undefined) add("undefined")
                    if (script.unattachedInstances > 0) add("${script.unattachedInstances} unattached")
                    if (script.nonexistentInstances > 0) add("${script.nonexistentInstances} non-existent")
                }.joinToString(", ")
                builder.appendLine("  • ${script.name}${if (details.isEmpty()) "" else " ($details)"}")
            }
            if (flagged.size > 8) {
                builder.appendLine("  …and ${flagged.size - 8} more")
            }
        }

        builder.appendLine()
        builder.appendLine("Selected actions")
        val actions = describeActions(input.options, input.selectedScripts, scan)
        if (actions.isEmpty()) {
            builder.appendLine("Nothing selected — cleaning will not run.")
        } else {
            actions.forEach { builder.appendLine("• $it") }
        }

        builder.appendLine()
        builder.appendLine("Backup")
        builder.appendLine(
            "${input.backupCount} existing app-private backup(s). " +
                "A new timestamped copy of the original save will be created before cleaning."
        )

        builder.appendLine()
        builder.appendLine("Limitations")
        val limitations = format?.limitations ?: listOf(
            "Header analysis is unavailable; only the loaded save details are shown."
        )
        limitations.forEach { builder.appendLine("• $it") }

        return CleanReport(
            saveName = name,
            body = builder.toString().trimEnd(),
            canClean = format?.canClean ?: true
        )
    }

    internal fun describeActions(
        options: CleanOptions,
        selectedScripts: Set<String>,
        scan: ScanReport?
    ): List<String> = buildList {
        if (options.undefined) {
            val elements = scan?.undefinedElements ?: 0
            val threads = scan?.undefinedThreads ?: 0
            add("Remove undefined elements ($elements elements, $threads threads)")
        }
        if (options.unattached) {
            add("Remove unattached instances (${scan?.unattachedInstances ?: 0})")
        }
        if (options.nonexistent) {
            add("Remove non-existent created forms (${scan?.nonexistentInstances ?: 0})")
        }
        if (options.formlists) {
            add("Clean formlist nullrefs (${scan?.formlistNullrefs ?: 0} in ${scan?.formlistsAffected ?: 0} lists)")
        }
        if (options.namedScripts && selectedScripts.isNotEmpty()) {
            val names = selectedScripts.sorted()
            val shown = names.take(6).joinToString(", ")
            val suffix = if (names.size > 6) ", … (${names.size} total)" else ""
            add("Remove selected scripts (${names.size}): $shown$suffix")
        }
    }

    private fun formatDateTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
}
