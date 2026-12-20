package com.bodyslide.android

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Parses JSON returned by the native core into the pure diagnostic/inspection models. */
object NativeBodyParsers {

    fun parseSetMetadata(jsonText: String, entry: SliderSetEntry): SetMetadata? {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        if (!root.optBoolean("ok", false)) return null

        val shapes = mutableListOf<ShapeMeta>()
        val shapesArr = root.optJSONArray("shapes")
        if (shapesArr != null) {
            for (i in 0 until shapesArr.length()) {
                val obj = shapesArr.optJSONObject(i) ?: continue
                val shapeName = obj.stringOrEmpty("shape")
                if (shapeName.isBlank()) continue
                val target = obj.stringOrEmpty("target").ifBlank { shapeName }
                shapes += ShapeMeta(shape = shapeName, target = target)
            }
        }

        val sliders = mutableListOf<SliderMeta>()
        val slidersArr = root.optJSONArray("sliders")
        if (slidersArr != null) {
            for (i in 0 until slidersArr.length()) {
                val obj = slidersArr.optJSONObject(i) ?: continue
                val name = obj.stringOrEmpty("name")
                if (name.isBlank()) continue
                sliders += SliderMeta(
                    name = name,
                    zap = obj.optBoolean("zap", false),
                    invert = obj.optBoolean("invert", false),
                    hidden = obj.optBoolean("hidden", false),
                    clamp = obj.optBoolean("clamp", false),
                    uv = obj.optBoolean("uv", false),
                    defaultBig = obj.optDouble("defaultBig", 0.0).toInt(),
                    defaultSmall = obj.optDouble("defaultSmall", 0.0).toInt(),
                    dataCount = obj.optInt("dataCount", 0)
                )
            }
        }

        return SetMetadata(
            name = root.stringOrEmpty("name").ifBlank { entry.name },
            sourcePath = entry.file.absolutePath,
            ok = true,
            addOn = root.optBoolean("addOn", false),
            inputFile = root.stringOrEmpty("inputFile").replace('\\', '/'),
            outputPath = root.stringOrEmpty("outputPath").replace('\\', '/'),
            outputFile = root.stringOrEmpty("outputFile"),
            genWeights = root.optBoolean("genWeights", true),
            dataFolder = root.stringOrEmpty("dataFolder").replace('\\', '/'),
            shapes = shapes,
            sliders = sliders,
            source = "native"
        )
    }

    fun parseMeshInspection(jsonText: String, file: File): MeshInspection? {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val ok = root.optBoolean("ok", false)
        val shapes = mutableListOf<MeshShapeInfo>()
        val shapesArr = root.optJSONArray("shapes")
        if (shapesArr != null) {
            for (i in 0 until shapesArr.length()) {
                val obj = shapesArr.optJSONObject(i) ?: continue
                val name = obj.stringOrEmpty("name").ifBlank { obj.stringOrEmpty("shape") }
                val vertices = obj.optInt("vertices", -1).takeIf { it >= 0 }
                    ?: obj.optInt("vertexCount", -1).takeIf { it >= 0 }
                val triangles = obj.optInt("triangles", -1).takeIf { it >= 0 }
                    ?: obj.optInt("triangleCount", -1).takeIf { it >= 0 }
                shapes += MeshShapeInfo(name = name, vertices = vertices, triangles = triangles)
            }
        }
        val shapeCount = root.optInt("shapeCount", shapes.size)
        val error = if (ok) {
            null
        } else {
            root.stringOrEmpty("error").ifBlank { "NIF inspection failed" }
        }
        return MeshInspection(
            ok = ok,
            path = root.stringOrEmpty("path").ifBlank { file.absolutePath },
            sizeBytes = if (file.isFile) runCatching { file.length() }.getOrDefault(0L) else 0L,
            shapeCount = shapeCount,
            shapes = shapes,
            bones = readStringList(root, "bones"),
            meshes = readStringList(root, "meshes"),
            error = error,
            source = "native"
        )
    }

    private fun readStringList(root: JSONObject, key: String): List<String> {
        if (!root.has(key) || root.isNull(key)) return emptyList()
        val arr = root.optJSONArray(key)
        if (arr != null) return arrayToStrings(arr)
        val single = root.stringOrEmpty(key)
        if (single.isNotBlank()) return listOf(single)
        return emptyList()
    }

    private fun arrayToStrings(arr: JSONArray): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> if (item.isNotBlank()) out += item
                is JSONObject -> {
                    val name = item.stringOrEmpty("name").ifBlank { item.stringOrEmpty("bone") }
                    if (name.isNotBlank()) out += name
                }
            }
        }
        return out
    }

    private fun JSONObject.stringOrEmpty(key: String): String {
        if (!has(key) || isNull(key)) return ""
        return optString(key, "")
    }
}
