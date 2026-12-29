package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.HttpException
import com.watchwatcher.app.data.price.ShopifyCurrency
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.OffsetDateTime

/** A brand's own online store, where its new watches appear first. */
data class ReleaseStore(val brand: String, val baseUrl: String, val currency: String)

/** One product from a store's newest-first product list. */
data class StoreProduct(
    val title: String,
    val handle: String,
    val type: String,
    val tags: List<String>,
    val price: Double?,
    val imageUrl: String?,
    val description: String,
    val publishedAt: Long,
    val createdAt: Long,
)

/**
 * Adds newly released watches to the watch database by reading the newest products in each brand's own
 * store. Shopify stores list their products newest first at `/products.json`, so a short page is enough.
 *
 * The first time a store is checked, the app only remembers where its list stands: everything already in
 * the store counts as old. After that, a watch published since the last check is added, unless the
 * database already has it.
 */
class NewReleaseFinder(
    private val http: Http,
    private val catalog: CatalogRepository,
    private val settings: SettingsRepository,
    private val stores: () -> List<ReleaseStore> = ::brandStores,
    /**
     * Pause between stores. Most of these stores run on Shopify, which limits how often one address may
     * read store lists across all its stores, so they're read one at a time rather than in a burst.
     */
    private val spacingMs: Long = 1_500,
) {

    /** Checks every store and returns the watches it added, oldest first. */
    suspend fun check(now: Long = System.currentTimeMillis()): List<CatalogWatchEntity> {
        val marks = settings.releaseMarks()
        val added = mutableListOf<CatalogWatchEntity>()
        for ((i, store) in stores().withIndex()) {
            if (i > 0 && spacingMs > 0) delay(spacingMs)
            val (currency, products) = try {
                latest(store)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                // Once Shopify says "too many requests", the rest would get the same answer: they wait for tomorrow.
                if (e.code == 429) break
                continue
            } catch (e: Exception) {
                continue // An unreachable store keeps its place and is caught up on next time.
            }
            added += addNew(store.copy(currency = currency), products, marks[store.brand])
        }
        settings.setReleasesChecked(now)
        return added
    }

    /** Adds what [store] published after [mark], and remembers where its list now stands: a check that's cut short loses nothing. */
    private suspend fun addNew(store: ReleaseStore, products: List<StoreProduct>, mark: Long?): List<CatalogWatchEntity> {
        val newest = products.maxOfOrNull { it.publishedAt } ?: return emptyList()
        // Oldest first; a members-only "exclusive access" copy after the public listing of the same watch.
        val added = if (mark == null) emptyList() else products.filter { isNewRelease(it, mark, store.currency) }
            .sortedWith(compareBy<StoreProduct>({ EARLY_ACCESS.containsMatchIn(it.title) }, { it.publishedAt }))
            .mapNotNull { p -> catalog.addRelease(toDto(store, publicListing(p, products, store.brand))) }
        if (added.isNotEmpty()) settings.addRecentReleases(added.map { it.id })
        if (newest > (mark ?: 0L)) settings.setReleaseMark(store.brand, newest)
        return added
    }

    /** The store's newest products, and the currency their prices are in. */
    private suspend fun latest(store: ReleaseStore): Pair<String, List<StoreProduct>> {
        val response = http.fetch("${store.baseUrl.trimEnd('/')}/products.json?limit=$PAGE_SIZE")
        // A store that sells abroad converts its prices for the app, and says which currency it used.
        return (ShopifyCurrency.fromHeaders(response.headers) ?: store.currency) to parseProducts(response.body)
    }

    companion object {
        const val PAGE_SIZE = 25
        /** A product created long before it was published is an old one put back on sale, not a release. */
        private const val RELEASE_WINDOW_MS = 120L * 24 * 60 * 60 * 1000

        fun brandStores(): List<ReleaseStore> = Shops.BRAND_STORES.filter { it.shopify }.map { shop ->
            ReleaseStore(shop.authorizedBrands.first(), "https://www.${shop.domains.first()}", shop.currency ?: "USD")
        }

        fun parseProducts(body: String): List<StoreProduct> {
            val root = Http.json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
            return (root["products"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { p ->
                val title = p.string("title")?.trim().orEmpty()
                val handle = p.string("handle").orEmpty()
                val published = p.string("published_at")?.let(::parseTime) ?: return@mapNotNull null
                if (title.isBlank() || handle.isBlank()) return@mapNotNull null
                val tags = when (val t = p["tags"]) {
                    is JsonArray -> t.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    is JsonPrimitive -> t.contentOrNull.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
                val variant = (p["variants"] as? JsonArray)?.firstOrNull() as? JsonObject
                val image = ((p["images"] as? JsonArray)?.firstOrNull() as? JsonObject)?.string("src")
                StoreProduct(
                    title = title,
                    handle = handle,
                    type = p.string("product_type").orEmpty(),
                    tags = tags,
                    price = variant?.string("price")?.toDoubleOrNull(),
                    imageUrl = image?.let { if (it.startsWith("//")) "https:$it" else it },
                    description = plainText(p.string("body_html").orEmpty()),
                    publishedAt = published,
                    createdAt = p.string("created_at")?.let(::parseTime) ?: published,
                )
            }
        }

        /** For a members-only "exclusive access" listing, the store's public page for the same watch, if it has one. */
        fun publicListing(p: StoreProduct, all: List<StoreProduct>, brand: String): StoreProduct {
            if (!EARLY_ACCESS.containsMatchIn(p.title)) return p
            val model = modelName(brand, p.title)
            val public = all.firstOrNull { !EARLY_ACCESS.containsMatchIn(it.title) && modelName(brand, it.title) == model } ?: return p
            return p.copy(title = public.title, handle = public.handle, imageUrl = public.imageUrl ?: p.imageUrl)
        }

        fun isNewRelease(p: StoreProduct, mark: Long, currency: String): Boolean =
            p.publishedAt > mark && p.createdAt > mark - RELEASE_WINDOW_MS && isWatch(p, currency)

        /** A complete watch, not a strap, display stand, gift card, event ticket or deposit. */
        fun isWatch(p: StoreProduct, currency: String): Boolean {
            val price = p.price ?: return false
            if (price < minimumPrice(currency) || STRAP_DESCRIPTION.containsMatchIn(p.description)) return false
            // What it is comes before the dash, what it comes with or in after it: "Runwell Watch - Tan Leather Strap"
            // is a watch, "Apple Watch Strap - Tan" isn't.
            val product = p.title.split(TITLE_DETAILS, limit = 2).first()
            if (NOT_A_WATCH_TITLE.containsMatchIn(product) || FOR_A_WATCH.containsMatchIn(product)) return false
            val namesWatch = WATCH_WORD.containsMatchIn(product)
            if (!namesWatch && NOT_A_WATCH_TITLE.containsMatchIn(p.title)) return false
            val type = p.type.trim()
            // The store's own product type decides when it names watches: "Watches" yes, "Watch Straps" no.
            if (WATCH_WORD.containsMatchIn(type)) return !ACCESSORY_TYPE.containsMatchIn(WATCH_WORD.replace(type, ""))
            if ((type.isNotBlank() && ACCESSORY_TYPE.containsMatchIn(type)) || OTHER_PRODUCT.containsMatchIn(product)) return false
            if (namesWatch) return true
            if (p.tags.any { WATCH_WORD.containsMatchIn(it) } && p.tags.none { ACCESSORY_TYPE.containsMatchIn(it) }) return true
            if (p.tags.any { ACCESSORY_TYPE.containsMatchIn(it) }) return false
            // Otherwise it has to read like a watch: its description names a movement, a dial or a case size,
            // in English or French.
            return WATCH_SPEC.containsMatchIn(p.description)
        }

        private fun minimumPrice(currency: String): Double = when (currency.uppercase()) {
            "JPY" -> 15_000.0
            else -> 100.0
        }

        /** The store title as a model name: no brand name, "watch" or pre-order notes. */
        fun modelName(brand: String, title: String): String {
            var t = title.replace(" | ", " ").replace(" – ", " ").replace(" - ", " ").trim()
            listOf(brand, brand.substringBefore(' ')).distinct().forEach { b ->
                t = t.replace(Regex("^" + Regex.escape(b) + "\\b\\s*", RegexOption.IGNORE_CASE), "")
            }
            t = t.replace(Regex("(?i)^the\\s+"), "")
                .replace(Regex("(?i)\\s*\\(?pre-?order\\)?"), "")
                .replace(EARLY_ACCESS, "")
                .replace(Regex("(?i)\\s+watch$"), "")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '-', ':')
            return t.ifBlank { title.trim() }
        }

        fun toDto(store: ReleaseStore, p: StoreProduct): CatalogWatchDto {
            val text = p.description
            return CatalogWatchDto(
                brand = store.brand,
                model = modelName(store.brand, p.title),
                msrp = p.price,
                msrpCurrency = store.currency,
                imageUrl = p.imageUrl,
                manufacturerUrl = "${store.baseUrl.trimEnd('/')}/products/${p.handle}",
                caseDiameterMm = DIAMETER.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 20.0..60.0 },
                movement = MOVEMENT.find(text)?.value?.trim()?.trimEnd('.', ','),
                movementType = when {
                    Regex("(?i)\\bquartz\\b").containsMatchIn(text) && !Regex("(?i)meca-?quartz").containsMatchIn(text) -> "Quartz"
                    Regex("(?i)hand[- ]wound|manual(ly)?[- ]wind").containsMatchIn(text) -> "Hand-wound"
                    Regex("(?i)\\bautomatic\\b|self[- ]winding").containsMatchIn(text) -> "Automatic"
                    else -> null
                },
                description = firstSentences(text),
            )
        }

        private fun firstSentences(text: String): String? {
            if (text.length < 40) return null
            val s = text.split(Regex("(?<=[.!?])\\s+")).take(2).joinToString(" ")
            return s.take(260).trim().ifBlank { null }
        }

        private fun plainText(html: String): String = html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&rsquo;", "’")
            .replace(Regex("\\s+"), " ")
            .trim()

        private fun parseTime(s: String): Long? = runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private val NOT_A_WATCH_TITLE = Regex(
            "(?i)\\b(straps?|nato|buckle|clasp|spring ?bars?|tool ?kit|strap tool|gift ?card|e-?gift|deposit|reservation|insurance|warranty|" +
                "service|winder|pouch|roll|box|wallet|display|totem|tray|configuration|configurator|ticket|t-?shirt|tee|hoodie|cap|hat|" +
                "poster|print|book|keychain|loupe|sticker|pin|sangle|chemise|gravure)\\b|^\\s*bracelet\\b|[éeÉE]tui\\b",
        )
        /** Where a store title goes from the product to its colour or strap. */
        private val TITLE_DETAILS = Regex("\\s[-–—|]\\s")
        /** Jewelry, clocks and bags, which some watch brands sell next to their watches. "Ring Date" is a watch. */
        private val OTHER_PRODUCT = Regex(
            "(?i)\\b(necklaces?|earrings?|cufflinks?|cuff|pendants?|bangles?|apple watch|smart ?bracelet)\\b|" +
                "\\b(clocks?|rings?|kits?|chains?|bags?|geometric band)\\s*$",
        )
        /** Made for a watch rather than being one: "Travel Watch Case", "Titanium Bracelet for 36mm Watches". */
        private val FOR_A_WATCH = Regex("(?i)\\bwatch (travel )?cases?\\b|\\b(bracelets?|bands?) for\\b")
        private val ACCESSORY_TYPE = Regex(
            "(?i)\\b(strap|band|bracelet|buckle|clasp|accessor|tool|gift|apparel|cloth|merch|jewel|winder|service|wallet|roll|pouch|" +
                "cases?\\b|box|display|stands?\\b|poster|prints?\\b|book|ticket|event|experience|deposit|cpb_)",
        )
        /** "Watch" in the languages the brands' stores use for their product types. */
        private val WATCH_WORD = Regex("(?i)\\bwatch(es)?\\b|\\bmontres?\\b|\\buhr(en)?\\b|\\borologi|\\brelojes?\\b|時計|timepiece")
        private val WATCH_SPEC = Regex(
            "(?i)\\b(automatic|self-winding|hand-?wound|manual[- ]wind\\w*|quartz|mechanical|movement|calibre|caliber|sapphire|" +
                "water[- ]resist\\w*|lug|bezel|dial)\\b|\\b(2[6-9]|[3-5]\\d)(?:[.,]\\d)?\\s?mm\\b|" +
                // French: dial, case, hands, movement, chronometer, watch, water-resistant.
                "cadran|bo[iî]tier|aiguilles|mouvement|automatique|chronom[eè]tre|montre|[éeÉE]tanch",
        )
        private val EARLY_ACCESS = Regex("(?i)\\s*[(\\[]?(exclusive|early|members?'?) access[)\\]]?")
        /** A listing that describes itself as a strap or bracelet. */
        private val STRAP_DESCRIPTION = Regex(
            "(?i)^\\s*(bracelet|sangle|strap|band)\\b",
        )
        private val DIAMETER = Regex("(?i)(?:case(?: size| diameter)?|diameter)\\s*[:\\-]?\\s*(\\d{2}(?:[.,]\\d)?)\\s?mm")
        private val MOVEMENT = Regex(
            "(?i)\\b(Miyota|Sellita|ETA|Seiko|Soprod|La Joux-Perret|Valjoux|Ronda|Landeron|Peseux|TMI|Hattori)\\s+[A-Z]{0,3}\\d[\\w.-]*",
        )
    }
}
