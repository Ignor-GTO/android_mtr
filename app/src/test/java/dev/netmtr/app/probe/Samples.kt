package dev.netmtr.app.probe

import java.time.ZonedDateTime

object Samples {
    fun result(
        hops: List<HopRow> = emptyList(),
        speed: SpeedResult? = null,
        gatewayPing: PingSummary? = null,
        targetPing: PingSummary? = null,
        stopped: Boolean = false,
        error: String? = null,
        lan: LanSurvey? = null,
    ): TestResult {
        val now = ZonedDateTime.parse("2026-10-02T12:00:00+05:00")
        return TestResult(
            mode = TestMode.FULL,
            startedAt = now,
            finishedAt = now,
            host = "8.8.8.8",
            appVersion = "1.1.0",
            network = null,
            publicIp = "203.0.113.5",
            colo = "FRA",
            location = "DE",
            dns = emptyList(),
            http = null,
            tcp = null,
            gatewayPing = gatewayPing,
            targetPing = targetPing,
            hops = hops,
            cycles = 10,
            maxHops = 20,
            timeoutSec = 2,
            overheadMs = 12.0,
            overheadApplied = true,
            stopped = stopped,
            error = error,
            speed = speed,
            lan = lan,
        )
    }

    fun hop(
        number: Int,
        address: String,
        sent: Int,
        received: Int,
        avg: Double? = null,
        target: Boolean = false,
    ): HopRow {
        return HopRow(
            hop = number,
            address = address,
            addresses = if (address == "*") emptyList() else listOf(address),
            sent = sent,
            received = received,
            lossPercent = if (sent == 0) 0.0 else (sent - received) * 100.0 / sent,
            bestMs = avg,
            avgMs = avg,
            worstMs = avg,
            lastMs = avg,
            jitterMs = null,
            reachedTarget = target,
        )
    }
}
