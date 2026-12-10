package com.watchwatcher.app.notifications

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.watchwatcher.app.BuildConfig
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Remote push (Firebase Cloud Messaging). Active when the app is built with a
 * google-services.json; otherwise every alert is produced on-device by background workers.
 *
 * Data message contract (all values are strings):
 *  - `type`: price_drop | sale | target | news | launch | catalog_update | message
 *  - `title`, `body`: notification text
 *  - `url` (optional): page to open
 *  - `tracker_id` / `catalog_id` (optional): in-app destination
 */
class PushMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val container = (applicationContext as WatchWatcherApp).container
        val data = message.data
        val type = data["type"]
        if (type == "catalog_update") {
            container.scheduler.syncCatalogNow()
            if (data["title"] == null) return
        }
        val title = data["title"] ?: message.notification?.title ?: return
        val body = data["body"] ?: message.notification?.body ?: ""
        val link = data["tracker_id"]?.toLongOrNull()?.let { DeepLink.Tracker(it) }
            ?: data["catalog_id"]?.let { DeepLink.Catalog(it) }
            ?: data["url"]?.takeIf { it.startsWith("https://") }?.let { DeepLink.Url(it) }
            ?: if (type == "news" || type == "launch") DeepLink.News else null
        container.notifier.remote(title, body, type, link)
    }

    override fun onNewToken(token: String) {
        val container = (applicationContext as WatchWatcherApp).container
        container.appScope.launch { container.settings.setFcmToken(token) }
    }
}

class PushManager(private val context: Context, private val settings: SettingsRepository) {

    val isAvailable: Boolean
        get() = BuildConfig.FCM_ENABLED && runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    fun start(scope: CoroutineScope) {
        if (!isAvailable) return
        scope.launch {
            runCatching {
                val messaging = FirebaseMessaging.getInstance()
                settings.setFcmToken(messaging.token.await())
                TOPICS.forEach { messaging.subscribeToTopic(it).await() }
            }.onFailure { Log.w("PushManager", "FCM registration failed", it) }
        }
    }

    companion object {
        /** Topics a backend can publish to without knowing individual device tokens. */
        val TOPICS = listOf("watch-news", "catalog-updates")
    }
}
