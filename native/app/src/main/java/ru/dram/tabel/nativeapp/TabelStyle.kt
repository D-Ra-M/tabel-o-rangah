package ru.dram.tabel.nativeapp

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal object TabelStyle {
    val scoreShape = RoundedCornerShape(5.dp)
    val badgeShape = RoundedCornerShape(9.dp)
    val topPanelShape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
    val buttonShape = CircleShape
    val actionHeight = 55.dp
    val icon = 24.dp
    val buttonIcon = 20.dp
    val iconGap = 12.dp
    val buttonGap = 6.dp
}

@Composable
internal fun PrimaryAction(label: String, icon: Int, enabled: Boolean, click: () -> Unit) {
    val presses = remember { MutableInteractionSource() }
    Button(
        onClick = click,
        modifier = Modifier.heightIn(min = TabelStyle.actionHeight).pressFeedback(presses),
        interactionSource = presses,
        shape = TabelStyle.buttonShape,
        enabled = enabled
    ) {
        Glyph(icon, Modifier.padding(end = TabelStyle.buttonGap).size(TabelStyle.buttonIcon))
        Text(label)
    }
}
