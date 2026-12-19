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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.dram.tabel.nativeapp.security.AccessModel
import ru.dram.tabel.nativeapp.security.AccessPanel
import ru.dram.tabel.nativeapp.security.Page

class MainActivity : FragmentActivity() {
    private val access: AccessModel by viewModels()

    override fun onStop() {
        if (!isChangingConfigurations) access.onBackground()
        if (!isChangingConfigurations && catalogHolder.isInitialized()) catalog.gate.background()
        super.onStop()
    }

    private val catalogHolder = viewModels<CatalogModel>()
    private val catalog by catalogHolder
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
        TabelTheme(dark) {
            Surface(color = MaterialTheme.colorScheme.background) {
                val ready = access.page == Page.Home && !access.busy
                val protected = ready && catalog.gate.grants.isNotEmpty()
                val secure = protected || access.protectedScreen
                LaunchedEffect(secure) {
                    if (secure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                when (access.page) {
                    Page.Home -> when {
                        access.busy -> Screen { Text("Загрузка…") }
                        catalog.options -> {
                            BackHandler { catalog.options = false }
                            Home(state, settings::choose, access) { catalog.options = false }
                        }
                        else -> Content()
                    }
                    Page.Table -> RatingDemo(rating, access::home)
                    else -> {
                        BackHandler(enabled = access.page != Page.Error) { access.home() }
                        AccessPanel(access, this@MainActivity)
                    }
                }
                if (ready) catalog.gate.request?.let { FolderPrompt(this@MainActivity, catalog.gate, it) }
            }
        }
    }

    @Composable
    private fun Content() {
        val page = catalog.directory
        val editor = page.editor
        if (editor == null) {
            Catalog(catalog)
        } else {
            EditorScreen(editor) { catalog.open(page.folder?.id) }
        }
    }
}
