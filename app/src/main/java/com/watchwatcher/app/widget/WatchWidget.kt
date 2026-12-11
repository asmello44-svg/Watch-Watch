package com.watchwatcher.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Home screen widget: the watch on your wrist today (or one to wear), and the best deal on your Wanted list. */
class WatchWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = container(context)
        val first = load(c)
        provideContent { LiveWidget(remember { contentFlow(c) }, first) }
    }

    companion object {
        suspend fun load(c: AppContainer): WidgetContent = WidgetPicker.content(
            items = c.collection.items.first(),
            wears = c.database.collectionDao().getAllWears(),
            trackers = c.prices.trackers.first(),
            offers = c.prices.allOffers.first(),
            today = CollectionRepository.today(),
        )

        /** What the widget shows, as it changes. */
        fun contentFlow(c: AppContainer): Flow<WidgetContent> =
            combine(c.collection.items, c.database.collectionDao().observeWears(), c.prices.trackers, c.prices.allOffers) { items, wears, trackers, offers ->
                WidgetPicker.content(items, wears, trackers, offers, CollectionRepository.today())
            }.distinctUntilChanged()

        /** Keeps placed widgets current while the app runs: they redraw whenever what they show changes. */
        fun keepUpdated(context: Context, c: AppContainer) {
            c.appScope.launch {
                contentFlow(c).drop(1).collect { refresh(context) }
            }
        }

        suspend fun refresh(context: Context) {
            val placed = runCatching { GlanceAppWidgetManager(context).getGlanceIds(WatchWidget::class.java) }.getOrDefault(emptyList())
            if (placed.isNotEmpty()) WatchWidget().updateAll(context)
        }

        private fun container(context: Context) = (context.applicationContext as WatchWatcherApp).container
    }
}

class WatchWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WatchWidget()
}

/** "Wear today" on the widget: logs the suggested watch as worn today. */
class WearTodayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val itemId = parameters[ItemKey] ?: return
        val c = (context.applicationContext as WatchWatcherApp).container
        c.collection.wearToday(itemId)
        WatchWidget().update(context, glanceId)
    }

    companion object {
        val ItemKey = ActionParameters.Key<Long>("itemId")
    }
}

/**
 * The widget, kept current from [updates]. A widget session stays open for a while after "Wear today",
 * and an update during it only redraws, so content read once would keep showing the old suggestion.
 */
@Composable
internal fun LiveWidget(updates: Flow<WidgetContent>, first: WidgetContent) {
    val content by updates.collectAsState(first)
    GlanceTheme { WidgetBody(content) }
}

@Composable
internal fun WidgetBody(content: WidgetContent) {
    val label = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    val title = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    val body = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp)
    Column(
        GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .padding(16.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Text("On your wrist today", style = label)
        Spacer(GlanceModifier.height(2.dp))
        val wearing = content.wearing
        val suggestion = content.suggestion
        when {
            wearing != null -> Text(wearing.name, style = title, maxLines = 2)
            suggestion != null -> Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(suggestion.name, style = title, maxLines = 2)
                    content.suggestionReason?.let { Text(it, style = body, maxLines = 1) }
                }
                Spacer(GlanceModifier.width(8.dp))
                Button(
                    text = "Wear today",
                    onClick = actionRunCallback<WearTodayAction>(actionParametersOf(WearTodayAction.ItemKey to suggestion.itemId)),
                    colors = ButtonDefaults.buttonColors(),
                )
            }
            else -> Text("Add a watch to your collection to log what you wear.", style = body, maxLines = 2)
        }

        Spacer(GlanceModifier.height(12.dp))
        Text("Best deal on your Wanted list", style = label)
        Spacer(GlanceModifier.height(2.dp))
        val deal = content.deal
        if (deal != null) {
            Text(deal.name, style = title, maxLines = 1)
            Text(dealLine(deal), style = body, maxLines = 2)
        } else {
            Text(
                if (content.wanted == 0) "Add watches to Wanted to follow their prices." else "No sales on your Wanted list right now.",
                style = body,
                maxLines = 2,
            )
        }
    }
}

internal fun dealLine(deal: WidgetDeal): String = buildList {
    add(Money.format(deal.price, deal.currency) + (deal.seller?.let { " at $it" } ?: ""))
    deal.discountPercent?.let { add("Sale −$it%") }
    if (deal.atTarget) add("At your target")
}.joinToString(" · ")
