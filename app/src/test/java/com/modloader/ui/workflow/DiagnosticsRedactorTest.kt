package com.modloader.ui.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsRedactorTest {

    @Test
    fun `redacts full posix and windows paths while keeping basenames`() {
        val text = "Failed /storage/emulated/0/Android/data/Game/Data and C:\\Users\\Alice\\Games\\Data"
        val redacted = DiagnosticsRedactor.redact(text)

        assertFalse(redacted.contains("/storage/emulated/0"))
        assertFalse(redacted.contains("Alice"))
        assertTrue(redacted.contains("<redacted>/Data"))
    }

    @Test
    fun `redacts emails and explicit secret values and is idempotent`() {
        val text = "contact user@example.com token=abc123 Authorization: Bearer xyz"
        val once = DiagnosticsRedactor.redact(text)

        assertFalse(once.contains("user@example.com"))
        assertFalse(once.contains("abc123"))
        assertFalse(once.contains("xyz"))
        assertTrue(once.contains("<redacted-email>"))
        assertEquals(once, DiagnosticsRedactor.redact(once))
    }

    @Test
    fun `leaves ordinary diagnostic text and relative plugin paths alone`() {
        val text = "Installed Mods: 3\nPlugin: meshes/armor/body.nif\nHistory: AVAILABLE"
        assertEquals(text, DiagnosticsRedactor.redact(text))
    }
}