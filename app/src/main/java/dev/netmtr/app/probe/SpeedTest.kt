package dev.netmtr.app.probe

import android.net.Network
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

object SpeedTest {
    suspend fun measure(network: Network? = null, onStatus: (String) -> Unit): SpeedResult = withContext(Dispatchers.IO) {
        val ping = PingClient()
        onStatus(tr("Пинг…", "Ping…"))
        val idle = mutableListOf<Double>()
        repeat(4) {
            coroutineContext.ensureActive()
            ping.oneRtt(LATENCY_HOST)?.let { idle += it }
        }
        onStatus(tr("Замер загрузки…", "Measuring download…"))
        val downloadLatency = mutableListOf<Double>()
        val download = coroutineScope {
            val samples = launch { collectLatency(ping, downloadLatency) }
            try {
                capture { transferDownload(network, onStatus) }
            } finally {
                samples.cancel()
                samples.join()
            }
        }
        onStatus(tr("Замер отдачи…", "Measuring upload…"))
        val uploadLatency = mutableListOf<Double>()
        val upload = coroutineScope {
            val samples = launch { collectLatency(ping, uploadLatency) }
            try {
                capture { transferUpload(network, onStatus) }
            } finally {
                samples.cancel()
                samples.join()
            }
        }
        val down = download.getOrNull()
        val up = upload.getOrNull()
        SpeedResult(
            downloadMbps = down?.mbps,
            downloadBytes = down?.bytes ?: 0L,
            downloadMs = down?.ms ?: 0L,
            uploadMbps = up?.mbps,
            uploadBytes = up?.bytes ?: 0L,
            uploadMs = up?.ms ?: 0L,
            downloadError = download.exceptionOrNull()?.message ?: down?.error,
            uploadError = upload.exceptionOrNull()?.message ?: up?.error,
            pingMs = idle.minOrNull(),
            downloadLatencyMs = Rtt.median(downloadLatency),
            uploadLatencyMs = Rtt.median(uploadLatency),
        )
    }

    private suspend fun collectLatency(ping: PingClient, into: MutableList<Double>) {
        var failures = 0
        try {
            while (true) {
                coroutineContext.ensureActive()
                val sample = ping.oneRtt(LATENCY_HOST)
                if (sample != null) {
                    failures = 0
                    synchronized(into) { into += sample }
                } else {
                    // Если ICMP запрещён, ping падает сразу. Без паузы и предела
                    // цикл запускал бы сотни процессов и сам грузил бы канал.
                    failures++
                    if (failures >= MAX_LATENCY_FAILURES) return
                }
                delay(LATENCY_PAUSE_MS)
            }
        } catch (_: CancellationException) {
        }
    }

    /**
     * Загрузка в несколько потоков. Один TCP-поток на быстрых и дальних каналах
     * не успевает разогнаться и занижает результат; Speedtest и Cloudflare тоже
     * качают параллельно. Если Cloudflare недоступен, пробуем один поток с OVH.
     */
    private suspend fun transferDownload(network: Network?, onStatus: (String) -> Unit): Sample {
        val primary = parallel(DOWNLOAD_STREAMS, DOWNLOAD_LIMIT_MS, DOWNLOAD_CAP_BYTES, tr("Загрузка", "Download"), onStatus) { total, deadline ->
            pumpDown("https://speed.cloudflare.com/__down?bytes=25000000&r=${System.nanoTime()}", network, total, deadline)
        }
        if (primary.mbps != null) return primary
        return try {
            readFor(FALLBACK_DOWNLOAD_URL, network, DOWNLOAD_LIMIT_MS, onStatus, tr("Загрузка", "Download"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Sample(null, 0L, 0L, primary.error ?: error.message ?: tr("не удалось скачать проверочный файл", "could not download the test file"))
        }
    }

    private suspend fun transferUpload(network: Network?, onStatus: (String) -> Unit): Sample {
        return parallel(UPLOAD_STREAMS, UPLOAD_LIMIT_MS, UPLOAD_CAP_BYTES, tr("Отдача", "Upload"), onStatus) { total, deadline ->
            pumpUp(UPLOAD_URL, network, total, deadline)
        }
    }

    private suspend fun parallel(
        streams: Int,
        limitMs: Long,
        capBytes: Long,
        label: String,
        onStatus: (String) -> Unit,
        pump: suspend (AtomicLong, Deadline) -> Unit,
    ): Sample = coroutineScope {
        val total = AtomicLong()
        val started = System.nanoTime()
        val deadline = Deadline(started + limitMs * 1_000_000, capBytes)
        val errors = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val ticker = launch {
            while (true) {
                delay(500)
                onStatus("$label: ${TextFormat.mbps(mbps(total.get(), elapsedMs(started).coerceAtLeast(1)))}")
            }
        }
        val jobs = (1..streams).map {
            async(Dispatchers.IO) {
                try {
                    pump(total, deadline)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errors += error.message ?: tr("ошибка соединения", "connection error")
                }
            }
        }
        try {
            jobs.awaitAll()
        } finally {
            ticker.cancel()
        }
        val ms = elapsedMs(started).coerceAtLeast(1)
        val bytes = total.get()
        if (bytes < 32 * 1024) {
            Sample(null, bytes, ms, errors.firstOrNull() ?: tr("слишком мало данных", "too little data"))
        } else {
            Sample(mbps(bytes, ms), bytes, ms, null)
        }
    }

    private class Deadline(val atNanos: Long, val capBytes: Long) {
        fun reached(total: AtomicLong) = System.nanoTime() >= atNanos || total.get() >= capBytes
    }

    private suspend fun pumpDown(url: String, network: Network?, total: AtomicLong, deadline: Deadline) {
        val connection = open(url, network, "GET")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException(tr("сервер ответил $code", "server replied $code"))
            val buffer = ByteArray(32 * 1024)
            connection.inputStream.use { input ->
                while (!deadline.reached(total)) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    total.addAndGet(read.toLong())
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun pumpUp(url: String, network: Network?, total: AtomicLong, deadline: Deadline) {
        val connection = open(url, network, "POST")
        connection.doOutput = true
        connection.setChunkedStreamingMode(0)
        connection.setRequestProperty("Content-Type", "application/octet-stream")
        val buffer = ByteArray(16 * 1024).also { ThreadLocalRandom.current().nextBytes(it) }
        try {
            connection.outputStream.use { output ->
                while (!deadline.reached(total)) {
                    coroutineContext.ensureActive()
                    output.write(buffer)
                    total.addAndGet(buffer.size.toLong())
                }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException(tr("сервер ответил $code", "server replied $code"))
            runCatching { connection.inputStream.use { it.readBytes() } }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun readFor(
        url: String,
        network: Network?,
        limitMs: Long,
        onStatus: (String) -> Unit,
        label: String,
    ): Sample {
        val connection = open(url, network, "GET")
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException(tr("сервер ответил $code", "server replied $code"))
            }
            val buffer = ByteArray(16 * 1024)
            var bytes = 0L
            val started = System.nanoTime()
            connection.inputStream.use { input ->
                while (true) {
                    coroutineContext.ensureActive()
                    val elapsed = elapsedMs(started)
                    if (elapsed >= limitMs) break
                    val read = input.read(buffer)
                    if (read < 0) break
                    bytes += read
                    if (bytes % (256 * 1024) < read) {
                        onStatus("$label: ${TextFormat.mbps(mbps(bytes, elapsedMs(started)))}")
                    }
                }
            }
            val ms = elapsedMs(started).coerceAtLeast(1)
            if (bytes < 32 * 1024) throw IOException(tr("слишком мало данных", "too little data"))
            return Sample(mbps(bytes, ms), bytes, ms, null)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, network: Network?, method: String): HttpURLConnection {
        return (NetChecks.openUrl(url, network) as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 20_000
            requestMethod = method
            setRequestProperty("User-Agent", "SpectrIT-NetMTR/2.0")
            setRequestProperty("Cache-Control", "no-cache")
        }
    }

    private suspend fun <T> capture(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private fun elapsedMs(startedNanos: Long): Long = (System.nanoTime() - startedNanos) / 1_000_000

    private fun mbps(bytes: Long, ms: Long): Double {
        if (ms <= 0L) return 0.0
        return bytes * 8.0 / (ms / 1000.0) / 1_000_000.0
    }

    private data class Sample(val mbps: Double?, val bytes: Long, val ms: Long, val error: String?)

    private const val DOWNLOAD_LIMIT_MS = 8_000L
    private const val UPLOAD_LIMIT_MS = 6_000L
    private const val UPLOAD_CAP_BYTES = 10_000_000L
    private const val DOWNLOAD_CAP_BYTES = 40_000_000L
    private const val DOWNLOAD_STREAMS = 4
    private const val UPLOAD_STREAMS = 2
    private const val FALLBACK_DOWNLOAD_URL = "https://proof.ovh.net/files/10Mb.dat"
    private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"
    private const val LATENCY_HOST = "1.1.1.1"
    private const val LATENCY_PAUSE_MS = 250L
    private const val MAX_LATENCY_FAILURES = 5
}
