package com.modloader.engine.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class InstallerOptionSelectorTest {

    @Test
    fun `single-choice groups use radio buttons`() {
        assertEquals(
            InstallerOptionSelector.RADIO,
            selectorFor(InstallerGroupType.SELECT_EXACTLY_ONE)
        )
        assertEquals(
            InstallerOptionSelector.RADIO,
            selectorFor(InstallerGroupType.SELECT_AT_MOST_ONE)
        )
    }

    @Test
    fun `multi-choice groups use checkboxes`() {
        listOf(
            InstallerGroupType.SELECT_ANY,
            InstallerGroupType.SELECT_AT_LEAST_ONE,
            InstallerGroupType.SELECT_ALL
        ).forEach { groupType ->
            assertEquals(
                "$groupType should be multi-select",
                InstallerOptionSelector.CHECKBOX,
                selectorFor(groupType)
            )
        }
    }

    @Test
    fun `every group type maps to a selector`() {
        InstallerGroupType.entries.forEach { groupType ->
            assertNotNull(selectorFor(groupType))
        }
    }
}