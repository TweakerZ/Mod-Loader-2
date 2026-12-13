package com.modloader.xtools.core

import android.content.Context
import android.util.Log
import com.winlator.xenvironment.RootFS
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * Winlator compiles its data directory into the root filesystem and the Wine
 * binaries: box64's ELF interpreter, the wineserver socket directory, Wine's
 * NLS search paths, glibc data files. Every one of them names
 * `/data/data/com.winlator/files/rootfs`.
 *
 * This app installs under its own package, so that directory belongs to the
 * Winlator that may also be on the phone, which it cannot touch. A symlink to
 * the rootfs whose own path is exactly as long as that prefix stands in for
 * it, and every occurrence in the unpacked tree is replaced byte for byte.
 * Nothing shifts, so binary files stay valid.
 *
 * The link is placed under `/data/data/<package>` rather than
 * `/data/user/0/<package>`: those name the same directory, and the shorter one
 * leaves room for a link name in exactly 36 bytes.
 */
object RootFSPaths {

    private const val TAG = "RootFSPaths"
    private const val UPSTREAM_PREFIX = "/data/data/com.winlator/files/rootfs"
    private const val PREFIX_LENGTH = 36
    private const val CHUNK = 64 * 1024

    /**
     * Creates the short symlink to the rootfs, or returns null when the package
     * name leaves no room for it.
     */
    private fun shortLink(context: Context): Pair<File, ByteArray>? {
        val root = RootFS.find(context).rootDir
        if (!root.isDirectory) return null

        val home = "/data/data/" + context.packageName
        val nameLength = PREFIX_LENGTH - home.length - 1
        if (nameLength < 1) {
            Log.e(TAG, "No room for the rootfs link under $home")
            return null
        }

        val link = File(home, "r".repeat(nameLength))
        val linkPath = link.toPath()
        if (!Files.isSymbolicLink(linkPath)) {
            try {
                Files.deleteIfExists(linkPath)
                // Relative target: the link lives in the app home next to files/.
                Files.createSymbolicLink(linkPath, File("files/rootfs").toPath())
            }
            catch (t: Throwable) {
                Log.e(TAG, "Could not create ${link.absolutePath}", t)
                return null
            }
        }

        val replacement = link.absolutePath.toByteArray(StandardCharsets.US_ASCII)
        if (replacement.size != PREFIX_LENGTH) {
            Log.e(TAG, "Unexpected link length ${replacement.size}: ${link.absolutePath}")
            return null
        }
        return link to replacement
    }

    /**
     * Rewrites the parts of the tree the engine extracts at launch: box64, the
     * ALSA module that comes with the rootfs patches, the graphics driver and
     * its Vulkan ICD. All of them are written after the install-time pass, and
     * the ICD and libGL matter: pointing the Vulkan loader at the Winlator
     * directory makes the driver unloadable, which kills DXVK without a word.
     *
     * Everything extracted lands under usr, so the scan stays there and leaves
     * the wine prefix, which is several times larger, alone.
     */
    @JvmStatic
    fun prepare(context: Context): Boolean {
        val (link, replacement) = shortLink(context) ?: return false
        val root = RootFS.find(context).rootDir
        var patched = 0

        File(root, "usr").walkTopDown()
            .onEnter { dir -> !Files.isSymbolicLink(dir.toPath()) }
            .forEach { file ->
                if (!file.isFile || Files.isSymbolicLink(file.toPath())) return@forEach
                if (patchFile(file, replacement)) patched++
            }

        Log.i(TAG, "Launch paths: $patched files point at ${link.absolutePath}")
        return true
    }

    /** Rewrites the prefix across the whole unpacked tree. Runs once after unpacking. */
    @JvmStatic
    fun patchTree(context: Context): Int {
        val (link, replacement) = shortLink(context) ?: return -1
        val root = RootFS.find(context).rootDir
        var patched = 0

        root.walkTopDown()
            // bin -> usr/bin and lib -> usr/lib are symlinks: walking through
            // them scans the same files twice.
            .onEnter { dir -> !Files.isSymbolicLink(dir.toPath()) }
            .forEach { file ->
                if (!file.isFile || Files.isSymbolicLink(file.toPath())) return@forEach
                if (patchFile(file, replacement)) patched++
            }

        Log.i(TAG, "Replaced the upstream prefix in $patched files with ${link.absolutePath}")
        return patched
    }

    private fun patchFile(file: File, replacement: ByteArray): Boolean {
        if (!file.isFile || file.length() < PREFIX_LENGTH) return false
        val offsets = findOffsets(file)
        if (offsets.isEmpty()) return false

        return try {
            if (!file.canWrite()) file.setWritable(true, true)
            RandomAccessFile(file, "rw").use { handle ->
                for (offset in offsets) {
                    handle.seek(offset)
                    handle.write(replacement)
                }
            }
            true
        }
        catch (t: Throwable) {
            Log.e(TAG, "Could not patch ${file.absolutePath}", t)
            false
        }
    }

    /**
     * Finds every occurrence of the prefix. The search runs over a chunk with
     * an ISO-8859-1 view, which maps one char to one byte, so the string search
     * is used instead of a hand-written byte loop: a whole rootfs is scanned
     * here and the byte loop took minutes on a phone.
     */
    private fun findOffsets(file: File): List<Long> {
        val needle = UPSTREAM_PREFIX
        val overlap = needle.length - 1
        val offsets = java.util.TreeSet<Long>()

        try {
            java.io.FileInputStream(file).use { input ->
                val buffer = ByteArray(CHUNK + overlap)
                var position = 0L
                var carry = 0

                while (true) {
                    val read = input.read(buffer, carry, CHUNK)
                    if (read <= 0) break

                    val length = carry + read
                    val text = String(buffer, 0, length, StandardCharsets.ISO_8859_1)
                    val base = position - carry

                    var index = text.indexOf(needle)
                    while (index >= 0) {
                        offsets.add(base + index)
                        index = text.indexOf(needle, index + 1)
                    }

                    val keep = minOf(overlap, length)
                    System.arraycopy(buffer, length - keep, buffer, 0, keep)
                    position += read
                    carry = keep
                }
            }
        }
        catch (t: Throwable) {
            Log.e(TAG, "Could not scan ${file.absolutePath}", t)
        }

        return offsets.toList()
    }
}