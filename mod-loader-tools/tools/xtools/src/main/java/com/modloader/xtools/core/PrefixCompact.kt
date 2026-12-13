package com.modloader.xtools.core

import android.content.Context
import android.system.Os
import android.util.Log
import com.winlator.xenvironment.RootFS
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files

/**
 * Wine's prefix carries its own copy of every Windows DLL, and on a normal
 * Wine install those copies are hard links into the Wine tree, so the DLLs are
 * stored once. This engine's container is built by unpacking
 * `container_pattern.tzst` and by `copyCommonDlls`, both of which write real
 * copies; the first run then copies the rest, so the prefix ends up around
 * 500 MB of DLLs duplicating what is already in `/opt/wine`.
 *
 * Android refuses a hard link from an app process (EACCES), so the link is a
 * symbolic one, pointing at the image copy. The kernel resolves it when Wine
 * opens the file, so Wine reads the same bytes. A file is only linked when it
 * is byte for byte identical to the image copy, and links already in place are
 * skipped, so a second pass is a stat per file.
 */
object PrefixCompact {

    private const val TAG = "PrefixCompact"

    /** Prefix directory relative to the Wine tree. */
    private val PAIRS = arrayOf(
        "drive_c/windows/system32" to "opt/wine/lib/wine/x86_64-windows",
        "drive_c/windows/syswow64" to "opt/wine/lib/wine/i386-windows"
    )

    @JvmStatic
    fun compact(context: Context) {
        val root = RootFS.find(context).rootDir
        val prefix = File(root, RootFS.WINEPREFIX)
        if (!prefix.isDirectory) return

        var linked = 0
        var saved = 0L
        var already = 0
        var sizeDiffers = 0
        var contentDiffers = 0
        var failed = 0

        for ((dstRelative, srcRelative) in PAIRS) {
            val dstDir = File(prefix, dstRelative)
            val srcDir = File(root, srcRelative)
            if (!dstDir.isDirectory || !srcDir.isDirectory) continue

            dstDir.listFiles()?.forEach { dst ->
                if (dst.isDirectory) return@forEach
                val src = File(srcDir, dst.name)
                if (!src.isFile) return@forEach

                if (Files.isSymbolicLink(dst.toPath())) {
                    val target = runCatching { Files.readSymbolicLink(dst.toPath()) }.getOrNull()
                    if (target == src.toPath()) {
                        already++
                        return@forEach
                    }
                }
                else {
                    if (!dst.isFile) return@forEach
                    if (isLinked(src, dst)) {
                        already++
                        return@forEach
                    }
                    if (src.length() != dst.length()) {
                        sizeDiffers++
                        return@forEach
                    }
                    if (!sameContent(src, dst)) {
                        contentDiffers++
                        return@forEach
                    }
                }

                if (link(src, dst)) {
                    linked++
                    saved += src.length()
                }
                else failed++
            }
        }

        Log.i(
            TAG,
            "linked=$linked saved=$saved already=$already " +
                "sizeDiffers=$sizeDiffers contentDiffers=$contentDiffers failed=$failed"
        )
    }

    private fun isLinked(a: File, b: File): Boolean {
        return try {
            val first = Os.stat(a.absolutePath)
            val second = Os.stat(b.absolutePath)
            first.st_dev == second.st_dev && first.st_ino == second.st_ino
        }
        catch (t: Throwable) {
            false
        }
    }

    /** Hard link when the platform allows it, otherwise a symbolic link. */
    private fun link(src: File, dst: File): Boolean = withStaged(dst) { staged ->
        try {
            Os.link(src.absolutePath, staged.absolutePath)
            true
        }
        catch (t: Throwable) {
            try {
                Os.symlink(src.absolutePath, staged.absolutePath)
                true
            }
            catch (t2: Throwable) {
                report("link on ${dst.name}: $t; symlink: $t2")
                false
            }
        }
    }

    /**
     * Builds the replacement under a temporary name and swaps it in, so a
     * failure cannot leave the prefix without the file.
     */
    private inline fun withStaged(dst: File, create: (File) -> Boolean): Boolean {
        val staged = File(dst.parentFile, dst.name + ".link")
        staged.delete()
        if (!create(staged)) {
            staged.delete()
            return false
        }
        if (!dst.delete() || !staged.renameTo(dst)) {
            staged.delete()
            report("swap on ${dst.name}")
            return false
        }
        return true
    }

    private var failureReported = false

    private fun report(message: String) {
        if (failureReported) return
        failureReported = true
        Log.w(TAG, "Could not share a file: $message")
    }

    private fun sameContent(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false

        return try {
            FileInputStream(a).use { first ->
                FileInputStream(b).use { second ->
                    val one = ByteArray(BUFFER)
                    val two = ByteArray(BUFFER)
                    while (true) {
                        val read = first.read(one)
                        if (read <= 0) return true
                        var offset = 0
                        while (offset < read) {
                            val step = second.read(two, offset, read - offset)
                            if (step <= 0) return false
                            offset += step
                        }
                        if (!java.util.Arrays.equals(one, 0, read, two, 0, read)) return false
                    }
                    true
                }
            }
        }
        catch (t: Throwable) {
            Log.e(TAG, "Could not compare ${a.name}", t)
            false
        }
    }

    private const val BUFFER = 64 * 1024
}