package com.modloader.engine.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchiveExtractorTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val sevenZSignature = byteArrayOf(
        0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C
    )

    @Test
    fun `out of memory while decoding becomes an actionable archive failure`() {
        val archive = temporary.newFile("huge.7z").apply {
            writeBytes(sevenZSignature + ByteArray(16))
        }
        val output = temporary.newFolder("raw")
        val outOfMemoryReader = object : ArchiveReader {
            override fun read(archive: File, writer: ArchiveEntryWriter) {
                throw OutOfMemoryError("decoder dictionary")
            }
        }
        val probe = ArchiveFormatProbe()
        val extractor = ArchiveExtractor(
            readerRegistry = ArchiveReaderRegistry(
                formatProbe = probe,
                zipReader = outOfMemoryReader,
                sevenZipReader = outOfMemoryReader,
                rar4Reader = outOfMemoryReader,
                rar5Reader = outOfMemoryReader
            ),
            formatProbe = probe,
            createWriter = { dir, signal ->
                ArchiveEntryWriter(dir, cancellationSignal = signal)
            }
        )

        val failure = try {
            extractor.extractToRawFolder(archive, output)
            throw AssertionError("Expected ArchiveReadException")
        } catch (expected: ArchiveReadException) {
            expected
        }

        assertEquals(ArchiveReadFailureCode.DECODER_MEMORY_LIMIT_EXCEEDED, failure.code)
        assertTrue(failure.message.orEmpty().contains("ran out of memory"))
        assertTrue(failure.cause is OutOfMemoryError)
    }
}