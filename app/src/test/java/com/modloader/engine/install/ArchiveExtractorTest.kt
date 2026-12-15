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

    @Test
    fun `7z rejected by commons compress retries with the fallback reader`() {
        val archive = temporary.newFile("bcj2.7z").apply {
            writeBytes(sevenZSignature + ByteArray(16))
        }
        val output = temporary.newFolder("raw-fallback")
        val failingReader = object : ArchiveReader {
            override fun read(archive: File, writer: ArchiveEntryWriter) {
                throw ArchiveReadException(
                    ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED,
                    "Multi input/output stream coders are not yet supported"
                )
            }
        }
        val fallback = object : ArchiveReader {
            override fun read(archive: File, writer: ArchiveEntryWriter) {
                writer.writeFile("Data/mod.esp") { it.write("decoded-by-fallback".toByteArray()) }
            }
        }
        val probe = ArchiveFormatProbe()
        val extractor = ArchiveExtractor(
            readerRegistry = ArchiveReaderRegistry(
                formatProbe = probe,
                zipReader = failingReader,
                sevenZipReader = failingReader,
                rar4Reader = failingReader,
                rar5Reader = failingReader
            ),
            formatProbe = probe,
            fallbackReaderFactory = { fallback },
            createWriter = { dir, signal ->
                ArchiveEntryWriter(dir, cancellationSignal = signal)
            }
        )

        val facts = extractor.extractToRawFolder(archive, output)

        assertEquals("decoded-by-fallback", File(output, "Data/mod.esp").readText())
        assertEquals(1, facts.completedFiles)
    }

    @Test
    fun `fallback is not used for a non-retryable failure`() {
        val archive = temporary.newFile("encrypted.7z").apply {
            writeBytes(sevenZSignature + ByteArray(16))
        }
        val output = temporary.newFolder("raw-no-fallback")
        val encryptedReader = object : ArchiveReader {
            override fun read(archive: File, writer: ArchiveEntryWriter) {
                throw ArchiveReadException(
                    ArchiveReadFailureCode.PASSWORD_PROTECTED_OR_ENCRYPTED,
                    "encrypted"
                )
            }
        }
        var fallbackUsed = false
        val probe = ArchiveFormatProbe()
        val extractor = ArchiveExtractor(
            readerRegistry = ArchiveReaderRegistry(
                formatProbe = probe,
                zipReader = encryptedReader,
                sevenZipReader = encryptedReader,
                rar4Reader = encryptedReader,
                rar5Reader = encryptedReader
            ),
            formatProbe = probe,
            fallbackReaderFactory = {
                fallbackUsed = true
                object : ArchiveReader {
                    override fun read(archive: File, writer: ArchiveEntryWriter) = Unit
                }
            },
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

        assertEquals(ArchiveReadFailureCode.PASSWORD_PROTECTED_OR_ENCRYPTED, failure.code)
        assertTrue(!fallbackUsed)
    }
}