package com.modloader.engine.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipArchiveReaderTest {
    @Test
    fun `extracts deflated nested and unicode entries`() {
        withFixture("deflated") { fixture ->
            createZip(fixture.archive) { zip ->
                zip.putNextEntry(ZipEntry("Data/"))
                zip.closeEntry()

                zip.putNextEntry(
                    ZipEntry("Data/Caf\u00E9.txt").apply {
                        method = ZipEntry.DEFLATED
                    }
                )
                zip.write(
                    "deflated content".toByteArray(
                        StandardCharsets.UTF_8
                    )
                )
                zip.closeEntry()
            }

            readArchive(fixture)

            assertTrue(
                File(fixture.outputDir, "Data").isDirectory
            )
            assertEquals(
                "deflated content",
                File(
                    fixture.outputDir,
                    "Data/Caf\u00E9.txt"
                ).readText()
            )
        }
    }

    @Test
    fun `extracts stored entries`() {
        withFixture("stored") { fixture ->
            val content = "stored content".toByteArray(
                StandardCharsets.UTF_8
            )
            val checksum = CRC32().apply {
                update(content)
            }

            createZip(fixture.archive) { zip ->
                val entry = ZipEntry("stored.txt").apply {
                    method = ZipEntry.STORED
                    size = content.size.toLong()
                    compressedSize = content.size.toLong()
                    crc = checksum.value
                }

                zip.putNextEntry(entry)
                zip.write(content)
                zip.closeEntry()
            }

            readArchive(fixture)

            assertEquals(
                "stored content",
                File(
                    fixture.outputDir,
                    "stored.txt"
                ).readText()
            )
        }
    }

    @Test
    fun `extracts zero byte files`() {
        withFixture("zero-byte") { fixture ->
            createZip(fixture.archive) { zip ->
                zip.putNextEntry(
                    ZipEntry("Data/empty.txt")
                )
                zip.closeEntry()
            }

            readArchive(fixture)

            val extracted = File(
                fixture.outputDir,
                "Data/empty.txt"
            )

            assertTrue(extracted.isFile)
            assertEquals(0L, extracted.length())
        }
    }

    @Test
    fun `empty zip succeeds without producing files`() {
        withFixture("empty") { fixture ->
            createZip(fixture.archive) {
                // A closed ZipOutputStream writes a valid empty ZIP.
            }

            readArchive(fixture)

            assertTrue(
                fixture.outputDir.listFiles()
                    .orEmpty()
                    .isEmpty()
            )
        }
    }

    @Test
    fun `truncated zip fails precisely and removes partial output`() {
        withFixture("truncated") { fixture ->
            val content = ByteArray(256 * 1024).also { bytes ->
                Random(1234L).nextBytes(bytes)
            }

            createZip(fixture.archive) { zip ->
                zip.putNextEntry(
                    ZipEntry("Data/truncated.bin")
                )
                zip.write(content)
                zip.closeEntry()
            }

            val archiveBytes = fixture.archive.readBytes()
            fixture.archive.writeBytes(
                archiveBytes.copyOf(
                    archiveBytes.size / 2
                )
            )

            val failure = expectReadFailure {
                readArchive(fixture)
            }

            assertEquals(
                ArchiveReadFailureCode
                    .CORRUPT_OR_UNSUPPORTED,
                failure.code
            )
            assertFalse(
                File(
                    fixture.outputDir,
                    "Data/truncated.bin"
                ).exists()
            )
        }
    }

    @Test
    fun `unsafe zip path is rejected by the shared writer`() {
        withFixture("unsafe-path") { fixture ->
            createZip(fixture.archive) { zip ->
                zip.putNextEntry(
                    ZipEntry("../escape.txt")
                )
                zip.write(
                    "escape".toByteArray(
                        StandardCharsets.UTF_8
                    )
                )
                zip.closeEntry()
            }

            val failure = expectReadFailure {
                readArchive(fixture)
            }

            assertEquals(
                ArchiveReadFailureCode.UNSAFE_ENTRY_PATH,
                failure.code
            )
            assertFalse(
                File(fixture.root, "escape.txt").exists()
            )
        }
    }

    @Test
    fun `duplicate zip destinations keep the last entry`() {
        withFixture("duplicate") { fixture ->
            createZip(fixture.archive) { zip ->
                zip.putNextEntry(
                    ZipEntry("Data/example.txt")
                )
                zip.write("first".toByteArray())
                zip.closeEntry()

                zip.putNextEntry(
                    ZipEntry("Data//example.txt")
                )
                zip.write("second".toByteArray())
                zip.closeEntry()
            }

            readArchive(fixture)

            assertEquals(
                "second",
                File(
                    fixture.outputDir,
                    "Data/example.txt"
                ).readText()
            )
        }
    }

    @Test
    fun `extracts mixed stored deflated and LZMA zip entries`() {
        withFixture("lzma") { fixture ->
            fixture.archive.writeBytes(
                Base64.getDecoder().decode(MIXED_LZMA_ZIP_BASE64)
            )

            readArchive(fixture)

            assertEquals(
                "stored content",
                File(fixture.outputDir, "Data/stored.txt").readText()
            )
            assertEquals(
                "deflated content ".repeat(20),
                File(fixture.outputDir, "Data/deflated.txt").readText()
            )
            assertEquals(
                "LZMA compressed content\n",
                File(fixture.outputDir, "Data/LZMA.txt").readText()
            )
            assertEquals(
                "unicode LZMA content",
                File(fixture.outputDir, "Data/Caf\u00E9.txt").readText()
            )
        }
    }

    @Test
    fun `zip extraction obeys expanded byte limits`() {
        withFixture("byte-limit") { fixture ->
            createZip(fixture.archive) { zip ->
                zip.putNextEntry(
                    ZipEntry("large.bin")
                )
                zip.write(
                    byteArrayOf(1, 2, 3, 4, 5)
                )
                zip.closeEntry()
            }

            val failure = expectReadFailure {
                readArchive(
                    fixture = fixture,
                    limits = ExtractionLimits(
                        maxEntries = 10,
                        maxFileBytes = 4,
                        maxTotalBytes = 20,
                        maxRelativePathCharacters = 100
                    )
                )
            }

            assertEquals(
                ArchiveReadFailureCode
                    .FILE_SIZE_LIMIT_EXCEEDED,
                failure.code
            )
            assertFalse(
                File(
                    fixture.outputDir,
                    "large.bin"
                ).exists()
            )
        }
    }

    private fun readArchive(
        fixture: Fixture,
        limits: ExtractionLimits = ExtractionLimits()
    ) {
        ZipArchiveReader().read(
            archive = fixture.archive,
            writer = ArchiveEntryWriter(
                outputDir = fixture.outputDir,
                limits = limits,
                debugLog = {}
            )
        )
    }

    private fun createZip(
        archive: File,
        content: (ZipOutputStream) -> Unit
    ) {
        ZipOutputStream(
            archive.outputStream().buffered()
        ).use { zip ->
            content(zip)
        }
    }

    private fun expectReadFailure(
        action: () -> Unit
    ): ArchiveReadException {
        try {
            action()
            throw AssertionError(
                "Expected ArchiveReadException"
            )
        } catch (exception: ArchiveReadException) {
            return exception
        }
    }

    private fun withFixture(
        name: String,
        action: (Fixture) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "ml2-zip-reader-$name"
        ).toFile()
        val archive = File(root, "example.zip")
        val outputDir = File(root, "output").apply {
            check(mkdirs())
        }

        try {
            action(
                Fixture(
                    root = root,
                    archive = archive,
                    outputDir = outputDir
                )
            )
        } finally {
            root.deleteRecursively()
        }
    }

    private data class Fixture(
        val root: File,
        val archive: File,
        val outputDir: File
    )

    private companion object {
        val MIXED_LZMA_ZIP_BASE64 = listOf(
            "UEsDBBQAAAAAAJo+m10AAAAAAAAAAAAAAAAFAAAARGF0YS9QSwMEFAAAAAAAmj6bXR1z7m0OAAAADgAAAA8AAABEYXRhL3N0b3JlZC50eHRzdG9yZWQgY29udGVudFBLAwQUAAAACACaPptdK8MdAhgAAABUAQAAEQAAAERhdGEvZGVmbGF0ZWQudHh0S0lNy0ksSU1RSM7PK0nNK1FIGRWgVAAAUEsDBD8AAgAOAJo+m11uFKCIKwAAABgAAAANAAAARGF0YS9MWk1BLnR4dAkEBQBdAACAAAAmFoW8RfDa55H2SdP/zGFyg6nzim0aBCakUTj//zdsAABQSwMEPwACCA4Amj6bXb9JOHgoAAAAFAAAAA4AAABEYXRhL0NhZsOpLnR4dAkEBQBdAACAAAA6m4lgxUMGSYjqgY9Ydi98UX2TEjdOm46R/+PZYABQSwECFAMUAAAAAACaPptdAAAAAAAAAAAAAAAABQAAAAAAAAAAABAA/UEAAAAARGF0YS9QSwECFAMUAAAAAACaPptdHXPubQ4AAAAOAAAADwAAAAAAAAAAAAAAgAEjAAAARGF0YS9zdG9yZWQudHh0UEsBAhQDFAAAAAgAmj6bXSvDHQIYAAAAVAEAABEAAAAAAAAAAAAAAIABXgAAAERhdGEvZGVmbGF0ZWQudHh0UEsBAj8DPwACAA4Amj6bXW4UoIgrAAAAGAAAAA0AAAAAAAAAAAAAAIABpQAAAERhdGEvTFpNQS50eHRQSwECPwM/AAIIDgCaPptdv0k4eCgAAAAUAAAADgAAAAAAAAAAAAAAgAH7AAAARGF0YS9DYWbDqS50eHRQSwUGAAAAAAUABQAmAQAATwEAAAAA"
        ).joinToString("")
    }

}