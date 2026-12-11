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
    private const val TAIL = "\n…полный отчёт в PDF"

    fun build(result: TestResult): String {
        val text = buildString {
            appendLine("Spectr IT NetMTR-2 — ${result.mode.title} — ${result.host}")
            appendLine(ReportText.timeFormat.format(result.startedAt))
            if (result.stopped) appendLine("Остановлено вручную, данные частичные.")
            result.isp?.let { appendLine("Провайдер: $it") }
            result.network?.wifiRssi?.let { appendLine("Сигнал Wi‑Fi: $it дБм") }
            result.gatewayPing?.let { appendLine(pingLine("Шлюз", it)) }
            result.targetPing?.let { appendLine(pingLine("Цель", it)) }
            result.hops.lastOrNull()?.let { last ->
                appendLine(
                    "MTR: ${result.hops.size} прыжков, последний ${last.address}: " +
                        "потери ${TextFormat.pct(last.lossPercent)}, средняя ${TextFormat.msUnit(last.avgMs)}",
                )
            }
            result.speed?.let { speed ->
                appendLine("Скорость: ↓ ${TextFormat.mbps(speed.downloadMbps)}, ↑ ${TextFormat.mbps(speed.uploadMbps)}")
            }
            result.lan?.takeIf { it.error == null }?.let { appendLine("Устройств в сети: ${it.devices.size}") }
            appendLine()
            appendLine("Выводы:")
            Conclusions.build(result).forEach { appendLine("• $it") }
        }.trimEnd()
        return fit(text)
    }

    fun fit(text: String): String {
        if (text.length <= LIMIT) return text
        val room = LIMIT - TAIL.length
        val cut = text.lastIndexOf('\n', room).takeIf { it > room / 2 } ?: room
        return text.substring(0, cut).trimEnd() + TAIL
    }

    private fun pingLine(label: String, ping: PingSummary): String {
        return "$label ${ping.target}: потери ${TextFormat.pct(ping.lossPercent)}, " +
            "средняя ${TextFormat.msUnit(ping.avgMs)}, джиттер ${TextFormat.msUnit(ping.jitterMs)}"
    }
}
