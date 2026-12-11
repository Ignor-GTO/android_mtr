package dev.netmtr.app.probe

import java.util.Locale

/**
 * Язык интерфейса и отчётов. Строки пишутся парой прямо в коде: tr("русский", "English").
 * Так перевод виден рядом с оригиналом и не расходится с ним.
 */
enum class AppLanguage { SYSTEM, RU, EN }

object Lang {
    @Volatile
    var english: Boolean = false
        private set

    // В этих странах русский обычно понятнее английского.
    private val russianSpeaking = setOf("ru", "uz", "kk", "ky", "tg", "be", "uk", "az", "hy", "ka", "tk")

    fun apply(choice: AppLanguage) {
        english = when (choice) {
            AppLanguage.RU -> false
            AppLanguage.EN -> true
            AppLanguage.SYSTEM -> Locale.getDefault().language !in russianSpeaking
        }
    }
}

fun tr(ru: String, en: String): String = if (Lang.english) en else ru
