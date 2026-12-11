package dev.netmtr.app.probe

/**
 * Убирает из результата данные, по которым можно узнать людей и устройства:
 * MAC и имена устройств в сети, SSID и BSSID, последний октет внешнего IP.
 * Цифры проверки (потери, задержки, скорость) остаются без изменений.
 */
object Redact {
    val HIDDEN: String get() = tr("скрыто", "hidden")

    fun apply(result: TestResult): TestResult {
        return result.copy(
            publicIp = result.publicIp?.let(::maskIp),
            isp = result.isp,
            network = result.network?.copy(ssid = result.network.ssid?.let { HIDDEN }),
            wifi = result.wifi?.copy(
                connectedSsid = result.wifi.connectedSsid?.let { HIDDEN },
                connectedBssid = null,
            ),
            lan = result.lan?.copy(
                devices = result.lan.devices.map { device -> device.copy(mac = null, name = null) },
            ),
        )
    }

    fun maskIp(ip: String): String {
        if (ip.contains(':')) {
            val groups = ip.split(':')
            return if (groups.size > 3) groups.take(3).joinToString(":") + ":…" else ip
        }
        val parts = ip.split('.')
        return if (parts.size == 4) parts.take(3).joinToString(".") + ".x" else ip
    }
}
