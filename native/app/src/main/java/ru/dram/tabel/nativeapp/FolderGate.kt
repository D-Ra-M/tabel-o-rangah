package ru.dram.tabel.nativeapp

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.SecretField
import ru.dram.tabel.nativeapp.security.Verdict
import ru.dram.tabel.nativeapp.security.authenticate
import ru.dram.tabel.nativeapp.security.hasBiometry
import ru.dram.tabel.nativeapp.security.validPassword
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.TabelDatabase

internal enum class GateAction(val title: String) {
    Create("Установить пароль"), Remove("Снять пароль"), Open("Открыть папку"), Resume("Продолжить")
}

internal class Challenge(val folder: Folder, val action: GateAction)

internal class FolderGate(private val model: CatalogModel) {
    var grants by mutableStateOf(emptySet<Long>())
        private set
    var request by mutableStateOf<Challenge?>(null)
    private var remaining = emptyList<Folder>()

    fun background() {
        val known = model.directory.locks
        remaining = known.filter { it.id in grants }
        request = remaining.firstOrNull()?.let { Challenge(it, GateAction.Resume) }
    }

    fun cancel() {
        if (request?.action == GateAction.Resume) {
            if (model.busy || model.directory.editor?.busy == true || model.directory.editor?.failed == true) return
            grants = emptySet()
            model.reset()
        }
        request = null
    }

    fun finish(item: Challenge, removed: Boolean) {
        if (item !== request) return
        val id = item.folder.id
        val page = model.directory
        grants = if (removed || item.action == GateAction.Create) grants - id else grants + id
        request = null
        when (item.action) {
            GateAction.Resume -> {
                remaining = remaining.drop(1)
                request = remaining.firstOrNull()?.let { Challenge(it, GateAction.Resume) }
                if (removed && request == null) model.open(page.folder?.id, page.bin)
            }
            GateAction.Open -> model.open(id)
            else -> model.open(page.folder?.id, page.bin)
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

@Composable
internal fun FolderPrompt(activity: FragmentActivity, gate: FolderGate, item: Challenge) {
    val protection = remember(item) { FolderProtection(TabelDatabase.get(activity), item.folder.id) }
    var busy by remember(item) { mutableStateOf(false) }
    var code by remember(item) { mutableStateOf("") }
    var error by remember(item) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Dialog(
        onDismissRequest = { if (!busy && code.isEmpty()) gate.cancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)
    ) {
        Surface {
            Screen {
                Heading(item.folder.name)
                if (code.isNotEmpty()) {
                    Text("Сохраните код восстановления отдельно")
                    Text(code)
                    Action({ gate.finish(item, false) }, Icons.Default.Lock) { Text("Код сохранён") }
                } else if (busy) {
                    Text("Проверка…")
                } else {
                    key(item) {
                        GateFields(activity, item, protection, gate) { password, bio, recovery ->
                            busy = true
                            scope.launch {
                                runCatching {
                                    if (item.action == GateAction.Create) {
                                        code = protection.enable(password, bio)
                                    } else {
                                        val remove = recovery || item.action == GateAction.Remove
                                        when (protection.verify(password, remove, recovery)) {
                                            Verdict.Granted -> gate.finish(item, remove)
                                            Verdict.Delayed -> error = "Повторите через 30 секунд"
                                            Verdict.Denied -> error = "Проверьте пароль или код"
                                        }
                                    }
                                }.onFailure { error = "Не удалось изменить доступ" }
                                busy = false
                            }
                        }
                    }
                    if (error.isNotEmpty()) {
                        Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                    }
                    FormButton(gate::cancel, icon = R.drawable.ic_close) { Text("Отмена") }
                }
            }
        }
    }
}

@Composable
private fun GateFields(
    activity: FragmentActivity,
    item: Challenge,
    protection: FolderProtection,
    gate: FolderGate,
    submit: (String, Boolean, Boolean) -> Unit
) {
    val setup = item.action == GateAction.Create
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf(false) }
    var alias by remember { mutableStateOf<String?>(null) }
    val supported = remember { activity.hasBiometry() }
    LaunchedEffect(item) { alias = runCatching { protection.state().alias }.getOrNull() }
    SecretField(if (recovery) "Код восстановления" else "Пароль", password) { password = it }
    if (setup) {
        Text("Минимум 6 символов")
        SecretField("Повторите пароль", repeat) { repeat = it }
        if (supported) {
            InlineAction(icon = R.drawable.ic_lock, onClick = { bio = !bio }) {
                Text(if (bio) "Биометрия включена" else "Включить биометрию")
            }
        }
    } else {
        InlineAction(icon = R.drawable.ic_restore, onClick = {
            recovery = !recovery
            password = ""
        }) {
            Text(if (recovery) "Вернуться к паролю" else "Забыли пароль?")
        }
    }
    Action(
        { submit(password, bio, recovery) },
        Icons.Default.Lock,
        enabled = validPassword(password, repeat, setup)
    ) { Text(if (recovery) "Снять пароль по коду" else item.action.title) }
    if (supported && item.action != GateAction.Remove && !recovery) {
        alias?.let { key ->
            InlineAction(icon = R.drawable.ic_unlock, onClick = {
                activity.authenticate(key) { if (it) gate.finish(item, false) }
            }) {
                Text("Войти по биометрии")
            }
        }
    }
}
