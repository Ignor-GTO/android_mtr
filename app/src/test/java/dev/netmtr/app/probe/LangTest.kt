package dev.netmtr.app.probe

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LangTest {
    @After
    fun reset() = Lang.apply(AppLanguage.RU)

    @Test
    fun englishReportHasNoCyrillic() {
        Lang.apply(AppLanguage.EN)
        val text = ReportText.build(Samples.result(stopped = true))
        assertTrue(text, text.contains("Conclusions"))
        assertFalse(text, Regex("[А-Яа-яЁё]").containsMatchIn(text))
        assertTrue(TestMode.FULL.title == "Full check")
    }

    @Test
    fun russianStaysDefault() {
        Lang.apply(AppLanguage.RU)
        assertTrue(ReportText.build(Samples.result()).contains("Выводы"))
    }
}
