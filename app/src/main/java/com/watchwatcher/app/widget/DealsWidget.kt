package com.watchwatcher.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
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
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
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
import com.watchwatcher.app.notifications.DeepLink

/**
 * "Wanted deals": the watches on your Wanted list with their best price, sales first. A tap on a
 * row opens that watch; the heading opens the Wanted tab.
 */
class DealsWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(PREVIEW))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = container(context)
        val first = WidgetData.state(context, c)
        provideContent { LiveWidget(remember { WidgetData.stateFlow(context, c, first.images) }, first) { DealsWidgetBody(it) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { WidgetTheme(WidgetData.sample) { DealsWidgetBody(WidgetData.sample) } }
    }

    companion object {
        /** The size shown in the widget picker. */
        val PREVIEW = DpSize(240.dp, 180.dp)
    }
}

class DealsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DealsWidget()
}

@Composable
internal fun DealsWidgetBody(state: WidgetState) {
    val size = LocalSize.current
    val content = state.content
    val context = LocalContext.current
    WidgetSurface(open = openTab(context, DeepLink.Wanted), padding = 12.dp) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(R.drawable.ic_widget_tag),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(16.dp),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text("Wanted", style = WidgetText.title(15.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            val onSale = content.prices.count { it.isDeal }
            if (onSale > 0 && size.width >= 160.dp) {
                Pill(if (onSale == 1) "1 deal" else "$onSale deals", GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        if (content.prices.isEmpty()) {
            Text(noPricesText(content), style = WidgetText.body(), maxLines = 3)
            return@WidgetSurface
        }
        if (size.width < 200.dp) {
            BestPriceCard(state, content.prices.first())
        } else {
            // The heading takes about 50dp; each row 48.
            val rows = rowsThatFit(size.height - 50.dp, 48.dp, max = 8)
            // A widget column holds at most 10 children, so the rows get their own column.
            Column(GlanceModifier.fillMaxWidth()) {
                content.prices.take(rows).forEachIndexed { i, deal ->
                    DealRow(state, deal, thumb = 40.dp, modifier = if (i > 0) GlanceModifier.padding(top = 8.dp) else GlanceModifier)
                }
            }
        }
    }
}

/** The narrow widget's single entry: photo and sale on top, the name and price below. */
@Composable
private fun BestPriceCard(state: WidgetState, deal: WidgetDeal) {
    val context = LocalContext.current
    val card = GlanceModifier.fillMaxWidth()
    Column(if (deal.itemId > 0) card.clickable(openWatch(context, deal.itemId)) else card) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            WatchThumb(deal.brand, deal.name, state.image(deal.imageUrl), 48.dp, corner = 14.dp)
            Spacer(GlanceModifier.defaultWeight())
            DealPill(deal)
        }
        Spacer(GlanceModifier.height(4.dp))
        Text(deal.name, style = WidgetText.title(13.sp), maxLines = 1)
        Text(priceLine(deal), style = WidgetText.body(12.sp), maxLines = 1)
    }
}
