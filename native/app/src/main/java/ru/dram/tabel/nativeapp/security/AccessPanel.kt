package ru.dram.tabel.nativeapp.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity

@Composable
internal fun AccessPanel(model: AccessModel, activity: FragmentActivity) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (model.page) {
                    Page.Code -> {
                        Text("Код восстановления", style = MaterialTheme.typography.titleLarge)
                        Text("Запишите код отдельно. Он позволит снять пароль на этом устройстве.")
                        Text(model.code, color = MaterialTheme.colorScheme.primary)
                        Button(onClick = model::home) { Text("Код сохранён") }
                    }
                    Page.Error -> {
                        Text("Не удалось открыть хранилище", style = MaterialTheme.typography.titleLarge)
                        Text("Проверьте свободное место и разблокируйте устройство. Не удаляйте данные приложения.")
                        Button(onClick = model::initialize, enabled = !model.busy) { Text("Повторить") }
                    }
                    else -> key(model.page) { PasswordForm(model, activity) }
                }
            }
        }
    }
}

@Composable
private fun PasswordForm(model: AccessModel, activity: FragmentActivity) {
    val setup = model.page == Page.Setup
    val recovery = model.page == Page.Recovery
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf(false) }
    val title = when (model.page) {
        Page.Setup -> "Защита папки"
        Page.Unlock -> "Учебная папка"
        else -> "Снять пароль"
    }
    Text(title, style = MaterialTheme.typography.titleLarge)
    if (setup) {
        Text("Пароль ограничит доступ к учебной таблице. Используйте минимум 6 символов.")
    }
    SecretField(if (recovery) "Код восстановления" else "Пароль", password) { password = it }
    if (setup) {
        SecretField("Повторите пароль", repeat) { repeat = it }
        if (remember { activity.hasBiometry() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = bio, onCheckedChange = { bio = it })
                Text("Вход по биометрии")
            }
        }
    }
    if (model.message.isNotEmpty()) Text(model.message, color = MaterialTheme.colorScheme.error)
    val valid = validPassword(password, repeat, setup)
    Button(
        enabled = !model.busy && valid,
        onClick = {
            if (setup) model.enable(password, bio) else model.submit(password)
            password = ""
            repeat = ""
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (setup) "Установить пароль" else if (model.page == Page.Unlock) "Открыть" else "Снять пароль")
    }
    MoreActions(model, activity)
}

@Composable
private fun MoreActions(model: AccessModel, activity: FragmentActivity) {
    val alias = model.lock.alias
    if (alias != null && model.page == Page.Unlock && remember { activity.hasBiometry() }) {
        TextButton(onClick = { activity.authenticate(alias, model.biometricResult()) }, enabled = !model.busy) {
            Text("Войти по биометрии")
        }
    }
    if (model.page == Page.Unlock || model.page == Page.Remove) {
        TextButton(onClick = model::recover, enabled = !model.busy) { Text("Забыли пароль?") }
    }
    TextButton(onClick = model::home, enabled = !model.busy) { Text("Отмена") }
}

@Composable
private fun SecretField(title: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= MAX_LENGTH) change(it) },
        label = { Text(title) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun validPassword(password: String, repeat: String, setup: Boolean) =
    password.isNotBlank() && (!setup || (password == repeat && password.length >= MIN_LENGTH))
