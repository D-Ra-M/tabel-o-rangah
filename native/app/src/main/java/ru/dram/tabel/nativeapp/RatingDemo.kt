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

private val keys = listOf(
    listOf(Mark.Five, Mark.Four, Mark.Three, Mark.Two),
    listOf(Mark.One, Mark.Late, Mark.Absent),
)

@Composable
fun RatingDemo(model: RatingModel, close: () -> Unit) {
    BackHandler(onBack = close)
    val counts = model.counts.values()
    val player = calculate(stringResource(R.string.you), counts)
    val names = listOf(stringResource(R.string.you)) + model.peers.map { it.first }
    val others = model.peers.map { (name, grades) -> calculate(name, grades.values()) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.demo), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = close) { Text(stringResource(R.string.close)) }
        }
        SaveIndicator(model)
        if (model.peers.isEmpty()) return@Column
        Board(rank(listOf(player) + others), names)
        Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.summary, player.count, player.score), Modifier.weight(1f))
            TextButton(onClick = model::reset, enabled = counts.any { it > 0 }) {
                Text(stringResource(R.string.reset))
            }
        }
        MarkButtons(counts, model::add)
        Text(
            stringResource(R.string.demo_help),
            Modifier.widthIn(max = 440.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SaveIndicator(model: RatingModel) {
    val status = when (model.status) {
        SaveStatus.Saved -> R.string.saved
        SaveStatus.Loading -> R.string.loading
        SaveStatus.Saving -> R.string.saving
        SaveStatus.Failed -> R.string.save_error
    }
    if (model.status == SaveStatus.Failed) {
        TextButton(onClick = model::retry) { Text(stringResource(status), color = MaterialTheme.colorScheme.error) }
    } else {
        Text(
            stringResource(status),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun Board(standings: List<Standing>, names: List<String>) {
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
                        Text(names[row.index], Modifier.weight(1f))
                        Text(row.result.score.toString(), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkButtons(counts: List<Int>, add: (Mark) -> Unit) {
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
                    onClick = { add(mark) },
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
