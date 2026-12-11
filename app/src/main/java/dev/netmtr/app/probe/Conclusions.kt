package dev.netmtr.app.probe

enum class Verdict { OK, WARN, PROBLEM }

data class Analysis(val notes: List<String>, val verdict: Verdict)

object Conclusions {
    fun build(result: TestResult): List<String> = analyze(result).notes

    /** Выводы и общая оценка: всё хорошо, есть замечания или есть проблема. */
    fun analyze(result: TestResult): Analysis {
        val notes = mutableListOf<String>()
        // problem = нашли что-то, что стоит показать администратору.
        // От него зависит итоговая фраза «явных потерь не видно».
        var problem = false
        var positive = false
        if (result.stopped) {
            notes += tr("Проверка остановлена раньше конца. Ниже только то, что успело собраться.", "The check was stopped early. Below is only what was collected.")
        }
        result.error?.let { notes += it }
        notes += result.remarks

        val network = result.network
        if (network?.vpn == true) {
            notes += tr("Включён VPN: маршрут и потери могут относиться к туннелю, а не к провайдеру напрямую.", "A VPN is on: route and loss may describe the tunnel rather than the provider directly.")
        }
        if (network != null && !network.validated && network.hasInternet) {
            notes += tr("Система не подтвердила доступ в интернет. Возможен портал авторизации Wi‑Fi или обрыв.", "The system did not confirm internet access. A Wi‑Fi login portal or an outage is possible.")
        }

        network?.wifiRssi?.let { rssi ->
            if (rssi <= -75) {
                notes += tr("Слабый сигнал Wi‑Fi: $rssi дБм. Потери и скачки задержки, скорее всего, из-за расстояния до роутера или стен.", "Weak Wi‑Fi signal: $rssi dBm. Loss and latency spikes are most likely due to distance from the router or walls.")
                problem = true
            } else if (rssi <= -67) {
                notes += tr("Сигнал Wi‑Fi средний: $rssi дБм. Для звонков и видео лучше ближе к роутеру.", "Medium Wi‑Fi signal: $rssi dBm. For calls and video it is better to be closer to the router.")
            }
        }
        network?.cellDbm?.let { dbm ->
            if (dbm <= -110) {
                notes += tr("Слабый сигнал мобильной сети: $dbm дБм.", "Weak mobile signal: $dbm dBm.")
                problem = true
            }
        }
        result.mtu?.pathMtu?.let { mtu ->
            if (mtu < 1500) {
                notes += tr("MTU пути $mtu вместо 1500. Если некоторые сайты грузятся через раз, стоит проверить MTU/MSS у провайдера или на роутере (типично для PPPoE: 1492).", "Path MTU is $mtu instead of 1500. If some sites load only sometimes, check MTU/MSS at the provider or on the router (typical for PPPoE: 1492).")
            }
        }
        result.ipv6?.let { check ->
            if (check.hasAddress && check.ping == null) {
                notes += tr("У устройства есть IPv6-адрес, но IPv6 в интернет не работает (${check.error ?: "нет ответа"}). Это может замедлять открытие сайтов.", "The device has an IPv6 address, but IPv6 to the internet does not work (${check.error ?: "no reply"}). This can slow down opening sites.")
                problem = true
            }
        }

        result.speed?.let { speed ->
            if (speed.downloadError == null && speed.downloadMbps != null && speed.downloadMbps < 5.0) {
                notes += tr("Загрузка ${TextFormat.mbps(speed.downloadMbps)}. Для видео и больших файлов этого часто мало.", "Download ${TextFormat.mbps(speed.downloadMbps)}. Often too little for video and large files.")
            } else if (speed.downloadMbps != null && speed.downloadError == null) {
                notes += tr("Загрузка ${TextFormat.mbps(speed.downloadMbps)}, отдача ${TextFormat.mbps(speed.uploadMbps)}.", "Download ${TextFormat.mbps(speed.downloadMbps)}, upload ${TextFormat.mbps(speed.uploadMbps)}.")
            }
            if (speed.uploadError == null && speed.uploadMbps != null && speed.uploadMbps < 1.0) {
                notes += tr("Отдача ${TextFormat.mbps(speed.uploadMbps)}. Исходящий канал узкий: звонки и отправка файлов могут страдать.", "Upload ${TextFormat.mbps(speed.uploadMbps)}. The outgoing channel is narrow: calls and sending files may suffer.")
            }
            speed.downloadError?.let { notes += tr("Замер загрузки не удался: $it.", "Download test failed: $it.") }
            speed.uploadError?.let { notes += tr("Замер отдачи не удался: $it.", "Upload test failed: $it.") }
        }

        result.gatewayPing?.let { ping ->
            if (ping.transmitted > 0 && ping.lossPercent >= 5) {
                notes += tr("До шлюза ${ping.target} потери ${TextFormat.pct(ping.lossPercent)}. Чаще всего это Wi‑Fi или локальная сеть, а не магистраль провайдера.", "Loss to gateway ${ping.target}: ${TextFormat.pct(ping.lossPercent)}. Most often this is Wi‑Fi or the local network, not the provider backbone.")
                problem = true
            } else if ((ping.avgMs ?: 0.0) >= 50) {
                notes += tr("Высокая задержка до шлюза: ${TextFormat.msUnit(ping.avgMs)}. Проблема похожа на местное соединение.", "High latency to the gateway: ${TextFormat.msUnit(ping.avgMs)}. The problem looks local.")
                problem = true
            }
        }

        val http = result.http
        if (http != null) {
            when {
                http.error != null -> {
                    notes += tr("Проверка веб-доступа не удалась: ${http.error}.", "Web access check failed: ${http.error}.")
                    problem = true
                }
                http.code == 204 -> notes += tr("Веб-доступ есть: контрольный адрес ответил кодом 204 за ${http.elapsedMs ?: "?"} мс.", "Web access works: the check address answered with code 204 in ${http.elapsedMs ?: "?"} ms.")
                http.code != null && http.code in listOf(200, 301, 302, 303, 307, 308) -> {
                    notes += tr("Контрольный адрес вернул код ${http.code}. Сеть может показывать страницу входа или фильтр.", "The check address returned code ${http.code}. The network may be showing a login page or a filter.")
                    problem = true
                }
                http.code != null -> {
                    notes += tr("Контрольный адрес вернул код ${http.code}.", "The check address returned code ${http.code}.")
                    problem = true
                }
            }
        }

        val ping = result.targetPing
        val tcp = result.tcp
        if (ping != null && tcp != null) {
            val pingFails = ping.transmitted > 0 && ping.received == 0
            val tcpOk = tcp.error == null
            if (pingFails && tcpOk) {
                notes += tr("Пинг до цели не проходит, но TCP ${tcp.port} открывается за ${tcp.elapsedMs} мс. ICMP, скорее всего, фильтруют, а канал при этом жив.", "Ping to the target fails, but TCP ${tcp.port} opens in ${tcp.elapsedMs} ms. ICMP is most likely filtered while the link itself works.")
            } else if (!pingFails && ping.lossPercent < 5 && tcp.error != null) {
                notes += tr("Пинг до цели проходит, TCP ${tcp.port} не открылся. Для канала важнее пинг и MTR: порт может быть просто закрыт.", "Ping to the target works, TCP ${tcp.port} did not open. Ping and MTR matter more for the link: the port may simply be closed.")
            }
        }

        if (ping != null && (ping.received > 0 || ping.lossPercent >= 5)) {
            notes += tr("Пинг цели ${ping.target}: потери ${TextFormat.pct(ping.lossPercent)}, средняя ${TextFormat.msUnit(ping.avgMs)}, джиттер ${TextFormat.msUnit(ping.jitterMs)}.", "Target ping ${ping.target}: loss ${TextFormat.pct(ping.lossPercent)}, average ${TextFormat.msUnit(ping.avgMs)}, jitter ${TextFormat.msUnit(ping.jitterMs)}.")
            if (ping.transmitted > 0 && ping.lossPercent >= 5) problem = true
        }

        val hops = result.hops
        if (hops.isNotEmpty()) {
            val silentMiddle = hops.filter { hop ->
                hop.received == 0 && hops.any { later -> later.hop > hop.hop && later.received > 0 }
            }
            if (silentMiddle.isNotEmpty()) {
                notes += tr("Нет ICMP от прыжков ${silentMiddle.joinToString { it.hop.toString() }}, хотя маршрут дальше отвечает. Так обычно фильтруют traceroute, это не доказывает обрыв.", "No ICMP from hops ${silentMiddle.joinToString { it.hop.toString() }} although the route beyond answers. This is usual traceroute filtering and does not prove an outage.")
            }
            hops.filter { it.sent >= 4 && it.received > 0 && it.lossPercent >= 10 }.forEach { hop ->
                val laterHealthy = hops.any { later ->
                    later.hop > hop.hop && later.received > 0 && later.lossPercent < 5
                }
                notes += if (laterHealthy && !hop.reachedTarget) {
                    tr("Прыжок ${hop.hop} (${hop.address}): потери ${TextFormat.pct(hop.lossPercent)}, дальше путь ровный. Похоже на лимит ICMP на маршрутизаторе.", "Hop ${hop.hop} (${hop.address}): loss ${TextFormat.pct(hop.lossPercent)}, the path after it is clean. Looks like ICMP rate limiting on the router.")
                } else {
                    problem = true
                    tr("Прыжок ${hop.hop} (${hop.address}): потери ${TextFormat.pct(hop.lossPercent)}. Этот участок стоит показать администратору.", "Hop ${hop.hop} (${hop.address}): loss ${TextFormat.pct(hop.lossPercent)}. This segment is worth showing to the administrator.")
                }
            }
            val jump = largestJump(hops)
            if (jump != null) {
                problem = true
                notes += tr("Скачок задержки между прыжком ${jump.fromHop} (${jump.fromAddress}) и ${jump.toHop} (${jump.toAddress}): +${TextFormat.ms(jump.deltaMs)} мс.", "Latency jump between hop ${jump.fromHop} (${jump.fromAddress}) and ${jump.toHop} (${jump.toAddress}): +${TextFormat.ms(jump.deltaMs)} ms.")
            }
            val reached = hops.any { it.reachedTarget }
            if (!reached && result.mode != TestMode.PING) {
                notes += tr("Конечный узел не ответил на traceroute. Если отдельный пинг или TCP при этом успешны, узел просто не отвечает на пробы с малым TTL.", "The final host did not answer traceroute. If a separate ping or TCP succeed, the host simply does not answer low-TTL probes.")
            }
        }

        if (!problem && result.error == null && !result.stopped) {
            val healthyPing = ping == null || ping.lossPercent < 5
            if (healthyPing && (ping != null || http?.code == 204)) {
                positive = true
                notes += tr("По этому прогону явных потерь до цели не видно. Если сбой плавающий, повторите проверку в момент проблемы и отправьте оба отчёта.", "No obvious loss to the target in this run. If the failure is intermittent, repeat the check while the problem is happening and send both reports.")
            }
        }
        if (notes.isEmpty()) {
            notes += tr("Данных для вывода мало. Повторите полную проверку.", "Not enough data for conclusions. Repeat the full check.")
        }
        val verdict = when {
            problem || result.error != null -> Verdict.PROBLEM
            result.stopped || !positive -> Verdict.WARN
            else -> Verdict.OK
        }
        return Analysis(notes.distinct(), verdict)
    }

    private data class Jump(val fromHop: Int, val fromAddress: String, val toHop: Int, val toAddress: String, val deltaMs: Double)

    private fun largestJump(hops: List<HopRow>): Jump? {
        val withAvg = hops.mapNotNull { hop -> hop.avgMs?.let { hop to it } }
        var best: Jump? = null
        for (index in 1 until withAvg.size) {
            val previous = withAvg[index - 1]
            val current = withAvg[index]
            val delta = current.second - previous.second
            if (delta >= 40 && current.second >= 50 && (best == null || delta > best.deltaMs)) {
                best = Jump(previous.first.hop, previous.first.address, current.first.hop, current.first.address, delta)
            }
        }
        return best
    }
}
