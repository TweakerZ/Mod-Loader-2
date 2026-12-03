package com.modloader.engine.download

import com.modloader.engine.install.ArchiveFormatProbe
import com.modloader.engine.install.ArchiveFormatProbeException
import com.modloader.engine.install.ArchiveProbeFailureCode
import java.io.File
import java.io.IOException

class ArchiveFolderAccessException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

data class ArchiveFolderEntry(
    val stableId: String,
    val sourcePath: String,
    val fileName: String,
    val archiveFormat: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

data class ArchiveFolderScanResult(
    val folderName: String,
    val entries: List<ArchiveFolderEntry>
)

class ArchiveFolderScanner(
    private val archiveFormatProbe:
        ArchiveFormatProbe = ArchiveFormatProbe()
) {
    fun scan(folderPath: String): ArchiveFolderScanResult {
        val root = try {
            File(folderPath).canonicalFile
        } catch (t: IOException) {
            throw ArchiveFolderAccessException(
                "ML2 could not resolve the selected archive folder.",
                t
            )
        }

        if (!root.exists() || !root.isDirectory || !root.canRead()) {
            throw ArchiveFolderAccessException(
                "ML2 cannot read the selected archive folder. Choose the folder again."
            )
        }

        val entries = try {
            root.listFiles()
                ?.asSequence()
                ?.filter {
                    it.isFile && it.canRead()
                }
                ?.mapNotNull { file ->
                    val canonical = file.canonicalFile

                    val probeResult = try {
                        archiveFormatProbe.probe(canonical)
                    } catch (
                        exception: ArchiveFormatProbeException
                    ) {
                        if (
                            exception.code ==
                            ArchiveProbeFailureCode.UNSUPPORTED_FORMAT
                        ) {
                            return@mapNotNull null
                        }

                        throw exception
                    }

                    ArchiveFolderEntry(
                        stableId =
                            canonicalIdentityForPath(canonical.path)
                                ?: canonical.path,
                        sourcePath = canonical.path,
                        fileName = canonical.name,
                        archiveFormat =
                            probeResult.format.metadataLabel,
                        sizeBytes =
                            canonical.length().coerceAtLeast(0L),
                        lastModifiedMillis =
                            canonical.lastModified()
                                .coerceAtLeast(0L)
                    )
                }
                ?.toList()
                ?: emptyList()
        } catch (t: Throwable) {
            throw ArchiveFolderAccessException(
                "ML2 could not scan the selected archive folder. Choose the folder again or tap Refresh.",
                t
            )
        }

        return ArchiveFolderScanResult(
            folderName = root.name.takeIf { it.isNotBlank() } ?: root.path,
            entries = entries
        )
    }

    fun canonicalIdentityForPath(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return runCatching { File(path).canonicalPath }.getOrNull()
    }
}
