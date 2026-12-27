package com.watchwatcher.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.di.AppContainer
import java.text.DateFormat
import java.util.Date

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as WatchWatcherApp).container

/** Opens web pages in a Custom Tab; YouTube links go to the YouTube app when installed. */
fun Context.openUrl(url: String, toolbarColor: androidx.compose.ui.graphics.Color? = null) {
    val uri = url.toUri()
    val host = uri.host.orEmpty()
    if (Urls.isOnSite(host, "youtube.com") || Urls.isOnSite(host, "youtu.be")) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    try {
        val builder = CustomTabsIntent.Builder().setShowTitle(true).setShareState(CustomTabsIntent.SHARE_STATE_ON)
        if (toolbarColor != null) {
            builder.setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarColor.toArgb()).build())
        }
        builder.build().launchUrl(this, uri)
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

fun Context.shareText(text: String, subject: String? = null) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
    }
    startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

object Fmt {
    fun relative(millis: Long?): String {
        if (millis == null || millis <= 0) return "never"
        val now = System.currentTimeMillis()
        if (now - millis in 0 until DateUtils.MINUTE_IN_MILLIS) return "just now"
        return DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    }

    fun date(millis: Long?): String = millis?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } ?: "—"

    /** A purchase, service or warranty date: a day, not a moment (see [CalendarDates]). */
    fun day(millis: Long?): String = millis?.let { CalendarDates.format(it) } ?: "—"

    fun mm(value: Double?): String? = value?.let { if (it % 1.0 == 0.0) "${it.toInt()} mm" else "$it mm" }

    fun waterResistance(m: Int?): String? = m?.let { "$it m (${(it / 10.0).let { bar -> if (bar % 1.0 == 0.0) bar.toInt() else bar }} bar)" }

    fun hours(h: Int?): String? = h?.let { if (it >= 72 && it % 24 == 0) "$it h (${it / 24} days)" else "$it h" }

    fun vph(v: Int?): String? = v?.let { "%,d vph (%.1f Hz)".format(it, it / 7200.0) }

    fun percent(p: Double): String = (if (p >= 0) "+" else "") + "%.1f%%".format(p)
}
