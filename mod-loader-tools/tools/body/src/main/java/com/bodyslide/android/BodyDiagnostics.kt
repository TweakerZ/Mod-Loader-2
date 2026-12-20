package com.bodyslide.android

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

enum class DiagnosticSeverity { ERROR, WARNING, INFO }

enum class DiagnosticKind {
    MISSING_SHAPE_DATA,
    EMPTY_SLIDER_SET,
    ZERO_PARSED_SLIDERS,
    PARSE_FAILED,
    DUPLICATE_OUTPUT,
    MISSING_GROUP_MEMBER,
    EMPTY_GROUP,
    ZAP_DEFAULTS,
    PRESET_EMPTY,
    PRESET_PARSE_FAILED
}

data class DiagnosticIssue(
    val kind: DiagnosticKind,
    val severity: DiagnosticSeverity,
    val setName: String? = null,
    val filePath: String? = null,
    val outputKey: String? = null,
    val detail: String = "",
    val sets: List<String> = emptyList(),
    val count: Int = 0,
    val secondaryCount: Int = 0
)

data class SliderDataMeta(
    val target: String = "",
    val fileName: String = "",
    val dataName: String = "",
    val local: Boolean = false
)

data class ShapeMeta(
    val shape: String,
    val target: String = shape,
    val dataFolders: List<String> = emptyList()
)

data class SliderMeta(
    val name: String,
    val zap: Boolean = false,
    val invert: Boolean = false,
    val hidden: Boolean = false,
    val clamp: Boolean = false,
    val uv: Boolean = false,
    val defaultBig: Int = 0,
    val defaultSmall: Int = 0,
    val dataCount: Int = 0,
    val dataFiles: List<SliderDataMeta> = emptyList()
)

data class SetMetadata(
    val name: String,
    val sourcePath: String,
    val ok: Boolean = true,
    val error: String? = null,
    val addOn: Boolean = false,
    val inputFile: String = "",
    val outputPath: String = "",
    val outputFile: String = "",
    val genWeights: Boolean = true,
    val dataFolder: String = "",
    val shapes: List<ShapeMeta> = emptyList(),
    val sliders: List<SliderMeta> = emptyList(),
    val source: String = "kotlin"
) {
    val sliderCount: Int get() = sliders.size
    val shapeCount: Int get() = shapes.size
}

data class SliderSetSummary(
    val name: String,
    val filePath: String,
    val ok: Boolean,
    val error: String?,
    val sliderCount: Int,
    val shapeCount: Int,
    val zapCount: Int,
    val zapDefaultedCount: Int,
    val outputKey: String?,
    val source: String
)

data class PresetSummary(
    val name: String,
    val filePath: String,
    val valueCount: Int?
)

data class ZapSummary(
    val setsWithZap: Int = 0,
    val zapSliders: Int = 0,
    val zapDefaulted: Int = 0
)

data class BodyDiagnosticsReport(
    val projectPath: String?,
    val shapeDataPresent: Boolean,
    val shapeDataDirectory: String?,
    val examinedSets: Int,
    val examinedPresets: Int,
    val examinedGroups: Int,
    val issues: List<DiagnosticIssue>,
    val conflicts: List<OutputConflict>,
    val setSummaries: List<SliderSetSummary>,
    val presetSummaries: List<PresetSummary>,
    val zapSummary: ZapSummary
) {
    val errorCount: Int get() = issues.count { it.severity == DiagnosticSeverity.ERROR }
    val warningCount: Int get() = issues.count { it.severity == DiagnosticSeverity.WARNING }
    val infoCount: Int get() = issues.count { it.severity == DiagnosticSeverity.INFO }
}

/**
 * Pure Kotlin fallback reader for SliderSet/SliderSetAddOn and Preset XML.
 * Used by diagnostics/conflict reporting when the native parser is unavailable.
 */
object BodyDiagnosticsParser {

    fun parseSliderSet(file: File, setName: String): SetMetadata {
        if (!file.isFile) {
            return SetMetadata(
                name = setName,
                sourcePath = file.absolutePath,
                ok = false,
                error = "File not found: ${file.name}",
                source = "kotlin"
            )
        }
        val doc = parseDocument(file)
            ?: return SetMetadata(
                name = setName,
                sourcePath = file.absolutePath,
                ok = false,
                error = "Could not parse XML: ${file.name}",
                source = "kotlin"
            )
        val setElem = findSetElement(doc, setName)
            ?: return SetMetadata(
                name = setName,
                sourcePath = file.absolutePath,
                ok = false,
                error = "Slider set not found: $setName",
                source = "kotlin"
            )

        val root = doc.documentElement
        val version = root?.getAttribute("version")?.toIntOrNull() ?: 0
        val shapeTag = if (version >= 1) "Shape" else "BaseShapeName"

        val dataFolder = directChild(setElem, "DataFolder", "SetFolder")
            ?.textContent?.trim()?.replace('\\', '/').orEmpty()
        val inputFile = directChild(setElem, "SourceFile")
            ?.textContent?.trim()?.replace('\\', '/').orEmpty()
        val outputPath = directChild(setElem, "OutputPath")
            ?.textContent?.trim()?.replace('\\', '/').orEmpty()
        val outputFileElem = directChild(setElem, "OutputFile")
        val outputFile = outputFileElem?.textContent?.trim().orEmpty()
        val genWeights = parseBoolAttr(
            outputFileElem?.getAttribute("GenWeights").takeIf { outputFileElem?.hasAttribute("GenWeights") == true },
            default = true
        )

        val shapes = mutableListOf<ShapeMeta>()
        directChildren(setElem, shapeTag, "Shape", "BaseShapeName").forEach { shapeEl ->
            val shapeName = shapeEl.textContent?.trim().orEmpty()
            if (shapeName.isNotEmpty()) {
                val target = shapeEl.getAttribute("target").takeIf { it.isNotBlank() } ?: shapeName
                val foldersAttr = shapeEl.getAttribute("DataFolder")
                val folders = if (foldersAttr.isNotBlank()) {
                    foldersAttr.split(';').map { it.trim().replace('\\', '/') }.filter { it.isNotEmpty() }
                } else {
                    listOf(dataFolder)
                }
                shapes += ShapeMeta(shapeName, target, folders)
            }
        }

        val sliders = mutableListOf<SliderMeta>()
        directChildren(setElem, "Slider").forEach { sliderEl ->
            val name = sliderEl.getAttribute("name").trim()
            if (name.isEmpty()) return@forEach
            val dataFiles = mutableListOf<SliderDataMeta>()
            directChildren(sliderEl, "Data", "datafile").forEach { dataEl ->
                val dataText = dataEl.textContent?.trim()?.replace('\\', '/').orEmpty()
                if (dataText.isNotEmpty()) {
                    dataFiles += SliderDataMeta(
                        target = dataEl.getAttribute("target").trim(),
                        fileName = dataText,
                        dataName = dataEl.getAttribute("name").trim().ifEmpty { name },
                        local = parseBoolAttr(dataEl.getAttribute("local").takeIf { dataEl.hasAttribute("local") == true }, false)
                    )
                }
            }
            val defBig: Int
            val defSmall: Int
            if (genWeights) {
                defBig = parseFloatAttr(sliderEl.getAttribute("big")).toInt()
                defSmall = parseFloatAttr(sliderEl.getAttribute("small")).toInt()
            } else {
                val def = parseFloatAttr(sliderEl.getAttribute("default")).toInt()
                defBig = def
                defSmall = def
            }
            sliders += SliderMeta(
                name = name,
                zap = parseBoolAttr(sliderEl.getAttribute("zap").takeIf { sliderEl.hasAttribute("zap") == true }, false),
                invert = parseBoolAttr(sliderEl.getAttribute("invert").takeIf { sliderEl.hasAttribute("invert") == true }, false),
                hidden = parseBoolAttr(sliderEl.getAttribute("hidden").takeIf { sliderEl.hasAttribute("hidden") == true }, false),
                clamp = parseBoolAttr(sliderEl.getAttribute("clamp").takeIf { sliderEl.hasAttribute("clamp") == true }, false),
                uv = parseBoolAttr(sliderEl.getAttribute("uv").takeIf { sliderEl.hasAttribute("uv") == true }, false),
                defaultBig = defBig,
                defaultSmall = defSmall,
                dataCount = dataFiles.size,
                dataFiles = dataFiles
            )
        }

        // Match the native parser: when no <Shape> elements exist, derive shape
        // targets from the slider data records.
        if (shapes.isEmpty()) {
            val seen = linkedSetOf<String>()
            sliders.forEach { slider ->
                slider.dataFiles.forEach { data ->
                    if (data.target.isNotEmpty() && seen.add(data.target)) {
                        shapes += ShapeMeta(data.target, data.target, listOf(dataFolder))
                    }
                }
            }
        }

        return SetMetadata(
            name = setElem.getAttribute("name").ifBlank { setName },
            sourcePath = file.absolutePath,
            ok = true,
            addOn = setElem.tagName.equals("SliderSetAddOn", ignoreCase = true),
            inputFile = inputFile,
            outputPath = outputPath,
            outputFile = outputFile,
            genWeights = genWeights,
            dataFolder = dataFolder,
            shapes = shapes,
            sliders = sliders,
            source = "kotlin"
        )
    }

    /** Counts valid <SetSlider> records for a preset; null when the file/preset cannot be read. */
    fun parsePresetValueCount(file: File, presetName: String): Int? {
        if (!file.isFile) return null
        val doc = parseDocument(file) ?: return null
        val preset = findNamedElement(doc, "Preset", presetName) ?: return null
        return directChildren(preset, "SetSlider").count { slider ->
            val name = slider.getAttribute("name").trim()
            name.isNotEmpty() && parseIntAttr(slider.getAttribute("value")) != null
        }
    }

    private fun parseDocument(file: File): Document? = runCatching {
        val xml = file.readText().removePrefix("\uFEFF")
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        runCatching {
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
        builder.parse(InputSource(StringReader(xml)))
    }.getOrNull()

    private fun findSetElement(doc: Document, setName: String): Element? {
        val sets = doc.getElementsByTagName("SliderSet")
        for (i in 0 until sets.length) {
            val el = sets.item(i) as? Element ?: continue
            if (el.getAttribute("name") == setName) return el
        }
        val addOns = doc.getElementsByTagName("SliderSetAddOn")
        for (i in 0 until addOns.length) {
            val el = addOns.item(i) as? Element ?: continue
            if (el.getAttribute("name") == setName) return el
        }
        return null
    }

    private fun findNamedElement(doc: Document, tag: String, name: String): Element? {
        val nodes = doc.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.getAttribute("name") == name) return el
        }
        return null
    }

    private fun directChild(parent: Element, vararg tags: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val el = children.item(i) as? Element ?: continue
            if (tags.any { it.equals(el.tagName, ignoreCase = true) }) return el
        }
        return null
    }

    private fun directChildren(parent: Element, vararg tags: String): List<Element> {
        val out = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val el = children.item(i) as? Element ?: continue
            if (tags.any { it.equals(el.tagName, ignoreCase = true) }) out += el
        }
        return out
    }

    private fun parseBoolAttr(value: String?, default: Boolean): Boolean {
        if (value == null) return default
        val v = value.trim().lowercase(Locale.ROOT)
        return when (v) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> default
        }
    }

    private fun parseFloatAttr(value: String?): Float =
        value?.trim()?.toFloatOrNull() ?: 0f

    private fun parseIntAttr(value: String?): Int? {
        val v = value?.trim() ?: return null
        return v.toIntOrNull() ?: v.toFloatOrNull()?.toInt()
    }
}

/** Pure diagnostics analysis over scanned / projected metadata. */
object BodyDiagnosticsAnalyzer {

    fun analyze(
        projectRoot: File?,
        sets: List<SliderSetEntry>,
        presets: List<PresetEntry> = emptyList(),
        groups: List<String> = emptyList(),
        groupMembers: Map<String, Set<String>> = emptyMap(),
        metadataProvider: (SliderSetEntry) -> SetMetadata = {
            BodyDiagnosticsParser.parseSliderSet(it.file, it.name)
        },
        presetValueCountProvider: (PresetEntry) -> Int? = {
            BodyDiagnosticsParser.parsePresetValueCount(it.file, it.name)
        }
    ): BodyDiagnosticsReport {
        val issues = mutableListOf<DiagnosticIssue>()

        val shapeDir = projectRoot?.let { ProjectScanner.shapeDataDir(it) }
        val shapeDataPresent = shapeDir != null
        if (projectRoot != null && !shapeDataPresent) {
            issues += DiagnosticIssue(
                kind = DiagnosticKind.MISSING_SHAPE_DATA,
                severity = DiagnosticSeverity.ERROR,
                filePath = projectRoot.absolutePath,
                detail = projectRoot.absolutePath
            )
        }

        val metadataList = sets.map { entry -> entry to metadataProvider(entry) }
        val setSummaries = mutableListOf<SliderSetSummary>()
        var setsWithZap = 0
        var zapSliders = 0
        var zapDefaulted = 0

        metadataList.forEach { (entry, meta) ->
            val zapCount = meta.sliders.count { it.zap }
            val zapDefaultCount = meta.sliders.count {
                it.zap && (it.defaultBig > 0 || it.defaultSmall > 0)
            }
            val outputKey = BodyConflicts.outputKeyFor(meta)
            setSummaries += SliderSetSummary(
                name = entry.name,
                filePath = entry.file.absolutePath,
                ok = meta.ok,
                error = meta.error,
                sliderCount = meta.sliders.size,
                shapeCount = meta.shapes.size,
                zapCount = zapCount,
                zapDefaultedCount = zapDefaultCount,
                outputKey = outputKey,
                source = meta.source
            )

            if (!meta.ok) {
                issues += DiagnosticIssue(
                    kind = DiagnosticKind.PARSE_FAILED,
                    severity = DiagnosticSeverity.ERROR,
                    setName = entry.name,
                    filePath = meta.sourcePath.ifBlank { entry.file.absolutePath },
                    detail = meta.error.orEmpty()
                )
            } else if (meta.sliders.isEmpty()) {
                val kind = if (meta.shapes.isEmpty()) {
                    DiagnosticKind.EMPTY_SLIDER_SET
                } else {
                    DiagnosticKind.ZERO_PARSED_SLIDERS
                }
                issues += DiagnosticIssue(
                    kind = kind,
                    severity = DiagnosticSeverity.WARNING,
                    setName = entry.name,
                    filePath = meta.sourcePath,
                    count = meta.shapes.size
                )
            } else if (zapCount > 0) {
                setsWithZap++
                zapSliders += zapCount
                zapDefaulted += zapDefaultCount
                issues += DiagnosticIssue(
                    kind = DiagnosticKind.ZAP_DEFAULTS,
                    severity = DiagnosticSeverity.INFO,
                    setName = entry.name,
                    filePath = meta.sourcePath,
                    count = zapCount,
                    secondaryCount = zapDefaultCount
                )
            }
        }

        val conflicts = BodyConflicts.findConflicts(metadataList.map { it.first.name to it.second })
        conflicts.forEach { conflict ->
            val names = conflict.members.map { it.name }
            issues += DiagnosticIssue(
                kind = DiagnosticKind.DUPLICATE_OUTPUT,
                severity = DiagnosticSeverity.WARNING,
                outputKey = conflict.outputKey,
                detail = names.joinToString(", "),
                sets = names,
                count = names.size
            )
        }

        val knownSets = sets.map { it.name.lowercase(Locale.ROOT) }.toSet()
        val allGroupNames = linkedSetOf<String>().apply {
            addAll(groups)
            addAll(groupMembers.keys)
        }
        allGroupNames.sortedBy { it.lowercase(Locale.ROOT) }.forEach { groupName ->
            val members = groupMembers[groupName].orEmpty()
            if (members.isEmpty()) {
                issues += DiagnosticIssue(
                    kind = DiagnosticKind.EMPTY_GROUP,
                    severity = DiagnosticSeverity.INFO,
                    setName = groupName
                )
                return@forEach
            }
            val missing = members
                .filter { it.lowercase(Locale.ROOT) !in knownSets }
                .sortedBy { it.lowercase(Locale.ROOT) }
            if (missing.isNotEmpty()) {
                issues += DiagnosticIssue(
                    kind = DiagnosticKind.MISSING_GROUP_MEMBER,
                    severity = DiagnosticSeverity.WARNING,
                    setName = groupName,
                    detail = missing.joinToString(", "),
                    sets = missing,
                    count = missing.size
                )
            }
        }

        val presetSummaries = mutableListOf<PresetSummary>()
        presets.forEach { preset ->
            val count = presetValueCountProvider(preset)
            presetSummaries += PresetSummary(preset.name, preset.file.absolutePath, count)
            when {
                count == null -> issues += DiagnosticIssue(
                    kind = DiagnosticKind.PRESET_PARSE_FAILED,
                    severity = DiagnosticSeverity.WARNING,
                    setName = preset.name,
                    filePath = preset.file.absolutePath
                )
                count == 0 -> issues += DiagnosticIssue(
                    kind = DiagnosticKind.PRESET_EMPTY,
                    severity = DiagnosticSeverity.WARNING,
                    setName = preset.name,
                    filePath = preset.file.absolutePath
                )
            }
        }

        return BodyDiagnosticsReport(
            projectPath = projectRoot?.absolutePath,
            shapeDataPresent = shapeDataPresent,
            shapeDataDirectory = shapeDir?.absolutePath,
            examinedSets = sets.size,
            examinedPresets = presets.size,
            examinedGroups = allGroupNames.size,
            issues = issues,
            conflicts = conflicts,
            setSummaries = setSummaries,
            presetSummaries = presetSummaries,
            zapSummary = ZapSummary(setsWithZap, zapSliders, zapDefaulted)
        )
    }
}
