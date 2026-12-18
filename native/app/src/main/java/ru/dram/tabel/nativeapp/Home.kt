package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.dram.tabel.nativeapp.security.AccessModel

private const val COMPACT_HEIGHT_DP = 700

@Composable
internal fun Home(state: ThemeState, choose: (Appearance) -> Unit, access: AccessModel) {
    val compact = LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.title), style = type.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.version), color = colors.primary, style = type.labelLarge)
        }
        Column(
            Modifier.widthIn(max = 340.dp).padding(vertical = if (compact) 6.dp else 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.app_mark),
                contentDescription = null,
                modifier = Modifier.size(if (compact) 56.dp else 112.dp)
                    .background(colors.primaryContainer, RoundedCornerShape(28.dp)),
            )
            Text(
                stringResource(R.string.empty),
                Modifier.padding(top = 20.dp, bottom = 8.dp),
                fontWeight = FontWeight.Bold,
                style = type.titleLarge,
            )
            Button(onClick = access::open, enabled = !access.busy) {
                Text(stringResource(if (access.busy) R.string.loading else R.string.try_rating))
            }
            TextButton(onClick = access::manage, enabled = !access.busy) {
                Text(if (access.lock.enabled) "Снять пароль папки" else "Защитить папку")
            }
        }
        ThemePicker(state, choose)
    }
}

@Composable
private fun ThemePicker(state: ThemeState, choose: (Appearance) -> Unit) {
    Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(12.dp).selectableGroup()) {
            Text(
                stringResource(R.string.appearance),
                Modifier.padding(12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            Appearance.entries.forEach { option ->
                val selected = state.appearance == option
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected, role = Role.RadioButton) { choose(option) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected, onClick = null, modifier = Modifier.size(24.dp))
                    Text(stringResource(option.label()), Modifier.padding(start = 16.dp))
                }
            }
            if (state.failed) Text(stringResource(R.string.failure), color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun Appearance.label() = when (this) {
    Appearance.System -> R.string.system
    Appearance.Light -> R.string.light
    Appearance.Dark -> R.string.dark
}
