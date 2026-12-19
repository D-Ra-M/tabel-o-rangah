package ru.dram.tabel.nativeapp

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val DAY_BACKGROUND = 0xFFF5F8F5
private const val DAY_PRIMARY = 0xFF096746
private const val DAY_ON_SURFACE = 0xFF12241C
private const val DAY_ON_SURFACE_VARIANT = 0xFF485D53
private const val DAY_PRIMARY_CONTAINER = 0xFFD8F3E2
private const val NIGHT_BACKGROUND = 0xFF090B0A
private const val NIGHT_PRIMARY = 0xFFA5ED83
private const val NIGHT_SURFACE = 0xFF1B1F1D
private const val NIGHT_ON_SURFACE = 0xFFF3FAF5
private const val NIGHT_ON_SURFACE_VARIANT = 0xFFBCCBC2
private const val NIGHT_PRIMARY_CONTAINER = 0xFF203D30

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
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)
private val base = Typography()
private val type = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

@Composable
internal fun TabelTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) night else day
    val colors = palette.copy(
        onPrimary = if (dark) Color(NIGHT_BACKGROUND) else Color.White,
        onPrimaryContainer = palette.primary,
        onBackground = palette.onSurface,
        outline = palette.onSurfaceVariant,
        secondary = palette.primary,
        surfaceVariant = palette.primaryContainer,
    )
    MaterialTheme(colorScheme = colors, shapes = shapes, typography = type, content = content)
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
    val modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
    val body: @Composable RowScope.() -> Unit = {
        Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
        content()
    }
    if (secondary) {
        TextButton(onClick, modifier, enabled, content = body)
    } else {
        Button(onClick, modifier, enabled, shape = MaterialTheme.shapes.large, content = body)
    }
}
