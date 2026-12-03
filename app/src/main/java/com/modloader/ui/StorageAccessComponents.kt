package com.modloader.ui

import com.skyrimsuite.ui.SuiteScaledAlertDialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun AllFilesAccessDialog(
    onOpenSettings: () -> Unit
) {
    SuiteScaledAlertDialog(
        onDismissRequest = {},
        title = {
            Text("Storage Access Required")
        },
        text = {
            Text(
                "MOD Loader 2 manages game, mod, archive, backup, and plugin files " +
                    "through direct filesystem paths. Enable Allow access to manage all " +
                    "files for MOD Loader 2, then return to the app."
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text("Open Settings")
            }
        }
    )
}

@Composable
fun StagingFolderSetupDialog(
    currentPath: String,
    onChooseFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    SuiteScaledAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Choose Mod Storage Folder")
        },
        text = {
            Text(
                if (currentPath.isBlank()) {
                    "MOD Loader 2 keeps mods, profiles, archives and deployment data in " +
                        "one folder. Choose a folder on shared storage, such as a Skyrim folder " +
                        "or an SD card, so it is easy to find and back up. Existing data is " +
                        "moved into that folder."
                } else {
                    "Mod storage folder:\n$currentPath\n\nChoose a different folder to move your " +
                        "mods, profiles and archives there."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onChooseFolder) {
                Text("Choose Folder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now")
            }
        }
    )
}
