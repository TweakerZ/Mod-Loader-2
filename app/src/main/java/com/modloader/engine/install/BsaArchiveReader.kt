package com.modloader.engine.install

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Reads Bethesda BSA v103/v104/v105 table-of-contents entries and extracts
 * their payloads. v105 archives that use LZ4 compression are reported as an
 * unsupported variant; uncompressed v105 entries are supported.
 */
class BsaArchiveReader : ArchiveReader {

    private data class FolderRecord(val fileCount: Int, val blockOffset: Long)
    private data class FileRecord(
        val folderName: String,
        val sizeFlags: Long,
        val dataOffset: Long
    )
    private data class Entry(
        val folderName: String,
        val fileName: String,
        val compressed: Boolean,
        val storedSize: Long,
        val dataOffset: Long
    )

    override fun read(archive: File, writer: ArchiveEntryWriter) {
        try {
            RandomAccessFile(archive, "r").use { file ->
                val length = file.length()
                file.seek(0)
                val magic = ByteArray(4)
                file.readFully(magic)
                if (String(magic, StandardCharsets.ISO_8859_1) != "BSA\u0000") {
                    throw corrupt(archive, "Not a BSA archive.")
                }
                val version = file.readIntLittle()
                if (version !in setOf(103, 104, 105)) {
                    throw unsupported(archive, "Unsupported BSA version $version.")
                }
                val folderOffset = file.readUIntLittle()
                val flags = file.readUIntLittle()
                val folderCount = file.readUIntLittle()
                val fileCount = file.readUIntLittle()
                val totalFolderNameLength = file.readUIntLittle()
                val totalFileNameLength = file.readUIntLittle()
                file.readUIntLittle() // content flags

                if (flags and 0x40L != 0L) {
                    throw unsupported(archive, "Xbox360 big-endian BSA archives are not supported.")
                }
                if (flags and 0x1L == 0L || flags and 0x2L == 0L) {
                    throw unsupported(
                        archive,
                        "BSA archives without directory and file names cannot be extracted."
                    )
                }
                requireBounded(folderCount, MAX_FOLDERS, archive, "folder count")
                requireBounded(fileCount, MAX_FILES, archive, "file count")
                val folderRecordSize = if (version >= 105) 24L else 16L
                if (folderOffset < HEADER_SIZE ||
                    folderOffset + folderCount * folderRecordSize > length
                ) {
                    throw corrupt(archive, "BSA folder record table is outside the archive.")
                }

                val parsedFolders = if (version >= 105) {
                    file.seek(folderOffset)
                    (0 until folderCount.toInt()).map {
                        file.readLongLittle() // hash
                        val count = file.readIntLittle()
                        file.readIntLittle() // padding
                        val offset = file.readLongLittle()
                        FolderRecord(count, offset)
                    }
                } else {
                    file.seek(folderOffset)
                    (0 until folderCount.toInt()).map {
                        file.readLongLittle() // hash
                        val count = file.readIntLittle()
                        val offset = file.readUIntLittle()
                        FolderRecord(count, offset)
                    }
                }
                if (folderOffset + folderCount * folderRecordSize > length) {
                    throw corrupt(archive, "BSA folder record table is truncated.")
                }

                val records = mutableListOf<FileRecord>()
                var cursor = folderOffset + folderCount * folderRecordSize
                parsedFolders.forEach { folder ->
                    requireBounded(folder.fileCount.toLong(), MAX_FILES, archive, "folder file count")
                    val blockOffset = folder.blockOffset - totalFileNameLength
                    if (blockOffset < 0 || blockOffset > length) {
                        throw corrupt(archive, "BSA folder block offset is outside the archive.")
                    }
                    file.seek(blockOffset)
                    val folderName = readSizedString(file)
                    repeat(folder.fileCount) {
                        file.readLongLittle() // file name hash
                        val sizeFlags = file.readUIntLittle()
                        val dataOffset = file.readUIntLittle()
                        records += FileRecord(folderName, sizeFlags, dataOffset)
                    }
                    cursor = file.filePointer
                }

                if (cursor + totalFileNameLength > length) {
                    throw corrupt(archive, "BSA file name table is truncated.")
                }
                file.seek(cursor)
                val names = (0 until fileCount.toInt()).map {
                    readNullTerminatedString(file, MAX_NAME_BYTES)
                }

                val defaultCompressed = flags and 0x4L != 0L
                val embeddedNames = flags and 0x100L != 0L
                val entries = records.mapIndexed { index, record ->
                    val compressed = defaultCompressed != (record.sizeFlags and 0x40000000L != 0L)
                    Entry(
                        folderName = record.folderName.replace('\\', '/').trim('/'),
                        fileName = names.getOrElse(index) { "entry-$index.bin" },
                        compressed = compressed,
                        storedSize = record.sizeFlags and 0x3FFFFFFFL,
                        dataOffset = record.dataOffset
                    )
                }.filter { it.fileName.isNotBlank() }

                entries.forEach { entry ->
                    writer.checkCancellation()
                    extractEntry(archive, file, length, version, entry, embeddedNames, writer)
                }
            }
        } catch (exception: ArchiveReadException) {
            throw exception
        } catch (exception: InstallCancelledException) {
            throw exception
        } catch (exception: EOFException) {
            throw corrupt(archive, "The BSA archive ended unexpectedly.", exception)
        } catch (exception: IOException) {
            throw ArchiveReadException(
                code = ArchiveReadFailureCode.IO_FAILURE,
                message = "ML2 could not read BSA archive data: ${archive.name}",
                cause = exception
            )
        }
    }

    private fun extractEntry(
        archive: File,
        file: RandomAccessFile,
        archiveLength: Long,
        version: Int,
        entry: Entry,
        embeddedNames: Boolean,
        writer: ArchiveEntryWriter
    ) {
        if (entry.dataOffset <= 0 || entry.dataOffset > archiveLength) {
            throw corrupt(archive, "BSA entry data offset is outside the archive: ${entry.fileName}")
        }
        file.seek(entry.dataOffset)
        var dataStart = entry.dataOffset
        var storedSize = entry.storedSize
        if (embeddedNames) {
            val prefixLength = file.readUnsignedByte().toLong()
            dataStart += 1 + prefixLength
            storedSize -= 1 + prefixLength
        }
        if (storedSize < 0) {
            throw corrupt(archive, "BSA entry size is invalid: ${entry.fileName}")
        }
        val path = if (entry.folderName.isBlank()) {
            entry.fileName
        } else {
            "${entry.folderName}/${entry.fileName}"
        }

        if (!entry.compressed) {
            if (dataStart + storedSize > archiveLength) {
                throw corrupt(archive, "BSA entry extends beyond the archive: $path")
            }
            writer.writeFile(path) { output ->
                copyRange(file, dataStart, storedSize, output)
            }
            return
        }

        if (version >= 105) {
            throw ArchiveReadException(
                code = ArchiveReadFailureCode.UNSUPPORTED_VARIANT,
                message = "BSA v105 LZ4-compressed entries are not supported yet: ${archive.name}"
            )
        }
        if (storedSize < 4) {
            throw corrupt(archive, "Compressed BSA entry is missing its size prefix: $path")
        }
        file.seek(dataStart)
        val originalSize = file.readUIntLittle()
        val compressedStart = dataStart + 4
        val compressedSize = storedSize - 4
        if (originalSize == 0L && compressedSize == 0L) {
            writer.writeFile(path) { }
            return
        }
        if (compressedStart + compressedSize > archiveLength) {
            throw corrupt(archive, "Compressed BSA entry extends beyond the archive: $path")
        }
        writer.writeFile(path) { output ->
            file.seek(compressedStart)
            InflaterInputStream(FileRangeInputStream(file, compressedSize), Inflater(false)).use { input ->
                input.copyTo(output)
            }
        }
    }

    private fun readSizedString(file: RandomAccessFile): String {
        val length = file.readUnsignedByte()
        if (length == 0) return ""
        val bytes = ByteArray(length)
        file.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8).trimEnd('\u0000')
    }

    private fun readNullTerminatedString(file: RandomAccessFile, maxBytes: Int): String {
        val bytes = java.io.ByteArrayOutputStream()
        while (true) {
            val value = file.read()
            if (value < 0) throw EOFException("Missing BSA string terminator")
            if (value == 0) break
            bytes.write(value)
            if (bytes.size() > maxBytes) {
                throw IOException("BSA string exceeds the configured limit")
            }
        }
        return String(bytes.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun copyRange(
        file: RandomAccessFile,
        start: Long,
        length: Long,
        output: OutputStream
    ) {
        file.seek(start)
        val buffer = ByteArray(BUFFER_SIZE)
        var remaining = length
        while (remaining > 0) {
            val read = file.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw EOFException("BSA entry data ended early")
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun RandomAccessFile.readIntLittle(): Int =
        Integer.reverseBytes(readInt())

    private fun RandomAccessFile.readUIntLittle(): Long =
        readIntLittle().toLong() and 0xFFFFFFFFL

    private fun RandomAccessFile.readLongLittle(): Long =
        java.lang.Long.reverseBytes(readLong())

    private fun requireBounded(value: Long, max: Long, archive: File, label: String) {
        if (value < 0 || value > max) {
            throw unsupported(archive, "BSA $label is outside the supported range: $value")
        }
    }

    private fun corrupt(archive: File, message: String, cause: Throwable? = null) =
        ArchiveReadException(
            code = ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED,
            message = "$message (${archive.name})",
            cause = cause
        )

    private fun unsupported(archive: File, message: String) =
        ArchiveReadException(
            code = ArchiveReadFailureCode.UNSUPPORTED_VARIANT,
            message = "$message (${archive.name})"
        )

    private companion object {
        const val HEADER_SIZE = 36L
        const val MAX_FOLDERS = 250_000L
        const val MAX_FILES = 1_000_000L
        const val MAX_NAME_BYTES = 4_096
        const val BUFFER_SIZE = 64 * 1024
    }
}

/** One entry range inside the archive; closing it does not close the shared RandomAccessFile. */
private class FileRangeInputStream(
    private val file: RandomAccessFile,
    length: Long
) : InputStream() {
    private var remaining = length

    override fun read(): Int {
        if (remaining <= 0) return -1
        val value = file.read()
        if (value >= 0) remaining--
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0) return -1
        val requested = minOf(length.toLong(), remaining).toInt()
        val read = file.read(buffer, offset, requested)
        if (read > 0) remaining -= read
        return read
    }

    override fun close() {
        // The caller owns the RandomAccessFile.
    }
}