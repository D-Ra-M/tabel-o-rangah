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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.delay

internal val LocalNotice = compositionLocalOf<(String) -> Unit> { {} }

private class Notices {
    var layers by mutableStateOf(emptyList<Any>())
    var message by mutableStateOf("")
    var visible by mutableStateOf(false)
}

private val LocalNotices = compositionLocalOf { Notices() }

private class NoticePosition(val gap: Int, val bottom: Boolean) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ) = IntOffset(
        (windowSize.width - popupContentSize.width) / 2,
        if (bottom) (windowSize.height - popupContentSize.height - gap).coerceAtLeast(0) else gap
    )
}

@Composable
internal fun NoticeHost(content: @Composable () -> Unit) {
    val state = remember { Notices() }
    var sequence by remember { mutableIntStateOf(0) }
    val announce: (String) -> Unit = remember {
        {
                text ->
            state.message = text
            state.visible = true
            sequence += 1
        }
    }
    CompositionLocalProvider(LocalNotice provides announce, LocalNotices provides state) {
        content()
        NoticeLayer(root = true)
    }
    val manager = LocalAccessibilityManager.current
    LaunchedEffect(sequence) {
        if (state.visible) {
            delay(manager?.calculateRecommendedTimeoutMillis(4000L, containsText = true) ?: 4000L)
            state.visible = false
            delay(300L)
            state.message = ""
        }
    }
}

@Composable
internal fun NoticeLayer(root: Boolean = false) {
    val state = LocalNotices.current
    val token = remember { Any() }
    if (!root) {
        DisposableEffect(state) {
            state.layers += token
            onDispose { state.layers -= token }
        }
    }
    val active = if (root) state.layers.isEmpty() else state.layers.lastOrNull() === token
    val message = state.message
    val visible = state.visible
    if (active && message.isNotEmpty()) {
        val gap = with(LocalDensity.current) { (if (root) 108.dp else 48.dp).roundToPx() }
        Popup(NoticePosition(gap, root)) {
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
