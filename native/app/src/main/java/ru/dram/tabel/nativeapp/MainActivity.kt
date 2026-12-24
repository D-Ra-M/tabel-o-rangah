package ru.dram.tabel.nativeapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.dram.tabel.nativeapp.security.AccessModel
import ru.dram.tabel.nativeapp.security.Page

class MainActivity : FragmentActivity() {
    private val access: AccessModel by viewModels()

    private val screenLock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            access.background()
            if (catalogHolder.isInitialized()) catalog.gate.background()
        }
    }

    override fun onDestroy() {
        unregisterReceiver(screenLock)
        super.onDestroy()
    }

    override fun onStop() {
        if (!isChangingConfigurations && catalogHolder.isInitialized()) {
            catalog.directory.editor?.saveHistory?.invoke()
        }
        super.onStop()
    }

    private val catalogHolder = viewModels<CatalogModel>()
    private val catalog by catalogHolder

    private val settings: Settings by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this,
            screenLock,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (savedInstanceState == null) receive(intent)
        enableEdgeToEdge()
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        val source = intent.data
        if (intent.action == Intent.ACTION_VIEW && source?.scheme == "content") access.incoming = source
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
                if (ready) Unlocked(state)
                if (access.page == Page.Error) {
                    Screen {
                        Text("Не удалось открыть хранилище. Проверьте свободное место.")
                        Action(access::initialize, Icons.Default.Refresh, enabled = !access.busy) { Text("Повторить") }
                    }
                }
            }
        }
    }

    @Composable
    private fun Unlocked(state: ThemeState) {
        val item = access.request
        val gate = catalog.gate
        val screens = androidx.compose.runtime.key(gate.generation) { rememberSaveableStateHolder() }
        if (item == null && gate.returning) {
            ReturnHome()
            return
        }
        if (item?.action != GateAction.Resume) {
            Incoming()
            screens.SaveableStateProvider("content") {
                if (catalog.options) {
                    BackHandler { catalog.options = false }
                    Home(state, settings::choose, catalog, access) { catalog.options = false }
                } else {
                    Content()
                }
            }
        }
        if (item != null) {
            LockSheet(this, item, {
                if (item.action == GateAction.Resume) finish() else access.request = null
            }) { access.finish(item, it) }
        } else {
            gate.request?.let { challenge ->
                LockSheet(this, challenge, { gate.cancel(it) }) { gate.finish(challenge, !it.enabled) }
            }
        }
    }

    // The import form belongs to the catalog, so save and close an open table first.
    @Composable
    private fun Incoming() {
        val source = access.incoming ?: return
        val editor = catalog.directory.editor
        LaunchedEffect(source, editor, editor?.busy, editor?.failed, catalog.busy) {
            if (editor != null) {
                editor.leave { catalog.open(catalog.directory.folder?.id) }
            } else if (!catalog.busy) {
                catalog.options = false
                catalog.incoming = source
                access.incoming = null
            }
        }
    }

    @Composable
    private fun ReturnHome() {
        val editor = catalog.directory.editor
        LaunchedEffect(catalog.busy, editor, editor?.busy, editor?.failed) {
            catalog.gate.returnHome()
        }
        Screen {
            if (editor != null && editor.failed) {
                Text("Не удалось сохранить изменения перед блокировкой.")
                Action(editor.repeatSave, Icons.Default.Refresh) { Text("Повторить") }
            } else {
                Text("Возврат на главную…")
            }
        }
    }

    @Composable
    private fun Content() {
        val page = catalog.directory
        val editor = page.editor
        val prefs by catalog.display.values.collectAsState(initial = null)
        val grid = remember(page.folder?.id, page.bin) { LazyGridState() }
        if (editor == null) {
            prefs?.let { Catalog(catalog, it, grid) }
        } else {
            EditorScreen(editor) {
                editor.leave { catalog.open(page.folder?.id) }
            }
        }
    }
}
