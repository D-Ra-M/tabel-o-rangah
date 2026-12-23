@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.hasBiometry
import ru.dram.tabel.nativeapp.security.hasClassTwoOrBetter

@Composable
internal fun PasswordMenu(activity: FragmentActivity, form: Credentials, cancel: (Boolean) -> Unit) {
    SheetPanel(
        onDismissRequest = { cancel(false) },
        back = { form.back(cancel) },
        title = { Text("Пароль") },
        confirmButton = {},
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (form.lock != null) {
                    MenuLine(R.drawable.ic_edit, "Изменить пароль") { form.action = GateAction.Change }
                    MenuLine(R.drawable.ic_lock, "Снять пароль") { form.action = GateAction.Remove }
                    BioSwitch(form, activity.hasClassTwoOrBetter() || activity.hasBiometry())
                }
                if (form.error.isNotEmpty()) Text(form.error)
            }
        }
    )
}

@Composable
internal fun Login(
    activity: FragmentActivity,
    form: Credentials,
    cancel: (Boolean) -> Unit,
    done: (LockState) -> Unit,
    submit: () -> Unit
) {
    BackHandler { if (!form.busy) cancel(false) }
    if (form.kind.digits > 0) {
        PinLogin(form, submit) { AccessOptions(activity, form, done, false) }
        return
    }
    Screen {
        Glyph(R.drawable.ic_lock, modifier = Modifier.size(36.dp))
        Heading("Табель о рангах")
        if (form.lock != null) {
            Fields(activity, form, done)
            FormButton(submit, form.valid) {
                if (form.busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text("Войти")
                }
            }
        }
        if (form.error.isNotEmpty()) Text(form.error, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun PinLogin(form: Credentials, submit: () -> Unit, options: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val height = maxHeight
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = height).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Glyph(R.drawable.ic_lock, modifier = Modifier.size(36.dp))
            Heading("Табель о рангах")
            PinPad(form, submit)
            options()
        }
    }
}

@Composable
private fun ColumnScope.PinPad(form: Credentials, submit: () -> Unit) {
    Text("Введите PIN")
    Text(form.error, color = MaterialTheme.colorScheme.error)
    Text(
        "● ".repeat(form.input.length) + "○ ".repeat(form.pinSize - form.input.length),
        modifier = Modifier.clearAndSetSemantics { contentDescription = "Введено цифр: " + form.input.length },
        style = MaterialTheme.typography.headlineSmall
    )
    Spacer(Modifier.weight(1f))
    listOf("123", "456", "789", "×0⌫").forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { digit ->
                FilledTonalButton(
                    onClick = {
                        form.error = ""
                        form.input = when (digit) {
                            '×' -> ""
                            '⌫' -> form.input.dropLast(1)
                            else -> (form.input + digit).take(form.pinSize)
                        }
                        if (form.autoPin && form.input.length == form.pinSize) submit()
                    },
                    enabled = !form.busy,
                    modifier = Modifier.weight(1f).height(60.dp).semantics {
                        if (digit == '×') contentDescription = "Очистить PIN"
                        if (digit == '⌫') contentDescription = "Удалить последнюю цифру"
                    },
                    shape = MaterialTheme.shapes.large
                ) { Text(digit.toString(), style = MaterialTheme.typography.headlineSmall) }
            }
        }
    }
    if (!form.autoPin) {
        FormButton(submit, form.valid) { Text("Подтвердить PIN") }
        InfoCard("После первого входа PIN будет проверяться автоматически.")
    }
}

@Composable
internal fun BioSwitch(form: Credentials, supported: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Glyph(R.drawable.ic_fingerprint)
        Text("Вход по биометрии", Modifier.weight(1f).padding(horizontal = 10.dp))
        Switch(form.bio || form.face, {
            form.bio = false
            form.face = it
            if (!form.setup) form.action = GateAction.Bio
        }, enabled = !form.busy && (supported || form.bio || form.face))
    }
}
