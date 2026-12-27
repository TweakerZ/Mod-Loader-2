package com.modloader.engine.install

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.archivers.zip.ZipMethod
import org.tukaani.xz.LZMAInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

class ZipArchiveReader : ArchiveReader {

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private const val MAX_LZMA_DICTIONARY_BYTES = 64L * 1024L * 1024L
    }

    override fun read(
        archive: File,
        writer: ArchiveEntryWriter
    ) {
        val lzmaZip = openLzmaZip(archive)
        if (lzmaZip != null) {
            lzmaZip.use { zipFile ->
                readWithCommonsZipFile(
                    archive = archive,
                    zipFile = zipFile,
                    writer = writer
                )
            }
        } else {
            readWithZipInputStream(
                archive = archive,
                writer = writer
            )
        }
    }

    private fun readWithZipInputStream(
        archive: File,
        writer: ArchiveEntryWriter
    ) {
        try {
            ZipInputStream(
                archive.inputStream().buffered()
            ).use { zip ->
                val buffer = ByteArray(BUFFER_SIZE)
                var entry = zip.nextEntry

                while (entry != null) {
                    if (entry.isDirectory) {
                        writer.writeDirectory(entry.name)
                    } else {
                        writer.writeFile(entry.name) { output ->
                            while (true) {
                                val read = readEntryData(
                                    archive = archive,
                                    zip = zip,
                                    buffer = buffer
                                )
                                if (read < 0) break
                                if (read == 0) continue
                                output.write(buffer, 0, read)
                            }
                        }
                    }

                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (exception: ArchiveReadException) {
            throw exception
        } catch (exception: InstallCancelledException) {
            throw exception
        } catch (exception: ZipException) {
            throw corruptOrUnsupported(
                archive = archive,
                cause = exception
            )
        } catch (exception: EOFException) {
            throw truncated(
                archive = archive,
                cause = exception
            )
        } catch (exception: IOException) {
            throw ArchiveReadException(
                code = ArchiveReadFailureCode.IO_FAILURE,
                message =
                    "ML2 could not read ZIP archive data: " +
                            archive.name,
                cause = exception
            )
        }
    }

    private fun openLzmaZip(archive: File): ZipFile? {
        val zipFile = try {
            ZipFile.builder()
                .setFile(archive)
                .get()
        } catch (_: Exception) {
            return null
        }

        return try {
            val entries = zipFile.entries
            var hasLzma = false
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && entry.method == ZipMethod.LZMA.code) {
                    hasLzma = true
                    break
                }
            }
            if (hasLzma) {
                zipFile
            } else {
                zipFile.close()
                null
            }
        } catch (_: Exception) {
            runCatching { zipFile.close() }
            null
        }
    }

    private fun readWithCommonsZipFile(
        archive: File,
        zipFile: ZipFile,
        writer: ArchiveEntryWriter
    ) {
        try {
            val entries = zipFile.entries
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                writer.checkCancellation()
                if (entry.isDirectory) {
                    writer.writeDirectory(entry.name)
                } else {
                    writer.writeFile(entry.name) { output ->
                        copyCommonsEntryData(
                            archive = archive,
                            zipFile = zipFile,
                            entry = entry,
                            output = output
                        )
                    }
                }
            }
        } catch (exception: ArchiveReadException) {
            throw exception
        } catch (exception: InstallCancelledException) {
            throw exception
        } catch (exception: IOException) {
            throw corruptOrUnsupported(
                archive = archive,
                cause = exception
            )
        }
    }

    private fun copyCommonsEntryData(
        archive: File,
        zipFile: ZipFile,
        entry: ZipArchiveEntry,
        output: OutputStream
    ) {
        val input = try {
            when (entry.method) {
                ZipMethod.STORED.code -> zipFile.getRawInputStream(entry)
                ZipMethod.DEFLATED.code -> zipFile.getInputStream(entry)
                ZipMethod.LZMA.code -> openLzmaStream(zipFile, entry)
                else -> throw IOException(
                    "Unsupported ZIP compression method ${entry.method}"
                )
            }
        } catch (exception: ArchiveReadException) {
            throw exception
        } catch (exception: IOException) {
            throw corruptOrUnsupported(
                archive = archive,
                cause = exception
            )
        }

        try {
            input.use { stream ->
                val crc = CRC32()
                val buffer = ByteArray(BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = try {
                        stream.read(buffer)
                    } catch (exception: IOException) {
                        throw corruptOrUnsupported(
                            archive = archive,
                            cause = exception
                        )
                    }
                    if (read < 0) break
                    if (read == 0) continue
                    crc.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    total += read
                }
                if (entry.size >= 0 && total != entry.size) {
                    throw corruptOrUnsupported(
                        archive = archive,
                        cause = IOException(
                            "ZIP entry size mismatch: ${entry.name}"
                        )
                    )
                }
                if (entry.crc >= 0 && crc.value != entry.crc) {
                    throw corruptOrUnsupported(
                        archive = archive,
                        cause = IOException(
                            "ZIP entry CRC mismatch: ${entry.name}"
                        )
                    )
                }
            }
        } finally {
            runCatching { input.close() }
        }
    }

    private fun openLzmaStream(
        zipFile: ZipFile,
        entry: ZipArchiveEntry
    ): InputStream {
        val raw = zipFile.getRawInputStream(entry)
        try {
            val header = ByteArray(4)
            readFully(raw, header)
            val propsSize = (header[2].toInt() and 0xFF) or
                ((header[3].toInt() and 0xFF) shl 8)
            if (propsSize != 5) {
                throw IOException(
                    "Unsupported ZIP LZMA properties size: $propsSize"
                )
            }
            val props = ByteArray(propsSize)
            readFully(raw, props)
            val propsByte = props[0].toInt() and 0xFF
            val dictionarySize =
                (props[1].toInt() and 0xFF) or
                    ((props[2].toInt() and 0xFF) shl 8) or
                    ((props[3].toInt() and 0xFF) shl 16) or
                    ((props[4].toInt() and 0xFF) shl 24)
            if (propsByte >= 9 * 5 * 5) {
                throw IOException("Invalid ZIP LZMA properties")
            }
            if (dictionarySize <= 0 || dictionarySize > MAX_LZMA_DICTIONARY_BYTES) {
                throw IOException(
                    "ZIP LZMA dictionary size is out of range: $dictionarySize"
                )
            }
            if (entry.size < 0) {
                throw IOException("ZIP LZMA entry has unknown size: ${entry.name}")
            }
            return LZMAInputStream(
                raw,
                entry.size,
                props[0],
                dictionarySize
            ).apply { enableRelaxedEndCondition() }
        } catch (exception: Exception) {
            runCatching { raw.close() }
            throw exception
        }
    }

    private fun readFully(
        input: InputStream,
        buffer: ByteArray
    ) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) {
                throw EOFException("Unexpected end of ZIP entry header")
            }
            if (read == 0) continue
            offset += read
        }
    }

    private fun readEntryData(
        archive: File,
        zip: ZipInputStream,
        buffer: ByteArray
    ): Int {
        return try {
            zip.read(buffer)
        } catch (exception: ZipException) {
            throw corruptOrUnsupported(
                archive = archive,
                cause = exception
            )
        } catch (exception: EOFException) {
            throw truncated(
                archive = archive,
                cause = exception
            )
        }
    }

    private fun corruptOrUnsupported(
        archive: File,
        cause: Throwable
    ): ArchiveReadException {
        return ArchiveReadException(
            code =
                ArchiveReadFailureCode
                    .CORRUPT_OR_UNSUPPORTED,
            message =
                "The ZIP archive is corrupt, truncated, encrypted, " +
                        "or uses an unsupported compression method: " +
                        archive.name,
            cause = cause
        )
    }

    private fun truncated(
        archive: File,
        cause: Throwable
    ): ArchiveReadException {
        return ArchiveReadException(
            code =
                ArchiveReadFailureCode
                    .CORRUPT_OR_UNSUPPORTED,
            message =
                "The ZIP archive ended unexpectedly and may be " +
                        "truncated: ${archive.name}",
            cause = cause
        )
    }
}
