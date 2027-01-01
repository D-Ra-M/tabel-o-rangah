package ru.dram.tabel.nativeapp

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.withResumed
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.MAX_LENGTH
import ru.dram.tabel.nativeapp.security.Update
import ru.dram.tabel.nativeapp.security.Verdict
import ru.dram.tabel.nativeapp.security.authenticate
import ru.dram.tabel.nativeapp.security.hasBiometry
import ru.dram.tabel.nativeapp.security.hasClassTwoOrBetter
import ru.dram.tabel.nativeapp.security.systemLogin
import ru.dram.tabel.nativeapp.storage.TabelDatabase

internal class Credentials(val item: Challenge) {
    var action by mutableStateOf(item.action)
    var changing by mutableStateOf(false)
    val setup get() = action == GateAction.Create || changing
    val opening get() = action == GateAction.Resume || action == GateAction.Open
    val full get() = item.folder.id == 0L && opening
    val title get() = if (changing) "Сохранить" else action.title
    val update get() = when (action) {
        GateAction.Bio -> when {
            bio && face -> Update.Both
            bio -> Update.Strong
            face -> Update.Face
            else -> Update.Off
        }
        GateAction.Change -> Update.Password
        else -> Update.None
    }
    var lock by mutableStateOf<LockState?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    val code get() = item.savedCode
    var input by mutableStateOf("")
    var repeat by mutableStateOf("")
    var kind by mutableStateOf(Kind.Password)
    var face by mutableStateOf(false)
    var prompting by mutableStateOf(false)
    val pinSize get() = lock?.digits?.takeIf { it > 0 } ?: kind.digits
    val showBack get() = code.isEmpty() && (!opening || recovery)
    val pinEntry get() = !recovery && kind.digits > 0
    val autoPin get() = full && !recovery && (lock?.digits ?: 0) > 0
    var bio by mutableStateOf(false)
    var recovery by mutableStateOf(false)
    val valid get() = lock != null && !busy && when {
        recovery -> input.isNotBlank()
        setup -> kind.valid(input) && repeat == input
        else -> kind.valid(input)
    }

    fun prompt(activity: FragmentActivity, state: LockState, done: (LockState) -> Unit) {
        if (prompting) return
        prompting = true
        val result: (Boolean) -> Unit = {
            if (it && !busy && !recovery) done(state) else prompting = false
        }
        if (state.face) activity.systemLogin(result) else state.alias?.let { activity.authenticate(it, result) }
    }

    fun back(cancel: (Boolean) -> Unit) {
        if (busy) return
        if (recovery) {
            recovery = false
            reset(kind)
        } else if (changing) {
            changing = false
            reset(checkNotNull(lock).kind)
        } else if (action == GateAction.Bio) {
            action = GateAction.Manage
            bio = lock?.alias != null
            face = lock?.face == true
            reset(kind)
        } else if (item.action == GateAction.Manage && action != GateAction.Manage) {
            changing = false
            recovery = false
            reset(checkNotNull(lock).kind)
            action = GateAction.Manage
        } else {
            cancel(true)
        }
    }

    fun dismiss(cancel: (Boolean) -> Unit, done: (LockState) -> Unit) {
        if (busy) return
        if (code.isEmpty()) cancel(false) else lock?.let(done)
    }

    fun selectMethod(next: Kind) {
        if (!busy && next != kind) reset(next)
    }

    fun reset(next: Kind) {
        kind = next
        input = ""
        repeat = ""
        error = ""
    }

    suspend fun initialize(protection: FolderProtection, done: (LockState) -> Unit) {
        runCatching { protection.state() }.onSuccess {
            lock = it
            kind = it.kind
            bio = it.alias != null
            face = it.face
            if (setup && it.enabled && code.isEmpty()) done(it)
            if (item.action == GateAction.Resume && !it.enabled) done(it)
        }.onFailure { error = "Не удалось проверить защиту" }
    }

    private suspend fun accepted(protection: FolderProtection, done: (LockState) -> Unit) {
        if (action == GateAction.Change && !recovery) {
            changing = true
            reset(if (kind.digits > 0) Kind.Pin else kind)
        } else {
            done(protection.state())
        }
    }

    suspend fun submit(protection: FolderProtection, done: (LockState) -> Unit) {
        if (!valid) return
        busy = true
        error = ""
        runCatching {
            if (changing) {
                protection.replace(input, kind)
                done(protection.state())
            } else if (setup) {
                val generated = protection.enable(input, bio, kind, face)
                lock = LockState(true, kind = kind)
                item.savedCode = generated
                lock = protection.state()
            } else {
                val remove = recovery || action == GateAction.Remove
                when (protection.verify(input, remove, recovery, update)) {
                    Verdict.Granted -> accepted(protection, done)
                    Verdict.Delayed -> error = "Повторите через 30 секунд"
                    Verdict.Denied -> {
                        input = ""
                        error = if (pinEntry) {
                            "Неверный PIN-код"
                        } else {
                            "Неверный пароль, PIN или ключ"
                        }
                    }
                }
            }
        }.onFailure { error = "Не удалось изменить доступ" }
        if (autoPin) input = ""
        busy = false
    }
}

@Composable
internal fun LockSheet(
    activity: FragmentActivity,
    item: Challenge,
    cancel: (Boolean) -> Unit,
    done: (LockState) -> Unit
) {
    val protection = remember(item) { FolderProtection(TabelDatabase.get(activity), item.folder.id) }
    val form = remember(item) { Credentials(item) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(item) {
        form.initialize(protection, done)
        val state = form.lock
        if (form.opening && state?.biometric == true && !item.prompted) {
            activity.lifecycle.withResumed {
                item.prompted = true
                form.prompt(activity, state, done)
            }
        }
    }
    val submit: () -> Unit = { scope.launch { form.submit(protection, done) } }
    when {
        form.action == GateAction.Manage -> PasswordMenu(activity, form, cancel)
        form.full && !form.recovery -> Login(activity, form, cancel, done, submit)
        else -> CredentialPanel(activity, form, cancel, done, submit)
    }
}

@Composable
private fun CredentialPanel(
    activity: FragmentActivity,
    form: Credentials,
    cancel: (Boolean) -> Unit,
    done: (LockState) -> Unit,
    submit: () -> Unit
) {
    val item = form.item
    key(item) {
        SheetPanel(
            back = if (form.showBack) {
                { form.back(cancel) }
            } else {
                null
            },
            canHide = { !form.busy },
            onDismissRequest = { if (form.full) form.back(cancel) else form.dismiss(cancel, done) },
            title = {
                val recovery = form.recovery || form.code.isNotEmpty()
                Text(if (recovery) "Код восстановления" else item.folder.name, maxLines = 2)
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (form.code.isNotEmpty()) {
                        RecoveryCode(form.code)
                    } else if (form.lock != null) Fields(activity, form, done)
                    if (form.error.isNotEmpty()) Text(form.error, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = if (form.code.isNotEmpty()) {
                null
            } else {
                {
                    FormButton({
                        if (form.full) form.back(cancel) else cancel(false)
                    }, !form.busy, R.drawable.ic_close) { Text("Отмена") }
                }
            },
            confirmButton = {
                if (form.code.isNotEmpty()) {
                    FormButton({ form.lock?.let(done) }, form.lock != null && !form.busy) { Text("Код сохранён") }
                } else {
                    FormButton(submit, form.valid) {
                        if (form.busy) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(if (form.recovery) "Снять пароль" else form.title)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun RecoveryCode(code: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    InfoCard("Сохраните код отдельно. Он позволит снять блокировку.")
    Text(code, color = MaterialTheme.colorScheme.primary)
    MenuLine(R.drawable.ic_copy, if (copied) "Скопировано" else "Копировать") {
        val clip = ClipData.newPlainText("Код восстановления", code)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        copied = true
    }
}

@Composable
internal fun Fields(activity: FragmentActivity, form: Credentials, done: (LockState) -> Unit) {
    val supported = remember { activity.hasBiometry() || activity.hasClassTwoOrBetter() }
    if (form.setup) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(Kind.Password, Kind.Pin, Kind.Pattern).forEach { method ->
                FilterChip(
                    selected = form.kind == method,
                    onClick = { form.selectMethod(method) },
                    label = { Text(method.title, style = MaterialTheme.typography.labelMedium) },
                    enabled = !form.busy
                )
            }
        }
        if (form.kind == Kind.Password) InfoCard("Минимум 6 символов")
    }
    if (!form.recovery && form.item.action == GateAction.Manage) {
        InfoCard(if (form.changing) "Новый способ входа" else "Подтвердите текущий способ входа")
    }
    key(form.kind, form.recovery) {
        when {
            form.recovery -> EntryFields(form)
            form.kind == Kind.Pattern -> PatternPad(form)
            else -> EntryFields(form)
        }
    }
    AccessOptions(activity, form, done, supported)
}

@Composable
internal fun AccessOptions(
    activity: FragmentActivity,
    form: Credentials,
    done: (LockState) -> Unit,
    supported: Boolean
) {
    if (form.setup) {
        if (supported && !form.changing) {
            BioSwitch(form, supported)
        }
        return
    }
    val state = checkNotNull(form.lock)
    val enabled = form.opening && state.biometric
    fun login() = form.prompt(activity, state, done)
    if (form.recovery) return
    Row {
        TextButton({
            form.recovery = true
            form.reset(form.kind)
        }, Modifier.weight(1f), enabled = !form.busy) {
            val label = if (form.full) "Не могу войти" else "Забыли пароль?"
            Text(label, textAlign = TextAlign.Center)
        }
        if (enabled) {
            TextButton({ login() }, Modifier.weight(1f), enabled = !form.busy) {
                Glyph(R.drawable.ic_fingerprint, label = "Биометрия")
                Text("Войти по биометрии", textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun EntryFields(form: Credentials) {
    val numeric = form.pinEntry
    fun accepts(value: String) = if (numeric) {
        value.length <= form.kind.digits && value.all { it in '0'..'9' }
    } else {
        value.length <= MAX_LENGTH
    }
    FormField(
        form.input,
        { if (accepts(it)) form.input = it },
        placeholder = {
            val label = if (numeric && form.setup) "PIN от 4 до 6 цифр" else form.kind.label
            Text(if (form.recovery) "Код восстановления" else label)
        },
        focus = form.opening || form.recovery,
        password = true,
        numeric = numeric
    )
    if (form.setup) {
        FormField(
            form.repeat,
            { if (accepts(it)) form.repeat = it },
            placeholder = { Text(if (numeric) "Повторите PIN" else "Повторите пароль") },
            password = true,
            numeric = numeric
        )
    }
}
