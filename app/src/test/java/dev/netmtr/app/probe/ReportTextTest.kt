package dev.netmtr.app.probe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTextTest {
    @Test
    fun reportHasConclusionsAndStoppedMark() {
        val text = ReportText.build(Samples.result(stopped = true, error = "Нет маршрута до сети"))
        assertTrue(text.contains("Выводы"))
        assertTrue(text.contains("остановлено"))
        assertTrue(text.contains("Нет маршрута до сети"))
    }

    @Test
    fun redactHidesDevicesAndIp() {
        val lan = LanSurvey(
            localAddress = "192.168.1.10",
            prefix = 24,
            scanned = 254,
            planned = 254,
            devices = listOf(LanDevice("192.168.1.20", "aa:bb:cc:dd:ee:ff", "Pixel-Ivan", 3.0, gateway = false)),
            note = null,
            error = null,
        )
        val text = ReportText.build(Redact.apply(Samples.result(lan = lan)))
        assertFalse(text.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(text.contains("Pixel-Ivan"))
        assertFalse(text.contains("203.0.113.5"))
        assertTrue(text.contains("203.0.113.x"))
    }
}
