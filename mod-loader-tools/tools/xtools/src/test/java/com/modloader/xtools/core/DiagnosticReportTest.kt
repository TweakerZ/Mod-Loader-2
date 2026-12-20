package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DiagnosticReportTest {

    @Test
    fun redactsSecretsButKeepsUsefulPathsAndText() {
        val raw = "Failed at /storage/emulated/0/ModLoader2 password=hunter2 " +
            "token: abc123 api_key=xyz Authorization: Bearer topsecret " +
            "https://user:pass@example.com/path"
        val redacted = Diagnostics.redact(raw)
        assertFalse(redacted.contains("hunter2"))
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("xyz"))
        assertFalse(redacted.contains("topsecret"))
        assertFalse(redacted.contains("user:pass"))
        assertTrue(redacted.contains("<redacted>"))
        assertTrue(redacted.contains("/storage/emulated/0/ModLoader2"))
    }

    @Test
    fun reportContainsStageCausePathsHintsAndLogTails() {
        val report = Diagnostics.create(
            stage = DiagnosticStage.ENGINE_INSTALL,
            cause = "Could not unpack engine files: token=secret",
            paths = listOf("/game/Data", "/files/rootfs"),
            hints = listOf("Free internal storage"),
            crashLogTail = "Thread: main\njava.lang.IllegalStateException: boom",
            guestLogTail = "wine: cannot find L\"C:\\\\windows\"",
            recentLog = listOf("Starting Nemesis"),
            timestamp = "2026-01-02 03:04:05"
        )
        val text = report.render()
        assertTrue(text.contains("Stage: Engine install"))
        assertTrue(text.contains("Cause: Could not unpack engine files: token=<redacted>"))
        assertTrue(text.contains("/game/Data"))
        assertTrue(text.contains("/files/rootfs"))
        assertTrue(text.contains("Free internal storage"))
        assertTrue(text.contains("Last crash log tail:"))
        assertTrue(text.contains("java.lang.IllegalStateException: boom"))
        assertTrue(text.contains("Guest engine log tail:"))
        assertTrue(text.contains("Starting Nemesis"))
        assertTrue(text.contains("Suggested fixes:"))
        assertFalse(text.contains("secret"))
    }

    @Test
    fun hintsMatchMissingEngineExeAndOutputCauses() {
        val engine = Diagnostics.hintsFor(
            DiagnosticStage.ENGINE_INSTALL,
            "Could not unpack rootfs: permission denied"
        )
        assertTrue(engine.any { it.contains("Delete engine files") || it.contains("free space") })
        assertTrue(engine.any { it.contains("Grant all-files access") })

        val exe = Diagnostics.hintsFor(
            DiagnosticStage.LAUNCH,
            "Nemesis executable not found"
        )
        assertTrue(exe.any { it.contains("executable is present") })

        val output = Diagnostics.hintsFor(
            DiagnosticStage.MERGE,
            "No animation output folder present"
        )
        assertTrue(output.any { it.contains("Run Nemesis/FNIS first") })
    }

    @Test
    fun tailReturnsLastLinesAndNullWhenMissing() {
        val dir = Files.createTempDirectory("xtools-diag-test").toFile()
        try {
            val log = File(dir, "guest.log")
            log.writeText((1..100).joinToString("\n") { "line $it" })
            val tail = Diagnostics.tail(log, 5)
            assertEquals("line 96\nline 97\nline 98\nline 99\nline 100", tail)
            assertNull(Diagnostics.tail(File(dir, "missing.log")))
        } finally {
            dir.deleteRecursively()
        }
    }
}
