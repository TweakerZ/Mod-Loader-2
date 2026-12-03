package com.modloader.ui.workflow

internal enum class FolderPickMode {
    FirstSetupGameFolder,
    ActiveGameFolder,
    NewProfileGameFolder,

    // User-chosen folder that holds all ML2 data (mods, profiles, state,
    // downloads, deploy target and logs) instead of app-private storage.
    StagingFolder,

    // Legacy direct target modes remain internal while existing callers/tests
    // migrate. Normal user flows no longer expose them.
    FirstSetupDataFolder,
    ActiveDataFolder,
    ActiveGameRootFolder,
    NewProfileDataFolder,
    ArchiveLibraryFolder
}
