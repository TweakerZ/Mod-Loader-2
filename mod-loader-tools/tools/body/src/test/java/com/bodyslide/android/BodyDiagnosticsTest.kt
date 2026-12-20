package com.bodyslide.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BodyDiagnosticsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun write(file: File, text: String): File {
        file.parentFile?.mkdirs()
        file.writeText(text)
        return file
    }

    @Test
    fun analyzerReportsAllProjectIssueKindsFromTempFixtures() {
        val project = temp.newFolder("project")
        val setsDir = File(project, "SliderSets").apply { mkdirs() }
        val presetsDir = File(project, "SliderPresets").apply { mkdirs() }
        val groupsDir = File(project, "SliderGroups").apply { mkdirs() }

        write(
            File(setsDir, "SetA.xml"),
            """
            <?xml version="1.0" encoding="utf-8"?>
            <SliderSet version="1" name="Outfit A">
              <DataFolder>Meshes\BodySlide</DataFolder>
              <SourceFile>Meshes\Armor\Body.nif</SourceFile>
              <OutputPath>Meshes\Armor</OutputPath>
              <OutputFile GenWeights="true">Body.nif</OutputFile>
              <Shape>Body</Shape>
              <Slider name="Breasts" big="50" small="25">
                <Data target="Body">Breasts.osd\Body</Data>
              </Slider>
              <Slider name="ZapHood" zap="true" hidden="true" big="100" small="100">
                <Data target="Body">Hood.osd\Body</Data>
              </Slider>
              <Slider name="ZapOptional" zap="true" big="0" small="0"/>
            </SliderSet>
            """.trimIndent()
        )
        write(
            File(setsDir, "SetB.xml"),
            """
            <SliderSet version="1" name="Outfit B">
              <OutputPath>Meshes\Armor</OutputPath>
              <OutputFile>Body.nif</OutputFile>
              <Shape>Body</Shape>
              <Slider name="Other" big="10" small="10"/>
            </SliderSet>
            """.trimIndent()
        )
        write(
            File(setsDir, "Empty.xml"),
            """<SliderSet version="1" name="Empty Set"></SliderSet>"""
        )
        write(
            File(setsDir, "ShapesOnly.xml"),
            """
            <SliderSet version="1" name="Shapes Only">
              <Shape>Body</Shape>
            </SliderSet>
            """.trimIndent()
        )
        write(
            File(presetsDir, "EmptyPreset.xml"),
            """<SliderPresets><Preset name="EmptyPreset"></Preset></SliderPresets>"""
        )
        write(
            File(presetsDir, "ValidPreset.xml"),
            """
            <SliderPresets>
              <Preset name="ValidPreset">
                <SetSlider name="Breasts" size="both" value="50"/>
                <SetSlider name="Waist" size="small" value="10"/>
              </Preset>
            </SliderPresets>
            """.trimIndent()
        )
        write(
            File(groupsDir, "Groups.xml"),
            """
            <SliderGroups>
              <Group name="Body Group">
                <Member name="Outfit A"/>
                <Member name="Ghost Outfit"/>
              </Group>
              <Group name="Empty Group"></Group>
            </SliderGroups>
            """.trimIndent()
        )

        val sets = ProjectScanner.findSliderSets(project)
        val presets = ProjectScanner.findPresets(project)
        val groups = ProjectScanner.findGroups(project)
        val members = ProjectScanner.findGroupMembers(project)
        assertEquals(4, sets.size)
        assertEquals(2, presets.size)
        assertEquals(listOf("Body Group", "Empty Group"), groups)
        assertEquals(setOf("Outfit A", "Ghost Outfit"), members["Body Group"])

        val withoutShapeData = BodyDiagnosticsAnalyzer.analyze(project, sets, presets, groups, members)
        assertFalse(withoutShapeData.shapeDataPresent)
        assertTrue(withoutShapeData.issues.any { it.kind == DiagnosticKind.MISSING_SHAPE_DATA })

        File(project, "ShapeData").mkdirs()
        val report = BodyDiagnosticsAnalyzer.analyze(project, sets, presets, groups, members)
        assertTrue(report.shapeDataPresent)
        assertNotNull(report.shapeDataDirectory)
        assertTrue(report.issues.none { it.kind == DiagnosticKind.MISSING_SHAPE_DATA })
        assertEquals(4, report.examinedSets)
        assertEquals(2, report.examinedPresets)
        assertEquals(2, report.examinedGroups)

        val emptySet = report.issues.single { it.kind == DiagnosticKind.EMPTY_SLIDER_SET }
        assertEquals("Empty Set", emptySet.setName)
        assertEquals(DiagnosticSeverity.WARNING, emptySet.severity)

        val zeroSliders = report.issues.single { it.kind == DiagnosticKind.ZERO_PARSED_SLIDERS }
        assertEquals("Shapes Only", zeroSliders.setName)
        assertEquals(1, zeroSliders.count)

        val duplicate = report.issues.single { it.kind == DiagnosticKind.DUPLICATE_OUTPUT }
        assertEquals("meshes/armor/body.nif|gw", duplicate.outputKey)
        assertEquals(listOf("Outfit A", "Outfit B"), duplicate.sets)
        assertEquals(1, report.conflicts.size)
        assertEquals("meshes/armor/body.nif|gw", report.conflicts.single().outputKey)

        val missingMember = report.issues.single { it.kind == DiagnosticKind.MISSING_GROUP_MEMBER }
        assertEquals("Body Group", missingMember.setName)
        assertEquals(listOf("Ghost Outfit"), missingMember.sets)

        val emptyGroup = report.issues.single { it.kind == DiagnosticKind.EMPTY_GROUP }
        assertEquals("Empty Group", emptyGroup.setName)

        val zap = report.issues.single { it.kind == DiagnosticKind.ZAP_DEFAULTS }
        assertEquals("Outfit A", zap.setName)
        assertEquals(2, zap.count)
        assertEquals(1, zap.secondaryCount)
        assertEquals(1, report.zapSummary.setsWithZap)
        assertEquals(2, report.zapSummary.zapSliders)
        assertEquals(1, report.zapSummary.zapDefaulted)

        val emptyPreset = report.issues.single { it.kind == DiagnosticKind.PRESET_EMPTY }
        assertEquals("EmptyPreset", emptyPreset.setName)
        assertEquals(2, report.presetSummaries.single { it.name == "ValidPreset" }.valueCount)
        assertEquals(0, report.presetSummaries.single { it.name == "EmptyPreset" }.valueCount)

        val outfitA = report.setSummaries.single { it.name == "Outfit A" }
        assertTrue(outfitA.ok)
        assertEquals(3, outfitA.sliderCount)
        assertEquals(1, outfitA.shapeCount)
        assertEquals(2, outfitA.zapCount)
        assertEquals(1, outfitA.zapDefaultedCount)
        assertEquals("meshes/armor/body.nif|gw", outfitA.outputKey)
        assertEquals("kotlin", outfitA.source)
    }

    @Test
    fun parserRespectsGenWeightsFalseAndDefaultAttribute() {
        val file = temp.newFile("NonWeights.xml")
        write(
            file,
            """
            <SliderSet version="1" name="NoWeights">
              <OutputPath>Meshes\Body</OutputPath>
              <OutputFile GenWeights="false">Body.nif</OutputFile>
              <Shape target="BodyTarget">BaseShape</Shape>
              <Slider name="Weight" default="42" zap="1">
                <Data target="BodyTarget">Morph.bsd\Body</Data>
              </Slider>
            </SliderSet>
            """.trimIndent()
        )

        val meta = BodyDiagnosticsParser.parseSliderSet(file, "NoWeights")
        assertTrue(meta.ok)
        assertFalse(meta.genWeights)
        assertEquals("meshes/body/body.nif", BodyConflicts.outputKeyFor(meta))
        assertEquals(1, meta.sliders.size)
        val slider = meta.sliders.single()
        assertEquals("Weight", slider.name)
        assertTrue(slider.zap)
        assertEquals(42, slider.defaultBig)
        assertEquals(42, slider.defaultSmall)
        assertEquals(1, slider.dataCount)
        assertEquals("BodyTarget", meta.shapes.single().target)
        assertEquals("Morph.bsd/Body", slider.dataFiles.single().fileName)
    }

    @Test
    fun conflictsAreCaseInsensitiveAndRespectGenWeightsVariant() {
        val a = SetMetadata(
            name = "A",
            sourcePath = "/a.xml",
            outputPath = "Meshes\\Armor",
            outputFile = "Body.nif",
            genWeights = true
        )
        val b = SetMetadata(
            name = "B",
            sourcePath = "/b.xml",
            outputPath = "meshes/armor",
            outputFile = "body.NIF",
            genWeights = true
        )
        val c = SetMetadata(
            name = "C",
            sourcePath = "/c.xml",
            outputPath = "Meshes/Armor",
            outputFile = "Body.nif",
            genWeights = false
        )
        assertEquals("meshes/armor/body.nif|gw", BodyConflicts.outputKeyFor(a))
        assertEquals("meshes/armor/body.nif", BodyConflicts.outputKeyFor(c))
        val conflicts = BodyConflicts.findConflicts(listOf("A" to a, "B" to b, "C" to c))
        assertEquals(1, conflicts.size)
        assertEquals("meshes/armor/body.nif|gw", conflicts.single().outputKey)
        assertEquals(listOf("A", "B"), conflicts.single().members.map { it.name })
    }

    @Test
    fun parserReportsErrorsForMissingFileAndMissingPreset() {
        val missing = File(temp.root, "absent.xml")
        val meta = BodyDiagnosticsParser.parseSliderSet(missing, "Absent")
        assertFalse(meta.ok)
        assertTrue(meta.error.orEmpty().contains("File not found"))

        val presetFile = write(temp.newFile("Presets.xml"), "<SliderPresets></SliderPresets>")
        assertNull(BodyDiagnosticsParser.parsePresetValueCount(presetFile, "Missing"))
    }
}
