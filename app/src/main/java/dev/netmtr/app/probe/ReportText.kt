package dev.netmtr.app.probe

import java.time.format.DateTimeFormatter
import java.util.Locale

object ReportText {
    internal val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX", Locale.US)

    fun build(result: TestResult): String = buildString {
        appendLine("Spectr IT NetMTR-2 — ${result.mode.title} — ${result.host}")
        appendLine("========================================")
        appendLine(tr("Начало: ${result.startedAt.format(timeFormat)}", "Start: ${result.startedAt.format(timeFormat)}"))
        appendLine(tr("Конец:  ${result.finishedAt.format(timeFormat)}", "End:   ${result.finishedAt.format(timeFormat)}"))
        appendLine(tr("Приложение: ${result.appVersion}", "App: ${result.appVersion}"))
        if (result.stopped) appendLine(tr("Статус: остановлено вручную, отчёт частичный.", "Status: stopped manually, partial report."))
        result.error?.let { appendLine(tr("Ошибка: $it", "Error: $it")) }

        appendLine()
        appendLine(tr("Выводы", "Conclusions"))
        appendLine("------")
        Conclusions.build(result).forEach { appendLine("• $it") }

        result.network?.let { network ->
            appendLine()
            appendLine(tr("Устройство и сеть", "Device and network"))
            appendLine("-----------------")
            appendLine(tr("Устройство: ${network.manufacturer} ${network.model}", "Device: ${network.manufacturer} ${network.model}"))
            appendLine("Android: ${network.androidRelease} (SDK ${network.sdkInt})")
            network.securityPatch?.let { appendLine(tr("Патч безопасности: $it", "Security patch: $it")) }
            appendLine(tr("Тип сети: ${network.networkType}", "Network type: ${network.networkType}"))
            appendLine("VPN: ${yesNo(network.vpn)}")
            appendLine(tr("Интернет по данным системы: ${yesNo(network.hasInternet)}", "Internet according to the system: ${yesNo(network.hasInternet)}"))
            appendLine(tr("Доступ подтверждён: ${yesNo(network.validated)}", "Access validated: ${yesNo(network.validated)}"))
            appendLine(tr("Лимитное подключение: ${yesNo(network.metered)}", "Metered connection: ${yesNo(network.metered)}"))
            network.ssid?.let { appendLine("Wi‑Fi: $it") }
            network.wifiRssi?.let { appendLine(tr("Сигнал Wi‑Fi: $it дБм", "Wi‑Fi signal: $it dBm")) }
            network.wifiLinkMbps?.let { appendLine(tr("Скорость соединения Wi‑Fi: $it Мбит/с", "Wi‑Fi link speed: $it Mbps")) }
            network.wifiStandard?.let { appendLine(tr("Стандарт Wi‑Fi: $it", "Wi‑Fi standard: $it")) }
            network.cellDbm?.let { appendLine(tr("Сигнал мобильной сети: $it дБм", "Mobile signal: $it dBm")) }
            network.cellLevel?.let { appendLine(tr("Уровень сигнала по Android: $it из 4", "Android signal level: $it of 4")) }
            network.carrier?.let { appendLine(tr("Оператор: $it", "Operator: $it")) }
            appendLine(
                tr("Локальные адреса: ${network.localAddresses.joinToString(", ").ifBlank { "нет" }}", "Local addresses: ${network.localAddresses.joinToString(", ").ifBlank { "none" }}"),
            )
            appendLine(tr("Шлюз: ${network.gateway ?: "не определён"}", "Gateway: ${network.gateway ?: "unknown"}"))
            appendLine(tr("DNS: ${network.dnsServers.joinToString(", ").ifBlank { "нет" }}", "DNS: ${network.dnsServers.joinToString(", ").ifBlank { "none" }}"))
            val down = TextFormat.kbps(network.downKbps)
            val up = TextFormat.kbps(network.upKbps)
            if (down != null || up != null) {
                appendLine(tr("Оценка канала системой: ↓${down ?: "—"} ↑${up ?: "—"}", "System bandwidth estimate: ↓${down ?: "—"} ↑${up ?: "—"}"))
            }
        }

        appendLine()
        appendLine(tr("Внешний адрес", "Public address"))
        appendLine("--------------")
        if (result.publicIp == null) {
            appendLine(tr("Не удалось определить.", "Could not determine."))
        } else {
            val extra = listOfNotNull(
                result.colo?.let { tr("узел $it", "host $it") },
                result.location?.let { tr("код страны $it", "country code $it") },
            ).joinToString(", ")
            appendLine(if (extra.isBlank()) result.publicIp else "${result.publicIp} ($extra)")
        }
        result.isp?.let { appendLine(tr("Провайдер: $it", "Provider: $it")) }

        result.ipv6?.let { check ->
            appendLine()
            appendLine("IPv6")
            appendLine("----")
            when {
                !check.hasAddress -> appendLine(tr("У устройства нет глобального IPv6-адреса.", "The device has no global IPv6 address."))
                check.ping != null -> appendLine(
                    tr("Работает: ${PathChecks.IPV6_TARGET}, потери ${TextFormat.pct(check.ping.lossPercent)}, средняя ${TextFormat.msUnit(check.ping.avgMs)}", "Works: ${PathChecks.IPV6_TARGET}, loss ${TextFormat.pct(check.ping.lossPercent)}, average ${TextFormat.msUnit(check.ping.avgMs)}"),
                )
                else -> appendLine(tr("Адрес есть, но узел не отвечает: ${check.error ?: "—"}", "Address present, but the host does not answer: ${check.error ?: "—"}"))
            }
        }

        result.mtu?.let { check ->
            appendLine()
            appendLine(tr("MTU пути", "Path MTU"))
            appendLine("--------")
            if (check.pathMtu != null) {
                appendLine(tr("До ${check.target} проходит пакет ${check.pathMtu} байт без фрагментации.", "A ${check.pathMtu} byte packet reaches ${check.target} without fragmentation."))
            } else {
                appendLine(tr("Не определён: ${check.error ?: "—"}", "Unknown: ${check.error ?: "—"}"))
            }
        }

        if (result.dns.isNotEmpty()) {
            appendLine()
            appendLine("DNS")
            appendLine("---")
            appendLine(tr("Время может включать системный кэш.", "Time may include the system cache."))
            result.dns.forEach { item ->
                if (item.error != null) {
                    appendLine("${item.name}: ${item.error}")
                } else {
                    appendLine(
                        tr("${item.name}: ${item.elapsedMs ?: "?"} мс → ${item.addresses.joinToString(", ")}", "${item.name}: ${item.elapsedMs ?: "?"} ms → ${item.addresses.joinToString(", ")}"),
                    )
                }
            }
        }

        result.http?.let { http ->
            appendLine()
            appendLine(tr("Веб-доступ", "Web access"))
            appendLine("----------")
            appendLine(http.url)
            when {
                http.error != null -> appendLine(tr("Ошибка: ${http.error}", "Error: ${http.error}"))
                http.code == 204 -> appendLine(tr("Код 204 за ${http.elapsedMs} мс. Похоже на обычный выход в интернет без перехвата.", "Code 204 in ${http.elapsedMs} ms. Looks like a normal internet connection without interception."))
                http.code != null -> appendLine(tr("Код ${http.code} за ${http.elapsedMs ?: "?"} мс.", "Code ${http.code} in ${http.elapsedMs ?: "?"} ms."))
            }
        }

        result.tcp?.let { tcp ->
            appendLine()
            appendLine("TCP")
            appendLine("---")
            if (tcp.error == null) {
                appendLine(tr("${tcp.host}:${tcp.port} открыт за ${tcp.elapsedMs} мс.", "${tcp.host}:${tcp.port} opened in ${tcp.elapsedMs} ms."))
            } else {
                appendLine(tr("${tcp.host}:${tcp.port} не открылся: ${tcp.error}", "${tcp.host}:${tcp.port} did not open: ${tcp.error}"))
            }
        }

        result.speed?.let { appendSpeed(it) }
        result.wifi?.let { appendWifi(it) }
        result.lan?.let { appendLan(it) }

        result.gatewayPing?.let { appendPing(tr("Пинг шлюза", "Gateway ping"), it) }
        result.targetPing?.let { appendPing(tr("Пинг цели", "Target ping"), it) }

        if (result.hops.isNotEmpty() || result.mode == TestMode.MTR || result.mode == TestMode.TRACE || result.mode == TestMode.FULL) {
            appendLine()
            appendLine(tr("MTR / трассировка", "MTR / traceroute"))
            appendLine("-----------------")
            appendLine(tr("Цель: ${result.host}", "Target: ${result.host}"))
            if (result.cycles != null) appendLine(tr("Циклов: ${result.cycles}, максимум прыжков: ${result.maxHops ?: "—"}, таймаут: ${result.timeoutSec ?: "—"} с", "Cycles: ${result.cycles}, max hops: ${result.maxHops ?: "—"}, timeout: ${result.timeoutSec ?: "—"} s"))
            if (result.intervalSec != null) {
                appendLine(
                    tr("Интервал: ${String.format(Locale.US, "%.1f", result.intervalSec)} с, размер пинга: ${result.pingBytes ?: "—"} байт, кэш хостов: ${result.hostCache ?: "—"}, имена: ${if (result.resolveNames == true) "да" else "нет"}", "Interval: ${String.format(Locale.US, "%.1f", result.intervalSec)} s, ping size: ${result.pingBytes ?: "—"} bytes, host cache: ${result.hostCache ?: "—"}, names: ${if (result.resolveNames == true) "yes" else "no"}"),
                )
            }
            if (result.overheadApplied && result.overheadMs != null) {
                appendLine(
                    tr("Поправка на запуск ping: ${TextFormat.ms(result.overheadMs)} мс, вычтена из задержки промежуточных прыжков.", "Ping start-up correction: ${TextFormat.ms(result.overheadMs)} ms, subtracted from intermediate hop latency."),
                )
                appendLine(tr("У конечного узла задержка взята из поля time, если ping его напечатал.", "For the final host the latency is taken from the time field if ping printed it."))
            } else if (result.hops.isNotEmpty()) {
                appendLine(tr("Поправка на запуск ping не применялась. Абсолютные цифры промежуточных прыжков завышены одинаково, смотрите разницу между ними.", "No ping start-up correction applied. Absolute numbers for intermediate hops are inflated equally, look at the difference between them."))
            }
            if (result.hops.isEmpty()) {
                appendLine(tr("Таблица пуста.", "The table is empty."))
            } else {
                appendLine(TextFormat.hopHeader())
                result.hops.forEach { appendLine(TextFormat.hopLine(it)) }
                val owners = result.hops.filter { it.asn != null }
                if (owners.isNotEmpty()) {
                    appendLine()
                    appendLine(tr("Сети по прыжкам:", "Networks per hop:"))
                    owners.forEach { hop -> appendLine("  ${hop.hop.toString().padStart(2)}  ${hop.address} — ${hop.asn}") }
                }
                val mixed = result.hops.filter { it.addresses.size > 1 }
                if (mixed.isNotEmpty()) {
                    appendLine()
                    mixed.forEach { hop ->
                        appendLine(tr("Прыжок ${hop.hop}: ответы пришли от ${hop.addresses.joinToString(", ")}.", "Hop ${hop.hop}: replies came from ${hop.addresses.joinToString(", ")}."))
                    }
                }
            }
        }

        appendLine()
        appendLine(tr("Как читать отчёт", "How to read the report"))
        appendLine("----------------")
        appendLine(tr("• Потери только на промежуточном прыжке при чистых следующих прыжках обычно значат, что маршрутизатор молчит на traceroute.", "• Loss only on an intermediate hop while the following hops are clean usually means the router just does not answer traceroute."))
        appendLine(tr("• Потери на пинге цели или на последнем отвечающем узле — повод для администратора сети.", "• Loss on the target ping or on the last answering hop is a reason to contact the network administrator."))
        appendLine(tr("• Потери и большая задержка до шлюза указывают на Wi‑Fi или локальную сеть.", "• Loss and high latency to the gateway point to Wi‑Fi or the local network."))
        appendLine(tr("• В списке устройств только адреса, которые ответили на пинг или уже есть в ARP. Молчащие телефоны не видны.", "• The device list only shows addresses that answered ping or are already in ARP. Silent phones are not visible."))
        appendLine(tr("• Скачок средней задержки показывает участок, где появляется основная задержка.", "• A jump in average latency shows the segment where most of the delay appears."))
        appendLine()
        appendLine(tr("Отчёт собран на устройстве. Приложение само никуда его не отправляет.", "The report was built on the device. The app does not send it anywhere by itself."))
    }.trimEnd() + "\n"

    private fun StringBuilder.appendSpeed(speed: SpeedResult) {
        appendLine()
        appendLine(tr("Скорость", "Speed"))
        appendLine("--------")
        appendLine(tr("Загрузка, Мбит/с      ${TextFormat.mbpsNumber(speed.downloadMbps)}", "Download, Mbps         ${TextFormat.mbpsNumber(speed.downloadMbps)}"))
        appendLine(tr("Отдача, Мбит/с        ${TextFormat.mbpsNumber(speed.uploadMbps)}", "Upload, Mbps           ${TextFormat.mbpsNumber(speed.uploadMbps)}"))
        appendLine(tr("Пинг без нагрузки, мс ${TextFormat.latencyMs(speed.pingMs)}", "Idle ping, ms          ${TextFormat.latencyMs(speed.pingMs)}"))
        appendLine(tr("Пинг при загрузке, мс ${TextFormat.latencyMs(speed.downloadLatencyMs)}", "Ping on download, ms   ${TextFormat.latencyMs(speed.downloadLatencyMs)}"))
        appendLine(tr("Пинг при отдаче, мс   ${TextFormat.latencyMs(speed.uploadLatencyMs)}", "Ping on upload, ms     ${TextFormat.latencyMs(speed.uploadLatencyMs)}"))
        val errors = listOfNotNull(speed.downloadError, speed.uploadError)
        if (errors.isNotEmpty()) appendLine(errors.joinToString("; "))
    }

    private fun StringBuilder.appendLan(survey: LanSurvey) {
        appendLine()
        appendLine(tr("Устройства в сети", "Network devices"))
        appendLine("------------------")
        if (survey.error != null) {
            appendLine(survey.error)
            return
        }
        survey.localAddress?.let { appendLine(tr("Наш адрес: $it/${survey.prefix ?: "—"}", "Our address: $it/${survey.prefix ?: "—"}")) }
        appendLine(tr("Проверено: ${survey.scanned} из ${survey.planned}. Ответили: ${survey.devices.size}.", "Checked: ${survey.scanned} of ${survey.planned}. Answered: ${survey.devices.size}."))
        survey.note?.let { appendLine(it) }
        if (survey.devices.isEmpty()) {
            appendLine(tr("Живых адресов не найдено.", "No live addresses found."))
            return
        }
        appendLine(tr("Адрес            Имя / MAC                         мс", "Address          Name / MAC                        ms"))
        survey.devices.forEach { device ->
            val label = listOfNotNull(device.name, device.mac?.let(LanIdentity::displayMac)).joinToString(" · ").ifBlank { "—" }
            val role = if (device.gateway) tr(" шлюз", " gateway") else ""
            val rtt = device.rttMs?.let { TextFormat.ms(it) } ?: "—"
            appendLine("${device.address.padEnd(16)} ${label.take(32).padEnd(32)} $rtt$role")
        }
    }

    private fun StringBuilder.appendWifi(survey: WifiSurvey) {
        appendLine()
        appendLine(tr("Частоты Wi‑Fi", "Wi‑Fi channels"))
        appendLine("-------------")
        appendLine(survey.routerLine())
        survey.note?.let { appendLine(it) }
        if (survey.channels.isEmpty()) return
        appendLine(tr("Канал  МГц    Диапазон  Соседей  Сигнал  Статус", "Chan.  MHz    Band      Neighb.  Signal  Status"))
        survey.channels.forEach { channel ->
            val own = if (channel.own) tr(" наш", " ours") else ""
            val signal = channel.strongestDbm?.let { tr("$it дБм", "$it dBm") } ?: "—"
            appendLine(
                String.format(
                    Locale.US,
                    "%5d  %4d  %-8s  %7d  %7s  %s%s",
                    channel.channel,
                    channel.frequencyMhz,
                    channel.band,
                    channel.neighbors,
                    signal,
                    channel.load,
                    own,
                ),
            )
        }
    }

    private fun StringBuilder.appendPing(title: String, ping: PingSummary) {
        appendLine()
        appendLine(title)
        appendLine("-".repeat(title.length))
        appendLine(tr("Цель: ${ping.target}", "Target: ${ping.target}"))
        appendLine(
            tr("Отправлено ${ping.transmitted}, получено ${ping.received}, потери ${TextFormat.pct(ping.lossPercent)}", "Sent ${ping.transmitted}, received ${ping.received}, loss ${TextFormat.pct(ping.lossPercent)}"),
        )
        appendLine(
            tr("Задержка мин/сред/макс: ${TextFormat.ms(ping.minMs)} / ${TextFormat.ms(ping.avgMs)} / ${TextFormat.ms(ping.maxMs)} мс", "Latency min/avg/max: ${TextFormat.ms(ping.minMs)} / ${TextFormat.ms(ping.avgMs)} / ${TextFormat.ms(ping.maxMs)} ms"),
        )
        appendLine(tr("Джиттер: ${TextFormat.msUnit(ping.jitterMs)}", "Jitter: ${TextFormat.msUnit(ping.jitterMs)}"))
    }

    private fun yesNo(value: Boolean): String = if (value) tr("да", "yes") else tr("нет", "no")
}
