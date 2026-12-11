package dev.netmtr.app.probe

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

object PdfReport {
    fun write(result: TestResult, output: OutputStream) {
        val document = PdfDocument()
        try {
            PdfPainter(document).render(result)
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private const val ROW_HEIGHT = 16f

    private class PdfPainter(private val document: PdfDocument) {
        private val margin = 36f
        private val pageWidth = 595
        private val pageHeight = 842
        private val contentWidth = pageWidth - margin * 2
        private var page: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = margin
        private var pageNumber = 0

        private val title = paint(18f, bold = true, color = 0xFF4F46E5.toInt())
        private val section = paint(13f, bold = true, color = 0xFF14211E.toInt())
        private val body = paint(10f, bold = false, color = 0xFF1C2824.toInt())
        private val small = paint(8.5f, bold = false, color = 0xFF1C2824.toInt())
        private val header = paint(8.5f, bold = true, color = 0xFF312E81.toInt())
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE0E7FF.toInt()
            strokeWidth = 0.8f
        }
        private val headerFill = Paint().apply { color = 0xFFEEF2FF.toInt() }
        private val footer = paint(7.5f, bold = false, color = 0xFF6B7C76.toInt())
        private val chartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF4F46E5.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        private val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9333EA.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1f
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        private val trackPaint = Paint().apply { color = 0xFFE5E7EB.toInt() }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun render(result: TestResult) {
            text("Spectr IT NetMTR-2 — ${result.mode.title}", title, 22f)
            text(result.host, section, 18f)
            text("Начало: ${ReportText.timeFormat.format(result.startedAt)}", body, 14f)
            text("Конец: ${ReportText.timeFormat.format(result.finishedAt)}", body, 14f)
            text("Приложение: ${result.appVersion}", body, 14f)
            if (result.stopped) paragraph("Проверка остановлена вручную, отчёт частичный.")
            result.error?.let { paragraph("Ошибка: $it") }
            val analysis = Conclusions.analyze(result)
            verdictBox(analysis.verdict)
            heading("Выводы")
            analysis.notes.forEach { note -> paragraph("• $note") }
            gap(8f)
            result.speed?.let { speed ->
                heading("Скорость")
                table(
                    listOf(180f, 120f),
                    listOf("Показатель", "Значение"),
                    listOf(
                        listOf("Загрузка, Мбит/с", TextFormat.mbpsNumber(speed.downloadMbps)),
                        listOf("Отдача, Мбит/с", TextFormat.mbpsNumber(speed.uploadMbps)),
                        listOf("Пинг без нагрузки, мс", TextFormat.latencyMs(speed.pingMs)),
                        listOf("Пинг при загрузке, мс", TextFormat.latencyMs(speed.downloadLatencyMs)),
                        listOf("Пинг при отдаче, мс", TextFormat.latencyMs(speed.uploadLatencyMs)),
                    ),
                )
                val errors = listOfNotNull(speed.downloadError, speed.uploadError)
                if (errors.isNotEmpty()) paragraph(errors.joinToString("; "))
            }
            result.wifi?.let { survey ->
                heading("Частоты Wi‑Fi")
                paragraph(survey.routerLine())
                survey.note?.let { paragraph(it) }
                if (survey.channels.isNotEmpty()) {
                    table(
                        listOf(50f, 60f, 70f, 60f, 90f),
                        listOf("Канал", "МГц", "Диапазон", "Соседей", "Статус"),
                        survey.channels.map { channel ->
                            listOf(
                                channel.channel.toString(),
                                channel.frequencyMhz.toString(),
                                channel.band,
                                channel.neighbors.toString(),
                                if (channel.own) "${channel.load}, наш" else channel.load,
                            )
                        },
                    )
                }
            }
            result.lan?.let { survey ->
                heading("Устройства в сети")
                if (survey.error != null) {
                    paragraph(survey.error)
                } else {
                    survey.localAddress?.let { paragraph("Наш адрес: $it/${survey.prefix ?: "—"}") }
                    paragraph("Проверено ${survey.scanned} из ${survey.planned}. Ответили: ${survey.devices.size}.")
                    survey.note?.let { paragraph(it) }
                    if (survey.devices.isNotEmpty()) {
                        table(
                            listOf(110f, 150f, 90f, 50f),
                            listOf("Адрес", "Имя", "MAC", "мс"),
                            survey.devices.map { device ->
                                listOf(
                                    if (device.gateway) "${device.address} шлюз" else device.address,
                                    device.name ?: "—",
                                    LanIdentity.displayMac(device.mac),
                                    device.rttMs?.let { TextFormat.ms(it) } ?: "—",
                                )
                            },
                        )
                    }
                }
            }
            result.network?.let { network ->
                heading("Устройство и сеть")
                paragraph("${network.manufacturer} ${network.model}, Android ${network.androidRelease}")
                paragraph("Сеть: ${network.networkType}. VPN: ${if (network.vpn) "да" else "нет"}.")
                network.ssid?.let { paragraph("Wi‑Fi: $it") }
                network.wifiRssi?.let { rssi ->
                    val extra = listOfNotNull(network.wifiLinkMbps?.let { "$it Мбит/с" }, network.wifiStandard).joinToString(", ")
                    paragraph("Сигнал Wi‑Fi: $rssi дБм" + if (extra.isBlank()) "" else ", $extra")
                }
                network.cellDbm?.let { paragraph("Сигнал мобильной сети: $it дБм") }
                paragraph("Шлюз: ${network.gateway ?: "не определён"}")
                paragraph("DNS: ${network.dnsServers.joinToString(", ").ifBlank { "нет" }}")
                paragraph("Адреса: ${network.localAddresses.joinToString(", ").ifBlank { "нет" }}")
            }
            heading("Внешний адрес")
            paragraph(result.publicIp ?: "Не удалось определить.")
            result.isp?.let { paragraph("Провайдер: $it") }
            result.ipv6?.let { check ->
                paragraph(
                    "IPv6: " + when {
                        !check.hasAddress -> "нет адреса"
                        check.ping != null -> "работает, потери ${TextFormat.pct(check.ping.lossPercent)}"
                        else -> check.error ?: "не отвечает"
                    },
                )
            }
            result.mtu?.let { check -> paragraph("MTU пути: ${check.pathMtu?.toString() ?: check.error ?: "—"}") }
            if (result.dns.isNotEmpty()) {
                heading("DNS")
                result.dns.forEach { item ->
                    paragraph(
                        if (item.error != null) {
                            "${item.name}: ${item.error}"
                        } else {
                            "${item.name}: ${item.elapsedMs ?: "?"} мс → ${item.addresses.joinToString(", ")}"
                        },
                    )
                }
            }
            val pingRows = listOfNotNull(result.gatewayPing, result.targetPing)
            if (pingRows.isNotEmpty()) {
                heading("Пинг")
                table(
                    listOf(70f, 120f, 70f, 70f, 70f),
                    listOf("Куда", "Адрес", "Потери", "Сред", "Джиттер"),
                    listOfNotNull(
                        result.gatewayPing?.let {
                            listOf("Шлюз", it.target, TextFormat.pct(it.lossPercent), TextFormat.ms(it.avgMs), TextFormat.ms(it.jitterMs))
                        },
                        result.targetPing?.let {
                            listOf("Цель", it.target, TextFormat.pct(it.lossPercent), TextFormat.ms(it.avgMs), TextFormat.ms(it.jitterMs))
                        },
                    ),
                )
                result.targetPing?.takeIf { it.samples.size >= 2 }?.let { ping ->
                    gap(6f)
                    text("Задержка цели по порядку ответов, мс", small, 12f)
                    latencyChart(ping.samples)
                }
            }
            if (result.hops.isNotEmpty()) {
                heading("MTR до ${result.host}")
                if (result.cycles != null) {
                    paragraph("Циклов: ${result.cycles}, таймаут: ${result.timeoutSec ?: "—"} с.")
                }
                if (result.intervalSec != null) {
                    paragraph(
                        "Интервал: ${String.format(java.util.Locale.US, "%.1f", result.intervalSec)} с, размер пинга: ${result.pingBytes ?: "—"} байт, кэш хостов: ${result.hostCache ?: "—"}, имена: ${if (result.resolveNames == true) "да" else "нет"}.",
                    )
                }
                routeChart(result.hops)
                val widths = listOf(22f, 140f, 46f, 32f, 32f, 40f, 40f, 40f, 40f, 40f, 40f)
                table(
                    widths,
                    listOf("#", "Узел", "Потери", "Отпр", "Прин", "Лучш", "Сред", "Худш", "Посл", "StDev", "Джит"),
                    result.hops.map { hop ->
                        val base = if (hop.addresses.size > 1) "${hop.address} +${hop.addresses.size - 1}" else hop.address
                        val address = hop.asn?.let { "$base · ${it.substringBefore(' ')}" } ?: base
                        listOf(
                            hop.hop.toString(),
                            address,
                            TextFormat.pct(hop.lossPercent),
                            hop.sent.toString(),
                            hop.received.toString(),
                            TextFormat.ms(hop.bestMs),
                            TextFormat.ms(hop.avgMs),
                            TextFormat.ms(hop.worstMs),
                            TextFormat.ms(hop.lastMs),
                            TextFormat.ms(hop.stdevMs),
                            TextFormat.ms(hop.jitterMs),
                        )
                    },
                )
            }
            gap(10f)
            paragraph("Отчёт собран на устройстве. Приложение само никуда его не отправляет.")
            finishPage()
        }

        private fun heading(value: String) {
            gap(8f)
            text(value, section, 18f)
        }

        private fun paragraph(value: String) {
            wrap(value, body, contentWidth).forEach { line -> text(line, body, 13f) }
        }

        private fun text(value: String, paint: Paint, step: Float) {
            ensure(step)
            canvas?.drawText(value, margin, y, paint)
            y += step
        }

        /** Линия задержки по ответам с сеткой и пунктиром средней. */
        private fun latencyChart(samples: List<Double>) {
            val height = 70f
            ensure(height + 14f)
            val c = canvas ?: return
            val left = margin + 30f
            val right = margin + contentWidth
            val top = y
            val bottom = y + height
            val max = (samples.maxOrNull() ?: 1.0).coerceAtLeast(1.0) * 1.15
            fun yOf(v: Double) = (bottom - v / max * height).toFloat()
            listOf(0.0, max / 2, max).forEach { mark ->
                c.drawLine(left, yOf(mark), right, yOf(mark), line)
                c.drawText(TextFormat.ms(mark).substringBefore('.'), margin, yOf(mark) + 3f, small)
            }
            val avg = samples.average()
            c.drawLine(left, yOf(avg), right, yOf(avg), avgPaint)
            val step = if (samples.size > 1) (right - left) / (samples.size - 1) else 0f
            val path = android.graphics.Path()
            samples.forEachIndexed { index, value ->
                val x = left + index * step
                if (index == 0) path.moveTo(x, yOf(value)) else path.lineTo(x, yOf(value))
            }
            c.drawPath(path, chartPaint)
            y = bottom + 14f
        }

        /** Прыжки полосами: от лучшего до худшего времени, точка — средняя, цвет — по потерям. */
        private fun routeChart(hops: List<HopRow>) {
            val answered = hops.filter { it.avgMs != null }
            if (answered.size < 2) return
            val max = answered.maxOf { it.worstMs ?: it.avgMs ?: 0.0 }.coerceAtLeast(1.0)
            val left = margin + 24f
            val width = contentWidth - 24f
            text("Задержка по прыжкам: полоса — лучшее…худшее, точка — средняя (0…${TextFormat.ms(max)} мс)", small, 14f)
            hops.forEach { hop ->
                ensure(12f)
                val c = canvas ?: return
                val center = y - 3f
                c.drawText(hop.hop.toString(), margin, y, small)
                c.drawRect(left, center - 2f, left + width, center + 2f, trackPaint)
                val avg = hop.avgMs
                if (avg != null) {
                    val color = when {
                        hop.lossPercent >= 10 -> 0xFFE11D48.toInt()
                        hop.lossPercent > 0 -> 0xFFB45309.toInt()
                        else -> 0xFF4F46E5.toInt()
                    }
                    barPaint.color = color
                    barPaint.alpha = 90
                    val best = (left + (hop.bestMs ?: avg) / max * width).toFloat()
                    val worst = (left + (hop.worstMs ?: avg) / max * width).toFloat()
                    c.drawRect(best, center - 2.5f, maxOf(worst, best + 2f), center + 2.5f, barPaint)
                    barPaint.alpha = 255
                    c.drawCircle((left + avg / max * width).toFloat(), center, 3f, barPaint)
                }
                y += 12f
            }
            gap(6f)
        }

        private fun verdictBox(verdict: Verdict) {
            val (color, label) = when (verdict) {
                Verdict.OK -> 0xFF047857.toInt() to "Канал в порядке"
                Verdict.WARN -> 0xFFB45309.toInt() to "Есть замечания"
                Verdict.PROBLEM -> 0xFFE11D48.toInt() to "Найдена проблема"
            }
            gap(6f)
            ensure(26f)
            val c = canvas ?: return
            barPaint.color = color
            barPaint.alpha = 30
            c.drawRect(margin, y, margin + contentWidth, y + 22f, barPaint)
            barPaint.alpha = 255
            c.drawRect(margin, y, margin + 4f, y + 22f, barPaint)
            val paint = paint(11f, bold = true, color = color)
            c.drawText(label, margin + 12f, y + 15f, paint)
            y += 28f
        }

        private fun gap(amount: Float) {
            ensure(amount)
            y += amount
        }

        private fun table(widths: List<Float>, headers: List<String>, rows: List<List<String>>) {
            val scale = contentWidth / widths.sum()
            val columns = widths.map { it * scale }
            drawRow(columns, headers, header, fill = true)
            rows.forEach { cells ->
                // Если строка не влезает, переносим её и повторяем шапку таблицы.
                if (y + ROW_HEIGHT > pageHeight - margin) {
                    ensure(pageHeight.toFloat())
                    drawRow(columns, headers, header, fill = true)
                }
                drawRow(columns, cells, small, fill = false)
            }
        }

        private fun drawRow(widths: List<Float>, cells: List<String>, paint: Paint, fill: Boolean) {
            val rowHeight = ROW_HEIGHT
            ensure(rowHeight)
            var x = margin
            if (fill) {
                canvas?.drawRect(margin, y - 11f, margin + contentWidth, y + 4f, headerFill)
            }
            canvas?.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, line)
            cells.forEachIndexed { index, cell ->
                val width = widths.getOrElse(index) { 40f }
                val shown = ellipsize(cell, paint, width - 4f)
                canvas?.drawText(shown, x + 2f, y, paint)
                x += width
            }
            y += rowHeight
        }

        private fun ensure(height: Float) {
            if (canvas == null || y + height > pageHeight - margin) {
                finishPage()
                pageNumber += 1
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                val next = document.startPage(info)
                page = next
                canvas = next.canvas
                y = margin
            }
        }

        private fun finishPage() {
            val current = page ?: return
            canvas?.drawText("Spectr IT NetMTR-2 · стр. $pageNumber", margin, pageHeight - margin / 2, footer)
            document.finishPage(current)
            page = null
            canvas = null
        }

        private fun wrap(value: String, paint: Paint, width: Float): List<String> {
            if (value.isBlank()) return listOf("")
            val lines = mutableListOf<String>()
            var rest = value
            while (rest.isNotEmpty()) {
                val count = paint.breakText(rest, true, width, null).coerceAtLeast(1)
                var end = count
                if (end < rest.length && rest[end - 1] != ' ') {
                    val space = rest.lastIndexOf(' ', end - 1)
                    if (space > 0) end = space
                }
                lines += rest.substring(0, end).trim()
                rest = rest.substring(end).trimStart()
            }
            return lines.ifEmpty { listOf(value) }
        }

        private fun ellipsize(value: String, paint: Paint, width: Float): String {
            if (paint.measureText(value) <= width) return value
            val ellipsis = "…"
            val count = paint.breakText(value, true, width - paint.measureText(ellipsis), null).coerceAtLeast(1)
            return value.take(count) + ellipsis
        }

        private fun paint(size: Float, bold: Boolean, color: Int): Paint {
            return Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.SANS_SERIF
            }
        }
    }
}
