package com.watchwatcher.app.live

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Looks up every watch in the bundled watch database on its brand's website with the app's own picture search,
 * and writes what it found to `app/build/catalog-pictures.tsv` (id, picture, product page or the error).
 * Used to fill in the database's pictures; needs the internet, so it only runs when asked:
 *
 *     WATCHWATCHER_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*CatalogPictureHarvest'
 *
 * WATCHWATCHER_BRANDS=Tudor,Omega limits it to some brands; WATCHWATCHER_MISSING_ONLY=1 to watches without a picture.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class CatalogPictureHarvest {

    @Test
    fun `find a picture for every watch on its brand's website`() = runBlocking {
        assumeTrue("Set WATCHWATCHER_LIVE=1 to run against the real websites", System.getenv("WATCHWATCHER_LIVE") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        val http = Http(Http.buildClient(null))
        val catalog = CatalogRepository(context, db.catalogDao(), http, SettingsRepository(context))
        catalog.ensureSeeded()
        val specs = ManufacturerSpecsService(http, catalog)
        val only = System.getenv("WATCHWATCHER_BRANDS")?.split(',')?.map { it.trim().lowercase() }?.toSet()
        val out = File("build/catalog-pictures.tsv")
        out.writeText("")
        val missingOnly = System.getenv("WATCHWATCHER_MISSING_ONLY") == "1"
        db.catalogDao().all()
            .filter { (only == null || it.brand.lowercase() in only) && (!missingOnly || it.imageUrl.isNullOrBlank()) }
            .sortedBy { it.brand }.forEach { watch ->
            val line = runCatching { withTimeout(240_000) { specs.findImage(watch, searchSitemaps = true) } }.fold(
                { found -> if (found == null) "${watch.id}\t-\tnot found" else "${watch.id}\t${found.imageUrl}\t${found.pageUrl}" },
                { e -> "${watch.id}\t-\t${e::class.simpleName}: ${e.message?.take(160)}" },
            )
            out.appendText(line + "\n")
            println(line)
        }
        db.close()
    }
}
