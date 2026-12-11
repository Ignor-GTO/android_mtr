package dev.netmtr.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.netmtr.app.MainViewModel
import dev.netmtr.app.history.HistoryEntry
import dev.netmtr.app.probe.tr

/** Список прошлых проверок. Нажатие открывает отчёт. */
@Composable
fun HistoryList(entries: List<HistoryEntry>, onOpen: (String) -> Unit, onClear: () -> Unit) {
    HeroPanel(
        eyebrow = tr("История", "History"),
        title = tr("Прошлые проверки", "Past checks"),
        detail = tr(
            tr("Хранятся только на этом телефоне, последние 50. Удобно сравнить «до» и «после».", "Stored only on this phone, the last 50. Handy for comparing «before» and «after»."),
            "Stored on this phone only, the last 50. Handy to compare before and after.",
        ),
    )
    if (entries.isEmpty()) {
        Text(tr("Пока пусто. Запустите любую проверку.", "Nothing yet. Run any check."))
        return
    }
    entries.forEach { entry ->
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(entry.id) },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${entry.title} · ${entry.host}", style = MaterialTheme.typography.titleSmall)
                Text(
                    entry.startedAt + if (entry.stopped) tr(" · остановлена", " · stopped") else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.verdict.isNotBlank()) {
                    Text(
                        entry.verdict,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
        Text(tr("Очистить историю", "Clear history"))
    }
}

/** Текст сохранённого отчёта моноширинным шрифтом: так таблицы MTR не разъезжаются. */
@Composable
fun HistoryReport(viewModel: MainViewModel, id: String) {
    var text by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { text = viewModel.historyText(id) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                text ?: tr("Отчёт не найден.", "Report not found."),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 14.sp,
            )
        }
    }
}
