package com.watchwatcher.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import com.watchwatcher.app.R

/**
 * "Today's watch": a photo-first widget for the watch on your wrist, or the one to wear next with a
 * check to log it. From a 1×1 photo tile up to a large card with a "Wear today" button.
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(PREVIEW))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = container(context)
        val first = WidgetData.state(context, c)
        provideContent { LiveWidget(remember { WidgetData.stateFlow(context, c, first.images) }, first) { TodayWidgetBody(it) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { WidgetTheme(WidgetData.sample) { TodayWidgetBody(WidgetData.sample) } }
    }

    companion object {
        /** The size shown in the widget picker. */
        val PREVIEW = DpSize(130.dp, 130.dp)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

@Composable
internal fun TodayWidgetBody(state: WidgetState) {
    val size = LocalSize.current
    val content = state.content
    val watch = content.wearing ?: content.suggestion
    if (watch == null) {
        WidgetSurface(color = GlanceTheme.colors.primaryContainer) {
            Text("Today's watch", style = WidgetText.onCard(12.sp))
            Spacer(GlanceModifier.height(4.dp))
            Text("Add a watch to your collection to log what you wear.", style = WidgetText.onCard(13.sp, bold = false), maxLines = 4)
        }
        return
    }
    val open = openWatch(LocalContext.current, watch.itemId)
    val photo = state.image(watch.imageUrl)
    val suggestion = content.suggestion
    val wearAction = if (content.wearing == null && suggestion != null) wearToday(suggestion.itemId) else null
    val label = if (content.wearing != null) "On your wrist today" else "Wear next"
    val detail = if (content.wearing != null) "Logged today" else content.suggestionReason

    when {
        // 1×1: the photo fills the tile, with the check in the corner.
        size.width < 120.dp || size.height < 90.dp -> WidgetSurface(open = open, padding = 4.dp, color = GlanceTheme.colors.primaryContainer) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                WatchThumb(watch.brand, watch.name, photo, size = null, modifier = GlanceModifier.fillMaxSize(), corner = 18.dp)
                CheckButton(wearAction, if (wearAction != null) "Wear today" else "Logged today", 26.dp, GlanceModifier.padding(2.dp))
            }
        }
        // Wide and short: photo on the left, words and a button on the right.
        size.width >= 200.dp && size.height < 200.dp -> WidgetSurface(open = open, padding = 10.dp, color = GlanceTheme.colors.primaryContainer) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                WatchThumb(watch.brand, watch.name, photo, size = (size.height - 20.dp).coerceAtMost(120.dp), corner = 18.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(label, style = WidgetText.onCard(12.sp), maxLines = 1)
                    Text(watch.name, style = WidgetText.onCard(16.sp, bold = true), maxLines = 2)
                    if (detail != null) Text(detail, style = WidgetText.onCard(12.sp), maxLines = 1)
                    if (wearAction != null && size.height >= 120.dp) {
                        Spacer(GlanceModifier.height(6.dp))
                        FilledButton("Wear today", onClick = wearAction, icon = ImageProvider(R.drawable.ic_widget_check), maxLines = 1)
                    }
                }
                if (wearAction != null && size.height < 120.dp) {
                    Spacer(GlanceModifier.width(6.dp))
                    CheckButton(wearAction, "Wear today", 36.dp)
                }
            }
        }
        // Square and up: label and check on top, the photo, then the name.
        else -> WidgetSurface(open = open, padding = 10.dp, color = GlanceTheme.colors.primaryContainer) {
            val large = size.height >= 200.dp
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = WidgetText.onCard(12.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                if (!large || wearAction == null) CheckButton(wearAction, if (wearAction != null) "Wear today" else "Logged today", if (wearAction != null) 32.dp else 26.dp)
            }
            Spacer(GlanceModifier.height(6.dp))
            WatchThumb(watch.brand, watch.name, photo, size = null, modifier = GlanceModifier.fillMaxWidth().defaultWeight(), corner = 18.dp)
            Spacer(GlanceModifier.height(6.dp))
            Text(watch.name, style = WidgetText.onCard(if (large) 16.sp else 13.sp, bold = true), maxLines = if (large) 2 else 1)
            if (large && detail != null) Text(detail, style = WidgetText.onCard(12.sp), maxLines = 1)
            if (large && wearAction != null) {
                Spacer(GlanceModifier.height(6.dp))
                FilledButton(
                    "Wear today",
                    onClick = wearAction,
                    icon = ImageProvider(R.drawable.ic_widget_check),
                    modifier = GlanceModifier.fillMaxWidth(),
                    maxLines = 1,
                )
            }
        }
    }
}
