package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.db.CatalogDao
import com.watchwatcher.app.data.db.CollectionDao
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceDao
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.Manufacturers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

data class RefreshOutcome(
    val tracker: PriceTrackerEntity,
    val offers: List<PriceOfferEntity>,
    val events: List<DealEvent>,
    val errors: List<String>,
)

data class QuickLink(val name: String, val url: String, val subtitle: String? = null, val featured: Boolean = false)

class PriceRepository(
    http: Http,
    private val dao: PriceDao,
    private val collectionDao: CollectionDao,
    private val catalogDao: CatalogDao,
    private val settings: SettingsRepository,
) {
    /** Only businesses: brand boutiques, shop websites, shop pages and Google Shopping filtered to reputable shops. */
    private val sources: List<PriceSource> = listOf(
        OfficialBoutiqueSource(http),
        ShopSiteSource(http),
        SerpApiShoppingSource(http),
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
        val ctx = context(s, emptyList(), officialUrl = "known")
        return sources.filter { it.id != "listings" }.map { src ->
            SourceStatus(
                id = src.id,
                name = src.displayName,
                configured = src.isConfigured(ctx),
                description = when (src.id) {
                    "official" -> "Retail prices from the brands' own websites"
                    "shops" -> ctx.shopSites.joinToString { it.name }.ifEmpty { "Add shop websites in Settings" }
                    else -> "Google Shopping (SerpApi), limited to reputable shops"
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

    /**
     * Watches on the Wanted list always have a price tracker, so a sale is never missed.
     * Reuses the tracker for the same catalog watch when there is one. Returns the tracker id.
     */
    suspend fun trackWanted(item: CollectionItemEntity): Long {
        dao.trackerForItem(item.id)?.let { return it.id }
        item.catalogId?.let { dao.trackerForCatalog(it) }?.let { t ->
            if (t.collectionItemId == null) dao.upsertTracker(t.copy(collectionItemId = item.id))
            if (!t.enabled) dao.upsertTracker(t.copy(collectionItemId = t.collectionItemId ?: item.id, enabled = true))
            return t.id
        }
        return createTracker(item.brand, item.model, item.reference, catalogId = item.catalogId, collectionItemId = item.id)
    }

    suspend fun updateTracker(tracker: PriceTrackerEntity) = dao.upsertTracker(tracker)
    suspend fun deleteTracker(tracker: PriceTrackerEntity) = dao.deleteTracker(tracker)

    /** Pins a shop's product page. Marketplace listings are refused. */
    suspend fun addTrackedUrl(trackerId: Long, url: String) {
        require(!Shops.isMarketplace(null, url)) { "Marketplace listings aren't tracked. Use a page from the shop's own website." }
        val t = dao.getTracker(trackerId) ?: return
        if (url !in t.trackedUrls) dao.upsertTracker(t.copy(trackedUrls = t.trackedUrls + url))
    }

    suspend fun refreshAll(): List<RefreshOutcome> = dao.enabledTrackers().map { refresh(it) }

    suspend fun refresh(trackerId: Long): RefreshOutcome? = dao.getTracker(trackerId)?.let { refresh(it) }

    /** Queries every configured source, stores offers + history, and returns alert-worthy events. */
    suspend fun refresh(tracker: PriceTrackerEntity): RefreshOutcome = coroutineScope {
        val s = settings.current()
        val officialUrl = tracker.catalogId?.let { catalogDao.get(it) }?.manufacturerUrl
        val ctx = context(s, tracker.trackedUrls, officialUrl)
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
                    .let { offers -> if (src.id == "listings" || src.id == "official") offers else offers.filter { OfferFilter.isRelevant(it.title, query) } }
            }
        }.flatMap { it.await() }

        // Only reputable businesses are kept: marketplace and unknown sellers are dropped entirely.
        val cleaned = OfferFilter.withoutOutliers(results)
            .distinctBy { it.url }
            .mapNotNull { offer ->
                val verdict = ReputableSellers.evaluate(offer, s.trustedSellers + s.shopSites)
                if (!verdict.reputable) return@mapNotNull null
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
                    reputable = true,
                    reputationNote = verdict.note,
                )
            }
            .sortedBy { it.price }
            .take(60)

        val now = System.currentTimeMillis()
        val considered = cleaned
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

    private fun context(s: AppSettings, urls: List<String>, officialUrl: String?) = PriceSourceContext(
        serpApiKey = s.serpApiKey,
        shopSites = shopSites(s),
        trackedUrls = urls,
        officialUrl = officialUrl,
    )

    private fun shopSites(s: AppSettings): List<ShopSite> =
        Shops.all.filter { it.shopify && Shops.isTrusted(it, s.trustedSellers) }.map { ShopSite(it.name, it.domains.first(), userAdded = false) } +
            s.shopSites.map { domain -> ShopSite(Urls.host("https://$domain") ?: domain, domain, userAdded = true) }

    companion object {
        const val NO_SOURCES = "No shop has listed this watch yet. Pin a shop's product page, add a SerpApi key in Settings, or tap Refresh specs so the brand's own price can be read."

        /** Where to buy: the brand's boutique, the featured shop (Henne Jewelers) and the user's reputable shops. */
        fun shopLinks(brand: String, model: String, reference: String, trusted: Set<String>): List<QuickLink> {
            val q = listOf(brand, reference.ifBlank { model }).joinToString(" ").trim()
            val official = Manufacturers.forBrand(brand)?.let { m ->
                QuickLink(
                    "${m.brand} boutique",
                    "https://www.google.com/search?q=" + Urls.encode("site:${m.domain.removePrefix("www.")} ${reference.ifBlank { model }}"),
                    "Official brand site",
                )
            }
            return listOfNotNull(official) + Shops.forBrand(brand, trusted).take(8).map { shop ->
                QuickLink(
                    shop.name,
                    shop.searchLink(q),
                    when {
                        shop.isAuthorizedFor(brand) -> "Authorized ${brand} dealer" + (shop.location?.let { " · $it" } ?: "")
                        else -> shop.type.label + (shop.location?.let { " · $it" } ?: "")
                    },
                    featured = shop.featured,
                )
            }
        }
    }
}
