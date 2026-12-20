package com.modloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.modloader.R

@Composable
fun StartupLoadingScreen(
    statusText: String,
    showIcon: Boolean = true
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (showIcon) {
                Surface(
                    modifier = Modifier.size(104.dp),
                    shape = RoundedCornerShape(26.dp),
                    color = colorResource(R.color.ml2_launcher_background)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ml2_icon_foreground),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier
                            .fillMaxSize()
                            // The adaptive launcher glyph keeps a large safe-zone
                            // margin in its 108dp viewport. Scale it up here so
                            // the speech-bubble mark fills the loading badge;
                            // the Surface clips the overflow to the rounded shape.
                            .graphicsLayer {
                                scaleX = 2.2f
                                scaleY = 2.2f
                            }
                    )
                }
                Spacer(Modifier.height(28.dp))
            }
            CircularProgressIndicator()
            if (statusText.isNotBlank()) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
