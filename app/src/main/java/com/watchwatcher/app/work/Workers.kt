package com.watchwatcher.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.backup.BackupOutcome
import com.watchwatcher.app.data.news.NewsRepository
import com.watchwatcher.app.data.settings.AppSettings
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

private val Context.container get() = (applicationContext as WatchWatcherApp).container

/** Re-checks prices for every tracked watch and pushes alerts for drops, sales and targets. */
class PriceCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Each check posts its own alert (see PriceRepository.refresh), so nothing is announced twice.
        runCatching { applicationContext.container.prices.refreshAll() }.getOrElse { return Result.retry() }
        return Result.success()
    }
}

/** Pulls the latest watch news and pushes launches/stories about watches the user follows. */
class NewsSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val s = c.settings.current()
        val result = runCatching { c.news.sync() }.getOrElse { return Result.retry() }
        if (s.notifyNews && result.newArticles.isNotEmpty()) {
            val items = c.collection.items.first()
            val interests = items.flatMap { listOf(it.brand, "${it.brand} ${it.model}".trim()) }.toSet()
            val picks = NewsRepository.selectForNotification(result.newArticles, interests, s.newsKeywords, s.notifyLaunchesOnlyForMyBrands)
            if (!result.firstSync && picks.isNotEmpty()) {
                c.notifier.newsDigest(picks.sortedByDescending { it.publishedAt })
                c.news.markNotified(picks.map { it.id })
            }
        }
        return Result.success()
    }
}

/** Keeps the local watch database current with the community catalog. */
class CatalogSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        runCatching { applicationContext.container.catalog.syncRemote() }
            .fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.failure() })
}

/** Fills in missing watch pictures from the brands' websites, a batch at a time, on Wi-Fi. */
class WatchImageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { applicationContext.container.watchImages.fillMissing() }
        return Result.success()
    }
}

/** Once a day, adds watches the brands have just put on their own stores, and announces them. */
class NewReleaseWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val s = c.settings.current()
        if (!s.autoAddReleases) return Result.success()
        val added = runCatching { c.releases.check() }.getOrElse { return if (runAttemptCount < 3) Result.retry() else Result.success() }
        if (s.notifyNews && added.isNotEmpty()) c.notifier.newReleases(added.reversed())
        return Result.success()
    }
}

/** Twice a day, looks for watches from the Wanted list in Analog:Shift's stock. */
class PreOwnedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        runCatching { applicationContext.container.preOwnedAlerts.check() }
            .fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.success() })
}

/** Weekly look at the collection for services coming due and warranties about to end. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        if (!c.settings.current().notifyServiceReminders) return Result.success()
        val stats = c.collection.snapshot.first().stats
        c.notifier.serviceReminder(stats.serviceDue)
        // Each warranty is announced once, about a month before it ends.
        val ending = stats.warrantyEnding.associateBy { "${it.id}:${it.warrantyUntil}" }
        val fresh = c.settings.newWarrantyNotices(ending.keys)
        val shown = c.notifier.warrantyReminder(ending.filterKeys { it in fresh }.values.toList())
        c.settings.recordWarrantyNotices(current = ending.keys, announced = if (shown) fresh else emptySet())
        return Result.success()
    }
}

/** Backs up to the user's Google Drive when they're signed in and something changed. */
class GoogleBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (val outcome = applicationContext.container.googleBackup.backUp()) {
            is BackupOutcome.Failed -> if (outcome.retryable && runAttemptCount < 3) Result.retry() else Result.success()
            else -> Result.success()
        }
}

class WorkScheduler(private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val wifi = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()

    fun schedule(s: AppSettings) {
        wm.enqueueUniquePeriodicWork(
            PRICE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<PriceCheckWorker>(s.priceCheckIntervalHours.toLong().coerceAtLeast(1), TimeUnit.HOURS)
                .setConstraints(network)
                .setInitialDelay(10, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            NEWS_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<NewsSyncWorker>(s.newsCheckIntervalHours.toLong().coerceAtLeast(1), TimeUnit.HOURS)
                .setConstraints(network)
                .setInitialDelay(5, TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            CATALOG_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CatalogSyncWorker>(3, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            RELEASE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<NewReleaseWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setInitialDelay(30, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            PRE_OWNED_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<PreOwnedWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setInitialDelay(20, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            IMAGE_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchImageWorker>(1, TimeUnit.DAYS)
                .setConstraints(wifi)
                .setInitialDelay(2, TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            BACKUP_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<GoogleBackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(network)
                .setInitialDelay(1, TimeUnit.HOURS)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            REMINDER_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(7, TimeUnit.DAYS).setInitialDelay(1, TimeUnit.DAYS).build(),
        )
    }

    fun syncCatalogNow() = wm.enqueueUniqueWork(
        "catalog-now",
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<CatalogSyncWorker>()
            .setConstraints(network)
            .build(),
    )

    /** Looks for missing pictures as soon as the phone is on Wi-Fi. */
    fun findPicturesOnWifi() = wm.enqueueUniqueWork(
        "images-on-wifi",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<WatchImageWorker>().setConstraints(wifi).build(),
    )

    /** Backs up shortly after the app goes to the background, once there's a connection. Does nothing when signed out. */
    fun backUpSoon() = wm.enqueueUniqueWork(
        "backup-soon",
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<GoogleBackupWorker>()
            .setConstraints(network)
            .setInitialDelay(15, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build(),
    )

    companion object {
        const val PRICE_WORK = "price-check"
        const val NEWS_WORK = "news-sync"
        const val CATALOG_WORK = "catalog-sync"
        const val REMINDER_WORK = "service-reminders"
        const val IMAGE_WORK = "watch-images"
        const val BACKUP_WORK = "google-backup"
        const val RELEASE_WORK = "new-releases"
        const val PRE_OWNED_WORK = "pre-owned"
    }
}
