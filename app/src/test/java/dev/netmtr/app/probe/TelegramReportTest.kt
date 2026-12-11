package dev.netmtr.app.probe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramReportTest {
    @Test
    fun captionIsPlainTextWithConclusions() {
        val text = TelegramReport.build(
            Samples.result(
                hops = listOf(Samples.hop(1, "192.168.1.1", sent = 10, received = 10, avg = 2.0, target = true)),
                speed = SpeedResult(
                    downloadMbps = 42.5,
                    downloadBytes = 8_000_000,
                    downloadMs = 1500,
                    uploadMbps = 11.0,
                    uploadBytes = 2_000_000,
                    uploadMs = 1400,
                    downloadError = null,
                    uploadError = null,
                ),
            ),
        )
        assertFalse(text.contains("<table"))
        assertTrue(text.contains("Выводы:"))
        assertTrue(text.contains("42.5 Мбит/с"))
        assertTrue(text.length <= TelegramReport.LIMIT)
    }

    @Test
    fun longCaptionIsCutToTelegramLimit() {
        val long = (1..200).joinToString("\n") { "строка номер $it" }
        val fitted = TelegramReport.fit(long)
        assertTrue(fitted.length <= TelegramReport.LIMIT)
        assertTrue(fitted.endsWith("полный отчёт в PDF"))
    }
}
