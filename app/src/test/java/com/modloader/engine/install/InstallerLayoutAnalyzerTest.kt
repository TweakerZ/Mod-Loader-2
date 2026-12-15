package com.modloader.engine.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstallerLayoutAnalyzerTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `malformed module config falls back to a simple install`() {
        val root = temporary.newFolder()
        File(root, "fomod").mkdirs()
        File(root, "fomod/ModuleConfig.xml")
            .writeText("<config><installSteps>")
        File(root, "meshes").mkdirs()
        File(root, "meshes/body.nif").writeText("mesh")

        val plan = InstallerLayoutAnalyzer().analyze(root, "Broken")

        assertEquals(InstallerType.SIMPLE, plan.installerType)
        assertTrue(
            plan.warnings.any {
                it.contains("could not be read") &&
                    it.contains("fomod folder is not deployed")
            }
        )
        assertTrue(
            plan.resolveInstallFiles(plan.initialSelection())
                .any { it.source == "." }
        )
    }

    @Test
    fun `fomod folder without a module config warns about the raw install`() {
        val root = temporary.newFolder()
        File(root, "fomod").mkdirs()
        File(root, "fomod/info.xml").writeText("<fomod/>")
        File(root, "meshes").mkdirs()
        File(root, "meshes/body.nif").writeText("mesh")

        val plan = InstallerLayoutAnalyzer().analyze(root, "NoConfig")

        assertEquals(InstallerType.SIMPLE, plan.installerType)
        assertTrue(
            plan.warnings.any {
                it.contains("no usable ModuleConfig.xml")
            }
        )
    }

    @Test
    fun `valid module config still produces a fomod plan`() {
        val root = temporary.newFolder()
        File(root, "fomod").mkdirs()
        File(root, "fomod/ModuleConfig.xml").writeText(
            """
                <config>
                  <moduleName>Working</moduleName>
                  <installSteps>
                    <installStep name="Main">
                      <optionalFileGroups>
                        <group name="Main" type="SelectExactlyOne">
                          <plugins>
                            <plugin name="Core">
                              <files><folder source="meshes" destination="" /></files>
                              <typeDescriptor><type name="Required" /></typeDescriptor>
                            </plugin>
                          </plugins>
                        </group>
                      </optionalFileGroups>
                    </installStep>
                  </installSteps>
                </config>
            """.trimIndent()
        )
        File(root, "meshes").mkdirs()
        File(root, "meshes/body.nif").writeText("mesh")

        val plan = InstallerLayoutAnalyzer().analyze(root, "Working")

        assertEquals(InstallerType.FOMOD, plan.installerType)
        assertEquals("Working", plan.displayName)
        assertTrue(plan.warnings.isEmpty())
    }

    @Test
    fun `fomod packaged under Data is detected and uses Data as the root`() {
        val root = temporary.newFolder("raw-data-fomod")
        val data = File(root, "Data").apply { mkdirs() }
        File(data, "fomod").mkdirs()
        File(data, "fomod/ModuleConfig.xml").writeText(FOMOD_CONFIG)
        File(data, "meshes").mkdirs()
        File(data, "meshes/body.nif").writeText("mesh")
        // Loose metadata beside Data, as in the Dual Sheath Redux archive.
        File(root, "readme.txt").writeText("notes")

        val contentRoot = InstallerLayoutAnalyzer().resolveContentRoot(root)

        assertEquals(data.canonicalFile, contentRoot.canonicalFile)
        assertEquals(
            InstallerType.FOMOD,
            InstallerLayoutAnalyzer().analyze(contentRoot, "DataFomod").installerType
        )
    }

    @Test
    fun `fomod under a wrapper folder's Data is detected`() {
        val root = temporary.newFolder("raw-wrapper-data-fomod")
        val wrapper = File(root, "Easy Hawt").apply { mkdirs() }
        val data = File(wrapper, "Data").apply { mkdirs() }
        File(data, "fomod").mkdirs()
        File(data, "fomod/ModuleConfig.xml").writeText(FOMOD_CONFIG)
        File(data, "meshes").mkdirs()
        File(data, "meshes/body.nif").writeText("mesh")

        val contentRoot = InstallerLayoutAnalyzer().resolveContentRoot(root)

        assertEquals(data.canonicalFile, contentRoot.canonicalFile)
        assertEquals(
            InstallerType.FOMOD,
            InstallerLayoutAnalyzer().analyze(contentRoot, "Wrapper").installerType
        )
    }

    private companion object {
        val FOMOD_CONFIG = """
            <config>
              <moduleName>Working</moduleName>
              <installSteps>
                <installStep name="Main">
                  <optionalFileGroups>
                    <group name="Main" type="SelectExactlyOne">
                      <plugins>
                        <plugin name="Core">
                          <files><folder source="meshes" destination="" /></files>
                          <typeDescriptor><type name="Required" /></typeDescriptor>
                        </plugin>
                      </plugins>
                    </group>
                  </optionalFileGroups>
                </installStep>
              </installSteps>
            </config>
        """.trimIndent()
    }

    @Test
    fun `a wrapper folder beside loose files is still peeled`() {
        val root = File(temporary.root, "raw")
        val wrapper = File(root, "My Mod")
        File(wrapper, "meshes").mkdirs()
        File(wrapper, "meshes/body.nif").writeText("mesh")
        File(root, "readme.txt").writeText("notes")

        val contentRoot = InstallerLayoutAnalyzer().resolveContentRoot(root)
        assertEquals(wrapper.canonicalFile, contentRoot.canonicalFile)

        val plan = InstallerLayoutAnalyzer().analyze(contentRoot, "My Mod")
        assertEquals(InstallerType.SIMPLE, plan.installerType)
    }

    @Test
    fun `an unknown folder beside recognized content stays a simple install`() {
        val root = File(temporary.root, "raw2")
        File(root, "meshes").mkdirs()
        File(root, "meshes/body.nif").writeText("mesh")
        File(root, "Some Extras").mkdirs()
        File(root, "Some Extras/notes.txt").writeText("notes")

        val plan = InstallerLayoutAnalyzer().analyze(root, "Mixed")

        assertEquals(InstallerType.SIMPLE, plan.installerType)
    }
}