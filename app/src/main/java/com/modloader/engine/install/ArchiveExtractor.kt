package com.modloader.engine.install

import java.io.File

class ArchiveExtractor(
    private val readerRegistry: ArchiveReaderRegistry = ArchiveReaderRegistry(),
    private val formatProbe: ArchiveFormatProbe = ArchiveFormatProbe(),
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
        }

        cancellationSignal
            .throwIfCancellationRequested()
        return writer.extractionFacts(archive, probe)
    }
}