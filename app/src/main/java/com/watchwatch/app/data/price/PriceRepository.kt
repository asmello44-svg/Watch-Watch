package com.watchwatch.app.data.price

import com.watchwatch.app.data.net.Urls
import com.watchwatch.app.data.db.CollectionDao
import com.watchwatch.app.data.db.ConditionFilter
import com.watchwatch.app.data.db.OwnershipStatus
import com.watchwatch.app.data.db.PriceDao
import com.watchwatch.app.data.db.PriceOfferEntity
import com.watchwatch.app.data.db.PricePointEntity
import com.watchwatch.app.data.db.PriceTrackerEntity
import com.watchwatch.app.data.net.Http
import com.watchwatch.app.data.settings.AppSettings
import com.watchwatch.app.data.settings.SettingsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

data class RefreshOutcome(
    val tracker: PriceTrackerEntity,
    val offers: List<PriceOfferEntity>,
    val events: List<DealEvent>,
    val errors: List<String>,
)

data class QuickLink(val name: String, val url: String)

class PriceRepository(
    http: Http,
    private val dao: PriceDao,
    private val collectionDao: CollectionDao,
    private val settings: SettingsRepository,
) {
    private val sources: List<PriceSource> = listOf(
        EbayBrowseSource(http),
        SerpApiShoppingSource(http),
        ShopifyDealerSource(http),
        ListingPageSource(http),
    )

    val trackers: Flow<List<PriceTrackerEntity>> = dao.observeTrackers()
    val allOffers: Flow<List<PriceOfferEntity>> = dao.observeAllOffers()
    val allHistory: Flow<List<PricePointEntity>> = dao.observeAllHistory()
    fun tracker(id: Long) = dao.observeTracker(id)
    fun offers(trackerId: Long) = dao.observeOffers(trackerId)
    fun history(trackerId: Long) = dao.observeHistory(trackerId)
    fun trackerForCatalog(catalogId: String) = dao.observeTrackerForCatalog(catalogId)
    fun trackerForItem(itemId: Long) = dao.observeTrackerForItem(itemId)

    fun sourceStatuses(s: AppSettings): List<SourceStatus> {
        val ctx = context(s, emptyList())
        return sources.filter { it.id != "listings" }.map { src ->
            SourceStatus(
                id = src.id,
                name = src.displayName,
                configured = src.isConfigured(ctx),
                description = when (src.id) {
                    "ebay" -> "Official eBay Browse API · flags Authenticity Guarantee & top-rated sellers"
                    "google_shopping" -> "Scans offers across the web via Google Shopping (SerpApi)"
                    else -> "Shopify-based dealers you trust"
                },
            )
        }
    }

    suspend fun createTracker(
        brand: String,
        model: String,
        reference: String,
        catalogId: String? = null,
        collectionItemId: Long? = null,
        targetPrice: Double? = null,
        condition: ConditionFilter = ConditionFilter.ANY,
        trackedUrls: List<String> = emptyList(),
    ): Long {
        val s = settings.current()
        val query = listOf(brand, reference.ifBlank { model }).joinToString(" ").trim()
        return dao.insertTracker(
            PriceTrackerEntity(
                catalogId = catalogId,
                collectionItemId = collectionItemId,
                brand = brand,
                model = model,
                reference = reference,
                query = query,
                targetPrice = targetPrice,
                condition = condition,
                trackedUrls = trackedUrls,
                currency = s.currency,
            ),
        )
    }

    suspend fun updateTracker(tracker: PriceTrackerEntity) = dao.upsertTracker(tracker)
    suspend fun deleteTracker(tracker: PriceTrackerEntity) = dao.deleteTracker(tracker)

    suspend fun addTrackedUrl(trackerId: Long, url: String) {
        val t = dao.getTracker(trackerId) ?: return
        if (url !in t.trackedUrls) dao.upsertTracker(t.copy(trackedUrls = t.trackedUrls + url))
    }

    suspend fun refreshAll(): List<RefreshOutcome> = dao.enabledTrackers().map { refresh(it) }

    suspend fun refresh(trackerId: Long): RefreshOutcome? = dao.getTracker(trackerId)?.let { refresh(it) }

    /** Queries every configured source, stores offers + history, and returns alert-worthy events. */
    suspend fun refresh(tracker: PriceTrackerEntity): RefreshOutcome = coroutineScope {
        val s = settings.current()
        val ctx = context(s, tracker.trackedUrls)
        val query = PriceQuery(
            brand = tracker.brand,
            model = tracker.model,
            reference = tracker.reference,
            text = tracker.query,
            condition = tracker.condition,
            currency = tracker.currency,
        )
        val errors: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        val results = sources.filter { it.isConfigured(ctx) }.map { src ->
            async {
                runCatching { src.search(query, ctx) }
                    .onFailure { errors += "${src.displayName}: ${it.message ?: it::class.simpleName}" }
                    .getOrDefault(emptyList())
                    .let { offers -> if (src.id == "listings") offers else offers.filter { OfferFilter.isRelevant(it.title, query) } }
            }
        }.flatMap { it.await() }

        val cleaned = OfferFilter.withoutOutliers(results)
            .distinctBy { it.url }
            .map { offer ->
                val verdict = ReputableSellers.evaluate(offer, s.trustedSellers)
                PriceOfferEntity(
                    trackerId = tracker.id,
                    sourceId = offer.sourceId,
                    sourceName = offer.sourceName,
                    seller = offer.seller,
                    title = offer.title,
                    price = offer.price,
                    originalPrice = offer.originalPrice?.takeIf { it > offer.price },
                    currency = offer.currency,
                    condition = offer.condition,
                    url = offer.url,
                    imageUrl = offer.imageUrl,
                    reputable = verdict.reputable || offer.sourceId == "listings",
                    reputationNote = verdict.note,
                )
            }
            .sortedBy { it.price }
            .take(60)

        val now = System.currentTimeMillis()
        val considered = if (s.reputableOnly) cleaned.filter { it.reputable } else cleaned
        val best = considered.minByOrNull { it.price }
        val median = OfferFilter.median(considered.map { it.price })
        val events = DealAnalyzer.analyze(tracker, best, considered, s.saleThresholdPercent)

        dao.replaceOffers(tracker.id, cleaned)
        if (best != null) {
            dao.insertPricePoint(PricePointEntity(trackerId = tracker.id, timestamp = now, bestPrice = best.price, medianPrice = median, offerCount = considered.size))
        }
        val notified = events.isNotEmpty()
        val updated = tracker.copy(
            lastBestPrice = best?.price ?: tracker.lastBestPrice,
            lastBestSource = best?.let { it.seller ?: it.sourceName } ?: tracker.lastBestSource,
            lastBestUrl = best?.url ?: tracker.lastBestUrl,
            lastMedianPrice = median ?: tracker.lastMedianPrice,
            lowestEverPrice = listOfNotNull(tracker.lowestEverPrice, best?.price).minOrNull(),
            lastNotifiedPrice = if (notified) best?.price else tracker.lastNotifiedPrice,
            lastCheckedAt = now,
            lastError = when {
                errors.isNotEmpty() && cleaned.isEmpty() -> errors.joinToString("\n")
                sources.none { it.isConfigured(ctx) } -> NO_SOURCES
                else -> null
            },
        )
        dao.upsertTracker(updated)

        // Keep the collection's estimated value in sync with the market.
        val itemId = tracker.collectionItemId
        if (itemId != null && median != null) {
            val item = collectionDao.get(itemId)
            if (item != null && item.status == OwnershipStatus.OWNED) collectionDao.updateEstimatedValue(itemId, median, now)
        }
        RefreshOutcome(updated, cleaned, events, errors)
    }

    private fun context(s: AppSettings, urls: List<String>) = PriceSourceContext(
        ebayClientId = s.ebayClientId,
        ebayClientSecret = s.ebayClientSecret,
        ebayMarketplace = s.ebayMarketplace,
        serpApiKey = s.serpApiKey,
        shopifyDealers = s.shopifyDealers,
        trackedUrls = urls,
    )

    companion object {
        const val NO_SOURCES = "Add an eBay or SerpApi key in Settings, or track a listing URL, to fetch prices automatically."

        /** Hand-off links to search reputable marketplaces in the browser. */
        fun quickLinks(brand: String, model: String, reference: String): List<QuickLink> {
            val q = Urls.encode(listOf(brand, reference.ifBlank { model }).joinToString(" ").trim())
            return listOf(
                QuickLink("Google Shopping", "https://www.google.com/search?tbm=shop&q=$q"),
                QuickLink("Chrono24", "https://www.chrono24.com/search/index.htm?query=$q"),
                QuickLink("eBay", "https://www.ebay.com/sch/i.html?_nkw=$q&_sacat=31387"),
                QuickLink("Jomashop", "https://www.jomashop.com/search?q=$q"),
                QuickLink("WatchCharts", "https://www.google.com/search?q=" + Urls.encode("site:watchcharts.com ${brand} ${reference.ifBlank { model }}")),
            )
        }
    }
}
