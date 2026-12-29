package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.net.LinkOnlySites
import com.watchwatcher.app.data.ExcludedSources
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
    /** The event a notification was shown for, if any. */
    val alerted: DealEvent? = null,
)

/** Shows a price alert. Returns true only when the notification was actually posted. */
fun interface PriceAlertPoster {
    fun post(tracker: PriceTrackerEntity, event: DealEvent): Boolean
}

/** A link to search a shop for a watch; [preferred] marks the user's preferred dealer. */
data class QuickLink(val name: String, val url: String, val subtitle: String? = null, val preferred: Boolean = false)

class PriceRepository(
    http: Http,
    private val dao: PriceDao,
    private val collectionDao: CollectionDao,
    private val catalogDao: CatalogDao,
    private val settings: SettingsRepository,
    private val alerts: PriceAlertPoster = PriceAlertPoster { _, _ -> false },
    /** Only businesses: brand boutiques, shop websites, shop pages and Google Shopping filtered to reputable shops. */
    private val sources: List<PriceSource> = listOf(
        OfficialBoutiqueSource(http),
        ShopSiteSource(http),
        SerpApiShoppingSource(http),
        ListingPageSource(http),
    ),
) {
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
        // One tracker per catalog watch, so the same deal is never announced twice.
        catalogId?.let { dao.trackerForCatalog(it) }?.let { existing ->
            val merged = existing.copy(
                enabled = true,
                collectionItemId = existing.collectionItemId ?: collectionItemId,
                targetPrice = targetPrice ?: existing.targetPrice,
                trackedUrls = (existing.trackedUrls + trackedUrls).distinct(),
            )
            if (merged != existing) dao.upsertTracker(merged)
            return existing.id
        }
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
        return createTracker(item.brand, item.model, item.reference, catalogId = item.catalogId, collectionItemId = item.id)
    }

    suspend fun updateTracker(tracker: PriceTrackerEntity) = dao.upsertTracker(tracker)
    suspend fun deleteTracker(tracker: PriceTrackerEntity) = dao.deleteTracker(tracker)

    /** Pins a shop's product page. Pages that can't be tracked (see [whyNotTracked]) are refused. */
    suspend fun addTrackedUrl(trackerId: Long, url: String) {
        whyNotTracked(url)?.let { throw IllegalArgumentException(it) }
        val t = dao.getTracker(trackerId) ?: return
        if (url !in t.trackedUrls) dao.upsertTracker(t.copy(trackedUrls = t.trackedUrls + url))
    }

    /** Watches your shops list for a search, with their prices (the Search screen's "At authorized dealers"). */
    suspend fun browseShops(term: String): List<FoundOffer> {
        val s = settings.current()
        val shops = sources.filterIsInstance<ShopSiteSource>().firstOrNull() ?: return emptyList()
        // A brand's own store is only asked when the search names that brand.
        val brand = Manufacturers.detect(term)?.brand
        val sites = shopSites(s).filter { it.brand == null || it.brand == brand }
        // The user's preferred dealer's listings come first; the rest keep their order.
        return shops.browse(term, sites, fallbackCurrency = s.currency)
            .filterNot { ExcludedSources.matches(it.seller, it.url, it.title) }
            .sortedByDescending { s.isYourDealer(it.seller, it.url, brand.orEmpty()) }
    }

    suspend fun refreshAll(): List<RefreshOutcome> = dao.enabledTrackers().mapNotNull { refresh(it) }

    suspend fun refresh(trackerId: Long): RefreshOutcome? = dao.getTracker(trackerId)?.let { refresh(it) }

    /**
     * Queries every configured source, stores offers and history, and posts a notification for the most
     * important deal. Every check does this, whether the user or the background job asked, so a deal found
     * while the app is open is still announced once. Returns null if the tracker was deleted meanwhile.
     */
    private suspend fun refresh(tracker: PriceTrackerEntity): RefreshOutcome? = coroutineScope {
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
                    .let { offers -> if (src.id == "listings" || src.id == "official") offers else offers.filter { OfferFilter.isRelevant(it.title, query, it.matchText) } }
            }
        }.flatMap { it.await() }
            .map { offer ->
                // Everything a pre-owned specialist sells is pre-owned, even where the listing doesn't say so.
                if (!offer.isPreOwned && Shops.match(offer.seller, offer.url)?.type == ShopType.PRE_OWNED) offer.copy(condition = Condition.PRE_OWNED) else offer
            }
            .filterNot { it.isPreOwned && tracker.condition == ConditionFilter.NEW }

        // Only reputable businesses are kept: marketplace and unknown sellers are dropped entirely.
        // Prices in another currency can't be compared with the rest, so they are left out too.
        val (sameCurrency, foreign) = results.partition { it.currency.equals(tracker.currency, ignoreCase = true) }
        val otherCurrencies = foreign.map { it.currency.uppercase() }.toSortedSet()
        val cleaned = OfferFilter.withoutOutliers(sameCurrency)
            // Two sources can find the same page. The one that also knows the price before the sale is kept.
            .sortedBy { if (it.originalPrice != null) 0 else 1 }
            .distinctBy { it.url }
            .mapNotNull { offer ->
                if (ExcludedSources.matches(offer.seller, offer.url, offer.title)) return@mapNotNull null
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
        val best = cleaned.minByOrNull { it.price }
        val median = OfferFilter.median(cleaned.map { it.price })
        val point = best?.let { PricePointEntity(trackerId = tracker.id, timestamp = now, bestPrice = it.price, medianPrice = median, offerCount = cleaned.size) }

        // Saved against the tracker as it is now: a target or alert setting changed during the check is kept.
        val (before, updated) = dao.recordCheck(tracker.id, cleaned, point) { current ->
            current.copy(
                lastBestPrice = best?.price ?: current.lastBestPrice,
                lastBestSource = best?.let { it.seller ?: it.sourceName } ?: current.lastBestSource,
                lastBestUrl = best?.url ?: current.lastBestUrl,
                lastMedianPrice = median ?: current.lastMedianPrice,
                lowestEverPrice = listOfNotNull(current.lowestEverPrice, best?.price).minOrNull(),
                lastNotifiedPrice = DealAnalyzer.notifiedPriceAfterCheck(current.lastNotifiedPrice, best?.price, s.saleThresholdPercent),
                lastCheckedAt = now,
                lastError = when {
                    errors.isNotEmpty() && cleaned.isEmpty() -> errors.joinToString("\n")
                    cleaned.isEmpty() && otherCurrencies.isNotEmpty() ->
                        "Shops only listed this watch in ${otherCurrencies.joinToString()}, and this tracker compares prices in ${current.currency}."
                    sources.none { it.isConfigured(ctx) } -> NO_SOURCES
                    else -> null
                },
            )
        } ?: return@coroutineScope null

        // Announce the most important deal, and remember it only once the notification is really shown.
        val events = DealAnalyzer.analyze(before, best, cleaned, s.saleThresholdPercent)
        val pick = DealAnalyzer.pick(events, s.notifySales, s.notifyPriceDrops)
        val shown = pick != null && best != null && alerts.post(updated, pick)
        val alert = pick.takeIf { shown }
        val result = if (shown && best != null) {
            dao.markNotified(updated.id, best.price)
            updated.copy(lastNotifiedPrice = best.price)
        } else {
            updated
        }

        // Keep the collection's estimated value in sync with the market.
        val itemId = updated.collectionItemId
        if (itemId != null && median != null) {
            val item = collectionDao.get(itemId)
            if (item != null && item.status == OwnershipStatus.OWNED) collectionDao.updateEstimatedValue(itemId, median, now)
        }
        RefreshOutcome(result, cleaned, events, errors, alert)
    }

    private fun context(s: AppSettings, urls: List<String>, officialUrl: String?) = PriceSourceContext(
        serpApiKey = s.serpApiKey,
        shopSites = shopSites(s),
        trackedUrls = urls,
        officialUrl = officialUrl,
    )

    private fun shopSites(s: AppSettings): List<ShopSite> =
        Shops.all.filter { it.shopify && Shops.isTrusted(it, s.trustedSellers) }.map {
            ShopSite(
                // Brand stores may price in the visitor's currency, so they are asked rather than assumed.
                it.name, it.domains.first(), userAdded = false, currency = it.currency.takeIf { _ -> it.type != ShopType.BOUTIQUE },
                brand = it.authorizedBrands.singleOrNull()?.takeIf { _ -> it.type == ShopType.BOUTIQUE },
                preOwned = it.type == ShopType.PRE_OWNED,
            )
        } +
            s.shopSites.map { domain -> ShopSite(Urls.host("https://$domain") ?: domain, domain, userAdded = true) }

    companion object {
        const val NO_SOURCES = "No shop has listed this watch yet. Pin a shop's product page, add a SerpApi key in Settings, or tap Refresh specs so the brand's own price can be read."

        /**
         * Where to buy: the brand's own store, the user's preferred dealer and their other reputable shops.
         * [preferred] is the preference in effect ([Shops.effectivePreferred]).
         */
        fun shopLinks(brand: String, model: String, reference: String, trusted: Set<String>, preferred: String = ""): List<QuickLink> {
            val brandPreferred = preferred == Shops.BRAND_STORE_CHOICE
            val q = listOf(brand, reference.ifBlank { model }).joinToString(" ").trim()
            val store = Shops.brandStore(brand)
            val official = store?.let { QuickLink("${brand} store", it.searchLink(reference.ifBlank { model }), "Official brand store", brandPreferred) }
                ?: Manufacturers.forBrand(brand)?.let { m ->
                QuickLink(
                    "${m.brand} boutique",
                    "https://www.google.com/search?q=" + Urls.encode("site:${m.domain.removePrefix("www.")} ${reference.ifBlank { model }}"),
                    "Official brand site",
                    brandPreferred,
                )
            }
            // Pre-owned specialists have a list of their own, unless one is the user's dealer.
            val dealers = Shops.forBrand(brand, trusted, preferred)
                .filter { it != store && (it.type != ShopType.PRE_OWNED || Shops.isPreferred(it, brand, preferred)) }
            return listOfNotNull(official) + dealers.take(8).map { shop ->
                QuickLink(
                    shop.name,
                    shop.searchLink(q),
                    when {
                        shop.isAuthorizedFor(brand) -> "Authorized ${brand} dealer" + (shop.location?.let { " · $it" } ?: "")
                        else -> shop.type.label + (shop.location?.let { " · $it" } ?: "")
                    },
                    preferred = Shops.isPreferred(shop, brand, preferred),
                )
            }
        }

        /** Why the app can't follow the price on a page, or null when it can. */
        fun whyNotTracked(url: String): String? = when {
            Shops.isMarketplace(null, url) -> "Marketplace listings aren't tracked. Use a page from the shop's own website."
            else -> LinkOnlySites.nameFor(url)?.let(LinkOnlySites::message)
        }

        /** Where to buy it pre-owned: [preferred] ([Shops.effectivePreOwned]) first, then the other trusted dealers. */
        fun preOwnedLinks(brand: String, model: String, reference: String, trusted: Set<String>, preferred: String = ""): List<QuickLink> {
            val q = listOf(brand, reference.ifBlank { model }).joinToString(" ").trim()
            return Shops.preOwnedFor(brand, trusted, preferred).map { shop ->
                val specialist = shop.type == ShopType.PRE_OWNED
                QuickLink(
                    shop.name,
                    // A dealer of new watches would otherwise show those first.
                    shop.searchLink(if (specialist) q else "$q pre-owned"),
                    listOfNotNull(if (specialist) shop.label else "Certified pre-owned", shop.location, shop.note).joinToString(" · "),
                    preferred = shop.name == preferred,
                )
            }
        }
    }
}
