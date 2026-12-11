package com.watchwatcher.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import com.watchwatcher.app.BuildConfig
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlin.reflect.KClass

/** What every widget shows, read from the app's data, plus keeping placed widgets current. */
object WidgetData {

    /** The widget's content as it changes: collection, wears, Wanted prices, catalog pictures and currency. */
    fun contentFlow(c: AppContainer): Flow<WidgetContent> =
        combine(
            c.collection.items,
            c.database.collectionDao().observeWears(),
            c.prices.trackers,
            c.prices.allOffers,
            combine(c.catalog.linkedPictures, c.settings.settings.map { it.currency }.distinctUntilChanged(), ::Pair),
        ) { items, wears, trackers, offers, (pictures, currency) ->
            WidgetPicker.content(items, wears, trackers, offers, CollectionRepository.today(), pictures, currency)
        }.distinctUntilChanged()

    private fun looks(c: AppContainer): Flow<Pair<AppPalette, ColorStyle>> =
        c.settings.settings.map { it.palette to it.colorStyle }.distinctUntilChanged()

    /**
     * Content, photos and colors together. Photos are fetched once per collection of the flow and
     * reused, so logging a wear doesn't download them again.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun stateFlow(context: Context, c: AppContainer, loaded: Map<String, Bitmap> = emptyMap()): Flow<WidgetState> = flow {
        val images = loaded.toMutableMap()
        val tried = loaded.keys.toMutableSet()
        emitAll(
            combine(contentFlow(c), looks(c), ::Pair).mapLatest { (content, look) ->
                val wanted = content.imageUrls.take(WidgetImages.MAX_PICTURES)
                val missing = wanted.filter { it !in tried }
                if (missing.isNotEmpty()) {
                    images += WidgetImages.load(context, missing)
                    tried += missing
                }
                WidgetState(content, images.filterKeys { it in wanted }, look.first, look.second)
            },
        )
    }

    suspend fun state(context: Context, c: AppContainer): WidgetState = stateFlow(context, c).first()

    /** Keeps placed widgets current while the app runs: they redraw when what they show, or the app's colors, change. */
    fun keepUpdated(context: Context, c: AppContainer) {
        c.appScope.launch {
            combine(contentFlow(c), looks(c), ::Pair).drop(1).collect { refreshAll(context) }
        }
    }

    /** Redraws every Watch-Watcher widget on the home screen. */
    suspend fun refreshAll(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        for (widget in all()) {
            val placed = runCatching { manager.getGlanceIds(widget.javaClass) }.getOrDefault(emptyList())
            if (placed.isNotEmpty()) runCatching { widget.updateAll(context) }
        }
    }

    fun all(): List<GlanceAppWidget> = listOf(WatchWidget(), TodayWidget(), DealsWidget())

    private val receivers: List<KClass<out GlanceAppWidgetReceiver>> =
        listOf(WatchWidgetReceiver::class, TodayWidgetReceiver::class, DealsWidgetReceiver::class)

    /**
     * Gives the widget picker live previews of each widget (Android 15+). Android limits how often
     * an app may do this, so it's done once per app version.
     */
    fun publishPreviews(context: Context, c: AppContainer) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        val version = "${BuildConfig.VERSION_CODE}-${BuildConfig.VERSION_NAME}"
        if (prefs.getString("previews_for", null) == version) return
        c.appScope.launch {
            val manager = GlanceAppWidgetManager(context)
            val results = receivers.map { receiver ->
                runCatching { manager.setWidgetPreviews(receiver) }.getOrDefault(GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_RATE_LIMITED)
            }
            if (results.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) {
                prefs.edit().putString("previews_for", version).apply()
            }
        }
    }

    /** What the widget picker shows before a widget is placed. */
    val sample: WidgetState by lazy {
        val gs = WidgetDeal("Grand Seiko SBGA211 \"Snowflake\"", 5100.0, "USD", "Teddy Baldassarre", 15, false, itemId = 0, brand = "Grand Seiko")
        WidgetState(
            WidgetContent(
                suggestion = WidgetWatch(0, "Tudor Black Bay 58", "Tudor"),
                suggestionReason = "Last worn 12 days ago",
                deal = gs,
                owned = 6,
                wanted = 3,
                prices = listOf(
                    gs,
                    WidgetDeal("Rolex Explorer 40", 7900.0, "USD", "Henne Jewelers", null, true, itemId = 0, brand = "Rolex"),
                    WidgetDeal("NOMOS Tangente 38", 2380.0, "USD", "Louis Anthony Jewelers", null, false, itemId = 0, brand = "NOMOS"),
                ),
                collectionValue = 28450.0,
                wornDays30 = 21,
            ),
        )
    }
}
