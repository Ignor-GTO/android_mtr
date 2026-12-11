package dev.netmtr.app.probe

/** Проверки пути, которых нет в обычном пинге: MTU и IPv6. */
object PathChecks {
    const val MTU_TARGET = "8.8.8.8"
    const val IPV6_TARGET = "2001:4860:4860::8888"
    private const val MAX_PAYLOAD = 1472 // 1500 − 20 (IPv4) − 8 (ICMP)
    private const val MIN_PAYLOAD = 1172

    /**
     * Ищет самый большой пакет, который проходит без фрагментации.
     * Сначала полный 1472, затем двоичный поиск. Узел сначала проверяется маленьким пакетом,
     * иначе таймаут из-за фильтра ICMP приняли бы за плохой MTU.
     */
    suspend fun mtu(ping: PingClient, bind: String?, host: String = MTU_TARGET): MtuCheck {
        val small = ping.dfEcho(host, 56, source = bind)
            ?: return MtuCheck(host, null, tr("ping на этом устройстве не умеет запрещать фрагментацию", "ping on this device cannot disable fragmentation"))
        if (!small) return MtuCheck(host, null, tr("узел $host не ответил даже на маленький пакет", "host $host did not answer even a small packet"))
        if (ping.dfEcho(host, MAX_PAYLOAD, source = bind) == true) return MtuCheck(host, MAX_PAYLOAD, null)
        var good = 56
        var bad = MAX_PAYLOAD
        if (ping.dfEcho(host, MIN_PAYLOAD, source = bind) == true) good = MIN_PAYLOAD else bad = MIN_PAYLOAD
        while (bad - good > 8) {
            val middle = (good + bad) / 2
            if (ping.dfEcho(host, middle, source = bind) == true) good = middle else bad = middle
        }
        return MtuCheck(host, good, null)
    }

    suspend fun ipv6(ping: PingClient, hasAddress: Boolean): Ipv6Check {
        if (!hasAddress) return Ipv6Check(hasAddress = false, ping = null, error = null)
        return try {
            val summary = ping.pingMany(IPV6_TARGET, count = 5, timeoutSec = 2, payloadBytes = 56) {}
            Ipv6Check(hasAddress = true, ping = summary, error = null)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Ipv6Check(hasAddress = true, ping = null, error = error.message ?: tr("IPv6 не отвечает", "IPv6 does not answer"))
        }
    }
}
