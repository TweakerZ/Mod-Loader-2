package com.resaver.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanReportTest {

    private fun sampleFormat(version: Int = 12): SaveVersionInfo =
        SaveFormatAnalyzer.analyzeBytes(
            "Dragonborn.ess",
            header("TESV_SAVEGAME", version = version),
            fileSizeBytes = 2_621_440L,
            lastModifiedMillis = 1_650_000_000_000L
        ).copy(
            formVersion = 44,
            compression = "LZ4"
        )

    private fun sampleSummary() = SaveSummary(
        fileName = "Dragonborn.ess",
        playerName = "Dovahkiin",
        location = "Whiterun",
        game = "Skyrim Special Edition",
        level = 42,
        saveNumber = 7,
        sizeMb = 2.5,
        compressed = "LZ4",
        pluginCount = 120,
        scriptCount = 30,
        instanceCount = 200,
        referenceCount = 500,
        threadCount = 12,
        formCount = 4000
    )

    private fun sampleScan() = ScanReport(
        undefinedElements = 3,
        undefinedThreads = 1,
        unattachedInstances = 4,
        nonexistentInstances = 2,
        formlistNullrefs = 5,
        formlistsAffected = 2,
        scripts = listOf(
            ScriptRow("OrphanScript", 5, 2, undefined = true, unattachedInstances = 2, nonexistentInstances = 0),
            ScriptRow("HealthyScript", 10, 1, undefined = false, unattachedInstances = 0, nonexistentInstances = 0)
        )
    )

    @Test
    fun reportContainsHeaderCountsAndSelectedActions() {
        val report = CleanReportFormatter.build(
            CleanReportInput(
                format = sampleFormat(),
                summary = sampleSummary(),
                scan = sampleScan(),
                options = CleanOptions(undefined = true, unattached = true, nonexistent = true, formlists = true),
                selectedScripts = setOf("OrphanScript"),
                backupCount = 3
            )
        )

        assertTrue(report.canClean)
        val body = report.body
        assertTrue(body.contains("File: Dragonborn.ess"))
        assertTrue(body.contains("2.50 MB"))
        assertTrue(body.contains("2621440 bytes"))
        assertTrue(body.contains("Magic: TESV_SAVEGAME"))
        assertTrue(body.contains("Save version: 12"))
        assertTrue(body.contains("Game: Skyrim Special Edition"))
        assertTrue(body.contains("Form version: 44"))
        assertTrue(body.contains("Compression: LZ4"))
        assertTrue(body.contains("Compatibility: Supported"))
        assertTrue(body.contains("Dovahkiin"))
        assertTrue(body.contains("Change forms: 4000"))
        assertTrue(body.contains("Scripts: 30"))
        assertTrue(body.contains("Undefined elements: 3"))
        assertTrue(body.contains("Unattached instances: 4"))
        assertTrue(body.contains("Formlist nullrefs: 5 in 2 lists"))
        assertTrue(body.contains("Flagged scripts: 1 of 2"))
        assertTrue(body.contains("OrphanScript"))
        assertTrue(body.contains("Remove undefined elements (3 elements, 1 threads)"))
        assertTrue(body.contains("Remove selected scripts (1): OrphanScript"))
        assertTrue(body.contains("3 existing app-private backup(s)"))
        assertTrue(body.contains("does not decompress"))
    }

    @Test
    fun blockedFormatReportIsMarkedBlocked() {
        val blocked = SaveFormatAnalyzer.analyzeBytes(
            "Save.sav0",
            header("TESV_SAVEGAME", version = 12),
            fileSizeBytes = 1024L
        )
        val report = CleanReportFormatter.build(
            CleanReportInput(
                format = blocked,
                summary = null,
                scan = null,
                options = CleanOptions(),
                selectedScripts = emptySet(),
                backupCount = 0
            )
        )

        assertFalse(report.canClean)
        assertTrue(report.body.contains("Compatibility: BLOCKED"))
        assertTrue(report.body.contains("Skyrim Switch"))
        assertTrue(report.body.contains("Cleaning is blocked for this format"))
        assertTrue(report.body.contains("Save details have not been loaded."))
        assertTrue(report.body.contains("Scan has not been run."))
        assertFalse(report.body.contains("Change forms:"))
    }

    @Test
    fun missingFormDetailsAreNotInvented() {
        val raw = SaveFormatAnalyzer.analyzeBytes(
            "Dragonborn.ess",
            header("TESV_SAVEGAME", version = 12),
            fileSizeBytes = 2048L
        )
        val report = CleanReportFormatter.build(
            CleanReportInput(
                format = raw,
                summary = sampleSummary(),
                scan = sampleScan(),
                options = CleanOptions(
                    undefined = false,
                    unattached = false,
                    nonexistent = false,
                    formlists = false,
                    namedScripts = false
                ),
                selectedScripts = emptySet(),
                backupCount = 0
            )
        )

        assertTrue(report.body.contains("Form version: Not available"))
        assertTrue(report.body.contains("Compression: LZ4")) // falls back to summary
        assertTrue(report.body.contains("Nothing selected — cleaning will not run."))
        assertTrue(report.body.contains("0 existing app-private backup(s)"))
    }

    private fun header(magic: String, version: Int): ByteArray {
        val bytes = ByteArray(magic.length + 8)
        magic.toByteArray(Charsets.US_ASCII).copyInto(bytes)
        writeIntLE(bytes, magic.length, 100)
        writeIntLE(bytes, magic.length + 4, version)
        return bytes
    }

    private fun writeIntLE(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
