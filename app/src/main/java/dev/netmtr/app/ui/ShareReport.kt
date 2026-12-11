package dev.netmtr.app.ui

import dev.netmtr.app.probe.tr
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

private val knownTelegramPackages = setOf(
    "org.telegram.messenger",
    "org.telegram.messenger.web",
    "org.thunderdog.challegram",
    "org.telegram.plus",
    "nekox.messenger",
    "com.exteragram.messenger",
    "tw.nekomimi.nekogram",
)

fun isTelegramPackage(packageName: String): Boolean {
    val name = packageName.lowercase()
    return packageName in knownTelegramPackages ||
        "telegram" in name ||
        "challegram" in name ||
        "nekogram" in name ||
        "exteragram" in name
}

/**
 * Почте и обычным приложениям уходит полный текст, мессенджерам Telegram —
 * короткая подпись (там лимит 1024 символа на подпись к файлу). PDF прикладывается всегда.
 */
fun shareReport(context: Context, plain: String, telegramText: String, subject: String, pdf: Uri) {
    val probe = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, pdf)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, plain)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("report", pdf)
    }
    val targets = resolveSendTargets(context, probe)
    if (targets.isEmpty()) {
        context.startActivity(Intent.createChooser(probe, tr("Отправить отчёт администратору", "Send the report to the administrator")))
        return
    }
    val intents = targets.map { info ->
        val packageName = info.activityInfo.packageName
        val forTelegram = isTelegramPackage(packageName)
        context.grantUriPermission(packageName, pdf, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent(Intent.ACTION_SEND).apply {
            component = ComponentName(packageName, info.activityInfo.name)
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdf)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, if (forTelegram) telegramText else plain)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("report", pdf)
        }
    }
    val chooser = Intent.createChooser(intents.first(), tr("Отправить отчёт администратору", "Send the report to the administrator")).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("report", pdf)
    }
    if (intents.size > 1) {
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, intents.drop(1).toTypedArray())
    }
    context.startActivity(chooser)
}

@Suppress("DEPRECATION")
private fun resolveSendTargets(context: Context, intent: Intent) =
    if (Build.VERSION.SDK_INT >= 33) {
        context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        context.packageManager.queryIntentActivities(intent, 0)
    }
