package com.modloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.modloader.engine.overwrite.OverwriteEntry
import com.modloader.ui.theme.Ml2Colors
import com.modloader.ui.theme.Ml2Defaults

@Composable
fun OverwriteDialog(
    entries: List<OverwriteEntry>,
    baselineExists: Boolean,
    message: String,
    onClose: () -> Unit,
    onDeleteEntry: (String) -> Unit = {},
    onDeleteAll: () -> Unit = {}
) {
    ScaledDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Overwrite Folder",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Files added or changed in the game's Data folder since ML2 last recorded it.",
                    style = MaterialTheme.typography.bodySmall
                )

                Text(message)

                if (!baselineExists) {
                    Text(
                        text = "ML2 has no saved file list for this Data folder yet. It creates one after you choose a game folder.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (entries.isEmpty()) {
                    Text("No changes found.")
                } else {
                    entries.forEach { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = Ml2Defaults.raisedCardColors(),
                            border = BorderStroke(1.dp, Ml2Colors.BorderDim)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "[${entry.status}] ${entry.normalizedPath}",
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        text = entry.reason,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    if (entry.sizeBytes != null) {
                                        Text(
                                            text = "Size: ${entry.sizeBytes} bytes",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }

                                TextButton(
                                    onClick = { onDeleteEntry(entry.normalizedPath) },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("Delete")
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    if (baselineExists && entries.isNotEmpty()) {
                        TextButton(
                            onClick = onDeleteAll,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Delete All")
                        }
                    }

                    Button(onClick = onClose) {
                        Text("Close")
                    }
                }
            }
        }
    }
}