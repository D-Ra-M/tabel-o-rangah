package ru.dram.tabel.nativeapp

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun PhotoPicker(session: EditorSession, ui: EditorUi) {
    val context = LocalContext.current
    var pending by rememberSaveable(session.sheet.id) { mutableStateOf<Long?>(null) }
    fun failed() {
        pending = null
        Toast.makeText(context, "Не удалось открыть фото. Выберите другой файл.", Toast.LENGTH_LONG).show()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val id = pending
        pending = null
        if (uri != null) {
            val row = session.rows.find { it.id == id }
            if (uri.scheme != "content" || row == null || session.busy) failed() else session.photo(row, uri)
        }
    }
    val target = ui.portrait ?: return
    val close = { ui.portrait = null }
    SheetPanel(close, { Text("Фотография") }, {}, {
        Column {
            MenuLine(R.drawable.ic_camera, if (target.photo == null) "Выбрать фото" else "Заменить фото") {
                close()
                pending = target.id
                try {
                    picker.launch(arrayOf("image/*"))
                } catch (_: ActivityNotFoundException) {
                    failed()
                } catch (_: SecurityException) {
                    failed()
                } catch (_: IllegalStateException) {
                    failed()
                }
            }
            if (target.photo != null) {
                MenuLine(R.drawable.ic_trash, "Убрать фото") {
                    close()
                    session.photo(target, null)
                }
            }
        }
    })
}
