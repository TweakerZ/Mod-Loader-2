package com.modloader.engine.install

/** Which control a FOMOD option should render. */
enum class InstallerOptionSelector {
    /** Single-choice group: a radio button (circle check). */
    RADIO,

    /** Multi-choice group: a checkbox. */
    CHECKBOX
}

/**
 * FOMOD groups that allow exactly one (or at most one) selection render as radio
 * buttons; every group that allows multiple selections renders as checkboxes.
 */
fun selectorFor(groupType: InstallerGroupType): InstallerOptionSelector =
    when (groupType) {
        InstallerGroupType.SELECT_EXACTLY_ONE,
        InstallerGroupType.SELECT_AT_MOST_ONE -> InstallerOptionSelector.RADIO

        InstallerGroupType.SELECT_ANY,
        InstallerGroupType.SELECT_AT_LEAST_ONE,
        InstallerGroupType.SELECT_ALL -> InstallerOptionSelector.CHECKBOX
    }