package ru.dram.tabel.nativeapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet

internal enum class GateAction(val title: String) {
    Manage("Пароль"), Change("Продолжить"),
    Create("Установить пароль"), Remove("Снять пароль"), Bio("Сохранить"), Open("Открыть"), Resume("Продолжить")
}

internal class Challenge(
    val folder: Folder,
    val action: GateAction,
    val sheet: Sheet? = null,
    val back: () -> Unit = {}
) {
    var selected: (() -> Unit)? = null
    var prompted = false
    var savedCode by mutableStateOf("")
}

/** Recovery codes of new locks that the user has not confirmed before the screen went off. */
internal class UnseenCodes {
    private val items = mutableMapOf<Long, Challenge>()

    fun keep(item: Challenge?) {
        if (item == null) return
        val issues = item.action == GateAction.Create || item.action == GateAction.Manage
        if (issues || item.savedCode.isNotEmpty()) items[item.folder.id] = item
    }

    /** After a successful login puts the kept code on the same sheet. Returns false when there is none. */
    fun show(item: Challenge, enabled: Boolean): Boolean {
        val code = items.remove(item.folder.id)?.savedCode.orEmpty()
        if (!enabled || code.isEmpty() || item.savedCode.isNotEmpty()) return false
        item.savedCode = code
        return true
    }
}

internal class FolderGate(private val model: CatalogModel) {
    private val unseen = UnseenCodes()
    var grants by mutableStateOf(emptySet<Long>())
        private set
    var request by mutableStateOf<Challenge?>(null)
    var returning by mutableStateOf(false)
        private set
    var generation by mutableIntStateOf(0)
        private set

    fun closed(id: Long) = id !in grants && model.directory.locks.any { it.id == id }

    fun select(id: Long, accept: () -> Unit) {
        val lock = model.directory.locks.find { it.id == id && id !in grants }
        if (lock == null) {
            accept()
        } else {
            request = Challenge(lock, GateAction.Open).also { it.selected = accept }
        }
    }

    fun background() {
        unseen.keep(request)
        if (grants.isNotEmpty() || request?.action == GateAction.Create) {
            returning = true
            generation++
            grants = emptySet()
            model.directory.editor?.saveHistory?.invoke()
        }
        request = null
    }

    fun returnHome() {
        if (!returning || model.busy) return
        val editor = model.directory.editor
        if (editor?.busy == true || editor?.failed == true) return
        request = null
        model.reset()
        returning = false
    }

    fun cancel(returnToMenu: Boolean = false) {
        if (returnToMenu) request?.back?.invoke()
        request = null
    }

    private fun completeSelection(item: Challenge, page: Directory) {
        model.open(page.folder?.id, page.bin)
        item.selected?.invoke()
    }

    fun finish(item: Challenge, removed: Boolean) {
        if (item !== request || unseen.show(item, !removed)) return
        val id = item.folder.id
        val page = model.directory
        grants = if (removed || item.action == GateAction.Create) grants - id else grants + id
        request = null
        when (item.action) {
            GateAction.Open -> openAfterUnlock(item, page, removed)
            else -> model.open(page.folder?.id, page.bin)
        }
    }

    private fun openAfterUnlock(item: Challenge, page: Directory, removed: Boolean) {
        when {
            item.selected != null -> completeSelection(item, page)
            page.bin -> model.open(null, bin = true)
            removed -> model.open(page.folder?.id, page.bin)
            item.sheet == null -> model.open(item.folder.id)
            else -> model.show(item.sheet)
        }
    }
}

internal fun hiddenFolders(folders: List<Folder>, closed: Set<Long>): Set<Long> {
    val children = folders.groupBy { it.parentId }
    val hidden = mutableSetOf<Long>()
    val queue = closed.toMutableList()
    var i = 0
    while (i < queue.size) {
        children[queue[i++]].orEmpty().forEach { if (hidden.add(it.id)) queue.add(it.id) }
    }
    return hidden
}
