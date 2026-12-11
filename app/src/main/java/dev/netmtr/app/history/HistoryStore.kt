package dev.netmtr.app.history

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dev.netmtr.app.probe.Conclusions
import dev.netmtr.app.probe.PdfReport
import dev.netmtr.app.probe.ReportText
import dev.netmtr.app.probe.TelegramReport
import dev.netmtr.app.probe.TestResult
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Properties

data class HistoryEntry(
    val id: String,
    val title: String,
    val host: String,
    val startedAt: String,
    val verdict: String,
    val stopped: Boolean,
)

/**
 * Хранит прошлые проверки на устройстве: текст, подпись для мессенджеров и PDF.
 * Нужна, чтобы сравнить «до» и «после» и переслать старый отчёт.
 * Лежит во внутренней памяти приложения, наружу ничего не уходит.
 */
class HistoryStore(private val context: Context) {
    private val root = File(context.filesDir, "history").apply { mkdirs() }

    fun save(result: TestResult): HistoryEntry {
        val id = result.startedAt.format(ID_FORMAT) + "-" + result.mode.name.lowercase()
        val dir = File(root, id).apply { mkdirs() }
        File(dir, REPORT).writeText(ReportText.build(result))
        File(dir, CAPTION).writeText(TelegramReport.build(result))
        File(dir, PDF).outputStream().use { PdfReport.write(result, it) }
        val verdict = Conclusions.build(result).firstOrNull { !it.startsWith("Проверка остановлена") }.orEmpty()
        val meta = Properties().apply {
            setProperty("title", result.mode.title)
            setProperty("host", result.host)
            setProperty("startedAt", result.startedAt.format(SHOW_FORMAT))
            setProperty("verdict", verdict.take(240))
            setProperty("stopped", result.stopped.toString())
        }
        File(dir, META).outputStream().use { meta.store(it, null) }
        trim()
        return entry(dir)!!
    }

    fun list(): List<HistoryEntry> {
        return root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .sortedByDescending { it.name }
            .mapNotNull(::entry)
    }

    fun text(id: String): String? = file(id, REPORT)?.readText()

    fun caption(id: String): String? = file(id, CAPTION)?.readText()

    fun pdfUri(id: String): Uri? {
        val pdf = file(id, PDF) ?: return null
        return FileProvider.getUriForFile(context, "${context.packageName}.files", pdf)
    }

    fun delete(id: String) {
        safeDir(id)?.deleteRecursively()
    }

    fun clear() {
        root.listFiles().orEmpty().forEach { it.deleteRecursively() }
    }

    private fun trim() {
        root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .sortedByDescending { it.name }
            .drop(LIMIT)
            .forEach { it.deleteRecursively() }
    }

    private fun entry(dir: File): HistoryEntry? {
        val metaFile = File(dir, META)
        if (!metaFile.exists()) return null
        val meta = Properties().apply { metaFile.inputStream().use { load(it) } }
        return HistoryEntry(
            id = dir.name,
            title = meta.getProperty("title").orEmpty(),
            host = meta.getProperty("host").orEmpty(),
            startedAt = meta.getProperty("startedAt").orEmpty(),
            verdict = meta.getProperty("verdict").orEmpty(),
            stopped = meta.getProperty("stopped") == "true",
        )
    }

    /** id приходит из интерфейса; не даём выйти за пределы папки истории. */
    private fun safeDir(id: String): File? {
        if (id.isBlank() || id.contains('/') || id.contains("..")) return null
        return File(root, id).takeIf { it.isDirectory }
    }

    private fun file(id: String, name: String): File? = safeDir(id)?.let { File(it, name) }?.takeIf { it.exists() }

    companion object {
        const val LIMIT = 50
        private const val REPORT = "report.txt"
        private const val CAPTION = "caption.txt"
        private const val PDF = "report.pdf"
        private const val META = "meta.properties"
        private val ID_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private val SHOW_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    }
}
