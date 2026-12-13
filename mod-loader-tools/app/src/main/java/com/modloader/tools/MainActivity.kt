package com.modloader.tools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.modloader.xtools.CrashLog
import com.skyrimsuite.ui.theme.SkyrimSuiteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        setContent {
            SkyrimSuiteTheme {
                ToolsHostScreen()
            }
        }
    }
}
