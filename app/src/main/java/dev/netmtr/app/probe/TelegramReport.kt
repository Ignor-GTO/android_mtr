package dev.netmtr.app.probe

/**
 * Короткая подпись к PDF для мессенджеров.
 *
 * Telegram показывает текст из «Поделиться» как есть, без HTML-разметки,
 * а подпись к файлу ограничена 1024 символами. Поэтому здесь только
 * обычный текст: главные цифры и выводы. Полный отчёт лежит в PDF.
 */
object TelegramReport {
    const val LIMIT = 1024
    private val tail: String get() = tr("\n…полный отчёт в PDF", "\n…full report in the PDF")

    fun build(result: TestResult): String {
        val text = buildString {
            appendLine("Spectr IT NetMTR-2 — ${result.mode.title} — ${result.host}")
            appendLine(ReportText.timeFormat.format(result.startedAt))
            if (result.stopped) appendLine(tr("Остановлено вручную, данные частичные.", "Stopped manually, data is partial."))
            result.isp?.let { appendLine(tr("Провайдер: $it", "Provider: $it")) }
            result.network?.wifiRssi?.let { appendLine(tr("Сигнал Wi‑Fi: $it дБм", "Wi‑Fi signal: $it dBm")) }
            result.gatewayPing?.let { appendLine(pingLine(tr("Шлюз", "Gateway"), it)) }
            result.targetPing?.let { appendLine(pingLine(tr("Цель", "Target"), it)) }
            result.hops.lastOrNull()?.let { last ->
                appendLine(
                    tr("MTR: ${result.hops.size} прыжков, последний ${last.address}: ", "MTR: ${result.hops.size} hops, last ${last.address}: ") +
                        tr("потери ${TextFormat.pct(last.lossPercent)}, средняя ${TextFormat.msUnit(last.avgMs)}", "loss ${TextFormat.pct(last.lossPercent)}, average ${TextFormat.msUnit(last.avgMs)}"),
                )
            }
            result.speed?.let { speed ->
                appendLine(tr("Скорость: ↓ ${TextFormat.mbps(speed.downloadMbps)}, ↑ ${TextFormat.mbps(speed.uploadMbps)}", "Speed: ↓ ${TextFormat.mbps(speed.downloadMbps)}, ↑ ${TextFormat.mbps(speed.uploadMbps)}"))
            }
            result.lan?.takeIf { it.error == null }?.let { appendLine(tr("Устройств в сети: ${it.devices.size}", "Devices on the network: ${it.devices.size}")) }
            appendLine()
            appendLine(tr("Выводы:", "Conclusions:"))
            Conclusions.build(result).forEach { appendLine("• $it") }
        }.trimEnd()
        return fit(text)
    }

    fun fit(text: String): String {
        if (text.length <= LIMIT) return text
        val room = LIMIT - tail.length
        val cut = text.lastIndexOf('\n', room).takeIf { it > room / 2 } ?: room
        return text.substring(0, cut).trimEnd() + tail
    }

    private fun pingLine(label: String, ping: PingSummary): String {
        return tr("$label ${ping.target}: потери ${TextFormat.pct(ping.lossPercent)}, ", "$label ${ping.target}: loss ${TextFormat.pct(ping.lossPercent)}, ") +
            tr("средняя ${TextFormat.msUnit(ping.avgMs)}, джиттер ${TextFormat.msUnit(ping.jitterMs)}", "average ${TextFormat.msUnit(ping.avgMs)}, jitter ${TextFormat.msUnit(ping.jitterMs)}")
    }
}
