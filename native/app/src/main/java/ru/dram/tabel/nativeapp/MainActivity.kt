package ru.dram.tabel.nativeapp

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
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
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.dram.tabel.nativeapp.security.AccessModel
import ru.dram.tabel.nativeapp.security.AccessPanel
import ru.dram.tabel.nativeapp.security.Page

private const val DAY_BACKGROUND = 0xFFF5F8F5
private const val DAY_PRIMARY = 0xFF096746
private const val DAY_ON_SURFACE = 0xFF12241C
private const val DAY_ON_SURFACE_VARIANT = 0xFF485D53
private const val DAY_PRIMARY_CONTAINER = 0xFFD8F3E2
private const val NIGHT_BACKGROUND = 0xFF0B100E
private const val NIGHT_PRIMARY = 0xFFA3ED83
private const val NIGHT_SURFACE = 0xFF1B2420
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

class MainActivity : FragmentActivity() {
    private val access: AccessModel by viewModels()

    override fun onStop() {
        if (!isChangingConfigurations) access.onBackground()
        super.onStop()
    }

    private val rating: RatingModel by viewModels()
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
                val secure = access.page != Page.Home && (access.lock.enabled || access.page != Page.Table)
                LaunchedEffect(secure) {
                    if (secure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                when (access.page) {
                    Page.Home -> Home(state, settings::choose, access)
                    Page.Table -> RatingDemo(rating, access::home)
                    else -> {
                        BackHandler(enabled = access.page != Page.Error) { access.home() }
                        AccessPanel(access, this@MainActivity)
                    }
                }
            }
        }
    }
}
