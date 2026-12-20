package com.loot.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LootWarningClassifierTest {

    @Test
    fun `dirty message is classified as dirty`() {
        val message = LootMessage(
            plugin = "Mod.esp",
            type = "Warn",
            text = "Contains 12 ITM records and should be cleaned"
        )

        assertTrue(LootWarningClassifier.isRelevant(message))
        assertEquals(LootWarningKind.Dirty, LootWarningClassifier.kindFor(message))
    }

    @Test
    fun `missing master message is classified`() {
        val message = LootMessage(
            plugin = "Mod.esp",
            type = "Error",
            text = "This plugin requires a missing master file"
        )

        assertEquals(LootWarningKind.MissingMaster, LootWarningClassifier.kindFor(message))
        assertEquals(
            "Mod.esp: Missing master: Master.esm",
            LootWarningClassifier.missingMasterItem(MissingMaster("Mod.esp", "Master.esm")).displayText()
        )
    }

    @Test
    fun `benign say messages are ignored`() {
        val message = LootMessage(
            plugin = "Mod.esp",
            type = "Say",
            text = "This plugin looks fine"
        )
        assertFalse(LootWarningClassifier.isRelevant(message))
        assertTrue(LootWarningClassifier.classify(listOf(message)).isEmpty())
    }

    @Test
    fun `classify includes user dirty flags once and deduplicates`() {
        val messages = listOf(
            LootMessage("Mod.esp", "warn", "Dirty edits detected: 3 ITM"),
            LootMessage("Mod.esp", "warn", "Dirty edits detected: 3 ITM"),
            LootMessage("Other.esp", "error", "Incompatible with something")
        )

        val items = LootWarningClassifier.classify(
            messages = messages,
            userDirtyPlugins = setOf("Mod.esp", "LocalDirty.esp", "localdirty.esp")
        )

        assertEquals(1, items.count { it.kind == LootWarningKind.Dirty && it.plugin == "Mod.esp" && it.type == "warn" })
        assertEquals(1, items.count { it.kind == LootWarningKind.Dirty && it.plugin == "LocalDirty.esp" })
        assertEquals(1, items.count { it.kind == LootWarningKind.Error && it.plugin == "Other.esp" })
        assertEquals(3, items.size)
    }

    @Test
    fun `cycle item has error kind`() {
        val item = LootWarningClassifier.cycleItem(listOf("A.esp", "B.esp", "A.esp"))
        assertEquals(LootWarningKind.Error, item.kind)
        assertEquals("Load-after cycle: A.esp -> B.esp -> A.esp", item.text)
        assertEquals(item.text, item.displayText())
    }
}
