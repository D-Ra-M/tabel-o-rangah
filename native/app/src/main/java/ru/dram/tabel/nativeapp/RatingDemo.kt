package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.dram.tabel.nativeapp.ranking.MAX_COUNT
import ru.dram.tabel.nativeapp.ranking.Mark
import ru.dram.tabel.nativeapp.ranking.Standing
import ru.dram.tabel.nativeapp.ranking.calculate
import ru.dram.tabel.nativeapp.ranking.rank

private val samples = listOf(
    listOf(Mark.Five, Mark.Four),
    listOf(Mark.Five),
    listOf(Mark.Four),
).map { marks -> calculate("•", Mark.entries.map { mark -> marks.count { it == mark } }) }
private val names = listOf(R.string.you, R.string.anna, R.string.samir, R.string.vera)
private val keys = listOf(
    listOf(Mark.Five, Mark.Four, Mark.Three, Mark.Two),
    listOf(Mark.One, Mark.Late, Mark.Absent),
)

@Composable
fun RatingDemo(close: () -> Unit) {
    BackHandler(onBack = close)
    var counts by rememberSaveable { mutableStateOf(IntArray(Mark.entries.size)) }
    val player = calculate(stringResource(R.string.you), counts.asList())
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.demo), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = close) { Text(stringResource(R.string.close)) }
        }
        Board(rank(listOf(player) + samples))
        Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.summary, player.count, player.score), Modifier.weight(1f))
            TextButton(onClick = { counts = IntArray(counts.size) }, enabled = counts.any { it > 0 }) {
                Text(stringResource(R.string.reset))
            }
        }
        MarkButtons(counts) { index -> counts = counts.copyOf().also { it[index]++ } }
        Text(
            stringResource(R.string.demo_help),
            Modifier.widthIn(max = 440.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Board(standings: List<Standing>) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(8.dp)) {
            for (row in standings) {
                val player = row.index == 0
                Surface(
                    color = if (player) colors.primaryContainer else colors.surface,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.place, row.place), color = colors.primary)
                        Text(stringResource(names[row.index]), Modifier.weight(1f))
                        Text(row.result.score.toString(), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkButtons(counts: IntArray, add: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    for (group in keys) {
        Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (mark in group) {
                val index = mark.ordinal
                val count = counts[index]
                val label = when (mark) {
                    Mark.Late -> stringResource(R.string.late)
                    Mark.Absent -> stringResource(R.string.absent)
                    Mark.Five -> "5"
                    Mark.Four -> "4"
                    Mark.Three -> "3"
                    Mark.Two -> "2"
                    Mark.One -> "1"
                }
                val action = stringResource(R.string.add_mark, label, count)
                Surface(
                    onClick = { add(index) },
                    enabled = count < MAX_COUNT,
                    modifier = Modifier.weight(1f).semantics { contentDescription = action },
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = if (mark.isGrade) colors.primary else colors.error)
                        Text(count.toString(), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
