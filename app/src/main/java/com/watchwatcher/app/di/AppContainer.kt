package com.watchwatcher.app.di

import java.io.File
import com.watchwatcher.app.data.snap.PhotoTextReader
import com.watchwatcher.app.data.snap.PlayServicesTextReader
import com.watchwatcher.app.data.preowned.PreOwnedAlerts
import com.watchwatcher.app.data.preowned.PreOwnedStore
import android.content.Context
import android.util.Log
import com.watchwatcher.app.data.backup.BackupSnapshots
import com.watchwatcher.app.data.backup.DriveBackupStore
import com.watchwatcher.app.data.backup.GoogleBackup
import com.watchwatcher.app.data.backup.GoogleDriveAuth
import com.watchwatcher.app.data.backup.PlayServicesDriveAuth
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.catalog.NewReleaseFinder
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.collection.WatchDocuments
import com.watchwatcher.app.data.report.InsuranceReport
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.news.NewsRepository
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.guides.GuideRepository
import com.watchwatcher.app.data.reviews.ReviewRepository
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.data.specs.WatchImages
import com.watchwatcher.app.data.share.CodeScanner
import com.watchwatcher.app.data.share.FriendRepository
import com.watchwatcher.app.data.share.PlayServicesCodeScanner
import com.watchwatcher.app.data.share.ShareCards
import com.watchwatcher.app.data.video.VideoFeeds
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
    private val appContext: Context = context.applicationContext

    /** Long-lived work (seeding, scheduling, push registration). Failures are logged, never fatal. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("WatchWatcher", "Background task failed", e) },
    )

    val database: WatchDatabase by lazy { WatchDatabase.build(context) }
    val http: Http by lazy { Http(Http.buildClient(context.cacheDir)) }
    val settings = SettingsRepository(context)

    val catalog by lazy { CatalogRepository(context, database.catalogDao(), http, settings) }
    val collection by lazy { CollectionRepository(database.collectionDao(), database.priceDao()) }
    val documents by lazy { WatchDocuments(appContext, database.collectionDao()) }
    val report by lazy { InsuranceReport(appContext, database.collectionDao(), database.catalogDao(), documents) }
    val prices by lazy {
        PriceRepository(http, database.priceDao(), database.collectionDao(), database.catalogDao(), settings, alerts = notifier::priceEvent)
    }
    val preOwned by lazy { PreOwnedStore(http, java.io.File(appContext.cacheDir, "pre-owned.json")) }
    val preOwnedAlerts by lazy { PreOwnedAlerts(settings, { database.collectionDao().getAll() }, { preOwned.latest() }, notifier::preOwnedArrivals) }
    val news by lazy { NewsRepository(http, database.newsDao(), settings) }
    val reviews by lazy { ReviewRepository(http) }
    val guides by lazy { GuideRepository(appContext) }
    val videos by lazy { VideoRepository(http) }
    val videoFeeds by lazy { VideoFeeds(http, java.io.File(appContext.cacheDir, "videos")) }
    val friends by lazy { FriendRepository(database.friendDao(), database.collectionDao(), database.catalogDao(), settings) }
    val shareCards by lazy { ShareCards(appContext) }
    var codeScanner: CodeScanner = PlayServicesCodeScanner()
    var photoText: PhotoTextReader = PlayServicesTextReader()

    /** Where the camera app leaves a photo of a watch's card; emptied once the watch is saved. */
    val snaps = File(appContext.cacheDir, "snaps")
    val specs by lazy { ManufacturerSpecsService(http, catalog) }
    val watchImages by lazy { WatchImages(database.catalogDao(), specs) }
    val releases by lazy { NewReleaseFinder(http, catalog, settings) }
    val googleAuth: GoogleDriveAuth by lazy { PlayServicesDriveAuth(appContext) }
    val googleBackup by lazy { GoogleBackup(BackupSnapshots(database, settings), DriveBackupStore(http), googleAuth, settings) }

    val notifier = Notifier(context)
    val scheduler = WorkScheduler(context)
    val push = PushManager(context, settings)

    /**
     * Fetches a picture of a watch from its brand's website if it has none. On mobile data only the watch's
     * linked product page is read; the larger sitemap search waits for Wi-Fi.
     */
    fun lookUpPicture(catalogId: String?) {
        if (catalogId == null) return
        appScope.launch {
            val onWifi = !isMetered()
            val found = watchImages.fill(catalogId, searchSitemaps = onWifi)
            if (found == null && !onWifi) scheduler.findPicturesOnWifi()
        }
    }

    private fun isMetered(): Boolean =
        appContext.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    /** Starts tracking prices for a watch just added to the Wanted list and checks them right away. */
    fun trackWanted(itemId: Long) {
        appScope.launch {
            val item = collection.get(itemId) ?: return@launch
            lookUpPicture(item.catalogId)
            if (item.status != OwnershipStatus.WISHLIST) return@launch
            val trackerId = prices.trackWanted(item)
            runCatching { prices.refresh(trackerId) }
        }
    }
}
