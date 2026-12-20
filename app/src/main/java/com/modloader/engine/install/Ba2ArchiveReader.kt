package com.modloader.engine.install

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Reads Fallout 4 style BA2 general archives (`BTDX` / `GNRL`) and extracts
 * their entries. DX10 texture archives and Starfield header variants are
 * reported as unsupported variants.
 */
class Ba2ArchiveReader : ArchiveReader {

    private data class Record(
        val path: String,
        val offset: Long,
        val packedSize: Long,
        val unpackedSize: Long
    )

    override fun read(archive: File, writer: ArchiveEntryWriter) {
        try {
            RandomAccessFile(archive, "r").use { file ->
                val length = file.length()
                file.seek(0)
                val magic = ByteArray(4)
                file.readFully(magic)
                if (String(magic, StandardCharsets.ISO_8859_1) != "BTDX") {
                    throw corrupt(archive, "Not a BA2 archive.")
                }
                val version = file.readIntLittle()
                val type = ByteArray(4)
                file.readFully(type)
                val fileCount = file.readIntLittle().toLong() and 0xFFFFFFFFL
                val nameTableOffset = file.readLongLittle()
                val archiveType = String(type, StandardCharsets.ISO_8859_1)

                if (version !in setOf(1, 7, 8)) {
                    throw unsupported(
                        archive,
                        "Unsupported BA2 version $version; only Fallout 4 GNRL archives are supported."
                    )
                }
                if (archiveType != "GNRL") {
                    throw unsupported(
                        archive,
                        "BA2 $archiveType archives are not supported yet; only GNRL archives can be extracted."
                    )
                }
                if (fileCount > MAX_FILES) {
                    throw unsupported(archive, "BA2 file count is outside the supported range: $fileCount")
                }
                if (nameTableOffset <= 0 || nameTableOffset > length) {
                    throw corrupt(archive, "BA2 name table offset is outside the archive.")
                }

                file.seek(nameTableOffset)
                val names = (0 until fileCount.toInt()).map {
                    val nameLength = file.readUnsignedLittleShort()
                    if (nameLength <= 0 || nameLength > MAX_NAME_BYTES) {
                        throw corrupt(archive, "BA2 file name length is invalid.")
                    }
                    val bytes = ByteArray(nameLength)
                    file.readFully(bytes)
                    val name = String(bytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                    if (name.isBlank()) throw corrupt(archive, "BA2 entry has an empty name.")
                    name.replace('\\', '/').trimStart('/')
                }

                val recordsStart = HEADER_SIZE
                if (recordsStart + fileCount * RECORD_SIZE > length) {
                    throw corrupt(archive, "BA2 record table is truncated.")
                }
                val records = names.mapIndexed { index, name ->
                    file.seek(recordsStart + index * RECORD_SIZE)
                    file.skipBytes(16) // name hash, extension, dir hash, flags
                    val dataOffset = file.readLongLittle()
                    val packedSize = file.readUIntLittle()
                    val unpackedSize = file.readUIntLittle()
                    if (dataOffset <= 0 || dataOffset > length) {
                        throw corrupt(archive, "BA2 entry offset is outside the archive: $name")
                    }
                    if (packedSize > MAX_ENTRY_BYTES || unpackedSize > MAX_ENTRY_BYTES) {
                        throw unsupported(archive, "BA2 entry is too large to extract safely: $name")
                    }
                    Record(name, dataOffset, packedSize, unpackedSize)
                }

                records.forEach { record ->
                    writer.checkCancellation()
                    extractEntry(archive, file, length, record, writer)
                }
            }
        } catch (exception: ArchiveReadException) {
            throw exception
        } catch (exception: InstallCancelledException) {
            throw exception
        } catch (exception: EOFException) {
            throw corrupt(archive, "The BA2 archive ended unexpectedly.", exception)
        } catch (exception: IOException) {
            throw ArchiveReadException(
                code = ArchiveReadFailureCode.IO_FAILURE,
                message = "ML2 could not read BA2 archive data: ${archive.name}",
                cause = exception
            )
        }
    }

    private fun extractEntry(
        archive: File,
        file: RandomAccessFile,
        archiveLength: Long,
        record: Record,
        writer: ArchiveEntryWriter
    ) {
        if (record.packedSize == 0L) {
            if (record.offset + record.unpackedSize > archiveLength) {
                throw corrupt(archive, "BA2 entry extends beyond the archive: ${record.path}")
            }
            writer.writeFile(record.path) { output ->
                copyRange(file, record.offset, record.unpackedSize, output)
            }
            return
        }
        if (record.offset + record.packedSize > archiveLength) {
            throw corrupt(archive, "Compressed BA2 entry extends beyond the archive: ${record.path}")
        }
        file.seek(record.offset)
        val packed = ByteArray(record.packedSize.toInt())
        file.readFully(packed)
        val unpacked = inflate(archive, record.path, packed, record.unpackedSize.toInt())
        writer.writeFile(record.path) { output ->
            output.write(unpacked)
        }
    }

    private fun inflate(archive: File, path: String, packed: ByteArray, expected: Int): ByteArray {
        val first = runCatching { inflateWith(packed, expected, nowrap = false) }
        if (first.isSuccess) return first.getOrThrow()
        val second = runCatching { inflateWith(packed, expected, nowrap = true) }
        if (second.isSuccess) return second.getOrThrow()
        throw ArchiveReadException(
            code = ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED,
            message = "BA2 entry could not be decompressed: $path (${archive.name})",
            cause = second.exceptionOrNull() ?: first.exceptionOrNull()
        )
    }

    private fun inflateWith(packed: ByteArray, expected: Int, nowrap: Boolean): ByteArray {
        val inflater = Inflater(nowrap)
        try {
            inflater.setInput(packed)
            val output = ByteArrayOutputStream(minOf(expected, 1 shl 20))
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read > 0) {
                    total += read
                    if (total > expected) throw IOException("BA2 entry expanded beyond its declared size.")
                    output.write(buffer, 0, read)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                }
            }
            if (total != expected) {
                throw IOException("BA2 entry expanded to $total bytes instead of $expected.")
            }
            return output.toByteArray()
        } finally {
            inflater.end()
        }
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
            if (read < 0) throw EOFException("BA2 entry data ended early")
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

    private fun RandomAccessFile.readUnsignedLittleShort(): Int =
        readUnsignedByte() or (readUnsignedByte() shl 8)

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
        const val HEADER_SIZE = 24L
        const val RECORD_SIZE = 36L
        const val MAX_FILES = 500_000L
        const val MAX_NAME_BYTES = 4_096
        const val MAX_ENTRY_BYTES = 512L * 1024L * 1024L
        const val BUFFER_SIZE = 64 * 1024
    }
}