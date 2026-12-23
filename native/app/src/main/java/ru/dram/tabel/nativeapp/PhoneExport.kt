package ru.dram.tabel.nativeapp

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Sheet

@Composable
internal fun SaveTable(model: CatalogModel, ui: Browser, back: () -> Unit) {
    val card = ui.target?.card ?: return
    ShareSelection(model, listOf(card), ui::clear, true, back)
}

@Composable
internal fun ExportButton(job: Work, model: CatalogModel, choice: TableChoice, done: () -> Unit) {
    val picked = choice.picked.intersect(choice.all)
    var ids by rememberSaveable { mutableStateOf(longArrayOf()) }
    var photos by rememberSaveable { mutableStateOf(longArrayOf()) }
    fun save(uri: Uri, tree: Boolean) {
        val requested = ids.toSet()
        val sheets = choice.cards.filterNot { it.closed }.map { it.sheet }.filter { it.id in requested }
        if (sheets.size != requested.size || sheets.any { model.gate.closed(-it.id) }) {
            job.toast("Разблокируйте выбранные таблицы и повторите сохранение")
            return
        }
        val include = photos.toSet()
        job.run("Не удалось сохранить таблицы. Проверьте доступ и свободное место.", {
            job.writeTables(sheets, include, uri, tree)
        }) {
            job.toast(if (sheets.size == 1) "Таблица сохранена" else "Сохранено таблиц — ${sheets.size}")
            done()
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) save(it, false)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) save(it, true)
    }
    FormButton({
        ids = picked.toLongArray()
        photos = choice.photos.intersect(picked).toLongArray()
        if (picked.size == 1) {
            file.launch(choice.cards.first { it.sheet.id in picked }.sheet.name + ".json")
        } else {
            folder.launch(null)
        }
    }, picked.isNotEmpty() && !job.busy) { Text("Сохранить") }
}

private suspend fun Work.writeTables(sheets: List<Sheet>, include: Set<Long>, uri: Uri, tree: Boolean) {
    val resolver = context.contentResolver
    val prefs = context.catalog.data.first()
    val files = PrivateFiles(context)
    val names = mutableSetOf<String>()
    val parent = if (tree) {
        names.addAll(existingNames(uri))
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else {
        null
    }
    sheets.forEachIndexed { index, sheet ->
        runCatching {
            val bytes = db.tableBytes(sheet, files.takeIf { sheet.id in include }, prefs.points(sheet.id))
            val output = if (parent == null) {
                uri
            } else {
                val name = uniqueJsonName(sheet.name, names)
                checkNotNull(DocumentsContract.createDocument(resolver, parent, "application/json", name))
            }
            var complete = false
            try {
                checkNotNull(resolver.openOutputStream(output, "wt")).use { it.write(bytes) }
                complete = true
            } finally {
                if (tree && !complete) runCatching { DocumentsContract.deleteDocument(resolver, output) }
            }
        }.onFailure { failure ->
            if (!tree || failure !is Exception || failure is kotlinx.coroutines.CancellationException) throw failure
            throw TransferFailure("Сохранено $index из ${sheets.size}. Не удалось сохранить «${sheet.name}».")
        }
    }
}

private fun Work.existingNames(tree: Uri): Set<String> {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
    return checkNotNull(context.contentResolver.query(children, columns, null, null, null)).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) cursor.getString(0)?.let { add(it.lowercase()) }
        }
    }
}
