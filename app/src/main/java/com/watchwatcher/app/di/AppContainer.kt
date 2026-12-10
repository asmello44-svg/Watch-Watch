package com.watchwatcher.app.di

import android.content.Context
import android.util.Log
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.encyclopedia.EncyclopediaRepository
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.news.NewsRepository
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.reviews.ReviewRepository
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.data.video.VideoRepository
import com.watchwatcher.app.notifications.Notifier
import com.watchwatcher.app.notifications.PushManager
import com.watchwatcher.app.work.WorkScheduler
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency graph, created once by [com.watchwatcher.app.WatchWatcherApp]. */
class AppContainer(context: Context) {
    /** Long-lived work (seeding, scheduling, push registration). Failures are logged, never fatal. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("WatchWatcher", "Background task failed", e) },
    )

    val database: WatchDatabase by lazy { WatchDatabase.build(context) }
    val http: Http by lazy { Http(Http.buildClient(context.cacheDir)) }
    val settings = SettingsRepository(context)

    val catalog by lazy { CatalogRepository(context, database.catalogDao(), http, settings) }
    val collection by lazy { CollectionRepository(database.collectionDao(), database.priceDao()) }
    val prices by lazy {
        PriceRepository(http, database.priceDao(), database.collectionDao(), database.catalogDao(), settings, alerts = notifier::priceEvent)
    }
    val news by lazy { NewsRepository(http, database.newsDao(), settings) }
    val reviews by lazy { ReviewRepository(http) }
    val videos by lazy { VideoRepository(http) }
    val encyclopedia by lazy { EncyclopediaRepository(http) }
    val specs by lazy { ManufacturerSpecsService(http, catalog) }

    val notifier = Notifier(context)
    val scheduler = WorkScheduler(context)
    val push = PushManager(context, settings)

    /** Starts tracking prices for a watch just added to the Wanted list and checks them right away. */
    fun trackWanted(itemId: Long) {
        appScope.launch {
            val item = collection.get(itemId) ?: return@launch
            if (item.status != OwnershipStatus.WISHLIST) return@launch
            val trackerId = prices.trackWanted(item)
            runCatching { prices.refresh(trackerId) }
        }
    }
}
