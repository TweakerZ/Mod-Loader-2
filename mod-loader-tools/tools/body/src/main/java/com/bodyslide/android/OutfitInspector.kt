package com.bodyslide.android

import java.io.File
import java.util.Locale

data class MeshFileInfo(
    val absolutePath: String,
    val relativePath: String,
    val sizeBytes: Long,
    val modifiedMillis: Long
)

data class MeshShapeInfo(
    val name: String,
    val vertices: Int? = null,
    val triangles: Int? = null
)

data class MeshInspection(
    val ok: Boolean,
    val path: String,
    val sizeBytes: Long,
    val shapeCount: Int,
    val shapes: List<MeshShapeInfo> = emptyList(),
    val bones: List<String> = emptyList(),
    val meshes: List<String> = emptyList(),
    val error: String? = null,
    val source: String = "kotlin"
)

data class OutfitSetSummary(
    val name: String,
    val filePath: String,
    val sliderCount: Int,
    val visibleSliderCount: Int,
    val hiddenSliderCount: Int,
    val zapSliderCount: Int,
    val zapDefaultedCount: Int,
    val shapeCount: Int,
    val shapeNames: List<String>,
    val outputKey: String?,
    val ok: Boolean,
    val error: String?,
    val source: String
)

/** Pure read-only helpers for the Outfit Studio-lite workflow. */
object OutfitInspector {

    fun listOutputNifs(outputRoot: File?, maxFiles: Int = 500): List<MeshFileInfo> {
        if (outputRoot == null || !outputRoot.isDirectory || maxFiles <= 0) return emptyList()
        val found = mutableListOf<MeshFileInfo>()
        collectNifs(outputRoot, outputRoot, 0, maxDepth = 6, out = found)
        return found
            .sortedBy { it.relativePath.lowercase(Locale.ROOT) }
            .take(maxFiles)
    }

    private fun collectNifs(root: File, dir: File, depth: Int, maxDepth: Int, out: MutableList<MeshFileInfo>) {
        if (depth > maxDepth) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (child.isDirectory) {
                collectNifs(root, child, depth + 1, maxDepth, out)
            } else if (child.isFile && child.extension.equals("nif", ignoreCase = true)) {
                val relative = runCatching {
                    child.relativeTo(root).path.replace('\\', '/')
                }.getOrDefault(child.name)
                out += MeshFileInfo(
                    absolutePath = child.absolutePath,
                    relativePath = relative,
                    sizeBytes = runCatching { child.length() }.getOrDefault(0L),
                    modifiedMillis = runCatching { child.lastModified() }.getOrDefault(0L)
                )
            }
        }
    }

    fun fallbackInspection(file: File, error: String? = null, source: String = "kotlin"): MeshInspection {
        val size = if (file.isFile) runCatching { file.length() }.getOrDefault(0L) else 0L
        val effectiveError = error ?: if (!file.isFile) "File not found: ${file.absolutePath}" else null
        return MeshInspection(
            ok = effectiveError == null,
            path = file.absolutePath,
            sizeBytes = size,
            shapeCount = 0,
            shapes = emptyList(),
            bones = emptyList(),
            meshes = emptyList(),
            error = effectiveError,
            source = source
        )
    }

    fun summarizeSet(
        entry: SliderSetEntry,
        metadata: SetMetadata?,
        defs: List<SliderDef> = emptyList()
    ): OutfitSetSummary {
        val metaSliders = metadata?.sliders.orEmpty()
        val sliderCount = if (metadata != null) metaSliders.size else defs.size
        val hidden = if (metadata != null) {
            metaSliders.count { it.hidden }
        } else {
            defs.count { it.hidden }
        }
        val zap = if (metadata != null) {
            metaSliders.count { it.zap }
        } else {
            defs.count { it.zap }
        }
        val zapDefaulted = if (metadata != null) {
            metaSliders.count { it.zap && (it.defaultBig > 0 || it.defaultSmall > 0) }
        } else {
            defs.count { it.zap && (it.defaultBig > 0 || it.defaultSmall > 0) }
        }
        val shapeNames = metadata?.shapes?.map { it.shape }.orEmpty()
        return OutfitSetSummary(
            name = entry.name,
            filePath = entry.file.absolutePath,
            sliderCount = sliderCount,
            visibleSliderCount = (sliderCount - hidden).coerceAtLeast(0),
            hiddenSliderCount = hidden,
            zapSliderCount = zap,
            zapDefaultedCount = zapDefaulted,
            shapeCount = metadata?.shapes?.size ?: 0,
            shapeNames = shapeNames,
            outputKey = metadata?.let { BodyConflicts.outputKeyFor(it) },
            ok = metadata?.ok ?: false,
            error = metadata?.error ?: if (metadata == null) "No parsed set data" else null,
            source = metadata?.source ?: "kotlin"
        )
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}
