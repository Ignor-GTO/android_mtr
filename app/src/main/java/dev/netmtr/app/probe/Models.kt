package dev.netmtr.app.probe

import java.time.ZonedDateTime

enum class TestMode(private val ru: String, private val en: String) {
    FULL("Полная проверка", "Full check"),
    MTR("MTR", "MTR"),
    TRACE("Трассировка", "Traceroute"),
    PING("Пинг", "Ping"),
    SPEED("Скорость", "Speed"),
    WIFI("Частоты Wi‑Fi", "Wi‑Fi channels"),
    LAN("Устройства в сети", "Network devices"),
    ;

    val title: String get() = tr(ru, en)
}

class ProbeException(message: String) : Exception(message)

data class HopRow(
    val hop: Int,
    val address: String,
    val addresses: List<String>,
    val sent: Int,
    val received: Int,
    val lossPercent: Double,
    val bestMs: Double?,
    val avgMs: Double?,
    val worstMs: Double?,
    val lastMs: Double?,
    val jitterMs: Double?,
    val reachedTarget: Boolean,
    val stdevMs: Double? = null,
    /** Сеть, которой принадлежит адрес прыжка, например «AS8193 Uzbektelekom». */
    val asn: String? = null,
)

data class PingSummary(
    val target: String,
    val transmitted: Int,
    val received: Int,
    val lossPercent: Double,
    val minMs: Double?,
    val avgMs: Double?,
    val maxMs: Double?,
    val jitterMs: Double?,
    val samples: List<Double>,
) {
    companion object {
        fun from(target: String, transmitted: Int, received: Int, samples: List<Double>): PingSummary {
            val recv = maxOf(received, 0)
            val sent = maxOf(transmitted, recv)
            return PingSummary(
                target = target,
                transmitted = sent,
                received = recv,
                lossPercent = if (sent == 0) 0.0 else (sent - recv) * 100.0 / sent,
                minMs = samples.minOrNull(),
                avgMs = samples.takeIf { it.isNotEmpty() }?.average(),
                maxMs = samples.maxOrNull(),
                jitterMs = Rtt.jitter(samples),
                samples = samples.toList(),
            )
        }
    }
}

data class NetworkSnapshot(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String?,
    val networkType: String,
    val vpn: Boolean,
    val validated: Boolean,
    val hasInternet: Boolean,
    val metered: Boolean,
    val ssid: String?,
    val carrier: String?,
    val localAddresses: List<String>,
    val gateway: String?,
    val dnsServers: List<String>,
    val downKbps: Int?,
    val upKbps: Int?,
    /** Сигнал своего Wi‑Fi, дБм. Обычно хорошо выше −60, плохо ниже −70. */
    val wifiRssi: Int? = null,
    val wifiLinkMbps: Int? = null,
    val wifiStandard: String? = null,
    /** Сигнал мобильной сети: дБм и уровень 0–4 по оценке Android. */
    val cellDbm: Int? = null,
    val cellLevel: Int? = null,
    val hasIpv6: Boolean = false,
)

data class DnsResult(
    val name: String,
    val elapsedMs: Long?,
    val addresses: List<String>,
    val error: String?,
)

data class HttpResult(
    val url: String,
    val code: Int?,
    val elapsedMs: Long?,
    val error: String?,
)

data class TcpResult(
    val host: String,
    val port: Int,
    val elapsedMs: Long?,
    val error: String?,
)

data class EdgeInfo(
    val ip: String?,
    val colo: String?,
    val location: String?,
)

/** Проверка IPv6: есть ли глобальный адрес и отвечает ли узел в интернете по IPv6. */
data class Ipv6Check(
    val hasAddress: Boolean,
    val ping: PingSummary?,
    val error: String?,
)

/**
 * Проверка MTU пути: самый большой пакет, который прошёл с запретом фрагментации.
 * [pathMtu] = размер данных + 28 байт заголовков IPv4 и ICMP.
 */
data class MtuCheck(
    val target: String,
    val largestPayload: Int?,
    val error: String?,
) {
    val pathMtu: Int? get() = largestPayload?.plus(28)
}

data class SpeedResult(
    val downloadMbps: Double?,
    val downloadBytes: Long,
    val downloadMs: Long,
    val uploadMbps: Double?,
    val uploadBytes: Long,
    val uploadMs: Long,
    val downloadError: String?,
    val uploadError: String?,
    val pingMs: Double? = null,
    val downloadLatencyMs: Double? = null,
    val uploadLatencyMs: Double? = null,
)

data class TestResult(
    val mode: TestMode,
    val startedAt: ZonedDateTime,
    val finishedAt: ZonedDateTime,
    val host: String,
    val appVersion: String,
    val network: NetworkSnapshot?,
    val publicIp: String?,
    val colo: String?,
    val location: String?,
    val dns: List<DnsResult>,
    val http: HttpResult?,
    val tcp: TcpResult?,
    val gatewayPing: PingSummary?,
    val targetPing: PingSummary?,
    val hops: List<HopRow>,
    val cycles: Int?,
    val maxHops: Int?,
    val timeoutSec: Int?,
    val overheadMs: Double?,
    val overheadApplied: Boolean,
    val stopped: Boolean,
    val error: String?,
    val remarks: List<String> = emptyList(),
    val speed: SpeedResult? = null,
    val intervalSec: Double? = null,
    val pingBytes: Int? = null,
    val hostCache: Int? = null,
    val resolveNames: Boolean? = null,
    val wifi: WifiSurvey? = null,
    val lan: LanSurvey? = null,
    val isp: String? = null,
    val ipv6: Ipv6Check? = null,
    val mtu: MtuCheck? = null,
)

object Rtt {
    fun median(samples: List<Double>): Double? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    /** Стандартное отклонение задержки, как колонка StDev в mtr и WinMTR. */
    fun stdev(samples: List<Double>): Double? {
        if (samples.size < 2) return null
        val mean = samples.average()
        val variance = samples.sumOf { (it - mean) * (it - mean) } / samples.size
        return kotlin.math.sqrt(variance)
    }

    fun jitter(samples: List<Double>): Double? {
        if (samples.size < 2) return null
        var sum = 0.0
        for (i in 1 until samples.size) {
            sum += kotlin.math.abs(samples[i] - samples[i - 1])
        }
        return sum / (samples.size - 1)
    }
}

object Hosts {
    /**
     * Приводит ввод к виду, который безопасно передать утилите ping одним аргументом.
     * Адрес не может начинаться с «-», иначе ping принял бы его за опцию.
     * Домены с кириллицей переводятся в punycode.
     */
    fun normalize(raw: String): String? {
        var host = raw.trim()
        if (host.startsWith("[") && host.endsWith("]") && host.length > 2) {
            host = host.substring(1, host.length - 1)
        }
        host = host.trimEnd('.')
        if (host.isEmpty() || host.startsWith("-")) return null
        if (host.contains(':')) return host.takeIf { isIpv6Literal(it) }
        val ascii = try {
            java.net.IDN.toASCII(host, java.net.IDN.ALLOW_UNASSIGNED)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (ascii.length !in 1..253) return null
        if (!ascii.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' }) return null
        val labels = ascii.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith("-") || it.endsWith("-") }) return null
        return ascii.lowercase()
    }

    private fun isIpv6Literal(value: String): Boolean {
        val address = value.substringBefore('%')
        if (value.contains('%')) {
            val zone = value.substringAfter('%')
            if (zone.isEmpty() || !zone.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "._-" }) return false
        }
        if (address.count { it == ':' } < 2) return false
        if (!address.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' || it == ':' || it == '.' }) return false
        if (address.split("::").size > 2) return false
        val groups = address.split(':')
        if (groups.size > 8) return false
        return groups.withIndex().all { (index, group) ->
            group.length <= 4 || (group.contains('.') && index == groups.lastIndex)
        }
    }

    fun isPrivate(host: String): Boolean {
        if (!isIp(host) || host.contains(':')) return false
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
            (a == 100 && b in 64..127) || (a == 169 && b == 254)
    }

    fun isIp(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val n = part.toIntOrNull() ?: return false
            n in 0..255 && part == n.toString()
        }
    }
}
