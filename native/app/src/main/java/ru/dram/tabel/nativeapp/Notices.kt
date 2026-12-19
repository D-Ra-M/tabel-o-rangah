@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay

internal val LocalNotice = compositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun NoticeHost(content: @Composable () -> Unit) {
    var message by remember { mutableStateOf("") }
    var sequence by remember { mutableStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    val announce = remember {
        {
                text: String ->
            message = text
            visible = true
            sequence += 1
        }
    }
    CompositionLocalProvider(LocalNotice provides announce, content = content)
    val manager = LocalAccessibilityManager.current
    LaunchedEffect(sequence) {
        if (visible) {
            delay(manager?.calculateRecommendedTimeoutMillis(4000L, containsText = true) ?: 4000L)
            visible = false
            delay(300L)
            message = ""
        }
    }
    if (message.isNotEmpty()) {
        Popup(
            alignment = Alignment.BottomCenter,
            offset = androidx.compose.ui.unit.IntOffset(0, with(LocalDensity.current) { -88.dp.roundToPx() })
        ) {
            AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    Modifier.padding(horizontal = 12.dp).widthIn(200.dp, 480.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp
                ) {
                    Text(
                        message,
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
