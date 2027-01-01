package ru.dram.tabel.nativeapp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val NIGHT_SNACK = 0xFFF2F2F7
private const val DAY_SNACK = 0xFF222222
private const val NIGHT_SNACK_TEXT = 0xFF1C1C1E
private const val NIGHT_ERROR = 0xFFFF8A80
private const val DAY_ERROR = 0xFFB71C1C
private const val NIGHT_ON_ERROR = 0xFF42100D
private const val DAY_BACKGROUND = 0xFFF4F6F5
private const val DAY_PRIMARY = 0xFF08794E
private const val DAY_ON_SURFACE = 0xFF19251F
private const val DAY_ON_SURFACE_VARIANT = 0xFF59665F
private const val DAY_PRIMARY_CONTAINER = 0xFFDFF5E7
private const val NIGHT_BACKGROUND = 0xFF080B0A
private const val NIGHT_PRIMARY = 0xFFA5ED85
private const val NIGHT_SURFACE = 0xFF1A1E1C
private const val NIGHT_ON_SURFACE = 0xFFF4F6F4
private const val NIGHT_ON_SURFACE_VARIANT = 0xFFAFB9B3
private const val NIGHT_PRIMARY_CONTAINER = 0xFF223B2C

private const val DAY_INPUT = 0xFFF1F4F2
private const val NIGHT_INPUT = 0xFF272C29
private const val NIGHT_INK = 0xFF103524

private val day = lightColorScheme(
    background = Color(DAY_BACKGROUND),
    primary = Color(DAY_PRIMARY),
    surface = Color.White,
    onSurface = Color(DAY_ON_SURFACE),
    onSurfaceVariant = Color(DAY_ON_SURFACE_VARIANT),
    primaryContainer = Color(DAY_PRIMARY_CONTAINER),
)
private val night = darkColorScheme(
    background = Color(NIGHT_BACKGROUND),
    primary = Color(NIGHT_PRIMARY),
    surface = Color(NIGHT_SURFACE),
    onSurface = Color(NIGHT_ON_SURFACE),
    onSurfaceVariant = Color(NIGHT_ON_SURFACE_VARIANT),
    primaryContainer = Color(NIGHT_PRIMARY_CONTAINER),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(21.dp),
    extraLarge = RoundedCornerShape(26.dp),
)
private val base = Typography()
private fun androidx.compose.ui.text.TextStyle.wrapped() =
    copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

internal val tabelTypography = base.copy(
    headlineLarge = base.headlineLarge.wrapped().copy(fontSize = 31.sp, fontWeight = FontWeight.Bold),
    labelMedium = base.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = base.bodyLarge.wrapped(),
    bodyMedium = base.bodyMedium.wrapped(),
    bodySmall = base.bodySmall.wrapped(),
    titleSmall = base.titleSmall.wrapped(),
    headlineMedium = base.headlineMedium.wrapped().copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    titleLarge = base.titleLarge.wrapped().copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.wrapped().copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.wrapped().copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

internal fun tabelColors(dark: Boolean): androidx.compose.material3.ColorScheme {
    val palette = if (dark) night else day
    return palette.copy(
        onPrimary = if (dark) Color(NIGHT_INK) else Color.White,
        onPrimaryContainer = palette.primary,
        onBackground = palette.onSurface,
        inverseSurface = if (dark) Color(NIGHT_SNACK) else Color(DAY_SNACK),
        inverseOnSurface = if (dark) Color(NIGHT_SNACK_TEXT) else Color.White,
        error = if (dark) Color(NIGHT_ERROR) else Color(DAY_ERROR),
        onError = if (dark) Color(NIGHT_ON_ERROR) else Color.White,
        outline = palette.onSurfaceVariant,
        secondary = palette.primary,
        surfaceVariant = Color(if (dark) NIGHT_INPUT else DAY_INPUT),
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = Color(if (dark) NIGHT_INPUT else DAY_INPUT),
        secondaryContainer = palette.primaryContainer,
        onSecondaryContainer = palette.primary,
    )
}

@Composable
internal fun TabelTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = remember(dark) { tabelColors(dark) }
    MaterialTheme(colorScheme = colors, shapes = shapes, typography = tabelTypography) { NoticeHost(content) }
}

@Composable
internal fun Screen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun Heading(title: String) {
    androidx.compose.material3.Text(
        title,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
internal fun Action(
    onClick: () -> Unit,
    icon: ImageVector,
    enabled: Boolean = true,
    secondary: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val presses = remember { MutableInteractionSource() }
    val modifier = Modifier.fillMaxWidth().heightIn(min = TabelStyle.actionHeight).pressFeedback(presses)
    val body: @Composable RowScope.() -> Unit = {
        ActionMark(icon)
        content()
    }
    if (secondary) {
        TextButton(
            onClick,
            modifier,
            enabled,
            shape = MaterialTheme.shapes.medium,
            interactionSource = presses,
            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                contentColor = if (icon.name.endsWith("Delete")) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        ) {
            ActionMark(icon)
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface
            ) { androidx.compose.foundation.layout.Row(Modifier.weight(1f), content = content) }
        }
    } else {
        Button(
            onClick,
            modifier,
            enabled,
            shape = MaterialTheme.shapes.large,
            interactionSource = presses,
            content = body
        )
    }
}

@Composable
private fun ActionMark(icon: ImageVector) {
    val glyph = when (icon.name.substringAfterLast('.')) {
        "Check" -> R.drawable.ic_check
        "Add" -> R.drawable.ic_add
        "Delete" -> R.drawable.ic_trash
        "Edit" -> R.drawable.ic_edit
        "Refresh" -> R.drawable.ic_restore
        "Home" -> R.drawable.ic_home
        "Close" -> R.drawable.ic_close
        "Lock" -> R.drawable.ic_lock
        "KeyboardArrowDown" -> R.drawable.ic_keyboard
        "Send" -> R.drawable.ic_share
        else -> null
    }
    val mark = Modifier.padding(end = TabelStyle.iconGap).size(TabelStyle.icon)
    if (glyph == null) Icon(icon, null, mark) else Glyph(glyph, modifier = mark)
}

private const val PRESSED_SCALE = .96f
private const val PRESS_TIME = 160

@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource): Modifier {
    val pressed = source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed.value) PRESSED_SCALE else 1f,
        animationSpec = androidx.compose.animation.core.tween(PRESS_TIME),
        label = "buttonScale"
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
internal fun PressIcon(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val presses = remember { MutableInteractionSource() }
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = Modifier.pressFeedback(presses),
        enabled = enabled,
        interactionSource = presses,
        content = content
    )
}
