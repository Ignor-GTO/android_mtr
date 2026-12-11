package dev.netmtr.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.netmtr.app.probe.ChannelLevel
import dev.netmtr.app.probe.ChannelLoad
import dev.netmtr.app.probe.HopRow
import dev.netmtr.app.probe.TextFormat
import dev.netmtr.app.probe.Verdict
import dev.netmtr.app.probe.tr
import dev.netmtr.app.ui.theme.Spectr

/** Цвет оценки: зелёный — всё хорошо, жёлтый — есть замечания, красный — проблема. */
fun verdictColor(verdict: Verdict): Color = when (verdict) {
    Verdict.OK -> Spectr.emerald700
    Verdict.WARN -> Spectr.amber700
    Verdict.PROBLEM -> Spectr.rose
}

@Composable
fun VerdictBanner(verdict: Verdict, headline: String?) {
    val color = verdictColor(verdict)
    val title = when (verdict) {
        Verdict.OK -> tr("Канал в порядке", "Connection looks fine")
        Verdict.WARN -> tr("Есть замечания", "Some remarks")
        Verdict.PROBLEM -> tr("Найдена проблема", "Problem found")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Canvas(Modifier.padding(top = 5.dp).size(12.dp)) {
            drawCircle(color, radius = size.minDimension / 2)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            headline?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/**
 * Задержка каждого ответа по порядку: линия с точками, пунктир — средняя.
 * Слева шкала в мс, внизу подпись с числом потерянных пакетов.
 */
@Composable
fun LatencyChart(samples: List<Double>, lost: Int, color: Color = MaterialTheme.colorScheme.primary) {
    if (samples.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val max = (samples.maxOrNull() ?: 1.0).coerceAtLeast(1.0) * 1.15
    val avg = samples.average()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp),
        ) {
            val left = 40.dp.toPx()
            val bottom = size.height - 4.dp.toPx()
            val top = 6.dp.toPx()
            val width = size.width - left
            fun y(value: Double) = (bottom - (value / max) * (bottom - top)).toFloat()
            listOf(0.0, max / 2, max).forEach { mark ->
                drawLine(grid, Offset(left, y(mark)), Offset(size.width, y(mark)), strokeWidth = 1.dp.toPx())
                drawText(
                    measurer,
                    TextFormat.ms(mark).substringBefore('.'),
                    topLeft = Offset(0f, y(mark) - 7.sp.toPx()),
                    style = TextStyle(fontSize = 10.sp, color = label),
                )
            }
            drawLine(
                color.copy(alpha = 0.6f),
                Offset(left, y(avg)),
                Offset(size.width, y(avg)),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )
            val step = if (samples.size > 1) width / (samples.size - 1) else 0f
            val path = Path()
            samples.forEachIndexed { index, value ->
                val point = Offset(left + index * step, y(value))
                if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            if (samples.size <= 60) {
                samples.forEachIndexed { index, value ->
                    drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(left + index * step, y(value)))
                }
            }
        }
        Text(
            tr("мс по порядку ответов · пунктир — средняя ", "ms per reply · dashed — average ") +
                TextFormat.ms(avg) +
                if (lost > 0) tr(" · потеряно $lost", " · lost $lost") else "",
            style = MaterialTheme.typography.labelSmall,
            color = if (lost > 0) Spectr.rose else label,
        )
    }
}

/**
 * Маршрут как диаграмма: на каждый прыжок полоса от лучшего до худшего времени
 * и точка средней задержки. Цвет полосы — по потерям.
 */
@Composable
fun RouteChart(hops: List<HopRow>) {
    val answered = hops.filter { it.avgMs != null }
    if (answered.size < 2) return
    val max = (answered.maxOf { it.worstMs ?: it.avgMs ?: 0.0 }).coerceAtLeast(1.0)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val rowHeight = 18.dp
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(rowHeight * hops.size),
        ) {
            val left = 26.dp.toPx()
            val width = size.width - left
            val row = rowHeight.toPx()
            hops.forEachIndexed { index, hop ->
                val center = row * index + row / 2
                drawText(
                    measurer,
                    hop.hop.toString(),
                    topLeft = Offset(0f, center - 7.sp.toPx()),
                    style = TextStyle(fontSize = 10.sp, color = label),
                )
                drawRoundRect(
                    track,
                    topLeft = Offset(left, center - 3.dp.toPx()),
                    size = Size(width, 6.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                val avg = hop.avgMs ?: return@forEachIndexed
                val color = when {
                    hop.lossPercent >= 10 -> Spectr.rose
                    hop.lossPercent > 0 -> Spectr.amber700
                    else -> Spectr.indigo500
                }
                val best = ((hop.bestMs ?: avg) / max * width).toFloat()
                val worst = ((hop.worstMs ?: avg) / max * width).toFloat()
                drawRoundRect(
                    color.copy(alpha = 0.35f),
                    topLeft = Offset(left + best, center - 3.dp.toPx()),
                    size = Size((worst - best).coerceAtLeast(3.dp.toPx()), 6.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                drawCircle(color, radius = 4.dp.toPx(), center = Offset(left + (avg / max * width).toFloat(), center))
            }
        }
        Text(
            tr("0 … ${TextFormat.ms(max)} мс · полоса — от лучшего до худшего, точка — средняя", "0 … ${TextFormat.ms(max)} ms · bar — best to worst, dot — average"),
            style = MaterialTheme.typography.labelSmall,
            color = label,
        )
    }
}

/**
 * Пинг без нагрузки и во время загрузки и отдачи. Большой рост под нагрузкой —
 * bufferbloat: видео и звонки тормозят, хотя скорость хорошая.
 */
@Composable
fun LoadedLatencyChart(idle: Double?, down: Double?, up: Double?) {
    val values = listOf(
        tr("Без нагрузки", "Idle") to idle,
        tr("При загрузке", "Download") to down,
        tr("При отдаче", "Upload") to up,
    )
    val max = values.mapNotNull { it.second }.maxOrNull()?.coerceAtLeast(1.0) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { (name, value) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, color = Color(0xFF9AA0A6), style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth(0.3f))
                Canvas(
                    Modifier
                        .weight(1f)
                        .height(10.dp),
                ) {
                    drawRoundRect(Color.White.copy(alpha = 0.12f), cornerRadius = CornerRadius(5.dp.toPx()))
                    if (value != null) {
                        val grow = idle?.let { value / it.coerceAtLeast(1.0) } ?: 1.0
                        val color = when {
                            grow >= 4 -> Color(0xFFFF8A80)
                            grow >= 2 -> Color(0xFFF5C518)
                            else -> Color(0xFF3DDC97)
                        }
                        drawRoundRect(
                            color,
                            size = Size((value / max * size.width).toFloat().coerceAtLeast(6f), size.height),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                        )
                    }
                }
                Text(
                    value?.let { tr("${TextFormat.latencyMs(it)} ${tr("мс", "ms")}", "${TextFormat.latencyMs(it)} ${tr("мс", "ms")}") } ?: "—",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Каналы 2.4 ГГц столбиками: высота — число соседних сетей, наш канал обведён. */
@Composable
fun ChannelChart(channels: List<ChannelLoad>) {
    val band = channels.filter { it.frequencyMhz < 3000 }
    if (band.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val ownColor = MaterialTheme.colorScheme.primary
    val max = band.maxOf { it.neighbors }.coerceAtLeast(3)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(110.dp),
    ) {
        val bottom = size.height - 14.dp.toPx()
        val slot = size.width / band.size
        band.forEachIndexed { index, channel ->
            val color = when (channel.level) {
                ChannelLevel.BUSY -> Spectr.rose
                ChannelLevel.LIGHT -> Spectr.amber
                ChannelLevel.FREE -> Spectr.emerald
            }
            val height = (channel.neighbors.toFloat() / max * (bottom - 4.dp.toPx())).coerceAtLeast(3.dp.toPx())
            val x = index * slot + slot * 0.18f
            drawRoundRect(
                color,
                topLeft = Offset(x, bottom - height),
                size = Size(slot * 0.64f, height),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
            if (channel.own) {
                drawRoundRect(
                    ownColor,
                    topLeft = Offset(x - 2.dp.toPx(), bottom - height - 2.dp.toPx()),
                    size = Size(slot * 0.64f + 4.dp.toPx(), height + 4.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            drawText(
                measurer,
                channel.channel.toString(),
                topLeft = Offset(index * slot + slot / 2 - 4.sp.toPx(), bottom + 1.dp.toPx()),
                style = TextStyle(fontSize = 9.sp, color = label),
            )
        }
    }
}
