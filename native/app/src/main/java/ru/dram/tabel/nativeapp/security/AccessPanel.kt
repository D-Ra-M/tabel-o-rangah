package ru.dram.tabel.nativeapp.security

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.fragment.app.FragmentActivity
import ru.dram.tabel.nativeapp.Action
import ru.dram.tabel.nativeapp.Heading
import ru.dram.tabel.nativeapp.Panel
import ru.dram.tabel.nativeapp.Screen

@Composable
internal fun AccessPanel(model: AccessModel, activity: FragmentActivity) {
    Screen {
        Panel {
            when (model.page) {
                Page.Code -> {
                    Text("Код восстановления", style = MaterialTheme.typography.titleLarge)
                    Text("Запишите код отдельно. Он позволит снять пароль на этом устройстве.")
                    Text(model.code, color = MaterialTheme.colorScheme.primary)
                    Action(model::home, Icons.Default.Check) { Text("Код сохранён") }
                }
                Page.Error -> {
                    Text("Не удалось открыть хранилище", style = MaterialTheme.typography.titleLarge)
                    Text("Проверьте свободное место и разблокируйте устройство. Не удаляйте данные приложения.")
                    Action(model::initialize, Icons.Default.Refresh, enabled = !model.busy) { Text("Повторить") }
                }
                else -> key(model.page) { PasswordForm(model, activity) }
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
    Heading(title)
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
    Action(
        icon = Icons.Default.Lock,
        enabled = !model.busy && valid,
        onClick = {
            if (setup) model.enable(password, bio) else model.submit(password)
            password = ""
            repeat = ""
        },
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
    Action(model::home, Icons.Default.Close, secondary = true, enabled = !model.busy) { Text("Отмена") }
}

@Composable
internal fun SecretField(title: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= MAX_LENGTH) change(it) },
        label = { Text(title) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

internal fun validPassword(password: String, repeat: String, setup: Boolean) =
    password.isNotBlank() && (!setup || (password == repeat && password.length >= MIN_LENGTH))
