package dev.netmtr.app.probe

import java.util.Locale

object TextFormat {
    fun ms(value: Double?): String {
        return if (value == null) "—" else String.format(Locale.US, "%.1f", value)
    }

    fun msUnit(value: Double?): String {
        return if (value == null) "—" else tr("${ms(value)} мс", "${ms(value)} ms")
    }

    fun pct(value: Double): String = String.format(Locale.US, "%.1f%%", value)

    fun mbps(value: Double?): String {
        return if (value == null) "—" else String.format(Locale.US, tr("%.1f Мбит/с", "%.1f Mbps"), value)
    }

    fun mbpsNumber(value: Double?): String {
        return if (value == null) "—" else String.format(Locale.US, "%.2f", value)
    }

    fun latencyMs(value: Double?): String {
        return if (value == null) "—" else String.format(Locale.US, "%.0f", value)
    }

    fun megabytes(bytes: Long): String {
        return String.format(Locale.US, tr("%.1f МБ", "%.1f MB"), bytes / 1_000_000.0)
    }

    fun seconds(ms: Long): String {
        return String.format(Locale.US, tr("%.1f с", "%.1f s"), ms / 1000.0)
    }

    fun kbps(value: Int?): String? {
        if (value == null || value <= 0) return null
        return if (value >= 1000) {
            String.format(Locale.US, tr("%.0f Мбит/с", "%.0f Mbps"), value / 1000.0)
        } else {
            tr("$value Кбит/с", "$value kbps")
        }
    }

    fun hopHeader(): String {
        return "Hop " +
            tr("Узел", "Host").padEnd(40) +
            tr("Потери", "Loss").padStart(8) +
            tr("Отпр", "Sent").padStart(6) +
            tr("Прин", "Recv").padStart(6) +
            tr("Лучш", "Best").padStart(8) +
            tr("Сред", "Avg").padStart(8) +
            tr("Худш", "Worst").padStart(8) +
            tr("Посл", "Last").padStart(8) +
            "StDev".padStart(8) +
            tr("Джит", "Jit").padStart(8)
    }

    fun hopLine(row: HopRow): String {
        val extra = if (row.addresses.size > 1) " (+${row.addresses.size - 1})" else ""
        val addr = (row.address + extra).take(40)
        return String.format(Locale.US, "%3d ", row.hop) +
            addr.padEnd(40) +
            pct(row.lossPercent).padStart(8) +
            row.sent.toString().padStart(6) +
            row.received.toString().padStart(6) +
            ms(row.bestMs).padStart(8) +
            ms(row.avgMs).padStart(8) +
            ms(row.worstMs).padStart(8) +
            ms(row.lastMs).padStart(8) +
            ms(row.stdevMs).padStart(8) +
            ms(row.jitterMs).padStart(8)
    }
}
