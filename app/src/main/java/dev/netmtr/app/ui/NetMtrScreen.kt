package dev.netmtr.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.netmtr.app.BuildConfig
import dev.netmtr.app.MainViewModel
import dev.netmtr.app.RunPhase
import dev.netmtr.app.probe.ChannelLevel
import dev.netmtr.app.probe.tr
import dev.netmtr.app.probe.AppLanguage
import dev.netmtr.app.probe.ChannelLoad
import dev.netmtr.app.probe.HopRow
import dev.netmtr.app.probe.Hosts
import dev.netmtr.app.probe.LanIdentity
import dev.netmtr.app.probe.LanSurvey
import dev.netmtr.app.probe.PingSummary
import dev.netmtr.app.probe.SpeedResult
import dev.netmtr.app.probe.TextFormat
import dev.netmtr.app.probe.WifiSurvey
import dev.netmtr.app.ui.theme.Spectr
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val presets = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9", "dns.google")
private val cardShape = RoundedCornerShape(20.dp)

@Composable
private fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        content = content,
    )
}

@Composable
internal fun HeroPanel(eyebrow: String, title: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Brush.horizontalGradient(listOf(Spectr.indigo500, Spectr.purple)))
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(eyebrow, color = Spectr.indigo100, style = MaterialTheme.typography.labelLarge)
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text(detail, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ActionTile(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(16.dp),
        border = ButtonDefaults.outlinedButtonBorder(enabled = true),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    ) {
        Text(title, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun NetMtrScreen(viewModel: MainViewModel = viewModel()) {
    val language = viewModel.state.collectAsStateWithLifecycle().value.language
    // Строки берутся через tr() в момент отрисовки; при смене языка экран собирается заново.
    key(language) { NetMtrContent(viewModel) }
}

@Composable
private fun NetMtrContent(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    var pendingWifiAction by rememberSaveable { mutableStateOf("") }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    var askStop by remember { mutableStateOf(false) }
    var explainWifi by remember { mutableStateOf(false) }
    var confirmSpeed by remember { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var openedReport by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val historyEntries by viewModel.historyEntries.collectAsStateWithLifecycle()
    val inHistory = showHistory && !state.running && state.report == null
    fun shareFromHistory(id: String) {
        scope.launch {
            try {
                val shared = viewModel.historyShare(id)
                if (shared == null) {
                    snackbar.showSnackbar(tr("Отчёт не найден", "Report not found"))
                } else {
                    shareReport(context, shared.first, shared.second, "Spectr IT NetMTR-2", shared.third)
                }
            } catch (_: ActivityNotFoundException) {
                snackbar.showSnackbar(tr("Нет приложения, чтобы отправить отчёт", "No app to send the report"))
            }
        }
    }
    BackHandler(enabled = inHistory) {
        if (openedReport != null) openedReport = null else showHistory = false
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Очистить историю?", "Clear history?")) },
            text = { Text(tr("Все сохранённые отчёты будут удалены с телефона.", "All saved reports will be deleted from this phone.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearHistory()
                }) { Text(tr("Очистить", "Clear")) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    fun runPending() {
        when (pendingWifiAction) {
            "full" -> viewModel.runFull()
            "wifi" -> viewModel.runWifi()
            "lan" -> viewModel.runLan()
        }
    }
    val askWifi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        runPending()
    }
    // На Android 13+ без этого разрешения уведомление «Идёт проверка» не видно в шторке.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun withWifi(action: String) {
        pendingWifiAction = action
        if (hasWifiPermission(context)) runPending() else explainWifi = true
    }

    // «Назад» во время проверки не должен молча её убивать.
    BackHandler(enabled = state.running) { askStop = true }
    BackHandler(enabled = !state.running && state.report != null) {
        detailsOpen = false
        viewModel.newCheck()
    }

    if (askStop) {
        AlertDialog(
            onDismissRequest = { askStop = false },
            title = { Text(tr("Остановить проверку?", "Stop the check?")) },
            text = { Text(tr("Собранные данные останутся, их можно будет отправить частичным отчётом.", "Collected data is kept and can be sent as a partial report.")) },
            confirmButton = {
                TextButton(onClick = {
                    askStop = false
                    viewModel.stop()
                }) { Text(tr("Остановить", "Stop")) }
            },
            dismissButton = { TextButton(onClick = { askStop = false }) { Text(tr("Продолжить", "Continue")) } },
        )
    }
    if (explainWifi) {
        AlertDialog(
            onDismissRequest = { explainWifi = false },
            title = { Text(tr("Доступ к Wi‑Fi", "Wi‑Fi access")) },
            text = {
                Text(
                    tr("Чтобы увидеть соседние сети, каналы и имя вашей сети, Android требует разрешение ", "To see nearby networks, channels and your network name, Android requires the ") +
                        tr("«Устройства поблизости» или геолокацию. Приложение не сохраняет и не отправляет ваше местоположение.", "«Nearby devices» or location permission. The app does not store or send your location."),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explainWifi = false
                    askWifi.launch(wifiPermissions())
                }) { Text(tr("Разрешить", "Allow")) }
            },
            dismissButton = {
                TextButton(onClick = {
                    explainWifi = false
                    runPending()
                }) { Text(tr("Без этого", "Not now")) }
            },
        )
    }
    if (confirmSpeed) {
        AlertDialog(
            onDismissRequest = { confirmSpeed = false },
            title = { Text(tr("Лимитное подключение", "Metered connection")) },
            text = { Text(tr("Замер скорости скачает и отправит до 50 МБ. На мобильном интернете это может стоить денег.", "The speed test downloads and uploads up to 50 MB. On mobile data this may cost money.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSpeed = false
                    viewModel.runSpeed()
                }) { Text(tr("Замерить", "Measure")) }
            },
            dismissButton = { TextButton(onClick = { confirmSpeed = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                viewModel.writePdf(uri)
                snackbar.showSnackbar(tr("PDF сохранён", "PDF saved"))
            } catch (error: Exception) {
                snackbar.showSnackbar(error.message ?: tr("Не удалось сохранить PDF", "Could not save the PDF"))
            }
        }
    }

    DisposableEffect(state.running) {
        view.keepScreenOn = state.running
        onDispose { view.keepScreenOn = false }
    }

    val dark = isSystemInDarkTheme()
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    if (dark) {
                        listOf(Color(0xFF111827), Color(0xFF1F2937))
                    } else {
                        listOf(Color(0xFFEFF6FF), Color(0xFFE0E7FF))
                    },
                ),
            ),
    ) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Color.Transparent,
        topBar = {
            if (state.running) {
                RunStatusBar(state.status, state.progress)
            }
        },
        bottomBar = {
            Column(
                Modifier
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                    .navigationBarsPadding(),
            ) {
            when {
                inHistory -> {
                    val id = openedReport
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { if (id != null) openedReport = null else showHistory = false },
                            modifier = Modifier.weight(1f),
                        ) { Text(tr("Назад", "Back")) }
                        if (id != null) {
                            Button(onClick = { shareFromHistory(id) }, modifier = Modifier.weight(1f)) {
                                Text(tr("Отправить", "Send"))
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.deleteHistory(id)
                                    openedReport = null
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(tr("Удалить", "Delete")) }
                        }
                    }
                }
                state.running -> {
                    Button(
                        onClick = { askStop = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) { Text(tr("Остановить", "Stop")) }
                }
                state.report != null -> {
                    FinishedActions(
                        detailsOpen = detailsOpen,
                        onToggleDetails = { detailsOpen = !detailsOpen },
                        onNewCheck = {
                            detailsOpen = false
                            viewModel.newCheck()
                        },
                        onSend = {
                            val report = state.report ?: return@FinishedActions
                            val telegram = viewModel.telegramText() ?: report
                            scope.launch {
                                try {
                                    val pdf = viewModel.sharePdfUri()
                                    shareReport(context, report, telegram, "Spectr IT NetMTR-2 ${state.host}", pdf)
                                } catch (_: ActivityNotFoundException) {
                                    snackbar.showSnackbar(tr("Нет приложения, чтобы отправить отчёт", "No app to send the report"))
                                } catch (error: Exception) {
                                    snackbar.showSnackbar(error.message ?: tr("Не удалось отправить PDF", "Could not send the PDF"))
                                }
                            }
                        },
                        onSave = {
                            val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(LocalDateTime.now())
                            val safeHost = state.host.replace(Regex("[^A-Za-z0-9._-]"), "_")
                            savePdf.launch("SpectrIT-NetMTR-2-$safeHost-$stamp.pdf")
                        },
                    )
                }
            }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                inHistory -> {
                    val id = openedReport
                    if (id == null) {
                        HistoryList(historyEntries, onOpen = { openedReport = it }, onClear = { confirmClear = true })
                    } else {
                        HistoryReport(viewModel, id)
                    }
                }
                state.running -> LiveStage(state)
                state.report != null -> {
                    if (detailsOpen) FullReport(state) else BriefReport(state)
                }
                else -> SetupForm(
                    state = state,
                    viewModel = viewModel,
                    onFull = { withWifi("full") },
                    onWifi = { withWifi("wifi") },
                    onLan = { withWifi("lan") },
                    onSpeed = {
                        if (viewModel.isMetered()) confirmSpeed = true else viewModel.runSpeed()
                    },
                    historyCount = historyEntries.size,
                    onHistory = {
                        viewModel.refreshHistory()
                        openedReport = null
                        showHistory = true
                    },
                )
            }
        }
    }
    }
}

@Composable
private fun RunStatusBar(status: String, progress: Float?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(Spectr.indigo500, Spectr.purple)))
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(status, color = Color.White, style = MaterialTheme.typography.titleMedium)
        if (progress == null) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp)),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.28f),
            )
        } else {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp)),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.28f),
            )
        }
    }
}

@Composable
private fun FinishedActions(
    detailsOpen: Boolean,
    onToggleDetails: () -> Unit,
    onNewCheck: () -> Unit,
    onSend: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = onToggleDetails, modifier = Modifier.fillMaxWidth()) {
            Text(if (detailsOpen) tr("Свернуть", "Collapse") else tr("Посмотреть развёрнуто", "Show detailed"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSend, modifier = Modifier.weight(1f)) { Text(tr("Отправить", "Send")) }
            OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f)) { Text(tr("Сохранить", "Save")) }
        }
        Button(
            onClick = onNewCheck,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) { Text(tr("Новая проверка", "New check")) }
    }
}

@Composable
private fun SetupForm(
    state: dev.netmtr.app.UiState,
    viewModel: MainViewModel,
    onFull: () -> Unit,
    onWifi: () -> Unit,
    onLan: () -> Unit,
    onSpeed: () -> Unit,
    historyCount: Int,
    onHistory: () -> Unit,
) {
    val hostError = state.error
    HeroPanel(
        eyebrow = "Spectr IT",
        title = stringResource(dev.netmtr.app.R.string.app_name),
        detail = tr("WinMTR, трассировка и пинг. Отчёт можно отправить администратору.", "WinMTR, traceroute and ping. The report can be sent to your administrator."),
    )
    OutlinedTextField(
        value = state.host,
        onValueChange = viewModel::setHost,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(tr("Адрес или IP", "Address or IP")) },
        isError = hostError != null,
        supportingText = if (hostError != null) {
            { Text(hostError) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onFull() }),
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { preset ->
            FilterChip(
                selected = state.host == preset,
                onClick = { viewModel.setHost(preset) },
                label = { Text(preset) },
            )
        }
    }
    SettingsSection(
        title = "MTR",
        summary = tr("${state.cycles} циклов по ${String.format(java.util.Locale.US, "%.1f", state.intervalTenths / 10.0)} с · ${state.maxHops} прыжков", "${state.cycles} cycles of ${String.format(java.util.Locale.US, "%.1f", state.intervalTenths / 10.0)} s · ${state.maxHops} hops"),
    ) {
        Stepper(tr("Циклы MTR", "MTR cycles"), state.cycles, 10..200, true, viewModel::setCycles, Modifier.fillMaxWidth(), step = 10)
        Stepper(tr("Прыжки", "Hops"), state.maxHops, 1..40, true, viewModel::setMaxHops, Modifier.fillMaxWidth())
        DecimalStepper(tr("Интервал, с", "Interval, s"), state.intervalTenths, 5..50, true, viewModel::setIntervalTenths, Modifier.fillMaxWidth())
        Text(
            tr("Пакеты уходят с этим интервалом и в MTR, и в пинге. В MTR каждый прыжок получает один пакет за цикл; ответ ждём до таймаута.", "Packets go out at this interval in both MTR and ping. In MTR each hop gets one packet per cycle; replies are awaited up to the timeout."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Stepper(tr("Размер, байт", "Size, bytes"), state.pingSize, 32..1472, true, viewModel::setPingSize, Modifier.fillMaxWidth(), step = 8)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(64, 512, 1472).forEach { size ->
                FilterChip(
                    selected = state.pingSize == size,
                    onClick = { viewModel.setPingSize(size) },
                    label = { Text("$size") },
                )
            }
        }
        Stepper(tr("Кэш хостов", "Host cache"), state.maxHosts, 10..200, true, viewModel::setMaxHosts, Modifier.fillMaxWidth(), step = 10)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.resolveNames, onCheckedChange = viewModel::setResolveNames)
            Text(tr("Определять имена", "Resolve names"))
        }
    }
    SettingsSection(
        title = tr("Пинг", "Ping"),
        summary = tr("${state.pingCount} пакетов · таймаут ${state.timeoutSec} с", "${state.pingCount} packets · timeout ${state.timeoutSec} s"),
    ) {
        Stepper(tr("Пингов", "Pings"), state.pingCount, 10..dev.netmtr.app.MAX_PING_COUNT, true, viewModel::setPingCount, Modifier.fillMaxWidth(), step = 10)
        Text(
            tr("Чтобы заметить потери в 1–2%, нужно хотя бы 50–100 пакетов.", "To notice 1–2% loss you need at least 50–100 packets."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Stepper(tr("Таймаут (пинг и MTR), с", "Timeout (ping and MTR), s"), state.timeoutSec, 1..5, true, viewModel::setTimeout, Modifier.fillMaxWidth())
    }
    SettingsSection(
        title = tr("Язык", "Language"),
        summary = languageLabel(state.language),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppLanguage.entries.forEach { option ->
                FilterChip(
                    selected = state.language == option,
                    onClick = { viewModel.setLanguage(option) },
                    label = { Text(languageLabel(option)) },
                )
            }
        }
    }
    SettingsSection(
        title = tr("Отчёт", "Report"),
        summary = if (state.hidePrivate) tr("Личные данные скрываются", "Personal data hidden") else tr("Полный отчёт", "Full report"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.hidePrivate, onCheckedChange = viewModel::setHidePrivate)
            Text(tr("Скрывать MAC и имена устройств, имя Wi‑Fi и внешний IP", "Hide MACs and device names, Wi‑Fi name and public IP"))
        }
    }
    Button(
        onClick = onFull,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(16.dp),
    ) { Text(tr("Полная проверка", "Full check")) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionTile("MTR", viewModel::runMtr, Modifier.weight(1f))
        ActionTile(tr("Трасса", "Trace"), viewModel::runTrace, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionTile(tr("Пинг", "Ping"), viewModel::runPing, Modifier.weight(1f))
        ActionTile(tr("Скорость", "Speed"), onSpeed, Modifier.weight(1f))
    }
    ActionTile(tr("Частоты Wi‑Fi", "Wi‑Fi channels"), onWifi, Modifier.fillMaxWidth())
    ActionTile(tr("Устройства в сети", "Network devices"), onLan, Modifier.fillMaxWidth())
    ActionTile(
        if (historyCount > 0) tr("История проверок ($historyCount)", "Check history ($historyCount)") else tr("История проверок", "Check history"),
        onHistory,
        Modifier.fillMaxWidth(),
    )
    Text(
        tr("Spectr IT NetMTR-2 ${BuildConfig.VERSION_NAME}. Держите приложение открытым, пока идёт проверка.", "Spectr IT NetMTR-2 ${BuildConfig.VERSION_NAME}. Keep the app open while the check runs."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsSection(
    title: String,
    summary: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { open = !open },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (!open) {
                        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(if (open) "▾" else "▸", color = Spectr.indigo500, style = MaterialTheme.typography.titleMedium)
            }
            if (open) content()
        }
    }
}

@Composable
private fun LiveStage(state: dev.netmtr.app.UiState) {
    when (state.phase) {
        RunPhase.WIFI -> state.wifi?.let { WifiCard(it) } ?: StagePlaceholder(state.status)
        RunPhase.LAN -> state.lan?.let { DevicesCard(it) } ?: StagePlaceholder(state.status)
        RunPhase.GATEWAY, RunPhase.PING -> state.pingSummary?.let { PingCard(it) } ?: StagePlaceholder(state.status)
        RunPhase.MTR -> if (state.hops.isNotEmpty()) HopCard(state.hops) else StagePlaceholder(state.status)
        RunPhase.SPEED -> state.speed?.let { SpeedCard(it) } ?: StagePlaceholder(state.status)
        RunPhase.NETWORK, RunPhase.EDGE -> {
            if (state.info.isNotEmpty()) InfoCard(state.info) else StagePlaceholder(state.status)
        }
        RunPhase.IDLE -> StagePlaceholder(state.status)
    }
}

@Composable
private fun StagePlaceholder(status: String) {
    AppCard {
        Text(status, modifier = Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun BriefReport(state: dev.netmtr.app.UiState) {
    HeroPanel(eyebrow = tr("Краткий отчёт", "Brief report"), title = state.host, detail = state.status)
    state.error?.let { message ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
            Text(
                message,
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
    state.verdict?.let { verdict -> VerdictBanner(verdict, state.conclusions.firstOrNull()) }
    if (state.conclusions.isNotEmpty()) {
        SectionCard(tr("Выводы", "Conclusions")) {
            state.conclusions.forEach { note ->
                Text("• $note", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    state.speed?.let { speed -> BriefSpeed(speed) }
    state.gatewayPing?.let { summary ->
        SectionCard(tr("Пинг шлюза ${summary.target}", "Gateway ping ${summary.target}")) { StatRow(summary) }
    }
    state.pingSummary?.takeIf { it != state.gatewayPing }?.let { summary ->
        SectionCard(tr("Пинг ${summary.target}", "Ping ${summary.target}")) {
            if ((summary.avgMs ?: 99.0) < 2.0 && !Hosts.isPrivate(summary.target)) {
                Text(
                    tr("Слишком быстро для узла в интернете. Ответ, скорее всего, отдал VPN.", "Too fast for a host on the internet. The reply most likely came from a VPN."),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            StatRow(summary)
        }
    }
    state.wifi?.let { survey -> BriefWifi(survey) }
    state.lan?.let { survey -> DevicesCard(survey) }
    if (state.hops.isNotEmpty()) HopCard(state.hops)
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun BriefSpeed(speed: SpeedResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF171A1F)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(tr("Скорость", "Speed"), color = Color.White, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth()) {
                Metric(tr("Загрузка, Мбит/с", "Download, Mbps"), TextFormat.mbpsNumber(speed.downloadMbps), Color(0xFF3DDC97), Modifier.weight(1f), labelColor = Color(0xFF9AA0A6))
                Metric(tr("Отдача, Мбит/с", "Upload, Mbps"), TextFormat.mbpsNumber(speed.uploadMbps), Color(0xFFC084FC), Modifier.weight(1f), labelColor = Color(0xFF9AA0A6))
            }
            Row(Modifier.fillMaxWidth()) {
                Metric(tr("Пинг, мс", "Ping, ms"), TextFormat.latencyMs(speed.pingMs), Color(0xFFF5C518), Modifier.weight(1f), labelColor = Color(0xFF9AA0A6))
                Metric(tr("При ↓, мс", "On ↓, ms"), TextFormat.latencyMs(speed.downloadLatencyMs), Color(0xFF2EC4B6), Modifier.weight(1f), labelColor = Color(0xFF9AA0A6))
                Metric(tr("При ↑, мс", "On ↑, ms"), TextFormat.latencyMs(speed.uploadLatencyMs), Color(0xFFB388FF), Modifier.weight(1f), labelColor = Color(0xFF9AA0A6))
            }
        }
    }
}

@Composable
private fun BriefWifi(survey: WifiSurvey) {
    SectionCard("Wi‑Fi") {
        when {
            survey.error != null -> Text(survey.error, color = MaterialTheme.colorScheme.error)
            survey.connectedFrequencyMhz == null -> Text(tr("Телефон не подключён к Wi‑Fi.", "The phone is not connected to Wi‑Fi."))
            else -> {
                Text(survey.connectedSsid ?: tr("Скрытая сеть", "Hidden network"), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth()) {
                    Metric(tr("МГц", "MHz"), survey.connectedFrequencyMhz.toString(), modifier = Modifier.weight(1f))
                    Metric(tr("Канал", "Channel"), survey.connectedChannel?.toString() ?: "—", modifier = Modifier.weight(1f))
                    Metric(tr("Диапазон", "Band"), survey.connectedBand ?: "—", modifier = Modifier.weight(1f))
                }
                val busy = survey.channels.count { it.level == ChannelLevel.BUSY }
                val free = survey.channels.count { it.frequencyMhz < 3000 && it.level == ChannelLevel.FREE }
                Row(Modifier.fillMaxWidth()) {
                    Metric(tr("Нагружены", "Busy"), busy.toString(), modifier = Modifier.weight(1f))
                    Metric(tr("Свободны 2.4", "Free 2.4"), free.toString(), modifier = Modifier.weight(1f))
                }
                ChannelChart(survey.channels)
            }
        }
    }
}

@Composable
private fun Metric(
    label: String,
    value: String,
    valueColor: Color? = null,
    modifier: Modifier = Modifier,
    labelColor: Color? = null,
) {
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FullReport(state: dev.netmtr.app.UiState) {
    HeroPanel(eyebrow = tr("Развёрнутый отчёт", "Detailed report"), title = state.host, detail = state.status)
    if (state.conclusions.isNotEmpty()) {
        SectionCard(tr("Выводы", "Conclusions")) {
            state.conclusions.forEach { note -> Text("• $note", style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (state.hops.isNotEmpty()) HopCard(state.hops)
    if (state.info.isNotEmpty()) InfoCard(state.info)
    state.gatewayPing?.let { PingCard(it, tr("Пинг шлюза", "Gateway ping")) }
    state.speed?.let { SpeedCard(it) }
    state.wifi?.let { WifiCard(it) }
    state.lan?.let { DevicesCard(it) }
    state.pingSummary?.takeIf { it != state.gatewayPing }?.let { PingCard(it) }
}

@Composable
private fun DevicesCard(survey: LanSurvey) {
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Устройства в сети", "Network devices"), style = MaterialTheme.typography.titleMedium)
            if (survey.error != null) {
                Text(survey.error, color = MaterialTheme.colorScheme.error)
            } else {
                Row(Modifier.fillMaxWidth()) {
                    Metric(tr("Найдено", "Found"), survey.devices.size.toString(), modifier = Modifier.weight(1f))
                    Metric(tr("Проверено", "Checked"), "${survey.scanned}/${survey.planned}", modifier = Modifier.weight(1f))
                }
                survey.localAddress?.let { address ->
                    Text(
                        tr("Наш адрес $address/${survey.prefix ?: "—"}", "Our address $address/${survey.prefix ?: "—"}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                survey.note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (survey.devices.isEmpty() && survey.scanned >= survey.planned && survey.planned > 0 && survey.note == null) {
                    Text(tr("Живых адресов не найдено. Часть телефонов не отвечает на пинг.", "No live addresses found. Some phones do not answer ping."))
                }
                survey.devices.forEach { device ->
                    val title = device.name ?: tr("Без имени", "No name")
                    val mark = title.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
                        ?: device.address.substringAfterLast('.').take(2)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        Brush.linearGradient(listOf(Spectr.indigo500, Spectr.purple)),
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(mark, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    if (device.gateway) tr("$title · шлюз", "$title · gateway") else title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    device.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    LanIdentity.displayMac(device.mac),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = Spectr.indigo500,
                                )
                            }
                            Surface(shape = RoundedCornerShape(99.dp), color = Spectr.indigo.copy(alpha = 0.12f)) {
                                Text(
                                    device.rttMs?.let { tr("${TextFormat.ms(it)} мс", "${TextFormat.ms(it)} ms") } ?: "ARP",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    color = if (isSystemInDarkTheme()) Spectr.indigo100 else Spectr.indigo,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(lines: List<String>) {
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Сеть", "Network"), style = MaterialTheme.typography.titleMedium)
            lines.forEach { line ->
                val parts = line.split(": ", limit = 2)
                if (parts.size == 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(parts[0], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(parts[1], style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    }
                } else {
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun PingCard(summary: PingSummary, title: String = tr("Пинг", "Ping")) {
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$title ${summary.target}", style = MaterialTheme.typography.titleMedium)
            if ((summary.avgMs ?: 99.0) < 2.0 && !Hosts.isPrivate(summary.target)) {
                Text(
                    tr("Слишком быстро для узла в интернете. Ответ, скорее всего, отдал VPN.", "Too fast for a host on the internet. The reply most likely came from a VPN."),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            StatRow(summary)
            LatencyChart(summary.samples, lost = (summary.transmitted - summary.received).coerceAtLeast(0))
        }
    }
}

@Composable
private fun HopCard(hops: List<HopRow>) {
    AppCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr("Маршрут", "Route"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            RouteChart(hops)
            HopTable(hops)
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    step: Int = 1,
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { onChange(value - step) },
                enabled = enabled && value - step >= range.first,
                modifier = Modifier.semantics { contentDescription = tr("Уменьшить: $label", "Decrease: $label") },
            ) { Text("−") }
            Text(
                value.toString(),
                modifier = Modifier.width(64.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            FilledTonalIconButton(
                onClick = { onChange(value + step) },
                enabled = enabled && value + step <= range.last,
                modifier = Modifier.semantics { contentDescription = tr("Увеличить: $label", "Increase: $label") },
            ) { Text("+") }
        }
    }
}

@Composable
private fun DecimalStepper(
    label: String,
    tenths: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { onChange(tenths - 1) },
                enabled = enabled && tenths > range.first,
                modifier = Modifier.semantics { contentDescription = tr("Уменьшить: $label", "Decrease: $label") },
            ) { Text("−") }
            Text(
                String.format(java.util.Locale.US, "%.1f", tenths / 10.0),
                modifier = Modifier.width(64.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            FilledTonalIconButton(
                onClick = { onChange(tenths + 1) },
                enabled = enabled && tenths < range.last,
                modifier = Modifier.semantics { contentDescription = tr("Увеличить: $label", "Increase: $label") },
            ) { Text("+") }
        }
    }
}

@Composable
private fun SpeedCard(speed: SpeedResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF171A1F)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(Modifier.fillMaxWidth()) {
                SpeedFigure(tr("Загрузка, Мбит/с", "Download, Mbps"), TextFormat.mbpsNumber(speed.downloadMbps), Color(0xFF3DDC97), Modifier.weight(1f))
                SpeedFigure(tr("Отдача, Мбит/с", "Upload, Mbps"), TextFormat.mbpsNumber(speed.uploadMbps), Color(0xFFC084FC), Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("Пинг, мс", "Ping, ms"), color = Color(0xFFF5C518), style = MaterialTheme.typography.labelMedium)
                    Text(
                        TextFormat.latencyMs(speed.pingMs),
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                LatencyMark("↓", TextFormat.latencyMs(speed.downloadLatencyMs), Color(0xFF2EC4B6))
                LatencyMark("↑", TextFormat.latencyMs(speed.uploadLatencyMs), Color(0xFFB388FF))
            }
            LoadedLatencyChart(speed.pingMs, speed.downloadLatencyMs, speed.uploadLatencyMs)
            val errors = listOfNotNull(speed.downloadError, speed.uploadError)
            if (errors.isNotEmpty()) {
                Text(errors.joinToString("\n"), color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SpeedFigure(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
        Text(value, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun LatencyMark(icon: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, color = Color(0xFF171A1F), fontWeight = FontWeight.Bold)
        }
        Text(value, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WifiCard(survey: WifiSurvey) {
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Частоты Wi‑Fi", "Wi‑Fi channels"), style = MaterialTheme.typography.titleMedium)
            Text(survey.routerLine(), style = MaterialTheme.typography.bodyMedium)
            survey.note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ChannelChart(survey.channels)
            survey.channels.forEach { channel -> ChannelRow(channel) }
        }
    }
}

@Composable
private fun ChannelRow(channel: ChannelLoad) {
    val color = when (channel.level) {
        ChannelLevel.BUSY -> Spectr.rose
        ChannelLevel.LIGHT -> Spectr.amber
        ChannelLevel.FREE -> Spectr.emerald
    }
    val fill = when (channel.level) {
        ChannelLevel.BUSY -> 0.92f
        ChannelLevel.LIGHT -> 0.48f
        ChannelLevel.FREE -> 0.16f
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Канал ${channel.channel} · ${channel.frequencyMhz} МГц", "Channel ${channel.channel} · ${channel.frequencyMhz} MHz"), style = MaterialTheme.typography.titleSmall)
            if (channel.own) {
                Surface(shape = RoundedCornerShape(99.dp), color = Spectr.indigo) {
                    Text(
                        tr("наш", "ours"),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        LinearProgressIndicator(
            progress = { fill },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Text(
            tr("${channel.band} · соседей ${channel.neighbors} · ${channel.load}", "${channel.band} · neighbors ${channel.neighbors} · ${channel.load}"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun wifiPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES, Manifest.permission.ACCESS_FINE_LOCATION)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

private fun hasWifiPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (Build.VERSION.SDK_INT >= 33) {
        val nearby = ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        return nearby || fine
    }
    return fine
}

@Composable
private fun StatRow(summary: PingSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            tr("Получено ${summary.received} из ${summary.transmitted}", "Received ${summary.received} of ${summary.transmitted}"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(tr("Потери", "Loss"), TextFormat.pct(summary.lossPercent), Modifier.weight(1f))
            Stat(tr("Мин, мс", "Min, ms"), TextFormat.ms(summary.minMs), Modifier.weight(1f))
            Stat(tr("Сред, мс", "Avg, ms"), TextFormat.ms(summary.avgMs), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(tr("Макс, мс", "Max, ms"), TextFormat.ms(summary.maxMs), Modifier.weight(1f))
            Stat(tr("Джиттер, мс", "Jitter, ms"), TextFormat.ms(summary.jitterMs), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HopTable(hops: List<HopRow>) {
    Column {
        hops.forEach { row ->
            // Потери на промежуточном прыжке при чистых следующих — обычно лимит ICMP,
            // а не обрыв. Такие показываем жёлтым, красным — только настоящие потери.
            val laterHealthy = hops.any { later -> later.hop > row.hop && later.received > 0 && later.lossPercent < 5 }
            val accent = when {
                row.received == 0 -> Spectr.slate500
                row.lossPercent >= 10 && laterHealthy && !row.reachedTarget -> Spectr.amber700
                row.lossPercent >= 10 -> Spectr.rose
                row.reachedTarget -> Spectr.emerald700
                else -> Spectr.indigo
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(row.hop.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        row.address,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    row.asn?.let { owner ->
                        Text(
                            owner,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        tr("потери ${TextFormat.pct(row.lossPercent)} · ${row.received}/${row.sent} · джит ${TextFormat.ms(row.jitterMs)}", "loss ${TextFormat.pct(row.lossPercent)} · ${row.received}/${row.sent} · jit ${TextFormat.ms(row.jitterMs)}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        tr("лучш ${TextFormat.ms(row.bestMs)} · худш ${TextFormat.ms(row.worstMs)} · посл ${TextFormat.ms(row.lastMs)} · σ ${TextFormat.ms(row.stdevMs)}", "best ${TextFormat.ms(row.bestMs)} · worst ${TextFormat.ms(row.worstMs)} · last ${TextFormat.ms(row.lastMs)} · σ ${TextFormat.ms(row.stdevMs)}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    TextFormat.msUnit(row.avgMs),
                    color = if (row.received == 0) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun languageLabel(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> tr("Как в системе", "System default")
    AppLanguage.RU -> "Русский"
    AppLanguage.EN -> "English"
}
