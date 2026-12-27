package com.watchwatcher.app.live

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.catalog.NewReleaseFinder
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.catalog.WatchSummary
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.news.NewsFeeds
import com.watchwatcher.app.data.news.NewsRepository
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.reviews.ReviewRepository
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.data.specs.SpecsLookupResult
import com.watchwatcher.app.data.specs.WatchImages
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Runs the app's own data code against the real websites and writes what came back to
 * `app/build/live-data-check.txt`. It needs the internet, so it only runs when asked:
 *
 *     WATCHWATCHER_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*LiveDataSourcesCheck'
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class LiveDataSourcesCheck {

    private val report = StringBuilder()
    private fun line(text: String = "") { report.appendLine(text) }

    private suspend fun check(name: String, block: suspend () -> String) {
        val result = runCatching { withTimeout(90_000) { block() } }
        line(result.fold({ "OK    $name: $it" }, { "FAIL  $name: ${it::class.simpleName}: ${it.message?.take(220)}" }))
    }

    @Test
    fun `pull data from every source`() = runBlocking {
        assumeTrue("set WATCHWATCHER_LIVE=1 to run against the real websites", System.getenv("WATCHWATCHER_LIVE") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).build()
        val http = Http(Http.buildClient(null))
        val settings = SettingsRepository(context).apply { resetShops(); setCurrency("USD") }
        val catalog = CatalogRepository(context, db.catalogDao(), http, settings)
        val specs = ManufacturerSpecsService(http, catalog)
        val images = WatchImages(db.catalogDao(), specs)
        catalog.ensureSeeded()
        val watches = db.catalogDao().all()
        fun watch(reference: String) = watches.first { it.reference == reference }

        line("Watch-Watcher live data check, ${java.time.ZonedDateTime.now()}")
        line("Bundled watch database: ${watches.size} watches")
        line()
        line("== Watch database (online update)")
        check("Update now (${settings.current().catalogUrl})") { catalog.syncRemote().let { "${it.added} new, ${it.updated} updated, version ${it.version}" } }

        line()
        line("== New releases (brands' own stores)")
        val releaseDetail = StringBuilder()
        for ((i, store) in NewReleaseFinder.brandStores().withIndex()) {
            // One at a time, as the app does: Shopify limits how often one address reads store lists.
            if (i > 0) kotlinx.coroutines.delay(1_500)
            check(store.brand) {
                val response = http.fetch("${store.baseUrl}/products.json?limit=${NewReleaseFinder.PAGE_SIZE}")
                val products = NewReleaseFinder.parseProducts(response.body)
                val currency = com.watchwatcher.app.data.price.ShopifyCurrency.fromHeaders(response.headers) ?: "${store.currency}?"
                val (watchesIn, others) = products.partition { NewReleaseFinder.isWatch(it, currency.trimEnd('?')) }
                releaseDetail.appendLine("== ${store.brand}")
                watchesIn.forEach { releaseDetail.appendLine("  WATCH  ${NewReleaseFinder.modelName(store.brand, it.title)}  <-  ${it.title} | ${it.type} | ${it.price}") }
                others.forEach { releaseDetail.appendLine("  skip   ${it.title} | ${it.type} | ${it.price}") }
                val newest = watchesIn.maxByOrNull { it.publishedAt }
                require(products.isNotEmpty()) { "empty product list" }
                "${products.size} products, ${watchesIn.size} watches, prices in $currency" +
                    (newest?.let { "; newest ${NewReleaseFinder.modelName(store.brand, it.title)} (${java.time.Instant.ofEpochMilli(it.publishedAt).toString().take(10)})" } ?: "")
            }
        }
        File("build/live-release-detail.txt").writeText(releaseDetail.toString())
        // As if the app last checked 30 days ago: what would it add to the real database?
        check("Releases of the last 30 days, against the bundled database") {
            val monthAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            NewReleaseFinder.brandStores().associate { it.brand to monthAgo }.forEach { (brand, mark) -> settings.setReleaseMark(brand, mark) }
            val added = NewReleaseFinder(http, catalog, settings).check()
            releaseDetail.appendLine().appendLine("== Would add (last 30 days)")
            added.forEach { releaseDetail.appendLine("  ${it.brand} | ${it.model} | ${it.msrp} ${it.msrpCurrency} | ${it.caseDiameterMm} | ${it.movementType} | ${it.movement} | ${it.manufacturerUrl}") }
            File("build/live-release-detail.txt").writeText(releaseDetail.toString())
            "${added.size} new watches from ${added.map { it.brand }.distinct().size} brands"
        }

        line()
        line("== Summaries from the watch database")
        for (ref in listOf("M7939G1A0NRU-0001", "310.30.42.50.01.002", "126610LN")) {
            val w = watch(ref)
            check("${w.brand} ${w.model}") { requireNotNull(WatchSummary.atAGlance(w)) { "no summary" } }
        }

        line()
        line("== News feeds")
        val news = NewsRepository(http, db.newsDao(), settings)
        for (feed in NewsFeeds.defaults) {
            check(feed.name) {
                val items = news.fetchFeed(feed)
                require(items.isNotEmpty()) { "feed had no stories" }
                "${items.size} stories; newest: \"${items.maxBy { it.publishedAt }.title.take(90)}\""
            }
        }

        line()
        line("== Reviews")
        val reviews = ReviewRepository(http)
        for ((brand, model, ref) in listOf(Triple("Rolex", "Submariner Date", "126610LN"), Triple("Tudor", "Black Bay Fifty-Eight", "M79030N-0001"))) {
            check("$brand $model") {
                val found = reviews.reviewsFor(brand, model, ref)
                require(found.isNotEmpty()) { "no reviews" }
                "${found.size} reviews from " + found.groupingBy { it.publication }.eachCount().entries.joinToString { "${it.key} ${it.value}" }
            }
        }

        line()
        line("== Manufacturer websites: specs and pictures from linked product pages")
        for (ref in listOf("CBS2210.FC6534", "CBL2111.FC6453", "127334", "M7939G1A0NRU-0001")) {
            val w = watch(ref)
            check("${w.brand} ${w.model}") {
                when (val r = specs.refresh(w)) {
                    is SpecsLookupResult.Found -> {
                        val n = r.product.normalized
                        "specs: diameter=${n.caseDiameterMm} movement=${n.movement} water=${n.waterResistanceM} price=${r.product.price} ${r.product.currency ?: ""}; " +
                            "${r.product.specs.size} extra specs; picture=${r.product.imageUrl}"
                    }
                    is SpecsLookupResult.NotFound -> error("not found: ${r.reason}")
                }
            }
        }

        line()
        line("== Manufacturer websites: finding unlinked watches through the brand's sitemaps (Wi-Fi pass)")
        for (ref in listOf("126610LN", "M79030N-0001", "310.30.42.50.01.001")) {
            val w = watch(ref)
            check("${w.brand} ${w.model}") {
                val picture = images.fill(w, searchSitemaps = true) ?: error("no picture found")
                "picture=$picture from ${db.catalogDao().get(w.id)?.manufacturerUrl}"
            }
        }

        line()
        line("== Can the phone download those pictures?")
        db.catalogDao().all().mapNotNull { it.imageUrl }.distinct().take(7).forEach { url ->
            check(url.take(100)) {
                http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    require(r.isSuccessful) { "HTTP ${r.code}" }
                    "${r.header("Content-Type")}, ${r.body.bytes().size / 1024} KB"
                }
            }
        }

        line()
        line("== Prices from reputable shops (Henne Jewelers, Teddy Baldassarre, brand boutiques)")
        val prices = PriceRepository(http, db.priceDao(), db.collectionDao(), db.catalogDao(), settings)
        for (ref in listOf("M7939G1A0NRU-0001", "310.30.42.50.01.002", "M79030N-0001", "CBS2210.FC6534")) {
            val w = watch(ref)
            check("${w.brand} ${w.model}") {
                val id = prices.createTracker(w.brand, w.model, w.reference, catalogId = w.id)
                val outcome = prices.refresh(id) ?: error("tracker vanished")
                val offers = outcome.offers.joinToString("; ") { "${it.seller ?: it.sourceName} ${it.currency} ${it.price}" + (it.originalPrice?.let { o -> " (was $o)" } ?: "") }
                "${outcome.offers.size} offers" + (if (offers.isNotEmpty()) ": $offers" else "") + (outcome.tracker.lastError?.let { " | note: ${it.take(160)}" } ?: "") +
                    (if (outcome.errors.isNotEmpty()) " | errors: ${outcome.errors.joinToString().take(200)}" else "")
            }
        }

        line()
        line("== Search: watches listed at your shops")
        for (term in listOf("Black Bay 58", "Speedmaster", "Submariner")) {
            check("\"$term\"") {
                val found = prices.browseShops(term)
                require(found.isNotEmpty()) { "no listings" }
                "${found.size} listings: " + found.joinToString("; ") { "${it.title.take(50)} at ${it.seller} ${it.currency} ${it.price}" + (it.condition?.let { c -> " ($c)" } ?: "") }
            }
        }

        db.close()
        File("build/live-data-check.txt").writeText(report.toString())
        println(report)
    }
}
