package com.modloader.engine.install

import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * 7z reader backed by native libarchive, used only when Apache Commons Compress
 * rejects an archive. Commons Compress cannot decode folders that use the BCJ2
 * branch filter ("Multi input/output stream coders are not yet supported"), which
 * 7-Zip produces for native executables under "Ultra" compression; libarchive can.
 *
 * Path safety, entry limits, cancellation and per-entry size limits stay with
 * [ArchiveEntryWriter]; this class only streams entries into it.
 */
class LibarchiveSevenZipReader : ArchiveReader {

    override fun read(archive: File, writer: ArchiveEntryWriter) {
        val handle = try {
            Archive.readNew()
        } catch (t: Throwable) {
            throw failure(archive, t)
        }

        var descriptor: ParcelFileDescriptor? = null
        try {
            Archive.setCharset(handle, StandardCharsets.UTF_8.name().toByteArray(StandardCharsets.UTF_8))
            Archive.readSupportFilterAll(handle)
            Archive.readSupportFormat7zip(handle)

            descriptor = ParcelFileDescriptor.open(archive, ParcelFileDescriptor.MODE_READ_ONLY)
            Archive.readOpenFd(handle, descriptor.fd, BLOCK_SIZE)

            var entry = Archive.readNextHeader(handle)
            while (entry != 0L) {
                writer.checkCancellation()
                val name = ArchiveEntry.pathnameUtf8(entry)
                    ?: ArchiveEntry.pathname(entry)?.let { String(it, StandardCharsets.UTF_8) }
                if (!name.isNullOrBlank()) {
                    val type = ArchiveEntry.filetype(entry)
                    if ((type and ArchiveEntry.AE_IFMT) == ArchiveEntry.AE_IFDIR) {
                        writer.writeDirectory(name)
                    } else {
                        writer.writeFile(name) { output ->
                            val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
                            while (true) {
                                writer.checkCancellation()
                                buffer.clear()
                                Archive.readData(handle, buffer)
                                val count = buffer.position()
                                if (count <= 0) break
                                buffer.flip()
                                val bytes = ByteArray(count)
                                buffer.get(bytes)
                                output.write(bytes)
                            }
                        }
                    }
                }
                entry = Archive.readNextHeader(handle)
            }
        } catch (t: InstallCancelledException) {
            throw t
        } catch (t: Throwable) {
            throw failure(archive, t)
        } finally {
            runCatching { descriptor?.close() }
            runCatching { Archive.free(handle) }
        }
    }

    private fun failure(archive: File, cause: Throwable): ArchiveReadException {
        val message = cause.message.orEmpty()
        val code = when {
            message.contains("encrypt", ignoreCase = true) ||
                message.contains("passphrase", ignoreCase = true) ->
                ArchiveReadFailureCode.PASSWORD_PROTECTED_OR_ENCRYPTED
            else -> ArchiveReadFailureCode.CORRUPT_OR_UNSUPPORTED
        }
        return ArchiveReadException(
            code = code,
            message = "The 7z archive could not be read: ${archive.name}. ${message}".trim(),
            cause = cause
        )
    }

    private companion object {
        const val BLOCK_SIZE = 1024L * 1024L
        const val BUFFER_SIZE = 64 * 1024
    }
}