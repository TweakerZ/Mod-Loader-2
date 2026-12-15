package com.modloader.xtools.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.modloader.xtools.R
import com.skyrimsuite.ui.SuiteDangerButton
import com.skyrimsuite.ui.SuiteSecondaryButton
import com.skyrimsuite.ui.theme.SuiteTheme

/**
 * The strip under the engine's screen. The engine runs full screen, so the two
 * things needed while it does, the soft keyboard and leaving, sit here always
 * rather than behind a back gesture.
 */
class EngineFooter(
    private val activity: ComponentActivity,
    private val root: ViewGroup,
    private val onKeyboard: Runnable,
    private val onExit: Runnable
) {

    fun attach() {
        val view = ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setContent {
                SuiteTheme {
                    FooterBody(
                        onKeyboard = { onKeyboard.run() },
                        onExit = { onExit.run() }
                    )
                }
            }
        }

        root.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }
}

@Composable
private fun FooterBody(onKeyboard: () -> Unit, onExit: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SuiteSecondaryButton(
                text = stringResource(R.string.xt_keyboard),
                onClick = onKeyboard,
                modifier = Modifier.weight(1f)
            )
            SuiteDangerButton(
                text = stringResource(R.string.xt_exit),
                onClick = onExit,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
