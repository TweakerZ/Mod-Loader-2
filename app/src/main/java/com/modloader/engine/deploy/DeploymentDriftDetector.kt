package com.modloader.engine.deploy

import com.modloader.engine.integrity.ManagedContentIntegrity
import com.modloader.engine.model.DeploymentRecord
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class DeploymentDriftKind {
    MISSING,
    TYPE_MISMATCH,
    MODIFIED,
    UNREADABLE,
    HASH_UNAVAILABLE
}

data class DeploymentDriftItem(
    val targetLabel: String,
    val normalizedPath: String,
    val deployPath: String,
    val kind: DeploymentDriftKind,
    val expectedHash: String,
    val actualHash: String? = null,
    val sizeBytes: Long? = null,
    val message: String = ""
)

data class DeploymentDriftReport(
    val gameId: String,
    val checkedAtEpochMillis: Long,
    val checkedCount: Int,
    val items: List<DeploymentDriftItem>,
    val unavailableTargets: List<String> = emptyList()
) {
    val hasDrift: Boolean
        get() = items.any { it.kind != DeploymentDriftKind.HASH_UNAVAILABLE }

    val driftedCount: Int
        get() = items.count { it.kind != DeploymentDriftKind.HASH_UNAVAILABLE }

    fun toSummary(): String = buildString {
        appendLine("External deployment drift check (read-only)")
        appendLine("Game: $gameId")
        appendLine("Checked at: $checkedAtEpochMillis (epoch ms)")
        appendLine("Recorded files checked: $checkedCount")
        if (unavailableTargets.isNotEmpty()) {
            unavailableTargets.forEach { appendLine("  - $it") }
        }
        if (items.isEmpty() && unavailableTargets.isEmpty()) {
            appendLine("No mismatches found against recorded deployment manifests.")
            appendLine("Only recorded files were checked; unrecorded files are not scanned.")
            return@buildString
        }
        val drifted = items.filter { it.kind != DeploymentDriftKind.HASH_UNAVAILABLE }
        val hashUnavailable = items.filter { it.kind == DeploymentDriftKind.HASH_UNAVAILABLE }
        if (drifted.isEmpty()) {
            appendLine("No file content drift found.")
        } else {
            appendLine("Drifted files: ${drifted.size}")
            drifted.forEach { item ->
                appendLine("  - [${item.kind}] ${item.targetLabel}: ${item.deployPath}")
                appendLine("    ${item.message}")
            }
        }
        if (hashUnavailable.isNotEmpty()) {
            appendLine("Legacy records without a comparable SHA-256 hash: ${hashUnavailable.size}")
            hashUnavailable.forEach { item ->
                appendLine("  - ${item.targetLabel}: ${item.deployPath}")
            }
        }
        appendLine("Only recorded files were checked; unrecorded files are not scanned.")
    }.trimEnd()
}

data class DeploymentDriftTarget(
    val label: String,
    val deployRoot: File?,
    val records: List<DeploymentRecord>,
    val unavailableReason: String? = null
)

/**
 * Compares deployed target files against recorded manifest hashes. It is a
 * read-only point-in-time check, not continuous monitoring.
 */
class DeploymentDriftDetector(
    private val digestFile: (File) -> String? = ::sha256Hex,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun detect(gameId: String, targets: List<DeploymentDriftTarget>): DeploymentDriftReport {
        val items = mutableListOf<DeploymentDriftItem>()
        val unavailable = mutableListOf<String>()
        var checked = 0

        targets.forEach { target ->
            if (target.deployRoot == null) {
                unavailable += "${target.label}: ${target.unavailableReason ?: "target folder unavailable"}"
                return@forEach
            }
            val root = runCatching { target.deployRoot.canonicalFile }.getOrElse { target.deployRoot }
            val rootPrefix = root.path + File.separator

            target.records.forEach { record ->
                checked++
                if (!ManagedContentIntegrity.hasRecordedHash(record.hash)) {
                    items += DeploymentDriftItem(
                        targetLabel = target.label,
                        normalizedPath = record.normalizedPath,
                        deployPath = record.deployPath,
                        kind = DeploymentDriftKind.HASH_UNAVAILABLE,
                        expectedHash = record.hash,
                        message = "Manifest record has no comparable SHA-256 hash."
                    )
                    return@forEach
                }

                val targetFile = File(root, record.deployPath)
                val canonical = runCatching { targetFile.canonicalFile }.getOrNull()
                if (canonical == null || !canonical.path.startsWith(rootPrefix)) {
                    items += DeploymentDriftItem(
                        targetLabel = target.label,
                        normalizedPath = record.normalizedPath,
                        deployPath = record.deployPath,
                        kind = DeploymentDriftKind.UNREADABLE,
                        expectedHash = record.hash,
                        message = "Recorded path could not be resolved safely inside the target folder."
                    )
                    return@forEach
                }

                when {
                    !canonical.exists() -> items += DeploymentDriftItem(
                        targetLabel = target.label,
                        normalizedPath = record.normalizedPath,
                        deployPath = record.deployPath,
                        kind = DeploymentDriftKind.MISSING,
                        expectedHash = record.hash,
                        message = "Deployed file is missing from the target folder."
                    )

                    !canonical.isFile -> items += DeploymentDriftItem(
                        targetLabel = target.label,
                        normalizedPath = record.normalizedPath,
                        deployPath = record.deployPath,
                        kind = DeploymentDriftKind.TYPE_MISMATCH,
                        expectedHash = record.hash,
                        message = "Recorded path is no longer a regular file."
                    )

                    else -> {
                        val actual = digestFile(canonical)
                        if (actual == null) {
                            items += DeploymentDriftItem(
                                targetLabel = target.label,
                                normalizedPath = record.normalizedPath,
                                deployPath = record.deployPath,
                                kind = DeploymentDriftKind.UNREADABLE,
                                expectedHash = record.hash,
                                sizeBytes = canonical.length(),
                                message = "Deployed file could not be read for hashing."
                            )
                        } else if (!actual.equals(record.hash, ignoreCase = true)) {
                            items += DeploymentDriftItem(
                                targetLabel = target.label,
                                normalizedPath = record.normalizedPath,
                                deployPath = record.deployPath,
                                kind = DeploymentDriftKind.MODIFIED,
                                expectedHash = record.hash,
                                actualHash = actual,
                                sizeBytes = canonical.length(),
                                message = "Deployed file content differs from the recorded deployment hash."
                            )
                        }
                    }
                }
            }
        }

        return DeploymentDriftReport(
            gameId = gameId,
            checkedAtEpochMillis = now(),
            checkedCount = checked,
            items = items,
            unavailableTargets = unavailable
        )
    }

    private companion object {
        fun sha256Hex(file: File): String? {
            if (!file.isFile) return null
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) digest.update(buffer, 0, read)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                null
            }
        }
    }
}
