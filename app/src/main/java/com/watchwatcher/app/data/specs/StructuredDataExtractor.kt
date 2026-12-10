package com.watchwatcher.app.data.specs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class NormalizedSpecs(
    val caseDiameterMm: Double? = null,
    val caseThicknessMm: Double? = null,
    val lugWidthMm: Int? = null,
    val caseMaterial: String? = null,
    val dialColor: String? = null,
    val crystal: String? = null,
    val waterResistanceM: Int? = null,
    val movement: String? = null,
    val movementType: String? = null,
    val powerReserveHours: Int? = null,
    val frequencyVph: Int? = null,
    val bracelet: String? = null,
)

/** Everything we could read from a product page (manufacturer or retailer). */
data class ExtractedProduct(
    val sourceUrl: String,
    val name: String? = null,
    val brand: String? = null,
    val sku: String? = null,
    val mpn: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val price: Double? = null,
    val originalPrice: Double? = null,
    val currency: String? = null,
    val availability: String? = null,
    val specs: Map<String, String> = emptyMap(),
    val normalized: NormalizedSpecs = NormalizedSpecs(),
) {
    val hasUsefulData: Boolean
        get() = name != null || specs.isNotEmpty() || price != null
}

/**
 * Reads product information out of an HTML page using the structured data that most
 * manufacturer and retail sites publish for search engines:
 *  1. schema.org JSON-LD (`Product`, `Offer`, `additionalProperty`)
 *  2. OpenGraph / product meta tags
 *  3. Specification tables, definition lists and label/value rows.
 */
object StructuredDataExtractor {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun extract(html: String, pageUrl: String): ExtractedProduct =
        extract(Jsoup.parse(html, pageUrl), pageUrl)

    fun extract(doc: Document, pageUrl: String): ExtractedProduct {
        val product = jsonLdProducts(doc).firstOrNull()
        val specs = LinkedHashMap<String, String>()

        product?.let { p ->
            (p["additionalProperty"] as? JsonArray)?.forEach { prop ->
                val o = prop as? JsonObject ?: return@forEach
                val name = o.str("name")
                val value = o.str("value") ?: (o["value"] as? JsonPrimitive)?.contentOrNull
                if (name != null && value != null) specs.putIfAbsent(cleanKey(name), cleanValue(value))
            }
            listOf("color", "material", "model", "width", "height", "depth").forEach { k ->
                p.str(k)?.let { specs.putIfAbsent(k.replaceFirstChar(Char::uppercase), cleanValue(it)) }
            }
        }
        htmlSpecs(doc).forEach { (k, v) -> specs.putIfAbsent(k, v) }

        val offer = product?.let { offerOf(it) }
        val ogPrice = meta(doc, "product:price:amount", "og:price:amount")?.let(::parsePrice)
        val ogCurrency = meta(doc, "product:price:currency", "og:price:currency")

        val name = product?.str("name") ?: meta(doc, "og:title") ?: doc.title().takeIf { it.isNotBlank() }
        val brand = product?.let { brandOf(it) } ?: meta(doc, "product:brand", "og:brand")
        val description = (product?.str("description") ?: meta(doc, "og:description", "description"))
            ?.let { Jsoup.parse(it).text() }?.take(1200)
        val image = product?.let { imageOf(it) } ?: meta(doc, "og:image", "twitter:image")
        val absoluteImage = image?.let { resolve(doc, it) }

        return ExtractedProduct(
            sourceUrl = pageUrl,
            name = name?.trim(),
            brand = brand?.trim(),
            sku = product?.str("sku"),
            mpn = product?.str("mpn") ?: product?.str("productID"),
            description = description,
            imageUrl = absoluteImage,
            price = offer?.price ?: ogPrice,
            originalPrice = offer?.originalPrice,
            currency = offer?.currency ?: ogCurrency,
            availability = offer?.availability,
            specs = specs,
            normalized = SpecNormalizer.normalize(specs),
        )
    }

    // ---- JSON-LD -------------------------------------------------------------------------

    fun jsonLdProducts(doc: Document): List<JsonObject> {
        val objects = mutableListOf<JsonObject>()
        doc.select("script[type=application/ld+json]").forEach { script ->
            val text = script.data().trim().ifEmpty { script.html() }
            val element = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@forEach
            collect(element, objects)
        }
        return objects.filter { o -> typesOf(o).any { it in PRODUCT_TYPES } }
    }

    private fun collect(e: JsonElement, out: MutableList<JsonObject>) {
        when (e) {
            is JsonArray -> e.forEach { collect(it, out) }
            is JsonObject -> {
                out += e
                (e["@graph"] as? JsonArray)?.forEach { collect(it, out) }
                (e["mainEntity"])?.let { collect(it, out) }
                (e["hasVariant"] as? JsonArray)?.forEach { collect(it, out) }
            }
            else -> Unit
        }
    }

    private fun typesOf(o: JsonObject): List<String> = when (val t = o["@type"]) {
        is JsonPrimitive -> listOf(t.content)
        is JsonArray -> t.mapNotNull { (it as? JsonPrimitive)?.content }
        else -> emptyList()
    }

    private val PRODUCT_TYPES = setOf("Product", "ProductModel", "IndividualProduct", "ProductGroup")

    private data class OfferInfo(val price: Double?, val originalPrice: Double?, val currency: String?, val availability: String?)

    private fun offerOf(p: JsonObject): OfferInfo? {
        val offers = p["offers"] ?: return null
        val list = when (offers) {
            is JsonArray -> offers.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(offers)
            else -> emptyList()
        }
        val offer = list.firstOrNull() ?: return null
        val price = offer.num("price") ?: offer.num("lowPrice")
            ?: (offer["priceSpecification"] as? JsonObject)?.num("price")
        // A "StrikethroughPrice"/"ListPrice" price specification indicates a sale.
        val specs = when (val ps = offer["priceSpecification"]) {
            is JsonArray -> ps.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(ps)
            else -> emptyList()
        }
        val original = specs.firstOrNull { s ->
            val type = s.str("priceType") ?: ""
            type.contains("Strikethrough", true) || type.contains("ListPrice", true) || type.contains("MSRP", true)
        }?.num("price") ?: offer.num("highPrice")?.takeIf { hp -> price != null && hp > price && list.size == 1 && offer.str("@type") != "AggregateOffer" }
        val currency = offer.str("priceCurrency") ?: (offer["priceSpecification"] as? JsonObject)?.str("priceCurrency")
        val availability = offer.str("availability")?.substringAfterLast('/')
        return OfferInfo(price, original?.takeIf { price != null && it > price }, currency, availability)
    }

    private fun brandOf(p: JsonObject): String? = when (val b = p["brand"] ?: p["manufacturer"]) {
        is JsonPrimitive -> b.contentOrNull
        is JsonObject -> b.str("name")
        is JsonArray -> (b.firstOrNull() as? JsonObject)?.str("name") ?: (b.firstOrNull() as? JsonPrimitive)?.contentOrNull
        else -> null
    }

    private fun imageOf(p: JsonObject): String? = when (val i = p["image"]) {
        is JsonPrimitive -> i.contentOrNull
        is JsonArray -> i.firstNotNullOfOrNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull
                is JsonObject -> el.str("url") ?: el.str("contentUrl")
                else -> null
            }
        }
        is JsonObject -> i.str("url") ?: i.str("contentUrl")
        else -> null
    }

    private fun JsonObject.str(key: String): String? = when (val v = this[key]) {
        is JsonPrimitive -> v.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonObject -> v.str("name") ?: v.str("@value")
        is JsonArray -> (v.firstOrNull() as? JsonPrimitive)?.contentOrNull
        JsonNull, null -> null
    }

    private fun JsonObject.num(key: String): Double? = when (val v = this[key]) {
        is JsonPrimitive -> parsePrice(v.content)
        else -> null
    }

    // ---- HTML specs ----------------------------------------------------------------------

    fun htmlSpecs(doc: Document): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun put(k: String?, v: String?) {
            val key = k?.let(::cleanKey) ?: return
            val value = v?.let(::cleanValue) ?: return
            if (key.length in 2..48 && value.isNotEmpty() && value.length <= 240 && !key.equals(value, true)) {
                out.putIfAbsent(key, value)
            }
        }
        doc.select("table tr").forEach { tr ->
            val cells = tr.children().filter { it.tagName() == "th" || it.tagName() == "td" }
            if (cells.size == 2) put(cells[0].text(), cells[1].text())
        }
        doc.select("dl").forEach { dl ->
            val children = dl.children()
            var i = 0
            while (i < children.size) {
                val c = children[i]
                if (c.tagName() == "dt") {
                    val dd = children.getOrNull(i + 1)?.takeIf { it.tagName() == "dd" }
                    put(c.text(), dd?.text())
                    i += 2
                } else if (c.tagName() == "div") {
                    put(c.selectFirst("dt")?.text(), c.selectFirst("dd")?.text())
                    i++
                } else {
                    i++
                }
            }
        }
        // Common "spec list" markup: <li><span class="label">Case</span><span class="value">41 mm</span></li>
        doc.select("[class*=spec] li, [class*=Spec] li, [class*=characteristic] li, [class*=feature] li, [class*=detail] li, [class*=spec] > div, [class*=Spec] > div").forEach { el ->
            labelValue(el)?.let { (k, v) -> put(k, v) }
        }
        return out
    }

    private fun labelValue(el: Element): Pair<String, String>? {
        val kids = el.children().filter { it.text().isNotBlank() }
        if (kids.size == 2 && kids.none { it.children().size > 3 }) return kids[0].text() to kids[1].text()
        val label = el.selectFirst("[class*=label], [class*=title], [class*=name], [class*=key], strong, b, h3, h4")
        if (label != null) {
            val value = el.text().removePrefix(label.text()).trim().trimStart(':').trim()
            if (value.isNotEmpty()) return label.text() to value
        }
        return null
    }

    private fun meta(doc: Document, vararg names: String): String? = names.firstNotNullOfOrNull { n ->
        doc.selectFirst("meta[property=$n], meta[name=$n], meta[itemprop=$n]")?.attr("content")?.takeIf { it.isNotBlank() }
    }

    private fun resolve(doc: Document, url: String): String = when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("http") -> url
        else -> runCatching { java.net.URI(doc.location()).resolve(url).toString() }.getOrDefault(url)
    }

    private fun cleanKey(k: String) = k.replace(Regex("\\s+"), " ").trim().trimEnd(':').trim()
    private fun cleanValue(v: String) = v.replace(Regex("\\s+"), " ").trim()

    /** Parses prices such as "1,234.50", "$ 9.900", "12.345,00 €", "USD 8,950". */
    fun parsePrice(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(Regex("[^0-9.,]"), "")
        if (cleaned.isEmpty()) return null
        val lastDot = cleaned.lastIndexOf('.')
        val lastComma = cleaned.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 ->
                if (lastComma > lastDot) cleaned.replace(".", "").replace(',', '.') else cleaned.replace(",", "")
            lastComma >= 0 ->
                // "1,234" (thousands) vs "12,50" (decimal)
                if (cleaned.length - lastComma - 1 == 3 && cleaned.count { it == ',' } >= 1) cleaned.replace(",", "") else cleaned.replace(',', '.')
            lastDot >= 0 ->
                if (cleaned.count { it == '.' } > 1 || (cleaned.length - lastDot - 1 == 3 && cleaned.length > 4 && !raw.contains(Regex("\\.\\d{2}\\b")))) cleaned.replace(".", "") else cleaned
            else -> cleaned
        }
        return normalized.toDoubleOrNull()?.takeIf { it > 0 }
    }
}
