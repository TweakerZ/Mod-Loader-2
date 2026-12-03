package com.modloader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.modloader.engine.storage.ManagedArchiveInventory
import com.modloader.engine.storage.StorageDiagnostics
import com.modloader.ui.ReportCard
import com.modloader.ui.InfoPopoverHost
import com.modloader.ui.theme.Ml2Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Synthetic production-component fixtures, not MainActivity or actual free-space evidence. */
class StorageDiagnosticsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun storageActionPublishesHistoricalUnknownFactsInExistingScrollableLog() {
        var inspections = 0
        var log by mutableStateOf("")
        val summary = "Storage scope: profile=synthetic; game=fallout_nv\n" +
            StorageDiagnostics(0L, emptyList(), ManagedArchiveInventory(details = listOf("Available capacity unknown")), emptyList()).toSummary()
        compose.setContent {
            Ml2Theme {
                InfoPopoverHost {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ReportCard(log, {}, onInspectStorage = { inspections++; log = summary })
                    }
                }
            }
        }
        compose.onNodeWithText("Show Details").performScrollTo().performClick()
        compose.onNodeWithText("Show Storage Info").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, inspections) }
        compose.onNodeWithText(summary).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun storageActionIsDisabledWhileAnOperationOwnsTheSession() {
        var inspections = 0
        compose.setContent {
            Ml2Theme {
                InfoPopoverHost {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ReportCard("Historical log", {}, operationInProgress = true, onInspectStorage = { inspections++ })
                    }
                }
            }
        }
        compose.onNodeWithText("Show Details").performScrollTo().performClick()
        compose.onNodeWithText("Show Storage Info").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, inspections) }
    }
}
