package com.bodyslide.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OutfitInspectorTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun listOutputNifsFindsNestedNifFilesSortedWithSizes() {
        val root = temp.newFolder("output")
        val first = File(root, "meshes/a/foo.nif").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }
        val second = File(root, "meshes/b/bar.NIF").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        File(root, "meshes/b/readme.txt").apply { writeText("ignore") }

        val files = OutfitInspector.listOutputNifs(root)
        assertEquals(2, files.size)
        assertEquals(listOf("meshes/a/foo.nif", "meshes/b/bar.NIF"), files.map { it.relativePath })
        assertEquals(first.absolutePath, files[0].absolutePath)
        assertEquals(5L, files[0].sizeBytes)
        assertEquals(second.absolutePath, files[1].absolutePath)
        assertEquals(3L, files[1].sizeBytes)

        val limited = OutfitInspector.listOutputNifs(root, maxFiles = 1)
        assertEquals(1, limited.size)
        assertEquals("meshes/a/foo.nif", limited.single().relativePath)

        assertTrue(OutfitInspector.listOutputNifs(File(root, "missing")).isEmpty())
        assertTrue(OutfitInspector.listOutputNifs(null).isEmpty())
    }

    @Test
    fun fallbackInspectionShowsPathSizeAndErrors() {
        val nif = File(temp.root, "built.nif").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val ok = OutfitInspector.fallbackInspection(nif)
        assertTrue(ok.ok)
        assertEquals(nif.absolutePath, ok.path)
        assertEquals(2048L, ok.sizeBytes)
        assertEquals("kotlin", ok.source)
        assertEquals(0, ok.shapeCount)

        val nativeError = OutfitInspector.fallbackInspection(nif, error = "Native core not loaded", source = "native")
        assertFalse(nativeError.ok)
        assertEquals(2048L, nativeError.sizeBytes)
        assertEquals("Native core not loaded", nativeError.error)
        assertEquals("native", nativeError.source)

        val missing = OutfitInspector.fallbackInspection(File(temp.root, "absent.nif"))
        assertFalse(missing.ok)
        assertEquals(0L, missing.sizeBytes)
        assertTrue(missing.error.orEmpty().contains("File not found"))
    }

    @Test
    fun summarizeSetUsesMetadataOrDefsFallback() {
        val file = temp.newFile("Set.xml")
        file.writeText(
            """
            <SliderSet version="1" name="Outfit">
              <OutputPath>Meshes\Armor</OutputPath>
              <OutputFile>Body.nif</OutputFile>
              <Shape>Body</Shape>
              <Shape>Hands</Shape>
              <Slider name="Breasts" big="50" small="25"/>
              <Slider name="ZapOn" zap="true" hidden="true" big="100" small="100"/>
              <Slider name="ZapOff" zap="true" big="0" small="0"/>
            </SliderSet>
            """.trimIndent()
        )
        val entry = SliderSetEntry("Outfit", file)
        val meta = BodyDiagnosticsParser.parseSliderSet(file, "Outfit")
        val summary = OutfitInspector.summarizeSet(entry, meta)
        assertEquals("Outfit", summary.name)
        assertTrue(summary.ok)
        assertEquals(3, summary.sliderCount)
        assertEquals(2, summary.visibleSliderCount)
        assertEquals(1, summary.hiddenSliderCount)
        assertEquals(2, summary.zapSliderCount)
        assertEquals(1, summary.zapDefaultedCount)
        assertEquals(2, summary.shapeCount)
        assertEquals(listOf("Body", "Hands"), summary.shapeNames)
        assertEquals("meshes/armor/body.nif|gw", summary.outputKey)
        assertEquals("kotlin", summary.source)

        val defs = listOf(
            SliderDef(name = "One", defaultBig = 50),
            SliderDef(name = "Two", zap = true, defaultBig = 100, defaultSmall = 100)
        )
        val fallback = OutfitInspector.summarizeSet(entry, null, defs)
        assertEquals(2, fallback.sliderCount)
        assertEquals(1, fallback.zapSliderCount)
        assertEquals(1, fallback.zapDefaultedCount)
        assertEquals(0, fallback.shapeCount)
        assertFalse(fallback.ok)
    }

    @Test
    fun formatSizeUsesReadableUnits() {
        assertEquals("512 B", OutfitInspector.formatSize(512))
        assertEquals("1.5 KB", OutfitInspector.formatSize(1536))
        assertEquals("2.00 MB", OutfitInspector.formatSize(2L * 1024 * 1024))
    }
}
