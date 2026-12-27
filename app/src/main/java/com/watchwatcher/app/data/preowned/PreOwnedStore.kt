package com.watchwatcher.app.data.preowned

import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.news.FeedParser
import com.watchwatcher.app.data.price.ShopifyCurrency
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.price.percentOff
import com.watchwatcher.app.data.specs.Manufacturers
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** One pre-owned watch a dealer has in stock. */
@Serializable
data class PreOwnedWatch(
    val id: Long,
    val brand: String,
    /** The dealer's title without the brand. */
    val name: String,
    val price: Double,
    /** The price before a markdown. */
    val was: Double? = null,
    val url: String,
    val imageUrl: String? = null,
    val listedAt: Long = 0,
    val vintage: Boolean = false,
    /** The reference its description gives, when that is clear. */
    val reference: String = "",
) {
    val fullName: String get() = "$brand $name"
    val discountPercent: Int? get() = percentOff(price, was)?.takeIf { it > 0 }
}

@Serializable
data class PreOwnedStock(val fetchedAt: Long = 0, val currency: String = "USD", val watches: List<PreOwnedWatch> = emptyList())

/**
 * What Analog:Shift has in stock right now, from the product list its online store publishes. Kept on the
 * phone, so it opens at once and works offline; asked for again only when it's opened and hours old.
 */
class PreOwnedStore(
    private val http: Http,
    private val file: File,
    private val base: String = "https://www.${Shops.ANALOG_SHIFT.domains.first()}",
    private val now: () -> Long = System::currentTimeMillis,
    private val pauseMs: Long = 400,
) {
    private val lock = Mutex()

    suspend fun saved(): PreOwnedStock = withContext(Dispatchers.IO) {
        runCatching { Http.json.decodeFromString(PreOwnedStock.serializer(), file.readText()) }.getOrDefault(PreOwnedStock())
    }

    suspend fun latest(force: Boolean = false): PreOwnedStock = lock.withLock {
        val saved = saved()
        val age = now() - saved.fetchedAt
        if (saved.watches.isNotEmpty() && age in 0 until (if (force) JUST_NOW_MS else FRESH_MS)) return saved
        val watches = ArrayList<PreOwnedWatch>()
        var currency: String? = null
        for (page in 1..MAX_PAGES) {
            if (page > 1) delay(pauseMs)
            val answer = http.fetch("$base/collections/watches/products.json?limit=$PAGE&page=$page")
            currency = currency ?: ShopifyCurrency.fromHeaders(answer.headers)
            val products = withContext(Dispatchers.Default) { Http.json.decodeFromString(Products.serializer(), answer.body).products }
            withContext(Dispatchers.Default) { products.mapNotNullTo(watches, ::read) }
            if (products.size < PAGE) break
        }
        val stock = PreOwnedStock(now(), currency ?: "USD", watches.distinctBy { it.id }.sortedByDescending { it.listedAt })
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(Http.json.encodeToString(PreOwnedStock.serializer(), stock))
            }
        }
        stock
    }

    /** A product as a watch, or null for something that isn't one, is sold, or comes from an excluded source. */
    private fun read(p: Product): PreOwnedWatch? {
        if (!p.product_type.equals("Watch", ignoreCase = true)) return null
        val offer = p.variants.firstOrNull { it.available } ?: return null
        val price = offer.price.toDoubleOrNull()?.takeIf { it > 1 } ?: return null
        if (ExcludedSources.matches(p.title, p.vendor, *p.tags.toTypedArray())) return null
        val brand = Manufacturers.forBrand(p.vendor)?.brand
            ?: p.vendor.trim().ifEmpty { return null }.let { v -> if (v == v.lowercase()) v.split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } else v }
        val title = p.title.trim()
        // "BALL Engineer M" by "Ball": the card shows the brand on its own line.
        val name = withoutBrand(title, brand)
        return PreOwnedWatch(
            id = p.id,
            brand = brand,
            name = name,
            price = price,
            was = offer.compare_at_price?.toDoubleOrNull()?.takeIf { it > price },
            url = "$base/products/${p.handle}",
            imageUrl = p.images.firstOrNull()?.src,
            listedAt = p.published_at?.let(FeedParser::parseDate) ?: 0,
            vintage = p.tags.any { it.equals("vintage", ignoreCase = true) },
            reference = StatedReference.find(p.body_html).orEmpty(),
        )
    }

    @Serializable private data class Products(val products: List<Product> = emptyList())
    @Serializable private data class Product(
        val id: Long = 0,
        val title: String = "",
        val handle: String = "",
        val vendor: String = "",
        val product_type: String = "",
        val published_at: String? = null,
        val body_html: String? = null,
        val tags: List<String> = emptyList(),
        val variants: List<Variant> = emptyList(),
        val images: List<Image> = emptyList(),
    )
    @Serializable private data class Variant(val price: String = "", val compare_at_price: String? = null, val available: Boolean = false)
    @Serializable private data class Image(val src: String = "")

    companion object {
        private const val PAGE = 250
        private const val MAX_PAGES = 8
        private const val FRESH_MS = 6 * 60 * 60 * 1000L
        private const val JUST_NOW_MS = 2 * 60 * 1000L

        /** "A.Lange & Söhne 1815" by "A. Lange & Söhne" is "1815", however the title spells the brand. */
        internal fun withoutBrand(title: String, brand: String): String {
            val key = SearchNormalizer.compact(brand)
            for (end in title.indices) {
                if (title[end] != ' ') continue
                val start = SearchNormalizer.compact(title.substring(0, end))
                if (start == key) return title.substring(end).trim()
                if (!key.startsWith(start)) break
            }
            return title
        }

        /** Whether a watch in stock is the one described: the same reference, or without one the same name. */
        fun isSameWatch(stock: PreOwnedWatch, brand: String, model: String, reference: String): Boolean {
            if (SearchNormalizer.normalize(stock.brand) != SearchNormalizer.normalize(brand)) return false
            val wanted = SearchNormalizer.compact(reference)
            val stated = SearchNormalizer.compact(stock.reference)
            if (wanted.isNotEmpty() && stated.isNotEmpty()) {
                // One is often the other's short form: 5035 for 5035G-001, 79030N for M79030N-0001.
                fun shortFor(short: String, full: String) = short.length >= 4 && full.removePrefix("m").startsWith(short.removePrefix("m"))
                return wanted == stated || shortFor(wanted, stated) || shortFor(stated, wanted)
            }
            val name = SearchNormalizer.tokens(stock.name).toSet()
            // A lone letter says little, but a number is the model: a Lange 1 isn't a Lange 1815.
            val words = SearchNormalizer.tokens(model).filter { it.length > 1 || it[0].isDigit() }
            return words.isNotEmpty() && words.all { it in name }
        }
    }
}
