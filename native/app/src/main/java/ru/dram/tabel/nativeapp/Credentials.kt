package ru.dram.tabel.nativeapp

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.MAX_LENGTH
import ru.dram.tabel.nativeapp.security.Update
import ru.dram.tabel.nativeapp.security.Verdict
import ru.dram.tabel.nativeapp.security.authenticate
import ru.dram.tabel.nativeapp.security.hasBiometry
import ru.dram.tabel.nativeapp.security.uptime
import ru.dram.tabel.nativeapp.storage.TabelDatabase

private const val SECOND = 1000L
private const val MINUTE = 60L

internal fun waitText(pause: Long): String {
    val seconds = (pause + SECOND - 1) / SECOND
    val wait = if (seconds < MINUTE) "$seconds сек." else "${(seconds + MINUTE - 1) / MINUTE} мин."
    return "Повторите через $wait"
}

internal class Credentials(val item: Challenge) {
    var action by mutableStateOf(item.action)
    var changing by mutableStateOf(false)
    val setup get() = action == GateAction.Create || changing
    val opening get() = action == GateAction.Resume || action == GateAction.Open
    val full get() = item.folder.id == 0L && opening
    val title get() = if (changing) "Сохранить" else action.title
    val update get() = when (action) {
        GateAction.Bio -> if (bio) Update.Strong else Update.Off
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
    var prompting by mutableStateOf(false)
    val pinSize get() = lock?.digits?.takeIf { it > 0 } ?: kind.digits
    val showBack get() = code.isEmpty() && (!opening || recovery)
    val pinEntry get() = !recovery && kind.digits > 0
    val auto get() = full && !recovery && lock?.let { it.kind == Kind.Pattern || it.digits > 0 } == true
    val wrong get() = "Неверно введён " + when {
        recovery -> "код восстановления"
        pinEntry -> "PIN-код"
        kind == Kind.Pattern -> "ключ"
        else -> "пароль"
    }
    var bio by mutableStateOf(false)
    var recovery by mutableStateOf(false)
    val valid get() = lock != null && !busy && when {
        recovery -> input.isNotBlank()
        setup -> kind.valid(input) && repeat == input
        else -> kind.valid(input)
    }

    fun prompt(activity: FragmentActivity, state: LockState, done: (LockState) -> Unit) {
        val alias = state.alias
        if (prompting || alias == null) return
        prompting = true
        val started = activity.authenticate(alias) {
            if (it && !busy && !recovery) done(state) else prompting = false
        }
        if (!started) {
            prompting = false
            error = "Биометрия на телефоне изменилась. Войдите другим способом, " +
                "затем выключите и включите её в меню пароля."
        }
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
        when {
            code.isNotEmpty() -> lock?.let(done)
            full -> back(cancel)
            else -> cancel(false)
        }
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
            if (setup) {
                val generated = if (changing) protection.replace(input, kind) else protection.enable(input, bio, kind)
                lock = LockState(true, kind = kind)
                item.savedCode = generated
                lock = protection.state()
            } else {
                val remove = recovery || action == GateAction.Remove
                when (protection.verify(input, remove, recovery, update)) {
                    Verdict.Granted -> accepted(protection, done)
                    Verdict.Delayed -> error = waitText(protection.pause)
                    Verdict.Denied -> {
                        input = ""
                        error = wrong
                    }
                }
            }
        }.onFailure { error = "Не удалось изменить доступ" }
        if (auto) input = ""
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
    val protection = remember(item) { FolderProtection(TabelDatabase.get(activity), item.folder.id, activity.uptime()) }
    val form = remember(item) { Credentials(item) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(item) {
        form.initialize(protection, done)
        val state = form.lock
        if (form.opening && state?.alias != null && !item.prompted) {
            activity.lifecycle.withResumed {
                item.prompted = true
                form.prompt(activity, state, done)
            }
        }
    }
    val submit: () -> Unit = {
        // Turning the screen off must not lose a recovery code of a lock that is already being written.
        scope.launch { withContext(NonCancellable) { form.submit(protection, done) } }
    }
    // A sheet that grows on the last frame of its opening stays below the screen edge, so open it loaded.
    if (!form.full && form.lock == null && form.error.isEmpty()) return
    when {
        form.action == GateAction.Manage -> PasswordMenu(activity, form, cancel)
        form.full && !form.recovery && form.code.isEmpty() -> Login(activity, form, cancel, done, submit)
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
            onDismissRequest = { form.dismiss(cancel, done) },
            title = {
                val recovery = form.recovery || form.code.isNotEmpty()
                Text(if (recovery) "Код восстановления" else item.folder.name, maxLines = 2)
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (form.code.isEmpty() && form.lock != null) {
                        Fields(activity, form, done, submit)
                    } else {
                        if (form.code.isNotEmpty()) RecoveryCode(form.code)
                        if (form.error.isNotEmpty()) FormError(form.error)
                    }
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
private fun Fields(
    activity: FragmentActivity,
    form: Credentials,
    done: (LockState) -> Unit,
    submit: () -> Unit
) {
    val supported = remember { activity.hasBiometry() }
    if (form.setup) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Kind.Password, Kind.Pin, Kind.Pattern).forEach {
                FilterChip(form.kind == it, { form.reset(it) }, {
                    Text(it.title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }, enabled = !form.busy)
            }
        }
        if (form.kind == Kind.Password) InfoCard("Минимум 6 символов")
    }
    if (!form.recovery && form.item.action == GateAction.Manage) {
        InfoCard(if (form.changing) "Новый способ входа" else "Подтвердите текущий способ входа")
    }
    Entry(form, submit)
    if (form.error.isNotEmpty()) FormError(form.error)
    AccessOptions(activity, form, done, supported)
}

@Composable
internal fun Entry(form: Credentials, submit: () -> Unit) {
    key(form.kind, form.recovery) {
        if (form.kind == Kind.Pattern && !form.recovery) PatternPad(form, submit) else EntryFields(form)
    }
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
    val enabled = form.opening && state.alias != null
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
