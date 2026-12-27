package com.watchwatcher.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.R
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.preowned.PreOwnedWatch
import com.watchwatcher.app.data.price.DealAnalyzer
import com.watchwatcher.app.data.price.DealEvent
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.price.Shops

/** Where a notification tap should take the user. Encoded into the launch intent. */
sealed interface DeepLink {
    data class Tracker(val id: Long) : DeepLink
    data class Item(val id: Long) : DeepLink
    data class Catalog(val id: String) : DeepLink
    data class Url(val url: String) : DeepLink
    data object News : DeepLink
    data object Prices : DeepLink
    /** The Pre-owned part of the Prices tab, showing what's on the Wanted list. */
    data object PreOwned : DeepLink
    data object Collection : DeepLink
    data object Wanted : DeepLink
    data object Discover : DeepLink

    fun encode(): String = when (this) {
        is Tracker -> "tracker:$id"
        is Item -> "item:$id"
        is Catalog -> "catalog:$id"
        is Url -> "url:$url"
        News -> "news"
        Prices -> "prices"
        PreOwned -> "preowned"
        Collection -> "collection"
        Wanted -> "wanted"
        Discover -> "discover"
    }

    companion object {
        const val EXTRA = "com.watchwatcher.app.DEEP_LINK"

        fun decode(raw: String?): DeepLink? {
            if (raw.isNullOrBlank()) return null
            val key = raw.substringBefore(':')
            val value = raw.substringAfter(':', "")
            return when (key) {
                "tracker" -> value.toLongOrNull()?.let(::Tracker)
                "item" -> value.toLongOrNull()?.let(::Item)
                "catalog" -> value.takeIf { it.isNotBlank() }?.let(::Catalog)
                "url" -> value.takeIf { it.startsWith("http") }?.let(::Url)
                "news" -> News
                "prices" -> Prices
                "preowned" -> PreOwned
                "collection" -> Collection
                "wanted" -> Wanted
                "discover" -> Discover
                else -> null
            }
        }
    }
}

class Notifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannelGroups(
            listOf(
                NotificationChannelGroup(GROUP_PRICES, "Prices"),
                NotificationChannelGroup(GROUP_UPDATES, "Updates"),
            ),
        )
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_PRICE, "Price drops & targets", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "When a tracked watch drops in price or reaches your target"
                    group = GROUP_PRICES
                },
                NotificationChannel(CHANNEL_SALE, "Sales & deals", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "When a reputable shop puts a watch you track or want on sale"
                    group = GROUP_PRICES
                },
                NotificationChannel(CHANNEL_PRE_OWNED, "Pre-owned arrivals", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "When a watch on your Wanted list is in stock at Analog:Shift"
                    group = GROUP_PRICES
                },
                NotificationChannel(CHANNEL_NEWS, "Launches & news", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "New releases and stories about watches you follow"
                    group = GROUP_UPDATES
                },
                NotificationChannel(CHANNEL_REMINDERS, "Collection reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Service intervals and collection housekeeping"
                    group = GROUP_UPDATES
                },
                NotificationChannel(CHANNEL_PUSH, "Announcements", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Messages pushed from the Watch-Watcher service"
                    group = GROUP_UPDATES
                },
            ),
        )
    }

    fun canPost(): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && manager.areNotificationsEnabled()
    }

    /** Returns true only if the alert was posted (notifications allowed and its channel switched on). */
    fun priceEvent(tracker: PriceTrackerEntity, event: DealEvent): Boolean {
        val (title, text) = DealAnalyzer.headline(event, tracker.displayName, event.offer.currency)
        val channel = if (event is DealEvent.OnSale) CHANNEL_SALE else CHANNEL_PRICE
        val builder = base(channel, title, text, DeepLink.Tracker(tracker.id))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setGroup(GROUP_KEY_PRICES)
            .addAction(0, "View deal", pendingIntent(DeepLink.Url(event.offer.url), event.offer.url.hashCode()))
            .addAction(0, "Open tracker", pendingIntent(DeepLink.Tracker(tracker.id), tracker.id.toInt()))
        if (!channelEnabled(channel)) return false
        return post(NOTIF_PRICE_BASE + tracker.id.toInt(), builder)
    }

    private fun channelEnabled(id: String): Boolean =
        manager.getNotificationChannelCompat(id)?.importance != NotificationManagerCompat.IMPORTANCE_NONE

    fun newsDigest(articles: List<NewsArticleEntity>) {
        if (articles.isEmpty()) return
        if (articles.size == 1) {
            val a = articles.first()
            post(
                NOTIF_NEWS_BASE + (a.id.hashCode() and 0xFFFF),
                base(CHANNEL_NEWS, a.title, a.sourceName, DeepLink.Url(a.url))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(a.sourceName, a.summary).joinToString(" · "))),
            )
            return
        }
        val style = NotificationCompat.InboxStyle().setBigContentTitle("${articles.size} new watch stories")
        articles.take(6).forEach { style.addLine("${it.sourceName}: ${it.title}") }
        if (articles.size > 6) style.setSummaryText("+${articles.size - 6} more")
        post(
            NOTIF_NEWS_DIGEST,
            base(CHANNEL_NEWS, "${articles.size} new watch stories", articles.first().title, DeepLink.News)
                .setStyle(style)
                .setNumber(articles.size),
        )
    }

    /** Announces watches the brands just released, which the app has added to the database. */
    fun newReleases(watches: List<CatalogWatchEntity>) {
        if (watches.isEmpty()) return
        if (watches.size == 1) {
            val w = watches.first()
            val text = listOfNotNull(w.model, w.description).joinToString(" · ")
            post(
                NOTIF_RELEASE_BASE + (w.id.hashCode() and 0xFFFF),
                base(CHANNEL_NEWS, "New from ${w.brand}", w.model, DeepLink.Catalog(w.id))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text)),
            )
            return
        }
        val title = "${watches.size} new watches added"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        watches.take(6).forEach { style.addLine("${it.brand} ${it.model}") }
        if (watches.size > 6) style.setSummaryText("+${watches.size - 6} more")
        val brands = watches.map { it.brand }.distinct()
        val text = if (brands.size <= 3) "New from ${brands.joinToString(", ")}" else "New from ${brands.take(3).joinToString(", ")} and more"
        post(NOTIF_RELEASE_DIGEST, base(CHANNEL_NEWS, title, text, DeepLink.Discover).setStyle(style).setNumber(watches.size))
    }

    /** Watches on the Wanted list that a pre-owned dealer has in stock. Returns whether it was shown. */
    fun preOwnedArrivals(watches: List<PreOwnedWatch>, currency: String): Boolean {
        if (watches.isEmpty() || !channelEnabled(CHANNEL_PRE_OWNED)) return false
        val shop = Shops.ANALOG_SHIFT.name
        val first = watches.first()
        fun line(w: PreOwnedWatch) = "${w.fullName} · ${Money.format(w.price, currency)}"
        if (watches.size == 1) {
            val reference = first.reference.takeIf { it.isNotBlank() }?.let { "Ref. $it" }
            // Without a reference it was recognised by its name alone, so it may be another version.
            val text = listOfNotNull(Money.format(first.price, currency), "pre-owned at $shop", reference ?: "check the reference before you buy").joinToString(" · ")
            return post(
                NOTIF_PRE_OWNED_BASE + (first.id.hashCode() and 0xFFFF),
                base(CHANNEL_PRE_OWNED, "On your Wanted list: ${first.fullName}", text, DeepLink.Url(first.url))
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .addAction(0, "See it", pendingIntent(DeepLink.Url(first.url), first.url.hashCode()))
                    .addAction(0, "Pre-owned in the app", pendingIntent(DeepLink.PreOwned, DeepLink.PreOwned.encode().hashCode())),
            )
        }
        val title = "${watches.size} watches from your Wanted list, pre-owned"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        watches.take(6).forEach { style.addLine(line(it)) }
        style.setSummaryText(if (watches.size > 6) "+${watches.size - 6} more at $shop" else "At $shop")
        return post(
            NOTIF_PRE_OWNED_DIGEST,
            base(CHANNEL_PRE_OWNED, title, line(first), DeepLink.PreOwned)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setStyle(style)
                .setNumber(watches.size),
        )
    }

    fun serviceReminder(items: List<CollectionItemEntity>) {
        if (items.isEmpty()) return
        val title = if (items.size == 1) "Service due: ${items.first().displayName}" else "${items.size} watches are due for service"
        val text = items.joinToString(", ") { it.displayName }
        val link = if (items.size == 1) DeepLink.Item(items.first().id) else DeepLink.Collection
        post(NOTIF_SERVICE, base(CHANNEL_REMINDERS, title, text, link).setStyle(NotificationCompat.BigTextStyle().bigText(text)))
    }

    /** Returns whether the reminder was shown. */
    fun warrantyReminder(items: List<CollectionItemEntity>): Boolean {
        if (items.isEmpty()) return false
        val first = items.first()
        val title = if (items.size == 1) "Warranty ending: ${first.displayName}" else "${items.size} warranties end soon"
        val text = items.joinToString("\n") { item ->
            item.displayName + (item.warrantyUntil?.let { " · ends " + CalendarDates.format(it) } ?: "")
        }
        val link = if (items.size == 1) DeepLink.Item(first.id) else DeepLink.Collection
        if (!channelEnabled(CHANNEL_REMINDERS)) return false
        return post(NOTIF_WARRANTY, base(CHANNEL_REMINDERS, title, text, link).setStyle(NotificationCompat.BigTextStyle().bigText(text)))
    }

    fun remote(title: String, body: String, type: String?, link: DeepLink?) {
        val channel = when (type) {
            "price_drop", "target" -> CHANNEL_PRICE
            "sale" -> CHANNEL_SALE
            "news", "launch" -> CHANNEL_NEWS
            else -> CHANNEL_PUSH
        }
        post(
            NOTIF_REMOTE_BASE + ((title + body).hashCode() and 0xFFFF),
            base(channel, title, body, link ?: DeepLink.Collection).setStyle(NotificationCompat.BigTextStyle().bigText(body)),
        )
    }

    private fun base(channel: String, title: String, text: String, link: DeepLink) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setColor(ContextCompat.getColor(context, R.color.brand_primary))
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent(link, link.encode().hashCode()))

    private fun pendingIntent(link: DeepLink, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLink.EXTRA, link.encode())
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: Int, builder: NotificationCompat.Builder): Boolean {
        if (!canPost()) return false
        return runCatching { manager.notify(id, builder.build()) }.isSuccess
    }

    companion object {
        const val CHANNEL_PRICE = "price_alerts"
        const val CHANNEL_SALE = "sales"
        const val CHANNEL_PRE_OWNED = "pre_owned"
        const val CHANNEL_NEWS = "news"
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_PUSH = "push"
        private const val GROUP_PRICES = "prices"
        private const val GROUP_UPDATES = "updates"
        private const val GROUP_KEY_PRICES = "com.watchwatcher.app.PRICES"
        private const val NOTIF_PRICE_BASE = 10_000
        private const val NOTIF_NEWS_BASE = 200_000
        private const val NOTIF_NEWS_DIGEST = 2
        private const val NOTIF_SERVICE = 3
        private const val NOTIF_REMOTE_BASE = 300_000
        private const val NOTIF_RELEASE_BASE = 400_000
        private const val NOTIF_RELEASE_DIGEST = 4
        private const val NOTIF_WARRANTY = 5
        private const val NOTIF_PRE_OWNED_BASE = 500_000
        private const val NOTIF_PRE_OWNED_DIGEST = 6
    }
}
