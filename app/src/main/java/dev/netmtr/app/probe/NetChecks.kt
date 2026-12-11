package dev.netmtr.app.probe

import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * Проверки DNS, веба и TCP. [Network] задаёт физическую сеть в обход VPN,
 * чтобы эти цифры снимались тем же путём, что пинг и MTR.
 */
object NetChecks {
    suspend fun dns(name: String, network: Network? = null): DnsResult = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            val addresses = (network?.getAllByName(name) ?: InetAddress.getAllByName(name))
                .mapNotNull { it.hostAddress }
                .distinct()
            val elapsed = (System.nanoTime() - started) / 1_000_000
            DnsResult(name, elapsed, addresses, null)
        } catch (error: Exception) {
            DnsResult(name, null, emptyList(), error.message ?: tr("ошибка DNS", "DNS error"))
        }
    }

    /**
     * Время ответа DNS-сервера без кэша: спрашиваем случайное несуществующее имя,
     * поэтому резолверу приходится идти к авторитетному серверу. Ответ «нет такого имени» — норма.
     */
    suspend fun dnsUncached(network: Network? = null): DnsResult = withContext(Dispatchers.IO) {
        val name = "nm" + java.util.UUID.randomUUID().toString().take(12) + ".cloudflare.com"
        val started = System.nanoTime()
        try {
            (network?.getAllByName(name) ?: InetAddress.getAllByName(name))
            val elapsed = (System.nanoTime() - started) / 1_000_000
            DnsResult(UNCACHED_LABEL, elapsed, emptyList(), null)
        } catch (_: java.net.UnknownHostException) {
            val elapsed = (System.nanoTime() - started) / 1_000_000
            // Быстрый отказ (<5 мс) значит, что запрос до сервера не дошёл: нет сети или DNS.
            if (elapsed < 5) {
                DnsResult(UNCACHED_LABEL, null, emptyList(), tr("DNS-сервер не ответил", "DNS server did not answer"))
            } else {
                DnsResult(UNCACHED_LABEL, elapsed, emptyList(), null)
            }
        } catch (error: Exception) {
            DnsResult(UNCACHED_LABEL, null, emptyList(), error.message ?: tr("ошибка DNS", "DNS error"))
        }
    }

    /** Провайдер и номер AS по внешнему IP, например «AS8193 Uzbektelekom». */
    suspend fun isp(network: Network? = null): String? = withContext(Dispatchers.IO) {
        runCatching {
            val text = getText("https://ipinfo.io/json", network)
            Regex("""\"org\"\s*:\s*\"([^\"]{1,120})\"""").find(text)?.groupValues?.get(1)
        }.getOrNull()
    }

    /**
     * Подписывает прыжки MTR именем сети (AS). По нему видно, на чьём участке
     * начались потери: у вашего провайдера, у магистрали или у сайта.
     */
    suspend fun withAsn(hops: List<HopRow>, network: Network? = null): List<HopRow> = withContext(Dispatchers.IO) {
        val addresses = hops.map { it.address }
            .filter { it != "*" && Hosts.isIp(it) && !Hosts.isPrivate(it) }
            .distinct()
            .take(MAX_ASN_LOOKUPS)
        if (addresses.isEmpty()) return@withContext hops
        val gate = Semaphore(6)
        val names = coroutineScope {
            addresses.map { ip ->
                async {
                    gate.acquire()
                    try {
                        ip to runCatching { getText("https://ipinfo.io/$ip/org", network).trim() }.getOrNull()
                            ?.takeIf { it.startsWith("AS") && it.length <= 120 }
                    } finally {
                        gate.release()
                    }
                }
            }.map { it.await() }.toMap()
        }
        hops.map { hop -> names[hop.address]?.let { hop.copy(asn = it) } ?: hop }
    }

    suspend fun httpGenerate204(network: Network? = null): HttpResult = withContext(Dispatchers.IO) {
        val connection = (openUrl(GENERATE_204, network) as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SpectrIT-NetMTR/2.0")
        }
        val started = System.nanoTime()
        try {
            connection.connect()
            val code = connection.responseCode
            val elapsed = (System.nanoTime() - started) / 1_000_000
            HttpResult(GENERATE_204, code, elapsed, null)
        } catch (error: Exception) {
            HttpResult(GENERATE_204, null, null, error.message ?: tr("нет ответа", "no reply"))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun tcp(host: String, port: Int = 443, timeoutMs: Int = 8_000, network: Network? = null): TcpResult = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            (network?.socketFactory?.createSocket() ?: Socket()).use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            val elapsed = (System.nanoTime() - started) / 1_000_000
            TcpResult(host, port, elapsed, null)
        } catch (error: Exception) {
            TcpResult(host, port, null, error.message ?: tr("соединение не открылось", "connection did not open"))
        }
    }

    suspend fun edge(network: Network? = null): EdgeInfo = withContext(Dispatchers.IO) {
        val trace = runCatching { cloudflareTrace(network) }.getOrNull()
        if (trace?.ip != null) return@withContext trace
        val ip = runCatching { publicIpFrom("https://api.ipify.org", network) }.getOrNull()
        EdgeInfo(ip, trace?.colo, trace?.location)
    }

    private fun cloudflareTrace(network: Network?): EdgeInfo {
        val text = getText("https://1.1.1.1/cdn-cgi/trace", network)
        val map = text.lineSequence().mapNotNull { line ->
            val index = line.indexOf('=')
            if (index <= 0) null else line.substring(0, index) to line.substring(index + 1).trim()
        }.toMap()
        return EdgeInfo(map["ip"], map["colo"], map["loc"])
    }

    private fun publicIpFrom(url: String, network: Network?): String? {
        val text = getText(url, network).trim()
        if (text.isEmpty() || text.length > 80 || text.any { it.isWhitespace() }) return null
        return text
    }

    fun openUrl(url: String, network: Network?): java.net.URLConnection {
        val target = URL(url)
        return network?.openConnection(target) ?: target.openConnection()
    }

    private fun getText(url: String, network: Network?): String {
        val connection = (openUrl(url, network) as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 6_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SpectrIT-NetMTR/2.0")
        }
        try {
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private const val GENERATE_204 = "https://www.google.com/generate_204"
    private const val MAX_ASN_LOOKUPS = 30
    val UNCACHED_LABEL: String get() = tr("случайное имя (без кэша)", "random name (uncached)")
}
