package dev.netmtr.app.probe

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager

object NetworkInfo {
    fun collect(context: Context): NetworkSnapshot {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val active = connectivity?.activeNetwork
        val caps = active?.let { connectivity.getNetworkCapabilities(it) }
        val link = active?.let { connectivity.getLinkProperties(it) }
        val wifi = runCatching {
            context.applicationContext.getSystemService(WifiManager::class.java)
        }.getOrNull()

        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val base = when {
            caps == null -> tr("Нет активной сети", "No active network")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr("Мобильная сеть", "Mobile network")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            vpn -> "VPN"
            else -> tr("Другая сеть", "Other network")
        }
        val type = if (vpn && base != "VPN") tr("$base через VPN", "$base via VPN") else base

        // При VPN активная сеть — это туннель, у которого обычно нет своего шлюза.
        // Шлюз и DNS берём у физической сети: через неё идут пинг, MTR и проверки.
        val direct = if (vpn) RouteBind.direct(connectivity) else null
        val pathLink = direct?.let { connectivity?.getLinkProperties(it.network) } ?: link

        val gateways = pathLink?.routes.orEmpty().mapNotNull { route ->
            val address = route.gateway?.hostAddress ?: return@mapNotNull null
            if (!route.isDefaultRoute || route.gateway?.isAnyLocalAddress == true) return@mapNotNull null
            address
        }.distinct()
        val gateway = gateways.firstOrNull { !it.contains(':') } ?: gateways.firstOrNull()

        val carrier = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) {
            runCatching {
                context.getSystemService(TelephonyManager::class.java)?.networkOperatorName
            }.getOrNull()?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            direct?.let { connectivity?.getNetworkCapabilities(it.network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) } == true
        val wifiLink = if (isWifi) readWifiLink(wifi) else null
        val cell = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) readCell(context) else null
        val hasIpv6 = listOfNotNull(link, pathLink).flatMap { it.linkAddresses }.any { address ->
            val ip = address.address
            ip is java.net.Inet6Address && !ip.isLinkLocalAddress && !ip.isSiteLocalAddress && !ip.isLoopbackAddress &&
                // fc00::/7 — уникальные локальные адреса, в интернет по ним не выйти.
                (ip.address[0].toInt() and 0xFE) != 0xFC
        }

        return NetworkSnapshot(
            manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() },
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            networkType = type,
            vpn = vpn,
            validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false,
            ssid = cleanSsid(wifi),
            carrier = carrier,
            localAddresses = link?.linkAddresses?.map { it.toString() }.orEmpty(),
            gateway = gateway,
            dnsServers = pathLink?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty(),
            downKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 },
            upKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 },
            wifiRssi = wifiLink?.rssi,
            wifiLinkMbps = wifiLink?.linkMbps,
            wifiStandard = wifiLink?.standard,
            cellDbm = cell?.first,
            cellLevel = cell?.second,
            hasIpv6 = hasIpv6,
        )
    }

    private data class WifiLink(val rssi: Int?, val linkMbps: Int?, val standard: String?)

    @Suppress("DEPRECATION")
    private fun readWifiLink(wifi: WifiManager?): WifiLink? {
        val info = runCatching { wifi?.connectionInfo }.getOrNull() ?: return null
        if (info.networkId == -1 && info.rssi <= -127) return null
        val rssi = info.rssi.takeIf { it in -126..-1 }
        val link = info.linkSpeed.takeIf { it > 0 }
        val standard = if (Build.VERSION.SDK_INT >= 30) {
            when (info.wifiStandard) {
                4 -> "Wi‑Fi 4 (802.11n)"
                5 -> "Wi‑Fi 5 (802.11ac)"
                6 -> "Wi‑Fi 6 (802.11ax)"
                8 -> "Wi‑Fi 7 (802.11be)"
                1 -> "802.11a/b/g"
                else -> null
            }
        } else {
            null
        }
        return WifiLink(rssi, link, standard)
    }

    /** Возвращает дБм и уровень 0–4. Разрешений не требует (API 28+). */
    private fun readCell(context: Context): Pair<Int?, Int?>? {
        if (Build.VERSION.SDK_INT < 28) return null
        return runCatching {
            val strength = context.getSystemService(TelephonyManager::class.java)?.signalStrength ?: return null
            val dbm = if (Build.VERSION.SDK_INT >= 29) {
                strength.cellSignalStrengths.map { it.dbm }.firstOrNull { it in -150..-20 }
            } else {
                null
            }
            dbm to strength.level
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun cleanSsid(wifi: WifiManager?): String? {
        val raw = runCatching { wifi?.connectionInfo?.ssid }.getOrNull() ?: return null
        val value = raw.trim().trim('"')
        if (value.isBlank() || value.equals("<unknown ssid>", ignoreCase = true) || value == "0x") return null
        return value
    }
}
