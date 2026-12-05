package com.resaver.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import java.io.File

object StoragePaths {

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun requestAllFilesAccess(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${activity.packageName}")
                }
                activity.startActivity(intent)
            } catch (_: Exception) {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    fun resolve(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it) }?.takeIf { it.exists() }
        }

        if (uri.scheme != "content") return null

        // Common "com.android.externalstorage.documents" tree/document URIs
        try {
            val docId = when {
                DocumentsContract.isTreeUri(uri) -> DocumentsContract.getTreeDocumentId(uri)
                DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.getDocumentId(uri)
                else -> null
            }
            if (docId != null) {
                val split = docId.split(":")
                if (split.size >= 2) {
                    val type = split[0]
                    val relative = split.drop(1).joinToString(":")
                    val base = when (type.lowercase()) {
                        "primary" -> Environment.getExternalStorageDirectory().absolutePath
                        else -> "/storage/$type"
                    }
                    val candidate = File(base, relative)
                    if (candidate.exists()) return candidate
                }
            }
        } catch (_: Exception) {
            // fall through
        }

        // Last resort: try to map common /tree/primary: style
        val path = uri.path ?: return null
        val marker = "/tree/"
        val idx = path.indexOf(marker)
        if (idx >= 0) {
            val rest = path.substring(idx + marker.length)
            val split = rest.split(":")
            if (split.size >= 2) {
                val type = split[0]
                val relative = split.drop(1).joinToString(":")
                val base = if (type == "primary") {
                    Environment.getExternalStorageDirectory().absolutePath
                } else "/storage/$type"
                val candidate = File(base, relative)
                if (candidate.exists()) return candidate
            }
        }

        return null
    }

    /** Directory names that never hold Skyrim saves and are slow or unreadable to walk. */
    private val SKIP_DIRS = setOf(
        "android", "data", "obb", "lost.dir", "system", "proc", "sys", "dev",
        "whatsapp", "telegram", "download", "tmp", "cache", "code_cache"
    )

    private val KNOWN_SAVES_PATHS = listOf(
        "Games/Recomps/Skyrim/port/save/Documents/My Games/Skyrim/Saves",
        "Recomps/Skyrim/port/save/Documents/My Games/Skyrim/Saves",
        "Games/Skyrim/Saves",
        "Documents/My Games/Skyrim/Saves",
        "Skyrim/Saves",
        "Documents/My Games/Skyrim Special Edition/Saves"
    )

    private const val MAX_DEPTH = 7
    private const val MAX_VISITED = 3000

    /**
     * Looks for the folder Skyrim writes saves to, without asking the user.
     * Tries the usual port layouts first, then walks shared storage up to a
     * bounded depth for a folder named "Saves" that actually holds a save.
     * Returns null when nothing convincing is found.
     */
    fun detectSavesFolder(): File? {
        val root = Environment.getExternalStorageDirectory()

        for (relative in KNOWN_SAVES_PATHS) {
            val candidate = File(root, relative)
            if (candidate.isDirectory && containsSaves(candidate)) return candidate
        }

        var visited = 0
        val queue = ArrayDeque<Pair<File, Int>>()
        val roots = listOf("Documents", "Games", "Recomps", "Skyrim", "Download")
        roots.forEach { queue.addLast(File(root, it) to 0) }
        queue.addLast(root to 0)

        var fallback: File? = null
        while (queue.isNotEmpty() && visited < MAX_VISITED) {
            val (dir, depth) = queue.removeFirst()
            if (!dir.isDirectory || depth > MAX_DEPTH) continue
            visited++

            if (dir.name.equals("Saves", ignoreCase = true) && containsSaves(dir)) return dir
            if (fallback == null && depth > 0 && containsSaves(dir)) fallback = dir

            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (!child.isDirectory) continue
                if (child.name.startsWith(".")) continue
                if (child.name.lowercase() in SKIP_DIRS) continue
                queue.addLast(child to depth + 1)
            }
        }

        return fallback
    }

    private fun containsSaves(dir: File): Boolean {
        val files = dir.listFiles() ?: return false
        return files.any { it.isFile && it.name.endsWith(".ess", ignoreCase = true) }
    }

    fun persistPermission(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
        }
    }
}