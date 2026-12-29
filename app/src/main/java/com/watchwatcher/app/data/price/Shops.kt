package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.specs.Manufacturers

enum class ShopType(val label: String) {
    BOUTIQUE("Official brand boutique"),
    AUTHORIZED("Authorized dealer"),
    PRE_OWNED("Pre-owned specialist"),
    RETAILER("Independent retailer"),
}

/**
 * A business that sells watches directly. Marketplaces, where third parties list items
 * (eBay, Chrono24, Amazon Marketplace...), are never shops, with one exception the user asked for:
 * [Shops.BEZEL], which checks every watch itself before the buyer gets it.
 */
data class Shop(
    val name: String,
    val domains: List<String>,
    val type: ShopType,
    val location: String? = null,
    /** Brands the shop is confirmed to be authorized for (empty = multi-brand, not itemised). */
    val authorizedBrands: List<String> = emptyList(),
    /** Site search with a `{q}` placeholder; null = search the shop's site through Google. */
    val searchUrl: String? = null,
    /** Runs on Shopify, so its product search can be queried for live prices. */
    val shopify: Boolean = false,
    val aliases: List<String> = emptyList(),
    /** Currency the shop's website prices in; offers are only compared with prices in the same currency. */
    val currency: String = "USD",
    /** For a dealer of new watches: the brands it also sells pre-owned, or [ANY_BRAND]. */
    val preOwnedBrands: List<String> = emptyList(),
    /** One more fact worth knowing, such as who owns the shop. */
    val note: String? = null,
    /** What to call the shop when its type's own label doesn't fit. */
    val kind: String? = null,
    /** Where its shop is, when that isn't www.<domain>. */
    val home: String? = null,
    /** Its name is an everyday watch word, so a seller counts as this shop only when the whole name matches. */
    val exactName: Boolean = false,
) {
    val homepage: String get() = home ?: "https://www.${domains.first()}/"

    val label: String get() = kind ?: type.label

    fun searchLink(query: String): String =
        searchUrl?.replace("{q}", Urls.encode(query))
            ?: "https://www.google.com/search?q=" + Urls.encode("site:${domains.first()} $query")

    fun isAuthorizedFor(brand: String): Boolean =
        authorizedBrands.isNotEmpty() && SearchNormalizer.normalize(brand) in authorizedKeys

    val hasPreOwned: Boolean get() = type == ShopType.PRE_OWNED || preOwnedBrands.isNotEmpty()

    fun sellsPreOwned(brand: String): Boolean =
        type == ShopType.PRE_OWNED || ANY_BRAND in preOwnedBrands || preOwnedBrands.any { SearchNormalizer.normalize(it) == SearchNormalizer.normalize(brand) }

    // Matching keys, worked out once: screens match every price and dealer they show against the shops.
    private val authorizedKeys: Set<String> by lazy { authorizedBrands.mapTo(HashSet(), SearchNormalizer::normalize) }
    internal val nameKey: String by lazy { SearchNormalizer.compact(name) }
    internal val matchKeys: List<String> by lazy {
        (listOf(name) + aliases + domains).map(SearchNormalizer::compact).filter { it.length >= 4 }
    }

    companion object {
        const val ANY_BRAND = "*"
    }
}

/** The reputable businesses Watch-Watcher buys from: boutiques, authorized and established dealers. */
object Shops {

    val HENNE = Shop(
        name = "Henne Jewelers",
        domains = listOf("hennejewelers.com"),
        type = ShopType.AUTHORIZED,
        location = "5501 Walnut Street, Pittsburgh, PA",
        // Confirmed by the brands' own retailer locators.
        authorizedBrands = listOf("Rolex", "Tudor", "TAG Heuer"),
        searchUrl = "https://www.hennejewelers.com/search?q={q}",
        shopify = true,
        aliases = listOf("Henne", "Henne Jewelers Pittsburgh"),
        preOwnedBrands = listOf("Rolex"),
    )

    val LOUIS_ANTHONY = Shop(
        name = "Louis Anthony Jewelers",
        domains = listOf("louisanthony.com"),
        type = ShopType.AUTHORIZED,
        location = "1775 North Highland Road, Pittsburgh, PA",
        // Confirmed by Rolex's and Tudor's own retailer locators. It also sells Baume & Mercier and Raymond Weil.
        authorizedBrands = listOf("Rolex", "Tudor"),
        searchUrl = "https://www.louisanthony.com/search?q={q}",
        shopify = true,
        aliases = listOf("Louis Anthony", "Louis Anthony Jewelry", "Louis Anthony Jewellers"),
        preOwnedBrands = listOf("Rolex"),
    )

    val TEDDY_BALDASSARRE = Shop(
        name = "Teddy Baldassarre",
        domains = listOf("teddybaldassarre.com"),
        type = ShopType.AUTHORIZED,
        // The store states it is a full authorized dealer of every brand it carries; these are brands it names.
        authorizedBrands = listOf(
            "Tudor", "Omega", "IWC", "Grand Seiko", "Breitling", "Blancpain", "Glashütte Original", "Zenith",
            "Longines", "Oris", "Mido", "Tissot", "Hamilton", "NOMOS Glashütte", "Formex", "Sternglas",
        ),
        searchUrl = "https://teddybaldassarre.com/search?q={q}",
        shopify = true,
        aliases = listOf("Teddy Baldassarre Watches"),
    )

    val WATCHES_OF_SWITZERLAND = Shop(
        name = "Watches of Switzerland",
        domains = listOf("watchesofswitzerland.com", "watches-of-switzerland.co.uk"),
        type = ShopType.AUTHORIZED,
        // The brands it sells new online, as an official retailer. Its Rolex listings are Rolex Certified
        // Pre-Owned, which only official Rolex retailers may sell.
        authorizedBrands = listOf(
            "Cartier", "Omega", "Tudor", "Rolex", "Breitling", "Patek Philippe", "TAG Heuer", "IWC", "Grand Seiko", "Zenith",
            "Vacheron Constantin", "Audemars Piguet", "A. Lange & Söhne", "Blancpain", "Panerai", "Longines", "Tissot", "Hamilton",
            "Oris", "Doxa", "Hublot", "Jaeger-LeCoultre", "Breguet", "Glashütte Original", "Ulysse Nardin", "Girard-Perregaux",
            "H. Moser & Cie.", "Citizen", "Seiko", "Casio",
        ),
        searchUrl = "https://www.watchesofswitzerland.com/search?q={q}",
        shopify = true,
        aliases = listOf("WOS", "Watches of Switzerland US"),
        preOwnedBrands = listOf(Shop.ANY_BRAND),
    )

    /**
     * The user's pick for pre-owned watches. Sellers list on it, so it is a marketplace, but every watch
     * goes through Bezel's own authentication before it ships to the buyer. Its terms rule out reading
     * its pages from an app: it's linked, never fetched (see LinkOnlySites).
     */
    val BEZEL = Shop(
        name = "Bezel",
        domains = listOf("getbezel.com"),
        type = ShopType.PRE_OWNED,
        location = "Santa Monica, CA",
        searchUrl = "https://shop.getbezel.com/explore?searchQuery={q}",
        note = "Checks every watch before it ships",
        kind = "Authenticated marketplace",
        home = "https://shop.getbezel.com/",
        exactName = true,
    )

    /** Vintage and pre-owned watches. Its whole stock can be browsed in the app (see PreOwnedStore). */
    val ANALOG_SHIFT = Shop(
        name = "Analog:Shift",
        domains = listOf("analogshift.com"),
        type = ShopType.PRE_OWNED,
        searchUrl = "https://www.analogshift.com/search?q={q}",
        shopify = true,
        aliases = listOf("Analog Shift", "AnalogShift"),
        note = "Part of Watches of Switzerland",
    )

    /** Independent brands that sell direct from their own stores, so their own price is the real one. */
    val BRAND_STORES: List<Shop> = listOf(
        brandStore("Trafford Watch Co.", "traffordwatchco.com", shopify = true),
        brandStore("Wren", "wrenwatches.com", shopify = true),
        brandStore("Studio Underd0g", "underd0g.com", shopify = true, currency = "GBP"),
        brandStore("Monta", "montawatch.com", shopify = true),
        brandStore("Kiwame Tokyo", "kiwametokyo.com", shopify = true, currency = "JPY"),
        brandStore("Oak & Oscar", "oakandoscar.com", shopify = true),
        brandStore("Kuoe Kyoto", "kuoe-en.com", shopify = false),
        brandStore("Lorier", "lorierwatches.com", shopify = true),
        brandStore("Halios", "halioswatches.com", shopify = true),
        brandStore("Farer", "farer.com", shopify = true, currency = "GBP"),
        brandStore("Brew", "brew-watches.com", shopify = true),
        brandStore("Zelos", "zeloswatches.com", shopify = true),
        brandStore("Serica", "serica-watches.com", shopify = true, currency = "EUR"),
        brandStore("Vaer", "vaerwatches.com", shopify = true),
        brandStore("anOrdain", "anordain.com", shopify = true, currency = "GBP"),
        brandStore("Unimatic", "unimaticwatches.com", shopify = true, currency = "EUR"),
        brandStore("Beaubleu", "beaubleu-paris.com", shopify = true, currency = "EUR"),
        brandStore("Cincinnati Watch Company", "cincinnatiwatch.com", shopify = true),
        brandStore("Dennison", "dennisonwatch.com", shopify = true),
        brandStore("DuFrane", "dufranewatches.com", shopify = true),
        brandStore("echo/neutra", "echoneutra.com", shopify = true, currency = "EUR"),
        brandStore("Hegid", "hegid.com", shopify = true, currency = "EUR"),
        brandStore("Traska", "traskawatch.com", shopify = true),
        brandStore("Isotope", "isotopewatches.com", shopify = true, currency = "GBP"),
        brandStore("Albishorn", "albishorn-watches.ch", shopify = false, currency = "CHF"),
        // These stores don't offer Shopify's product search, so Where to buy opens their own site.
        brandStore("Baltic", "baltic-watches.com", shopify = false, currency = "EUR"),
        brandStore("Nodus", "noduswatches.com", shopify = false),
        brandStore("Furlan Marri", "furlanmarri.com", shopify = false),
        // Microbrands from Teddy Baldassarre's guide to microbrand watches.
        brandStore("Astor & Banks", "astorandbanks.com", shopify = true),
        brandStore("BA111OD", "ba111od.com", shopify = true, currency = "CHF"),
        brandStore("Fears", "fearswatches.com", shopify = true, currency = "GBP"),
        brandStore("H.G.P.", "hgp-watches.com", shopify = true, currency = "EUR"),
        brandStore("Henry Archer", "henryarcher.com", shopify = true, currency = "DKK"),
        brandStore("Héron", "heronwatches.com", shopify = true),
        brandStore("Jack Mason", "jackmasonbrand.com", shopify = true),
        brandStore("Lorca", "lorcawatches.com", shopify = true),
        brandStore("Markwell", "markwellwatches.com", shopify = true),
        brandStore("Prevail", "prevailwatches.com", shopify = true),
        brandStore("RZE", "rzewatches.com", shopify = true),
        brandStore("Sheffield", "sheffieldwatches.com", shopify = true),
        brandStore("Sunrex", "sunrexwatches.com", shopify = true, currency = "HKD"),
        brandStore("TSAO Baltimore", "tsaobaltimore.com", shopify = true),
        brandStore("Marin Instruments", "marininstruments.com", shopify = false),
        brandStore("Nezumi Studios", "nezumistudios.com", shopify = false, currency = "EUR"),
        brandStore("Airain", "airain.com", shopify = false, currency = "EUR"),
        brandStore("Sherpa", "sherpawatches.com", shopify = false),
        brandStore("Autodromo", "autodromo.com", shopify = true),
        brandStore("Bravur", "bravurwatches.com", shopify = true),
        brandStore("Carpenter", "carpenterwatches.com", shopify = true),
        brandStore("Dan Henry", "danhenrywatches.com", shopify = true),
        brandStore("MKII", "mkiiwatches.com", shopify = true),
        brandStore("Maen", "maenwatches.com", shopify = true, currency = "EUR"),
        brandStore("Massena LAB", "massenalab.com", shopify = true),
        brandStore("Melbourne Watch Co.", "melbournewatch.com.au", shopify = true, currency = "AUD"),
        brandStore("Mercer", "mercerwatch.co", shopify = true),
        brandStore("Norqain", "norqain.com", shopify = true, currency = "CHF"),
        brandStore("Ocean Crawler", "oceancrawler.com", shopify = true),
        brandStore("Santurce", "santurcecollection.com", shopify = true),
        brandStore("Christopher Ward", "christopherward.com", shopify = false, currency = "GBP"),
        brandStore("Second Hour", "secondhour.com.au", shopify = false, currency = "AUD"),
        brandStore("Orion", "orionwatch.com", shopify = false),
        brandStore("Minase", "minasewatches.com", shopify = false),
        brandStore("Eza", "ezawatches.com", shopify = false, currency = "EUR"),
        brandStore("Magrette", "magrette.com", shopify = false),
        brandStore("Elka", "elkawatch.ch", shopify = false, currency = "CHF"),
        brandStore("Bausele", "bausele.com", shopify = true),
        // Long Island Watch also sells other brands, so its store gives Islander a link, not a product feed.
        brandStore("Islander", "longislandwatch.com", shopify = false),
        brandStore("Momentum", "momentumwatch.com", shopify = true),
        brandStore("Ollech & Wajs", "ow-watch.ch", shopify = false, currency = "CHF"),
        brandStore("Paulin", "paulinwatches.com", shopify = true, currency = "GBP"),
        brandStore("Raven", "ravenwatches.com", shopify = true),
        brandStore("Spinnaker", "spinnaker-watches.com", shopify = true),
        brandStore("Straton Watch Co.", "stratonwc.com", shopify = true),
        brandStore("Straum", "straum.co", shopify = true, currency = "NOK"),
        brandStore("Tornek-Rayville", "tornek-rayville.us", shopify = true),
        brandStore("Vero", "vero-watch.com", shopify = true),
        brandStore("Vortic", "vorticwatches.com", shopify = true),
        brandStore("Weiss", "weisswatchcompany.com", shopify = true),
        brandStore("William Wood", "williamwoodwatches.com", shopify = true, currency = "GBP"),
        brandStore("Xeric", "xeric.com", shopify = true),
        brandStore("Reservoir", "reservoir-watch.com", shopify = false, currency = "EUR"),
        brandStore("Scurfa", "scurfawatches.com", shopify = false, currency = "GBP"),
        brandStore("Laventure", "laventure.swiss", shopify = false, currency = "CHF"),
        brandStore("Circula", "circulawatches.com", shopify = false, currency = "EUR"),
        brandStore("Lüm-Tec", "lum-tec.com", shopify = true),
        // Shinola's store also sells straps, bags, jewelry and clocks; only its watches are added or priced.
        brandStore("Shinola", "shinola.com", shopify = true),
        // Kurono Tokyo sells its limited releases on its own store.
        brandStore("Kurono Tokyo", "kuronotokyo.com", shopify = true),
        brandStore("Formex", "formexwatch.com", shopify = false, currency = "CHF"),
        brandStore("Sternglas", "sternglas.de", shopify = false, currency = "EUR"),
    )

    private fun brandStore(brand: String, domain: String, shopify: Boolean, currency: String = "USD") = Shop(
        name = brand,
        domains = listOf(domain),
        type = ShopType.BOUTIQUE,
        authorizedBrands = listOf(brand),
        searchUrl = if (shopify) "https://www.$domain/search?q={q}" else null,
        shopify = shopify,
        currency = currency,
    )

    /** The brand's own store, when it sells direct. */
    fun brandStore(brand: String): Shop? = BRAND_STORES.firstOrNull { it.isAuthorizedFor(brand) }

    val all: List<Shop> = listOf(
        HENNE,
        LOUIS_ANTHONY,
        TEDDY_BALDASSARRE,
        WATCHES_OF_SWITZERLAND,
        Shop("Mayors", listOf("mayors.com"), ShopType.AUTHORIZED, aliases = listOf("Mayors Jewelers")),
        Shop(
            "Bucherer", listOf("bucherer.com", "tourneau.com"), ShopType.AUTHORIZED,
            aliases = listOf("Tourneau", "Bucherer Tourneau"), preOwnedBrands = listOf(Shop.ANY_BRAND),
        ),
        Shop("Wempe", listOf("wempe.com"), ShopType.AUTHORIZED),
        Shop("Ben Bridge", listOf("benbridge.com"), ShopType.AUTHORIZED, aliases = listOf("Ben Bridge Jeweler")),
        Shop("Long's Jewelers", listOf("longsjewelers.com"), ShopType.AUTHORIZED),
        Shop("Topper Fine Jewelers", listOf("topperjewelers.com"), ShopType.AUTHORIZED, aliases = listOf("Topper")),
        Shop("Lux Bond & Green", listOf("lbgreen.com"), ShopType.AUTHORIZED),
        Shop("Feldmar Watch Co.", listOf("feldmarwatch.com"), ShopType.AUTHORIZED, aliases = listOf("Feldmar")),
        Shop("Shreve, Crump & Low", listOf("shreve.com"), ShopType.AUTHORIZED),
        Shop("Goldsmiths", listOf("goldsmiths.co.uk"), ShopType.AUTHORIZED),
        Shop("Ernest Jones", listOf("ernestjones.co.uk"), ShopType.AUTHORIZED),
        Shop("Beaverbrooks", listOf("beaverbrooks.co.uk"), ShopType.AUTHORIZED),
        Shop("Nordstrom", listOf("nordstrom.com"), ShopType.AUTHORIZED),
        Shop("Neiman Marcus", listOf("neimanmarcus.com"), ShopType.AUTHORIZED),
        Shop("Saks Fifth Avenue", listOf("saksfifthavenue.com"), ShopType.AUTHORIZED, aliases = listOf("Saks")),
        Shop("Bloomingdale's", listOf("bloomingdales.com"), ShopType.AUTHORIZED),
        Shop("Macy's", listOf("macys.com"), ShopType.AUTHORIZED),
        // Pre-owned: businesses that sell watches they own and have checked, and Bezel, which checks what others sell.
        BEZEL,
        ANALOG_SHIFT,
        Shop("The 1916 Company", listOf("the1916company.com", "watchbox.com"), ShopType.PRE_OWNED, aliases = listOf("WatchBox", "Govberg", "Hyde Park Jewelers")),
        Shop("Bob's Watches", listOf("bobswatches.com"), ShopType.PRE_OWNED),
        Shop("Watchfinder & Co.", listOf("watchfinder.com", "watchfinder.co.uk"), ShopType.PRE_OWNED, aliases = listOf("Watchfinder")),
        Shop("SwissWatchExpo", listOf("swisswatchexpo.com"), ShopType.PRE_OWNED),
        Shop("DavidSW", listOf("davidsw.com"), ShopType.PRE_OWNED),
        Shop("European Watch Company", listOf("europeanwatch.com"), ShopType.PRE_OWNED, location = "Newbury Street, Boston, MA"),
        Shop("Wind Vintage", listOf("windvintage.com"), ShopType.PRE_OWNED),
        Shop("Jomashop", listOf("jomashop.com"), ShopType.RETAILER),
        Shop("Ashford", listOf("ashford.com"), ShopType.RETAILER),
    ) + BRAND_STORES

    /** Default reputable-shop list stored in settings (the user can remove or add names). */
    val DEFAULT_NAMES: Set<String> = all.map { it.name }.toSet()

    /**
     * The user's shop list with directory shops added in app updates switched on.
     * [known] is the directory as it was when the user last edited their list.
     */
    fun withNewShops(stored: Set<String>, known: Set<String>?): Set<String> =
        (stored - CLOSED) + (DEFAULT_NAMES - known.orEmpty())

    /** Shops that no longer sell watches, taken off lists saved by earlier versions of the app. */
    private val CLOSED = setOf("Crown & Caliber")

    /** Sites where anyone can list a watch. Never trusted, never queried, never linked. ([BEZEL] isn't one of them.) */
    private val MARKETPLACE_DOMAINS = listOf(
        "ebay.", "chrono24.", "amazon.", "amzn.", "walmart.", "etsy.", "mercari.", "poshmark.", "facebook.",
        "craigslist.", "offerup.", "aliexpress.", "alibaba.", "temu.", "wish.com", "dhgate.",
        "chronext.", "watchuseek.", "reddit.", "grailzee.", "watchcharts.", "1stdibs.", "therealreal.", "vestiairecollective.",
        "stockx.", "rakuten.", "shopgoodwill.", "kijiji.", "gumtree.", "carousell.", "catawiki.", "liveauctioneers.",
        "watchrecon.", "tradesy.", "depop.", "vinted.", "shpock.", "marktplaats.", "subito.", "leboncoin.", "kleinanzeigen.",
    )
    private val MARKETPLACE_NAMES = listOf(
        "ebay", "chrono24", "amazon", "walmart", "etsy", "mercari", "poshmark", "facebook", "craigslist", "offerup",
        "aliexpress", "alibaba", "temu", "wishcom", "dhgate", "chronext", "grailzee", "1stdibs", "therealreal",
        "vestiaire", "stockx", "rakuten", "catawiki", "depop", "vinted", "watchrecon",
    )

    fun isMarketplace(seller: String?, url: String?): Boolean {
        val host = url?.let(Urls::host)?.lowercase()
        if (host != null && MARKETPLACE_DOMAINS.any { host.contains(it) }) return true
        val s = seller?.let(SearchNormalizer::compact) ?: return false
        // Google Shopping names marketplace sellers like "eBay - seller123" or "Walmart - Seller".
        return MARKETPLACE_NAMES.any { s == it || s.startsWith(it) }
    }

    /** The directory shop behind a seller name and/or URL, if any. */
    fun match(seller: String?, url: String?): Shop? {
        val host = url?.let(Urls::host)?.lowercase()
        if (host != null) all.firstOrNull { shop -> shop.domains.any { Urls.isOnSite(host, it) } }?.let { return it }
        val s = seller?.let(SearchNormalizer::compact)?.takeIf { it.isNotEmpty() } ?: return null
        return all.firstOrNull { shop -> shop.matchKeys.any { key -> s == key || (!shop.exactName && s.startsWith(key)) } }
    }

    /** Shops to show for a watch: the user's preferred dealer first, then dealers confirmed for the brand, then the rest. */
    fun forBrand(brand: String, trusted: Set<String>, preferred: String = ""): List<Shop> =
        all.filter { isTrusted(it, trusted) && (it.type != ShopType.BOUTIQUE || it.isAuthorizedFor(brand)) }
            .sortedWith(
                compareByDescending<Shop> { isPreferred(it, brand, preferred) }
                    .thenByDescending { it.isAuthorizedFor(brand) }
                    .thenBy { it.type.ordinal },
            )

    /** Reputable places to buy [brand] pre-owned: the preferred one first, then specialists, then dealers' certified pre-owned. */
    fun preOwnedFor(brand: String, trusted: Set<String>, preferred: String = ""): List<Shop> =
        all.filter { it.sellsPreOwned(brand) && isTrusted(it, trusted) }
            .sortedWith(compareByDescending<Shop> { it.name == preferred }.thenByDescending { it.type == ShopType.PRE_OWNED })

    /** The "preferred dealer" setting's value for buying from the watch brand's own store or boutique. */
    const val BRAND_STORE_CHOICE = "brand-store"

    /** Henne Jewelers is the preferred dealer until the user picks another. */
    val DEFAULT_PREFERRED: String get() = HENNE.name

    /** The first place to look for a pre-owned watch, until the user picks another. */
    val DEFAULT_PRE_OWNED: String get() = BEZEL.name

    /** Dealers the user can prefer for pre-owned watches. */
    fun preOwnedChoices(trusted: Set<String>): List<Shop> = all.filter { it.hasPreOwned && isTrusted(it, trusted) }

    fun effectivePreOwned(preferred: String, trusted: Set<String>): String =
        preferred.takeIf { p -> preOwnedChoices(trusted).any { it.name == p } }.orEmpty()

    /** Dealers the user can prefer: the shops on their list, apart from single-brand stores. */
    fun dealerChoices(trusted: Set<String>): List<Shop> =
        all.filter { it.type != ShopType.BOUTIQUE && isTrusted(it, trusted) }

    /** The preference in effect: a dealer switched off in the user's shops no longer counts. */
    fun effectivePreferred(preferred: String, trusted: Set<String>): String = when {
        preferred == BRAND_STORE_CHOICE -> preferred
        dealerChoices(trusted).any { it.name == preferred } -> preferred
        else -> ""
    }

    /** One line on what a shop is: "Authorized dealer for Rolex, Tudor and TAG Heuer · Pittsburgh, PA". */
    fun describe(shop: Shop): String {
        val brands = shop.authorizedBrands
        val what = if (brands.isNotEmpty() && shop.type == ShopType.AUTHORIZED) {
            val list = when {
                brands.size == 1 -> brands.single()
                brands.size <= 3 -> brands.dropLast(1).joinToString() + " and " + brands.last()
                else -> brands.take(3).joinToString() + " and more"
            }
            "Authorized dealer for $list"
        } else shop.label
        return listOfNotNull(what, shop.location, shop.note).joinToString(" · ")
    }

    /** What to call a preference in the app. */
    fun preferredLabel(preferred: String): String = when (preferred) {
        "" -> "No preference"
        BRAND_STORE_CHOICE -> "The brand's own store"
        else -> preferred
    }

    fun isPreferred(shop: Shop, brand: String, preferred: String): Boolean = when (preferred) {
        "" -> false
        BRAND_STORE_CHOICE -> shop.type == ShopType.BOUTIQUE && shop.isAuthorizedFor(brand)
        else -> shop.name == preferred
    }

    /** Whether a price comes from the user's preferred dealer, or from the brand itself when that's the preference. */
    fun isPreferredOffer(seller: String?, url: String?, brand: String, preferred: String): Boolean {
        if (preferred.isEmpty()) return false
        if (preferred == BRAND_STORE_CHOICE) {
            val official = url?.let(Manufacturers::forUrl)
            if (official != null) return SearchNormalizer.normalize(official.brand) == SearchNormalizer.normalize(brand)
        }
        return match(seller, url)?.let { isPreferred(it, brand, preferred) } == true
    }

    fun isTrusted(shop: Shop, trusted: Set<String>): Boolean = shop.nameKey in trustedKeys(trusted)

    // The user's shop list changes rarely and is asked about for every shop a screen shows.
    @Volatile private var trustedCache: Pair<Set<String>, Set<String>>? = null

    private fun trustedKeys(trusted: Set<String>): Set<String> {
        trustedCache?.let { (names, keys) -> if (names === trusted || names == trusted) return keys }
        return trusted.mapTo(HashSet(), SearchNormalizer::compact).also { trustedCache = trusted to it }
    }
}

/** Decides whether an offer comes from a reputable business. */
object ReputableSellers {

    data class Verdict(val reputable: Boolean, val note: String?)

    /**
     * @param trusted shop names (and user-added names or domains) the user trusts.
     */
    fun evaluate(offer: FoundOffer, trusted: Set<String>): Verdict {
        if (Shops.isMarketplace(offer.seller, offer.url)) return Verdict(false, "Marketplace listing (excluded)")

        Manufacturers.forUrl(offer.url)?.let { return Verdict(true, "Official ${it.brand} boutique") }
        val sellerKey = SearchNormalizer.compact(offer.seller ?: "")
        Manufacturers.all.firstOrNull { m ->
            val brandKey = SearchNormalizer.compact(m.brand)
            brandKey.length >= 4 && (sellerKey == brandKey || sellerKey == brandKey + "official" || sellerKey.startsWith(brandKey + "boutique"))
        }?.let { return Verdict(true, "Official ${it.brand} boutique") }

        Shops.match(offer.seller, offer.url)?.let { shop ->
            return if (Shops.isTrusted(shop, trusted)) Verdict(true, "${shop.name} · ${shop.label}")
            else Verdict(false, "${shop.name} (removed from your shops)")
        }

        // Shops the user added themselves, by name or domain.
        val host = Urls.host(offer.url)?.lowercase()
        trusted.firstOrNull { t ->
            val key = SearchNormalizer.compact(t)
            key.length >= 4 && (sellerKey == key || sellerKey.startsWith(key) || Urls.isOnSite(host, t))
        }?.let { return Verdict(true, "Your shop: $it") }

        if (offer.trustedBySource) return Verdict(true, offer.trustNote)
        return Verdict(false, "Not on your list of reputable shops")
    }
}
