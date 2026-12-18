package ru.dram.tabel.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val day = lightColorScheme(
    background = Color(0xFFF5F8F5),
    primary = Color(0xFF096746),
    surface = Color.White,
    onSurface = Color(0xFF12241C),
    onSurfaceVariant = Color(0xFF485D53),
    primaryContainer = Color(0xFFD8F3E2),
)
private val night = darkColorScheme(
    background = Color(0xFF0B100E),
    primary = Color(0xFFA3ED83),
    surface = Color(0xFF1B2420),
    onSurface = Color(0xFFF3FAF5),
    onSurfaceVariant = Color(0xFFBCCBC2),
    primaryContainer = Color(0xFF203D30),
)

class MainActivity : ComponentActivity() {
    private val settings: Settings by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }

    @Composable
    private fun App() {
        val state by settings.state.collectAsStateWithLifecycle()
        val dark = state.appearance.isDark(isSystemInDarkTheme())
        LaunchedEffect(dark) {
            val bars = SystemBarStyle.auto(0, 0) { dark }
            enableEdgeToEdge(bars, bars)
        }
        MaterialTheme(colorScheme = if (dark) night else day) {
            Surface(color = MaterialTheme.colorScheme.background) {
                Home(state, settings::choose)
            }
        }
    }
}
