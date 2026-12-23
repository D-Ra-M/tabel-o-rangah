package ru.dram.tabel.nativeapp

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

@Composable
internal fun PhotoPicker(session: EditorSession, ui: EditorUi) {
    val notify = LocalNotice.current
    var pending by rememberSaveable(session.sheet.id) { mutableStateOf<Long?>(null) }
    fun failed() {
        pending = null
        notify("Не удалось открыть фото. Выберите другой файл.")
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val id = pending
        pending = null
        if (uri != null) {
            val row = session.rows.find { it.id == id }
            if (uri.scheme != "content" || row == null || session.busy) failed() else session.photo(row, uri)
        }
    }
    val target = ui.portrait ?: return
    val replace = {
        ui.portrait = null
        pending = target.id
        try {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            failed()
        } catch (_: SecurityException) {
            failed()
        } catch (_: IllegalStateException) {
            failed()
        }
    }
    PhotoActions(session, ui, target, replace)
}

@Composable
private fun PhotoActions(session: EditorSession, ui: EditorUi, target: EditorRow, replace: () -> Unit) {
    val file = target.photo
    val close = { ui.portrait = null }
    val remove = {
        close()
        session.photo(target, null)
    }
    var viewing by remember(target) { mutableStateOf(!ui.photoMenu) }
    if (viewing && file != null) {
        PhotoViewer(session, file, replace, remove, close)
        return
    }
    SheetPanel(close, { Text("Фотография") }, {}, {
        Column {
            if (file != null) MenuLine(R.drawable.ic_camera, "Открыть фото") { viewing = true }
            MenuLine(R.drawable.ic_camera, if (file == null) "Выбрать фото" else "Заменить фото", click = replace)
            if (file != null) MenuLine(R.drawable.ic_trash, "Убрать фото", click = remove)
        }
    })
}
