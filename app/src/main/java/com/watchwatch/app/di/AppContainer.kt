package com.watchwatch.app.di

import android.content.Context
import android.util.Log
import com.watchwatch.app.data.catalog.CatalogRepository
import com.watchwatch.app.data.collection.CollectionRepository
import com.watchwatch.app.data.db.WatchDatabase
import com.watchwatch.app.data.encyclopedia.EncyclopediaRepository
import com.watchwatch.app.data.net.Http
import com.watchwatch.app.data.news.NewsRepository
import com.watchwatch.app.data.price.PriceRepository
import com.watchwatch.app.data.reviews.ReviewRepository
import com.watchwatch.app.data.settings.SettingsRepository
import com.watchwatch.app.data.specs.ManufacturerSpecsService
import com.watchwatch.app.data.video.VideoRepository
import com.watchwatch.app.notifications.Notifier
import com.watchwatch.app.notifications.PushManager
import com.watchwatch.app.work.WorkScheduler
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency graph, created once by [com.watchwatch.app.WatchWatchApp]. */
class AppContainer(context: Context) {
    /** Long-lived work (seeding, scheduling, push registration). Failures are logged, never fatal. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("WatchWatch", "Background task failed", e) },
    )

    val database: WatchDatabase by lazy { WatchDatabase.build(context) }
    val http: Http by lazy { Http(Http.buildClient(context.cacheDir)) }
    val settings = SettingsRepository(context)

    val catalog by lazy { CatalogRepository(context, database.catalogDao(), http, settings) }
    val collection by lazy { CollectionRepository(database.collectionDao()) }
    val prices by lazy { PriceRepository(http, database.priceDao(), database.collectionDao(), settings) }
    val news by lazy { NewsRepository(http, database.newsDao(), settings) }
    val reviews by lazy { ReviewRepository(http) }
    val videos by lazy { VideoRepository(http) }
    val encyclopedia by lazy { EncyclopediaRepository(http) }
    val specs by lazy { ManufacturerSpecsService(http, catalog) }

    val notifier = Notifier(context)
    val scheduler = WorkScheduler(context)
    val push = PushManager(context, settings)
}
