package com.modloader.engine.install

import java.io.File

class ArchiveExtractor(
    private val readerRegistry: ArchiveReaderRegistry = ArchiveReaderRegistry(),
    private val formatProbe: ArchiveFormatProbe = ArchiveFormatProbe(),
    /**
     * Fallback reader for 7z archives that Commons Compress rejects (for example
     * BCJ2 folders). Created lazily so the native library is only loaded when
     * actually needed.
     */
    private val fallbackReaderFactory: (() -> ArchiveReader)? = { LibarchiveSevenZipReader() },
    private val createWriter: (File, InstallCancellationSignal) -> ArchiveEntryWriter = { output, signal ->
        ArchiveEntryWriter(outputDir = output, cancellationSignal = signal)
    }
) {
    fun extractToRawFolder(
        archive: File,
        outputDir: File,
        cancellationSignal:
        InstallCancellationSignal =
            InstallCancellationSignal.NONE
    ): ArchiveExtractionFacts {
        cancellationSignal
            .throwIfCancellationRequested()

        val probe = formatProbe.probe(archive)
        val reader = readerRegistry.findReader(probe.format, archive.name)
        val writer = createWriter(outputDir, cancellationSignal)

        try {
            reader.read(
                archive = archive,
                writer = writer
            )
        } catch (error: OutOfMemoryError) {
            // A single large decoder allocation (for example the LZMA dictionary
            // of a multi-gigabyte 7z) can exceed the device heap even though it
            // is inside the reader's configured decoder-memory budget. Surface it
            // as a normal archive failure so the preparation session is cleaned up
            // and the user gets an actionable message instead of the process dying.
            throw ArchiveReadException(
                code = ArchiveReadFailureCode.DECODER_MEMORY_LIMIT_EXCEEDED,
                message = "ML2 ran out of memory while reading ${archive.name}. " +
                    "Close other apps or free memory, then try again.",
                cause = error
            )
        } catch (failure: ArchiveReadException) {
            // Commons Compress cannot decode 7z BCJ2 folders; retry those with
            // native libarchive before giving up.
            if (probe.format == ArchiveFormat.SEVEN_Z &&
                failure.code in FALLBACK_CODES
            ) {
                return extractWithFallback(archive, outputDir, probe, failure, cancellationSignal)
            }
            throw failure
        }

        cancellationSignal
            .throwIfCancellationRequested()
        return writer.extractionFacts(archive, probe)
    }

    private fun extractWithFallback(
        archive: File,
        outputDir: File,
        probe: ArchiveFormatProbeResult,
        primaryFailure: ArchiveReadException,
        cancellationSignal: InstallCancellationSignal
    ): ArchiveExtractionFacts {
        val fallback = fallbackReaderFactory?.invoke() ?: throw primaryFailure
        // The primary pass may have written some entries before failing; start clean.
        outputDir.listFiles()?.forEach { child -> child.deleteRecursively() }
        val fallbackWriter = createWriter(outputDir, cancellationSignal)
        try {
            fallback.read(archive = archive, writer = fallbackWriter)
            cancellationSignal.throwIfCancellationRequested()
        } catch (cancelled: InstallCancelledException) {
            throw cancelled
        } catch (fallbackFailure: ArchiveReadException) {
            fallbackFailure.addSuppressed(primaryFailure)
            throw fallbackFailure
        } catch (other: Exception) {
            val wrapped = ArchiveReadException(
                code = ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED,
                message = "The 7z archive could not be read: ${archive.name}.",
                cause = other
            )
            wrapped.addSuppressed(primaryFailure)
            throw wrapped
        }
        return fallbackWriter.extractionFacts(archive, probe)
    }

    private companion object {
        val FALLBACK_CODES = setOf(
            ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED,
            ArchiveReadFailureCode.IO_FAILURE
        )
    }
}