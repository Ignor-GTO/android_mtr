package dev.netmtr.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.netmtr.app.probe.DnsResult
import dev.netmtr.app.probe.HopRow
import dev.netmtr.app.probe.Hosts
import dev.netmtr.app.probe.LanScanner
import dev.netmtr.app.probe.LanSurvey
import dev.netmtr.app.probe.HttpResult
import dev.netmtr.app.probe.MtrEngine
import dev.netmtr.app.probe.NetChecks
import dev.netmtr.app.probe.NetworkInfo
import dev.netmtr.app.probe.NetworkSnapshot
import dev.netmtr.app.probe.PdfReport
import dev.netmtr.app.probe.PingClient
import dev.netmtr.app.probe.PingSummary
import dev.netmtr.app.probe.ProbeException
import dev.netmtr.app.probe.Conclusions
import dev.netmtr.app.probe.ChannelLevel
import dev.netmtr.app.probe.Redact
import dev.netmtr.app.probe.tr
import dev.netmtr.app.probe.AppLanguage
import dev.netmtr.app.probe.Lang
import dev.netmtr.app.history.HistoryEntry
import dev.netmtr.app.history.HistoryStore
import dev.netmtr.app.probe.Ipv6Check
import dev.netmtr.app.probe.MtuCheck
import dev.netmtr.app.probe.PathChecks
import dev.netmtr.app.probe.ReportText
import dev.netmtr.app.probe.RouteBind
import dev.netmtr.app.probe.SpeedResult
import dev.netmtr.app.probe.SpeedTest
import dev.netmtr.app.probe.TcpResult
import dev.netmtr.app.probe.TelegramReport
import dev.netmtr.app.probe.TestMode
import dev.netmtr.app.probe.TestResult
import dev.netmtr.app.probe.TextFormat
import dev.netmtr.app.probe.WifiSurvey
import dev.netmtr.app.probe.WifiSurveyor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

enum class RunPhase {
    IDLE,
    NETWORK,
    WIFI,
    EDGE,
    GATEWAY,
    PING,
    MTR,
    SPEED,
    LAN,
}

private fun idleStatus() = tr(
    "Укажите адрес и запустите проверку. Отчёт никуда не уходит, пока вы сами его не отправите.",
    "Enter an address and start a check. The report goes nowhere until you send it yourself.",
)

data class UiState(
    val host: String = "8.8.8.8",
    val cycles: Int = 100,
    val maxHops: Int = 20,
    val timeoutSec: Int = 2,
    val pingCount: Int = 50,
    val intervalTenths: Int = 10,
    val pingSize: Int = 64,
    val maxHosts: Int = 60,
    val resolveNames: Boolean = false,
    val hidePrivate: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val running: Boolean = false,
    val status: String = idleStatus(),
    val progress: Float? = null,
    val info: List<String> = emptyList(),
    val hops: List<HopRow> = emptyList(),
    val pingSummary: PingSummary? = null,
    val gatewayPing: PingSummary? = null,
    val conclusions: List<String> = emptyList(),
    val verdict: dev.netmtr.app.probe.Verdict? = null,
    val speed: SpeedResult? = null,
    val wifi: WifiSurvey? = null,
    val lan: LanSurvey? = null,
    val report: String? = null,
    val error: String? = null,
    val phase: RunPhase = RunPhase.IDLE,
)

private const val MIN_INTERVAL_TENTHS = 5
const val MAX_PING_COUNT = 500

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ping = PingClient()
    private val mtr = MtrEngine(ping)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(loadSettings())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null
    private var lastResult: TestResult? = null
    private val history = HistoryStore(app)
    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val historyEntries: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    init {
        refreshHistory()
    }

    fun refreshHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            _history.value = runCatching { history.list() }.getOrDefault(emptyList())
        }
    }

    suspend fun historyText(id: String): String? = withContext(Dispatchers.IO) { history.text(id) }

    suspend fun historyShare(id: String): Triple<String, String, Uri>? = withContext(Dispatchers.IO) {
        val text = history.text(id) ?: return@withContext null
        val caption = history.caption(id) ?: text
        val pdf = history.pdfUri(id) ?: return@withContext null
        Triple(text, caption, pdf)
    }

    fun deleteHistory(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            history.delete(id)
            _history.value = history.list()
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            history.clear()
            _history.value = emptyList()
        }
    }

    fun setHost(value: String) {
        if (_state.value.running) return
        _state.update { it.copy(host = value.take(253), error = null) }
        saveSettings()
    }

    fun setCycles(value: Int) = setNumber { it.copy(cycles = value.coerceIn(10, 200)) }
    fun setMaxHops(value: Int) = setNumber { it.copy(maxHops = value.coerceIn(1, 40)) }
    fun setTimeout(value: Int) = setNumber { it.copy(timeoutSec = value.coerceIn(1, 5)) }
    fun setPingCount(value: Int) = setNumber { it.copy(pingCount = value.coerceIn(1, MAX_PING_COUNT)) }
    fun setIntervalTenths(value: Int) = setNumber { it.copy(intervalTenths = value.coerceIn(MIN_INTERVAL_TENTHS, 50)) }
    fun setPingSize(value: Int) = setNumber { it.copy(pingSize = value.coerceIn(32, 1472)) }
    fun setMaxHosts(value: Int) = setNumber { it.copy(maxHosts = value.coerceIn(10, 200)) }
    fun setResolveNames(value: Boolean) = setNumber { it.copy(resolveNames = value) }
    fun setHidePrivate(value: Boolean) = setNumber { it.copy(hidePrivate = value) }

    /** Язык меняется сразу: подписи интерфейса пересобираются, новые отчёты выходят на выбранном языке. */
    fun setLanguage(value: AppLanguage) {
        if (_state.value.running) return
        Lang.apply(value)
        _state.update {
            val idle = it.phase == RunPhase.IDLE && it.report == null
            it.copy(language = value, status = if (idle) idleStatus() else it.status)
        }
        saveSettings()
    }

    /** Подключение лимитное (обычно мобильная сеть): замер скорости тратит трафик. */
    fun isMetered(): Boolean {
        val connectivity = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        return connectivity?.isActiveNetworkMetered == true
    }

    private fun loadSettings(): UiState {
        val language = prefs.getString("language", null)
            ?.let { saved -> AppLanguage.entries.firstOrNull { it.name == saved } }
            ?: AppLanguage.SYSTEM
        Lang.apply(language)
        val defaults = UiState(language = language)
        return defaults.copy(
            host = prefs.getString("host", null) ?: defaults.host,
            cycles = prefs.getInt("cycles", defaults.cycles).coerceIn(10, 200),
            maxHops = prefs.getInt("maxHops", defaults.maxHops).coerceIn(1, 40),
            timeoutSec = prefs.getInt("timeoutSec", defaults.timeoutSec).coerceIn(1, 5),
            pingCount = prefs.getInt("pingCount", defaults.pingCount).coerceIn(1, MAX_PING_COUNT),
            intervalTenths = prefs.getInt("intervalTenths", defaults.intervalTenths).coerceIn(MIN_INTERVAL_TENTHS, 50),
            pingSize = prefs.getInt("pingSize", defaults.pingSize).coerceIn(32, 1472),
            maxHosts = prefs.getInt("maxHosts", defaults.maxHosts).coerceIn(10, 200),
            resolveNames = prefs.getBoolean("resolveNames", defaults.resolveNames),
            hidePrivate = prefs.getBoolean("hidePrivate", defaults.hidePrivate),
        )
    }

    private fun saveSettings() {
        val current = _state.value
        prefs.edit()
            .putString("host", current.host)
            .putInt("cycles", current.cycles)
            .putInt("maxHops", current.maxHops)
            .putInt("timeoutSec", current.timeoutSec)
            .putInt("pingCount", current.pingCount)
            .putInt("intervalTenths", current.intervalTenths)
            .putInt("pingSize", current.pingSize)
            .putInt("maxHosts", current.maxHosts)
            .putBoolean("resolveNames", current.resolveNames)
            .putBoolean("hidePrivate", current.hidePrivate)
            .putString("language", current.language.name)
            .apply()
    }

    fun runFull() = launch(TestMode.FULL) { draft -> runFull(draft) }
    fun runMtr() = launch(TestMode.MTR) { draft -> runPath(draft, cycles = _state.value.cycles) }
    fun runTrace() = launch(TestMode.TRACE) { draft -> runPath(draft, cycles = 1) }
    fun runPing() = launch(TestMode.PING) { draft -> runPing(draft) }
    fun runSpeed() = launch(TestMode.SPEED) { draft -> runSpeed(draft) }
    fun runWifi() = launch(TestMode.WIFI) { draft -> runWifiSurvey(draft) }
    fun runLan() = launch(TestMode.LAN) { draft -> runLanScan(draft) }

    fun stop() {
        job?.cancel()
    }

    fun newCheck() {
        if (_state.value.running) return
        lastResult = null
        _state.update {
            it.copy(
                report = null,
                hops = emptyList(),
                pingSummary = null,
                gatewayPing = null,
                conclusions = emptyList(),
                verdict = null,
                speed = null,
                wifi = null,
                lan = null,
                info = emptyList(),
                error = null,
                progress = null,
                phase = RunPhase.IDLE,
                status = idleStatus(),
            )
        }
    }

    fun telegramText(): String? = lastResult?.let(TelegramReport::build)

    suspend fun writePdf(uri: Uri) {
        val result = lastResult ?: error(tr("Сначала выполните проверку", "Run a check first"))
        withContext(Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openOutputStream(uri)
                ?: error(tr("Не удалось открыть файл", "Could not open the file"))
            stream.use { PdfReport.write(result, it) }
        }
    }

    suspend fun sharePdfUri(): Uri = withContext(Dispatchers.IO) {
        val result = lastResult ?: error(tr("Сначала выполните проверку", "Run a check first"))
        val app = getApplication<Application>()
        val dir = java.io.File(app.cacheDir, "reports").apply { mkdirs() }
        val file = java.io.File(dir, "SpectrIT-NetMTR-2.pdf")
        file.outputStream().use { PdfReport.write(result, it) }
        androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", file)
    }

    private fun setNumber(block: (UiState) -> UiState) {
        if (_state.value.running) return
        _state.update(block)
        saveSettings()
    }

    private fun launch(mode: TestMode, block: suspend (Draft) -> Unit) {
        if (_state.value.running) return
        val host = Hosts.normalize(_state.value.host)
        if (host == null) {
            _state.update { it.copy(error = tr("Введите IP или домен без пробелов и служебных символов.", "Enter an IP or domain without spaces or special characters.")) }
            return
        }
        val draft = Draft(mode, host)
        saveSettings()
        _state.update {
            it.copy(
                running = true,
                host = host,
                error = null,
                report = null,
                hops = emptyList(),
                pingSummary = null,
                gatewayPing = null,
                conclusions = emptyList(),
                speed = null,
                wifi = null,
                lan = null,
                info = emptyList(),
                progress = null,
                phase = when (mode) {
                    TestMode.WIFI -> RunPhase.WIFI
                    TestMode.LAN -> RunPhase.LAN
                    TestMode.MTR, TestMode.TRACE -> RunPhase.MTR
                    TestMode.SPEED -> RunPhase.SPEED
                    else -> RunPhase.NETWORK
                },
                status = tr("Запуск…", "Starting…"),
            )
        }
        job?.cancel()
        job = viewModelScope.launch {
            val lock = wakeLock()
            var held = false
            ProbeService.start(getApplication(), tr("Идёт проверка: ${mode.title}", "Checking: ${mode.title}"))
            try {
                lock.acquire(90 * 60 * 1000L)
                held = true
                block(draft)
                publish(draft, stopped = false)
            } catch (cancelled: CancellationException) {
                publish(draft, stopped = true)
                throw cancelled
            } catch (error: Exception) {
                draft.error = error.message ?: tr("Неизвестная ошибка", "Unknown error")
                publish(draft, stopped = false)
            } finally {
                if (held && lock.isHeld) lock.release()
                ProbeService.stop(getApplication())
                _state.update { current -> current.copy(running = false) }
            }
        }
    }

    private suspend fun runFull(draft: Draft) {
        val settings = _state.value
        draft.cycles = settings.cycles
        draft.maxHops = settings.maxHops
        draft.timeoutSec = settings.timeoutSec
        _state.update { it.copy(phase = RunPhase.NETWORK, status = tr("Сеть…", "Network…")) }
        captureNetwork(draft)
        runWifiSurvey(draft)
        runLanScan(draft)
        _state.update { it.copy(phase = RunPhase.EDGE, status = tr("DNS, веб и внешний адрес…", "DNS, web and public address…"), progress = null) }
        val direct = directNetwork()
        coroutineScope {
            val edgeTask = async { NetChecks.edge(direct) }
            val names = buildList {
                add("google.com")
                add("cloudflare.com")
                if (!Hosts.isIp(draft.host)) add(draft.host)
            }
            val dnsTask = async { names.map { NetChecks.dns(it, direct) } + NetChecks.dnsUncached(direct) }
            val ispTask = async { NetChecks.isp(direct) }
            val httpTask = async { NetChecks.httpGenerate204(direct) }
            val tcpTask = async { NetChecks.tcp(draft.host, network = direct) }
            val edge = edgeTask.await()
            draft.publicIp = edge.ip
            draft.colo = edge.colo
            draft.location = edge.location
            draft.dns += dnsTask.await()
            draft.http = httpTask.await()
            draft.tcp = tcpTask.await()
            draft.isp = ispTask.await()
        }
        refreshInfo(draft)
        _state.update { it.copy(phase = RunPhase.EDGE, status = tr("IPv6 и MTU…", "IPv6 and MTU…"), progress = null) }
        draft.ipv6 = PathChecks.ipv6(ping, draft.network?.hasIpv6 == true)
        draft.mtu = offVpn { bind -> PathChecks.mtu(ping, bind) }
        refreshInfo(draft)

        val gateway = draft.network?.gateway
        if (gateway != null) {
            _state.update { it.copy(phase = RunPhase.GATEWAY, progress = 0f, status = tr("Пинг шлюза $gateway", "Gateway ping $gateway")) }
            try {
                draft.gatewayPing = offVpn { bind -> ping.pingMany(gateway, count = settings.pingCount, timeoutSec = settings.timeoutSec, payloadBytes = settings.pingSize, bind = bind, intervalSec = settings.intervalTenths / 10.0) { summary ->
                    draft.gatewayPing = summary
                    _state.update {
                        it.copy(
                            pingSummary = summary,
                            gatewayPing = summary,
                            phase = RunPhase.GATEWAY,
                            progress = (summary.transmitted.toFloat() / settings.pingCount.coerceAtLeast(1)).coerceIn(0f, 1f),
                            status = tr("Пинг шлюза: ${summary.received} из ${summary.transmitted}", "Gateway ping: ${summary.received} of ${summary.transmitted}"),
                        )
                    }
                } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                draft.remarks += tr("Шлюз не пингуется: ${error.message ?: "ошибка"}", "Gateway does not answer ping: ${error.message ?: "error"}")
            }
        }
        refreshInfo(draft)
        _state.update { it.copy(phase = RunPhase.PING, progress = 0f, pingSummary = null, status = tr("Пинг ${draft.host}", "Ping ${draft.host}")) }
        try {
            draft.targetPing = pingTarget(draft, settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Цель может не отвечать на ICMP. MTR и скорость всё равно нужны.
            draft.remarks += tr("Пинг цели не выполнился: ${error.message ?: "ошибка"}", "Target ping failed: ${error.message ?: "error"}")
        }
        noteLocalEcho(draft)
        refreshInfo(draft)
        var pathError: String? = null
        try {
            runPath(draft, settings.cycles)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            pathError = error.message ?: tr("Ошибка трассировки", "Trace error")
        }
        if (draft.network?.metered == true) {
            draft.remarks += tr("Замер скорости пропущен: подключение лимитное. Запустите «Скорость» отдельно, если трафик не жалко.", "Speed test skipped: the connection is metered. Run «Speed» separately if traffic is not a concern.")
            refreshInfo(draft)
        } else {
            runSpeed(draft)
        }
        if (pathError != null) throw ProbeException(pathError)
    }

    private suspend fun pingTarget(draft: Draft, settings: UiState): PingSummary {
        return offVpn { bind ->
            ping.pingMany(draft.host, settings.pingCount, settings.timeoutSec, settings.pingSize, bind = bind, intervalSec = settings.intervalTenths / 10.0) { summary ->
            draft.targetPing = summary
            _state.update {
                it.copy(
                    pingSummary = summary,
                    phase = RunPhase.PING,
                    progress = (summary.transmitted.toFloat() / settings.pingCount.coerceAtLeast(1)).coerceIn(0f, 1f),
                    status = tr("Пинг цели: ${summary.received} из ${summary.transmitted}", "Target ping: ${summary.received} of ${summary.transmitted}"),
                )
            }
            }
        }
    }

    private suspend fun runPing(draft: Draft) {
        val settings = _state.value
        draft.timeoutSec = settings.timeoutSec
        captureNetwork(draft)
        _state.update { it.copy(phase = RunPhase.PING, progress = 0f, status = tr("Пинг ${draft.host}", "Ping ${draft.host}")) }
        draft.targetPing = offVpn { bind ->
            ping.pingMany(draft.host, settings.pingCount, settings.timeoutSec, settings.pingSize, bind = bind, intervalSec = settings.intervalTenths / 10.0) { summary ->
            draft.targetPing = summary
            _state.update {
                it.copy(
                    pingSummary = summary,
                    phase = RunPhase.PING,
                    progress = (summary.transmitted.toFloat() / settings.pingCount.coerceAtLeast(1)).coerceIn(0f, 1f),
                    status = tr("Пинг: ${summary.received} из ${summary.transmitted}", "Ping: ${summary.received} of ${summary.transmitted}"),
                )
            }
            }
        }
        noteLocalEcho(draft)
    }

    private suspend fun runWifiSurvey(draft: Draft) {
        if (draft.network == null) captureNetwork(draft)
        _state.update { it.copy(phase = RunPhase.WIFI, progress = null, status = tr("Сканирование частот Wi‑Fi…", "Scanning Wi‑Fi channels…")) }
        val survey = try {
            WifiSurveyor.collect(getApplication())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            WifiSurvey.failed(error.message ?: tr("Не удалось просканировать Wi‑Fi", "Could not scan Wi‑Fi"))
        }
        draft.wifi = survey
        _state.update { it.copy(wifi = survey) }
        refreshInfo(draft)
    }

    private suspend fun runLanScan(draft: Draft) {
        if (draft.network == null) captureNetwork(draft)
        _state.update { it.copy(phase = RunPhase.LAN, progress = 0f, status = tr("Поиск устройств в сети…", "Looking for devices on the network…")) }
        val survey = try {
            LanScanner(ping).collect(getApplication()) { progress ->
                draft.lan = progress
                _state.update {
                    it.copy(
                        lan = progress,
                        phase = RunPhase.LAN,
                        progress = progress.scanned.toFloat() / progress.planned.coerceAtLeast(1),
                        status = tr("Устройства: ${progress.scanned} из ${progress.planned}, найдено ${progress.devices.size}", "Devices: ${progress.scanned} of ${progress.planned}, found ${progress.devices.size}"),
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            LanSurvey.failed(error.message ?: tr("Не удалось найти устройства", "Could not find devices"))
        }
        draft.lan = survey
        _state.update { it.copy(lan = survey, phase = RunPhase.LAN) }
        refreshInfo(draft)
    }

    private suspend fun runSpeed(draft: Draft) {
        if (draft.network == null) captureNetwork(draft)
        _state.update { it.copy(phase = RunPhase.SPEED, progress = null, status = tr("Замер скорости…", "Measuring speed…")) }
        val speed = SpeedTest.measure(directNetwork()) { status ->
            _state.update { it.copy(phase = RunPhase.SPEED, status = status, progress = null) }
        }
        draft.speed = speed
        _state.update { it.copy(speed = speed) }
        refreshInfo(draft)
    }

    private suspend fun runPath(draft: Draft, cycles: Int) {
        val settings = _state.value
        draft.cycles = cycles
        draft.maxHops = settings.maxHops
        draft.timeoutSec = settings.timeoutSec
        draft.intervalSec = settings.intervalTenths / 10.0
        draft.pingBytes = settings.pingSize
        draft.hostCache = settings.maxHosts
        draft.resolveNames = settings.resolveNames
        if (draft.network == null) captureNetwork(draft)
        _state.update { it.copy(phase = RunPhase.MTR, status = tr("Калибровка задержки…", "Calibrating latency…"), progress = 0f) }
        val hops = offVpn { bind -> mtr.run(
            host = draft.host,
            cycles = cycles,
            maxHops = settings.maxHops,
            timeoutSec = settings.timeoutSec,
            intervalMs = settings.intervalTenths * 100L,
            payloadBytes = settings.pingSize,
            resolveNames = settings.resolveNames,
            maxHosts = settings.maxHosts,
            bind = bind,
        ) { progress ->
            // Копим строки сразу: при остановке или ошибке они попадут в отчёт.
            draft.hops = progress.hops
            val fraction = (
                (progress.cycle - 1) + progress.ttl.toFloat() / progress.limit.coerceAtLeast(1)
                ) / progress.cycles.coerceAtLeast(1)
            _state.update {
                it.copy(
                    hops = progress.hops,
                    phase = RunPhase.MTR,
                    progress = fraction.coerceIn(0f, 1f),
                    status = tr("MTR: цикл ${progress.cycle} из ${progress.cycles}, прыжок ${progress.ttl}", "MTR: cycle ${progress.cycle} of ${progress.cycles}, hop ${progress.ttl}"),
                )
            }
        }
        }
        _state.update { it.copy(status = tr("Определяю сети по прыжкам…", "Looking up networks per hop…")) }
        val named = runCatching { NetChecks.withAsn(hops, directNetwork()) }.getOrDefault(hops)
        draft.hops = named
        draft.overheadMs = ping.overheadMs
        draft.overheadApplied = ping.overheadApplied
        _state.update { it.copy(hops = named) }
        noteLocalEcho(draft)
    }

    private fun directNetwork(): Network? {
        val connectivity = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        return RouteBind.direct(connectivity)?.network
    }

    private suspend fun <T> offVpn(block: suspend (String?) -> T): T {
        val connectivity = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        val direct = RouteBind.direct(connectivity)
        val bound = direct != null && connectivity.bindProcessToNetwork(direct.network)
        try {
            return block(direct?.ipv4)
        } finally {
            if (bound) connectivity.bindProcessToNetwork(null)
        }
    }

    private fun noteLocalEcho(draft: Draft) {
        if (draft.localEchoNoted) return
        if (Hosts.isPrivate(draft.host)) return
        val pingFast = draft.targetPing?.avgMs?.let { it < 2.0 } == true
        val hop = draft.hops.singleOrNull()
        val hopFast = hop != null && hop.reachedTarget && (hop.avgMs ?: 99.0) < 2.0
        if (!pingFast && !hopFast) return
        val shown = draft.targetPing?.avgMs ?: hop?.avgMs
        draft.localEchoNoted = true
        draft.remarks += tr("Ответ слишком быстрый: около ${TextFormat.ms(shown)} мс. До узла в интернете так не доходят, это ответ VPN или локальной службы.", "Reply too fast: about ${TextFormat.ms(shown)} ms. A host on the internet cannot answer that quickly, this is a VPN or a local service replying.")
    }

    private fun captureNetwork(draft: Draft) {
        val snapshot = NetworkInfo.collect(getApplication())
        draft.network = snapshot
        refreshInfo(draft)
        _state.update { it.copy(status = tr("Сеть: ${snapshot.networkType}", "Network: ${snapshot.networkType}")) }
    }

    private fun refreshInfo(draft: Draft) {
        val lines = mutableListOf<String>()
        draft.network?.let { network ->
            val wifi = network.ssid?.let { " · $it" }.orEmpty()
            lines += tr("Сеть: ${network.networkType}$wifi", "Network: ${network.networkType}$wifi")
            lines += tr("Шлюз: ${network.gateway ?: "не определён"}", "Gateway: ${network.gateway ?: "unknown"}")
            if (network.dnsServers.isNotEmpty()) {
                lines += tr("DNS серверы: ${network.dnsServers.joinToString(", ")}", "DNS servers: ${network.dnsServers.joinToString(", ")}")
            }
        }
        draft.publicIp?.let { ip ->
            val extra = listOfNotNull(draft.location, draft.colo).joinToString(" · ")
            lines += if (extra.isBlank()) tr("Внешний IP: $ip", "Public IP: $ip") else tr("Внешний IP: $ip ($extra)", "Public IP: $ip ($extra)")
        }
        draft.isp?.let { lines += tr("Провайдер: $it", "Provider: $it") }
        draft.network?.wifiRssi?.let { rssi ->
            val link = draft.network?.wifiLinkMbps?.let { tr(", $it Мбит/с", ", $it Mbps") }.orEmpty()
            lines += tr("Сигнал Wi‑Fi: $rssi дБм$link", "Wi‑Fi signal: $rssi dBm$link")
        }
        draft.network?.cellDbm?.let { lines += tr("Сигнал мобильной сети: $it дБм", "Mobile signal: $it dBm") }
        draft.ipv6?.let { check ->
            lines += "IPv6: " + when {
                !check.hasAddress -> tr("нет адреса", "no address")
                check.ping != null -> tr("работает, потери ${TextFormat.pct(check.ping.lossPercent)}", "works, loss ${TextFormat.pct(check.ping.lossPercent)}")
                else -> check.error ?: tr("не отвечает", "no reply")
            }
        }
        draft.mtu?.let { check ->
            lines += tr("MTU пути: ", "Path MTU: ") + (check.pathMtu?.toString() ?: check.error ?: "—")
        }
        draft.dns.forEach { item ->
            lines += if (item.error != null) {
                "DNS ${item.name}: ${item.error}"
            } else {
                tr("DNS ${item.name}: ${item.elapsedMs} мс → ${item.addresses.firstOrNull() ?: "—"}", "DNS ${item.name}: ${item.elapsedMs} ms → ${item.addresses.firstOrNull() ?: "—"}")
            }
        }
        draft.http?.let { http ->
            lines += if (http.error != null) tr("Веб: ${http.error}", "Web: ${http.error}") else tr("Веб: код ${http.code} за ${http.elapsedMs} мс", "Web: code ${http.code} in ${http.elapsedMs} ms")
        }
        draft.tcp?.let { tcp ->
            lines += if (tcp.error == null) tr("TCP 443: ${tcp.elapsedMs} мс", "TCP 443: ${tcp.elapsedMs} ms") else "TCP 443: ${tcp.error}"
        }
        draft.gatewayPing?.let { summary ->
            lines += tr("Шлюз ${summary.target}: потери ${TextFormat.pct(summary.lossPercent)}, средняя ${TextFormat.msUnit(summary.avgMs)}", "Gateway ${summary.target}: loss ${TextFormat.pct(summary.lossPercent)}, average ${TextFormat.msUnit(summary.avgMs)}")
        }
        draft.speed?.let { speed ->
            lines += tr("Скорость: ↓ ${TextFormat.mbps(speed.downloadMbps)} · ↑ ${TextFormat.mbps(speed.uploadMbps)}", "Speed: ↓ ${TextFormat.mbps(speed.downloadMbps)} · ↑ ${TextFormat.mbps(speed.uploadMbps)}")
            lines += tr("Пинг при замере, мс: ${TextFormat.latencyMs(speed.pingMs)} · ↓ ${TextFormat.latencyMs(speed.downloadLatencyMs)} · ↑ ${TextFormat.latencyMs(speed.uploadLatencyMs)}", "Ping during test, ms: ${TextFormat.latencyMs(speed.pingMs)} · ↓ ${TextFormat.latencyMs(speed.downloadLatencyMs)} · ↑ ${TextFormat.latencyMs(speed.uploadLatencyMs)}")
        }
        draft.lan?.let { survey ->
            if (survey.error != null) {
                lines += tr("Устройства: ${survey.error}", "Devices: ${survey.error}")
            } else {
                lines += tr("Устройства в сети: ${survey.devices.size}", "Devices on the network: ${survey.devices.size}")
            }
        }
        draft.wifi?.let { survey ->
            lines += survey.routerLine()
            if (survey.error == null) {
                val busy = survey.channels.filter { it.level == ChannelLevel.BUSY }
                val free = survey.channels.filter { it.frequencyMhz < 3000 && it.level == ChannelLevel.FREE }
                lines += tr("Нагружены: ${busy.joinToString { "канал ${it.channel} (${it.band})" }.ifBlank { "нет" }}", "Busy: ${busy.joinToString { "channel ${it.channel} (${it.band})" }.ifBlank { "none" }}")
                lines += tr("Свободны 2.4 ГГц: ${free.joinToString { it.channel.toString() }.ifBlank { "нет" }}", "Free 2.4 GHz: ${free.joinToString { it.channel.toString() }.ifBlank { "none" }}")
            }
        }
        lines += draft.remarks
        _state.update { it.copy(info = lines) }
    }

    private fun publish(draft: Draft, stopped: Boolean) {
        val full = draft.toResult(stopped, BuildConfig.VERSION_NAME)
        // На экране показываем всё, а в отправляемый отчёт — по настройке приватности.
        val result = if (_state.value.hidePrivate) Redact.apply(full) else full
        val analysis = Conclusions.analyze(full)
        lastResult = result
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { history.save(result) }
            _history.value = runCatching { history.list() }.getOrDefault(_history.value)
        }
        _state.update {
            it.copy(
                report = ReportText.build(result),
                conclusions = analysis.notes,
                verdict = analysis.verdict,
                gatewayPing = full.gatewayPing ?: it.gatewayPing,
                hops = result.hops.ifEmpty { it.hops },
                pingSummary = result.targetPing ?: it.pingSummary,
                speed = result.speed ?: it.speed,
                wifi = full.wifi ?: it.wifi,
                lan = full.lan ?: it.lan,
                info = it.info,
                error = result.error,
                progress = 1f,
                phase = RunPhase.IDLE,
                status = when {
                    stopped -> tr("Остановлено. Частичный отчёт можно отправить.", "Stopped. The partial report can be sent.")
                    result.error != null -> tr("Проверка закончилась с ошибкой. Отчёт всё равно можно отправить.", "The check ended with an error. The report can still be sent.")
                    else -> tr("Готово. Отправьте отчёт администратору.", "Done. Send the report to your administrator.")
                },
            )
        }
    }

    private fun wakeLock(): PowerManager.WakeLock {
        val power = getApplication<Application>().getSystemService(PowerManager::class.java)
        return power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "netmtr:probe").apply {
            setReferenceCounted(false)
        }
    }

    private class Draft(val mode: TestMode, val host: String) {
        val startedAt: ZonedDateTime = ZonedDateTime.now()
        var network: NetworkSnapshot? = null
        var publicIp: String? = null
        var colo: String? = null
        var location: String? = null
        val dns = mutableListOf<DnsResult>()
        var http: HttpResult? = null
        var tcp: TcpResult? = null
        @Volatile var gatewayPing: PingSummary? = null
        @Volatile var targetPing: PingSummary? = null
        @Volatile var hops: List<HopRow> = emptyList()
        var cycles: Int? = null
        var maxHops: Int? = null
        var timeoutSec: Int? = null
        var overheadMs: Double? = null
        var overheadApplied: Boolean = false
        var error: String? = null
        val remarks = mutableListOf<String>()
        var speed: SpeedResult? = null
        var intervalSec: Double? = null
        var pingBytes: Int? = null
        var hostCache: Int? = null
        var resolveNames: Boolean? = null
        @Volatile var wifi: WifiSurvey? = null
        @Volatile var lan: LanSurvey? = null
        var isp: String? = null
        var localEchoNoted = false
        var ipv6: Ipv6Check? = null
        var mtu: MtuCheck? = null

        fun toResult(stopped: Boolean, version: String): TestResult {
            return TestResult(
                mode = mode,
                startedAt = startedAt,
                finishedAt = ZonedDateTime.now(),
                host = host,
                appVersion = version,
                network = network,
                publicIp = publicIp,
                colo = colo,
                location = location,
                dns = dns.toList(),
                http = http,
                tcp = tcp,
                gatewayPing = gatewayPing,
                targetPing = targetPing,
                hops = hops,
                cycles = cycles,
                maxHops = maxHops,
                timeoutSec = timeoutSec,
                overheadMs = overheadMs,
                overheadApplied = overheadApplied,
                stopped = stopped,
                error = error,
                remarks = remarks.toList(),
                speed = speed,
                intervalSec = intervalSec,
                pingBytes = pingBytes,
                hostCache = hostCache,
                resolveNames = resolveNames,
                wifi = wifi,
                lan = lan,
                isp = isp,
                ipv6 = ipv6,
                mtu = mtu,
            )
        }
    }
}
