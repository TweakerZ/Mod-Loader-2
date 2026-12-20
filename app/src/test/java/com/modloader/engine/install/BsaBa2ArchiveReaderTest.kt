package com.modloader.engine.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.Deflater

class BsaBa2ArchiveReaderTest {

    @Test
    fun `bsa v104 uncompressible and compressed entries extract with probe detection`() {
        val root = Files.createTempDirectory("ml2-bsa").toFile()
        try {
            val archive = File(root, "sample.bsa")
            writeBsa(
                archive = archive,
                version = 104,
                compressedDefault = false,
                entries = listOf(
                    BsaTestEntry("meshes/a.nif", "uncompressed mesh".toByteArray(), compressed = false),
                    BsaTestEntry("meshes/b.nif", "compressed mesh ".repeat(100).toByteArray(), compressed = true)
                )
            )
            assertEquals(ArchiveFormat.BSA, ArchiveFormatProbe().probe(archive).format)

            val output = File(root, "out")
            val facts = ArchiveExtractor().extractToRawFolder(archive, output)

            assertEquals(ArchiveFormat.BSA, facts.format)
            assertEquals("uncompressed mesh", File(output, "meshes/a.nif").readText())
            assertEquals("compressed mesh ".repeat(100), File(output, "meshes/b.nif").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `bsa v105 uses 24 byte folder records for uncompressed entries`() {
        val root = Files.createTempDirectory("ml2-bsa105").toFile()
        try {
            val archive = File(root, "sample105.bsa")
            writeBsa(
                archive = archive,
                version = 105,
                compressedDefault = false,
                entries = listOf(
                    BsaTestEntry("textures/a.dds", "texture bytes".toByteArray(), compressed = false)
                )
            )
            assertEquals(ArchiveFormat.BSA, ArchiveFormatProbe().probe(archive).format)

            val output = File(root, "out")
            ArchiveExtractor().extractToRawFolder(archive, output)

            assertEquals("texture bytes", File(output, "textures/a.dds").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `ba2 gnrl archives extract stored and zlib entries`() {
        val root = Files.createTempDirectory("ml2-ba2").toFile()
        try {
            val archive = File(root, "sample.ba2")
            writeBa2(
                archive = archive,
                entries = listOf(
                    Ba2TestEntry("materials/a.bgsm", "stored material".toByteArray(), compressed = false),
                    Ba2TestEntry("meshes/b.nif", "compressed mesh ".repeat(150).toByteArray(), compressed = true)
                )
            )
            assertEquals(ArchiveFormat.BA2, ArchiveFormatProbe().probe(archive).format)

            val output = File(root, "out")
            val facts = ArchiveExtractor().extractToRawFolder(archive, output)

            assertEquals(ArchiveFormat.BA2, facts.format)
            assertEquals("stored material", File(output, "materials/a.bgsm").readText())
            assertEquals("compressed mesh ".repeat(150), File(output, "meshes/b.nif").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `ba2 dx10 archives report unsupported variant`() {
        val root = Files.createTempDirectory("ml2-ba2-dx10").toFile()
        try {
            val archive = File(root, "textures.ba2")
            val bytes = ByteArrayOutputStream()
            bytes.write("BTDX".toByteArray())
            bytes.write(leInt(1))
            bytes.write("DX10".toByteArray())
            bytes.write(leInt(0))
            bytes.write(leLong(24))
            archive.writeBytes(bytes.toByteArray())

            val failure = runCatching {
                ArchiveExtractor().extractToRawFolder(archive, File(root, "out"))
            }.exceptionOrNull()

            assertTrue(failure is ArchiveReadException)
            assertEquals(ArchiveReadFailureCode.UNSUPPORTED_VARIANT, (failure as ArchiveReadException).code)
        } finally {
            root.deleteRecursively()
        }
    }

    private data class BsaTestEntry(val path: String, val content: ByteArray, val compressed: Boolean)
    private data class Ba2TestEntry(val path: String, val content: ByteArray, val compressed: Boolean)

    private fun writeBsa(
        archive: File,
        version: Int,
        compressedDefault: Boolean,
        entries: List<BsaTestEntry>
    ) {
        val folders = entries.groupBy { it.path.substringBefore('/') }
        val totalFileNameLength = entries.sumOf { it.path.substringAfter('/').length + 1 }
        val folderNameBytes = folders.keys.sumOf { it.length + 1 }
        val folderRecordSize = if (version >= 105) 24 else 16
        val folderRecordsBytes = folderRecordSize * folders.size
        val folderBlockStart = 36 + folderRecordsBytes
        val folderBlocksSize = folders.entries.sumOf { (folder, folderEntries) ->
            1 + folder.length + 1 + folderEntries.size * 16
        }
        val fileNameTableStart = folderBlockStart + folderBlocksSize
        val dataStart = fileNameTableStart + totalFileNameLength

        // Build data section and remember offsets.
        val data = ByteArrayOutputStream()
        val dataOffsets = mutableMapOf<String, Pair<Int, Int>>()
        entries.forEach { entry ->
            val offset = dataStart + data.size()
            val stored = if (entry.compressed) {
                val compressed = deflate(entry.content)
                val block = ByteArrayOutputStream()
                block.write(leInt(entry.content.size))
                block.write(compressed)
                block.toByteArray()
            } else {
                entry.content
            }
            dataOffsets[entry.path] = offset to stored.size
            data.write(stored)
        }

        val out = ByteArrayOutputStream()
        out.write("BSA\u0000".toByteArray(Charsets.ISO_8859_1))
        out.write(leInt(version))
        out.write(leInt(36))
        var flags = 0x1 or 0x2
        if (compressedDefault) flags = flags or 0x4
        out.write(leInt(flags))
        out.write(leInt(folders.size))
        out.write(leInt(entries.size))
        out.write(leInt(folderNameBytes))
        out.write(leInt(totalFileNameLength))
        out.write(leInt(0))

        var blockOffset = folderBlockStart
        folders.forEach { (folder, folderEntries) ->
            val folderRecordOffset = blockOffset + totalFileNameLength
            out.write(leLong(0)) // hash
            if (version >= 105) {
                out.write(leInt(folderEntries.size))
                out.write(leInt(0))
                out.write(leLong(folderRecordOffset.toLong()))
            } else {
                out.write(leInt(folderEntries.size))
                out.write(leInt(folderRecordOffset))
            }
            blockOffset += 1 + folder.length + 1 + folderEntries.size * 16
        }

        folders.forEach { (folder, folderEntries) ->
            val nameBytes = (folder + "\u0000").toByteArray()
            out.write(nameBytes.size)
            out.write(nameBytes)
            folderEntries.forEach { entry ->
                val (offset, storedSize) = dataOffsets.getValue(entry.path)
                out.write(leLong(0)) // file hash
                var sizeField = storedSize
                val invertCompression = entry.compressed != compressedDefault
                if (invertCompression) sizeField = sizeField or 0x40000000
                out.write(leInt(sizeField))
                out.write(leInt(offset))
            }
        }

        entries.forEach { entry ->
            out.write((entry.path.substringAfter('/') + "\u0000").toByteArray())
        }
        out.write(data.toByteArray())
        archive.writeBytes(out.toByteArray())
    }

    private fun writeBa2(archive: File, entries: List<Ba2TestEntry>) {
        val data = ByteArrayOutputStream()
        val recordsStart = 24 + entries.size * 36
        val stored = entries.map { entry ->
            val payload = if (entry.compressed) deflate(entry.content) else entry.content
            val offset = recordsStart + data.size()
            data.write(payload)
            Triple(entry, offset, payload.size)
        }
        val nameTableOffset = recordsStart + data.size()
        val names = ByteArrayOutputStream()
        entries.forEach { entry ->
            val nameBytes = (entry.path.replace('/', '\\') + "\u0000").toByteArray()
            names.write(nameBytes.size and 0xFF)
            names.write((nameBytes.size shr 8) and 0xFF)
            names.write(nameBytes)
        }

        val out = ByteArrayOutputStream()
        out.write("BTDX".toByteArray())
        out.write(leInt(1))
        out.write("GNRL".toByteArray())
        out.write(leInt(entries.size))
        out.write(leLong(nameTableOffset.toLong()))
        stored.forEach { (entry, offset, storedSize) ->
            out.write(ByteArray(16)) // hashes/flags
            out.write(leLong(offset.toLong()))
            out.write(leInt(if (entry.compressed) storedSize else 0))
            out.write(leInt(entry.content.size))
            out.write(leInt(0xBAADF00D.toInt()))
        }
        out.write(data.toByteArray())
        out.write(names.toByteArray())
        archive.writeBytes(out.toByteArray())
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            while (!deflater.finished()) {
                val read = deflater.deflate(buffer)
                out.write(buffer, 0, read)
            }
        } finally {
            deflater.end()
        }
        return out.toByteArray()
    }

    private fun leInt(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte()
    )

    private fun leLong(value: Long): ByteArray = ByteArray(8) { index ->
        ((value shr (8 * index)) and 0xFF).toByte()
    }
}