package com.watchwatcher.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import com.watchwatcher.app.R
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.flow.Flow

/**
 * The main home screen widget: the watch on your wrist today (or one to wear next) and your Wanted
 * prices. It resizes from a one-row strip to a tall panel with your Wanted list and collection stats.
 */
class WatchWidget : GlanceAppWidget() {
    // Laid out for the widget's exact size, so the Wanted list fills whatever space it has.
    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(PREVIEW))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = container(context)
        val first = WidgetData.state(context, c)
        provideContent { LiveWidget(remember { WidgetData.stateFlow(context, c, first.images) }, first) { WatchWidgetBody(it) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { WidgetTheme(WidgetData.sample) { WatchWidgetBody(WidgetData.sample) } }
    }

    companion object {
        /** The size shown in the widget picker. */
        val PREVIEW = DpSize(250.dp, 160.dp)
    }
}

class WatchWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WatchWidget()
}

internal fun container(context: Context): AppContainer = (context.applicationContext as WatchWatcherApp).container

/** "Wear today" on a widget: logs the suggested watch as worn today, then redraws every widget. */
class WearTodayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val itemId = parameters[ItemKey] ?: return
        container(context).collection.wearToday(itemId)
        WidgetData.refreshAll(context)
    }

    companion object {
        val ItemKey = ActionParameters.Key<Long>("itemId")
    }
}

/**
 * A widget kept current from [updates]. A widget session stays open for a while after "Wear today",
 * and an update during it only redraws, so content read once would keep showing the old suggestion.
 */
@Composable
internal fun LiveWidget(updates: Flow<WidgetState>, first: WidgetState, body: @Composable (WidgetState) -> Unit) {
    val state by updates.collectAsState(first)
    WidgetTheme(state) { body(state) }
}

/** The main widget, laid out for its size. */
@Composable
internal fun WatchWidgetBody(state: WidgetState) {
    val size = LocalSize.current
    when {
        size.height < 100.dp -> StripLayout(state)
        size.width < 220.dp -> SmallLayout(state)
        size.height < 150.dp -> StandardLayout(state, roomy = false)
        size.height < 240.dp -> StandardLayout(state, roomy = true)
        else -> LargeLayout(state, size)
    }
}

@Composable
private fun StripLayout(state: WidgetState) {
    WidgetSurface(padding = 4.dp) {
        TodayCard(state, thumb = 32.dp, button = WearButton.ICON, nameLines = 1, showDetail = false)
    }
}

@Composable
private fun SmallLayout(state: WidgetState) {
    val content = state.content
    val watch = content.wearing ?: content.suggestion
    WidgetSurface(padding = 10.dp, color = GlanceTheme.colors.primaryContainer) {
        if (watch == null) {
            SectionLabel("Today")
            Text("Add a watch to your collection to log what you wear.", style = WidgetText.body(12.sp), maxLines = 4)
            return@WidgetSurface
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            WatchThumb(watch.brand, watch.name, state.image(watch.imageUrl), 52.dp, corner = 14.dp)
            Spacer(GlanceModifier.defaultWeight())
            val suggestion = content.suggestion
            if (content.wearing == null && suggestion != null) {
                CheckButton(wearToday(suggestion.itemId), "Wear today", 36.dp)
            } else {
                CheckButton(null, "Logged today", 30.dp)
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            if (content.wearing != null) "On your wrist" else "Wear next",
            style = WidgetText.onCard(12.sp, bold = false),
            maxLines = 1,
        )
        Text(watch.name, style = WidgetText.onCard(14.sp, bold = true), maxLines = 2)
        Spacer(GlanceModifier.defaultWeight())
        content.deal?.let { deal ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                DealPill(deal)
                Spacer(GlanceModifier.width(4.dp))
                Text(deal.name, style = WidgetText.onCard(11.sp, bold = false), maxLines = 1)
            }
        }
    }
}

@Composable
private fun StandardLayout(state: WidgetState, roomy: Boolean) {
    val content = state.content
    val size = LocalSize.current
    WidgetSurface(padding = if (roomy) 12.dp else 8.dp) {
        TodayCard(
            state,
            thumb = if (roomy) 52.dp else 40.dp,
            button = if (roomy && size.width >= 280.dp) WearButton.CHIP else WearButton.ICON,
            nameLines = if (roomy) 2 else 1,
            showDetail = roomy,
        )
        Spacer(GlanceModifier.height(if (roomy) 10.dp else 6.dp))
        if (roomy) {
            SectionLabel(if (content.deal != null) "Best deal on your Wanted list" else "Your Wanted list")
            Spacer(GlanceModifier.height(4.dp))
        }
        val shown = content.deal ?: content.prices.firstOrNull()
        if (shown != null) {
            DealRow(state, shown, thumb = if (roomy) 40.dp else 32.dp)
        } else {
            Text(noPricesText(content), style = WidgetText.body(), maxLines = 2)
        }
    }
}

@Composable
private fun LargeLayout(state: WidgetState, size: DpSize) {
    val content = state.content
    WidgetSurface(padding = 12.dp) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(R.drawable.ic_stat_watch),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(18.dp),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text("Watch-Watcher", style = WidgetText.title(15.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            val deals = content.prices.count { it.isDeal }
            if (deals > 0) Pill(if (deals == 1) "1 deal" else "$deals deals", GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
        }
        Spacer(GlanceModifier.height(10.dp))
        TodayCard(state, thumb = 64.dp, button = if (size.width >= 280.dp) WearButton.CHIP else WearButton.ICON)
        Spacer(GlanceModifier.height(12.dp))
        SectionLabel("Your Wanted list")
        Spacer(GlanceModifier.height(6.dp))
        if (content.prices.isEmpty()) {
            Text(noPricesText(content), style = WidgetText.body(), maxLines = 2)
        } else {
            // Header, today's card, headings and the stats line take about 190dp.
            // A widget column holds at most 10 children, so the rows get their own column.
            val rows = rowsThatFit(size.height - 190.dp, 46.dp, max = 6)
            Column(GlanceModifier.fillMaxWidth()) {
                content.prices.take(rows).forEachIndexed { i, deal ->
                    DealRow(state, deal, thumb = 40.dp, modifier = if (i > 0) GlanceModifier.padding(top = 6.dp) else GlanceModifier)
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        if (content.owned > 0) Text(statsLine(content), style = WidgetText.body(12.sp), maxLines = 1)
    }
}

/** "$5,100 at Teddy Baldassarre · Sale −15%": a deal in words, for notifications and accessibility. */
internal fun dealLine(deal: WidgetDeal): String = buildList {
    add(Money.format(deal.price, deal.currency) + (deal.seller?.let { " at $it" } ?: ""))
    deal.discountPercent?.let { add("Sale −$it%") }
    if (deal.atTarget) add("At your target")
}.joinToString(" · ")
