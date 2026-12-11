package com.watchwatcher.app.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity as startActivityAction
import com.watchwatcher.app.R
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.notifications.DeepLink
import com.watchwatcher.app.ui.theme.schemeFor
import com.watchwatcher.app.ui.theme.softened

/** Everything a widget draws: the content, its photos, and the app's colors. */
data class WidgetState(
    val content: WidgetContent,
    val images: Map<String, Bitmap> = emptyMap(),
    val palette: AppPalette = AppPalette.HOROLOGY,
    val colorStyle: ColorStyle = ColorStyle.EXPRESSIVE,
) {
    fun image(url: String?): Bitmap? = url?.let(images::get)
}

/** The widgets use the palette picked in the app (or the wallpaper's colors), in light and dark. */
@Composable
internal fun WidgetTheme(state: WidgetState, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(state.palette, state.colorStyle) {
        if (state.palette == AppPalette.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ColorProviders(light = dynamicLightColorScheme(context).forWidgets(), dark = dynamicDarkColorScheme(context).forWidgets())
        } else {
            val seed = if (state.palette == AppPalette.WALLPAPER) AppPalette.HOROLOGY.seed else state.palette.seed
            ColorProviders(
                light = schemeFor(seed, state.colorStyle, dark = false).forWidgets(),
                dark = schemeFor(seed, state.colorStyle, dark = true).forWidgets(),
            )
        }
    }
    GlanceTheme(colors = colors, content = content)
}

/** The app's palette, with the "today" card softened toward the surface like the home page's card. */
internal fun ColorScheme.forWidgets(): ColorScheme =
    copy(primaryContainer = primaryContainer.softened(0.4f))

/** The widget's surface: the launcher's own corner radius, edge to edge, and a tap opens the app. */
@Composable
internal fun WidgetSurface(
    open: Action = actionStartActivity<MainActivity>(),
    padding: Dp = 12.dp,
    color: ColorProvider? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = GlanceModifier.fillMaxSize().appWidgetBackground().background(color ?: GlanceTheme.colors.widgetBackground)
    val rounded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) base.cornerRadius(android.R.dimen.system_app_widget_background_radius) else base
    Column(rounded.padding(padding).clickable(open), content = content)
}

/** A watch photo on a white tile (brand shots are made for white), or the brand's initials on color. */
@Composable
internal fun WatchThumb(brand: String, name: String, bitmap: Bitmap?, size: Dp?, modifier: GlanceModifier = GlanceModifier, corner: Dp = 16.dp) {
    val sized = if (size != null) modifier.size(size) else modifier
    val tile = sized.cornerRadius(corner).background(if (bitmap != null) ColorProvider(Color.White) else GlanceTheme.colors.secondaryContainer)
    Box(
        // Without a photo, the initials stand in for it, so the tile says which watch it is.
        if (bitmap != null) tile else tile.semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Text(
                monogram(brand.ifBlank { name }),
                style = TextStyle(
                    color = GlanceTheme.colors.onSecondaryContainer,
                    fontSize = ((size ?: 56.dp).value * 0.34f).coerceIn(12f, 40f).sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }
}

/** A small rounded label: "Sale −15%", "At your target", "On your wrist". */
@Composable
internal fun Pill(text: String, container: ColorProvider, content: ColorProvider, modifier: GlanceModifier = GlanceModifier) {
    Box(modifier.background(container).cornerRadius(50.dp).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, style = TextStyle(color = content, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

@Composable
internal fun DealPill(deal: WidgetDeal) {
    when {
        deal.discountPercent != null -> Pill("−${deal.discountPercent}%", GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
        deal.atTarget -> Pill("Target", GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer)
    }
}

/** Text styles shared by the widgets. */
internal object WidgetText {
    @Composable fun label(size: TextUnit = 12.sp) = TextStyle(color = GlanceTheme.colors.primary, fontSize = size, fontWeight = FontWeight.Medium)
    @Composable fun title(size: TextUnit = 16.sp) = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Bold)
    @Composable fun body(size: TextUnit = 13.sp) = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = size)
    @Composable fun price(size: TextUnit = 15.sp) = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Medium)
    @Composable fun onCard(size: TextUnit = 13.sp, bold: Boolean = false) =
        TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
}

/** "GS" for Grand Seiko, "R" for Rolex. */
internal fun monogram(brand: String): String =
    brand.split(' ', '-', '.', '&').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "?" }

internal fun priceLine(deal: WidgetDeal): String = Money.format(deal.price, deal.currency) + (deal.seller?.let { " · $it" } ?: "")

/** Opens the app on a watch's page. */
internal fun openWatch(context: Context, itemId: Long): Action =
    startActivityAction(
        Intent(context, MainActivity::class.java)
            .setAction("com.watchwatcher.app.OPEN_WATCH_$itemId") // distinct actions keep each row's intent separate
            .putExtra(DeepLink.EXTRA, DeepLink.Item(itemId).encode())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )

/** Opens the app on a tab. */
internal fun openTab(context: Context, link: DeepLink): Action =
    startActivityAction(
        Intent(context, MainActivity::class.java)
            .setAction("com.watchwatcher.app.OPEN_${link.encode()}")
            .putExtra(DeepLink.EXTRA, link.encode())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )


/** Logs [itemId] as worn today. */
internal fun wearToday(itemId: Long): Action =
    actionRunCallback<WearTodayAction>(actionParametersOf(WearTodayAction.ItemKey to itemId))

/** How the "today" row asks to log a watch: a "Wear" chip, a round check, or nothing. */
internal enum class WearButton { CHIP, ICON, NONE }

/**
 * Today's watch on a tinted card: the watch on your wrist, or the one to wear next with a button
 * to log it. [thumb] sizes the photo.
 */
@Composable
internal fun TodayCard(
    state: WidgetState,
    thumb: Dp,
    button: WearButton,
    modifier: GlanceModifier = GlanceModifier,
    nameLines: Int = 2,
    showDetail: Boolean = true,
) {
    val content = state.content
    val watch = content.wearing ?: content.suggestion
    val onCard = GlanceTheme.colors.onPrimaryContainer
    Row(
        modifier.fillMaxWidth().cornerRadius(20.dp).background(GlanceTheme.colors.primaryContainer).padding(8.dp)
            .let { m -> watch?.let { m.clickable(openWatchOf(it)) } ?: m },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (watch == null) {
            WatchThumb("", "Watch-Watcher", null, thumb, corner = 14.dp)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Today", style = TextStyle(color = onCard, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Text("Add a watch to your collection to log what you wear.", style = TextStyle(color = onCard, fontSize = 13.sp), maxLines = 3)
            }
            return@Row
        }
        WatchThumb(watch.brand, watch.name, state.image(watch.imageUrl), thumb, corner = 14.dp)
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(
                if (content.wearing != null) "On your wrist today" else "Wear next",
                style = TextStyle(color = onCard, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(watch.name, style = TextStyle(color = onCard, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = nameLines)
            val detail = if (content.wearing != null) "Logged today" else content.suggestionReason
            if (showDetail && detail != null) Text(detail, style = TextStyle(color = onCard, fontSize = 12.sp), maxLines = 1)
        }
        val suggestion = content.suggestion
        if (content.wearing == null && suggestion != null && button != WearButton.NONE) {
            Spacer(GlanceModifier.width(6.dp))
            if (button == WearButton.CHIP) {
                WearChip(wearToday(suggestion.itemId))
            } else {
                CheckButton(wearToday(suggestion.itemId), "Wear today", 36.dp)
            }
        } else if (content.wearing != null && button != WearButton.NONE) {
            Spacer(GlanceModifier.width(6.dp))
            CheckButton(null, "Logged today", 32.dp)
        }
    }
}

/** A compact "✓ Wear" button: short enough to sit beside the watch's name. */
@Composable
internal fun WearChip(action: Action) {
    Row(
        GlanceModifier.height(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primary)
            .padding(start = 10.dp, end = 14.dp).clickable(action)
            .semantics { contentDescription = "Wear today" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            ImageProvider(R.drawable.ic_widget_check),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
            modifier = GlanceModifier.size(18.dp),
        )
        Spacer(GlanceModifier.width(4.dp))
        Text("Wear", style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** A round check: logs a wear when [action] is set, or shows that today's is logged. */
@Composable
internal fun CheckButton(action: Action?, description: String, size: Dp, modifier: GlanceModifier = GlanceModifier) {
    val base = modifier.size(size).cornerRadius(size / 2).background(GlanceTheme.colors.primary)
    Box(if (action != null) base.clickable(action) else base, contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(R.drawable.ic_widget_check),
            contentDescription = description,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
            modifier = GlanceModifier.size(size * 0.55f),
        )
    }
}

/** One Wanted watch and its best price; a tap opens the watch. */
@Composable
internal fun DealRow(state: WidgetState, deal: WidgetDeal, thumb: Dp, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    Row(
        modifier.fillMaxWidth().let { if (deal.itemId > 0) it.clickable(openWatch(context, deal.itemId)) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WatchThumb(deal.brand, deal.name, state.image(deal.imageUrl), thumb, corner = 12.dp)
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(deal.name, style = WidgetText.title(14.sp), maxLines = 1)
            Text(priceLine(deal), style = WidgetText.body(12.sp), maxLines = 1)
        }
        if (deal.isDeal) {
            Spacer(GlanceModifier.width(6.dp))
            DealPill(deal)
        }
    }
}

/** What the deals area says when there's nothing to list. */
internal fun noPricesText(content: WidgetContent): String = when {
    content.wanted == 0 -> "Add watches to Wanted to follow their prices."
    content.prices.isEmpty() -> "No prices found yet for your Wanted watches."
    else -> "No sales on your Wanted list right now."
}

/** A small heading inside a widget. */
@Composable
internal fun SectionLabel(text: String, modifier: GlanceModifier = GlanceModifier) {
    Text(text, style = WidgetText.label(), maxLines = 1, modifier = modifier)
}

@Composable
private fun openWatchOf(watch: WidgetWatch): Action = openWatch(LocalContext.current, watch.itemId)

/** "6 watches · $28,450 · worn 21 of 30 days". */
internal fun statsLine(content: WidgetContent): String = buildList {
    add(if (content.owned == 1) "1 watch" else "${content.owned} watches")
    content.collectionValue?.let { add(Money.format(it, content.currency)) }
    if (content.owned > 0) add("worn ${content.wornDays30} of 30 days")
}.joinToString(" · ")

/** Rows that fit in [available] height, at [rowHeight] each. */
internal fun rowsThatFit(available: Dp, rowHeight: Dp, max: Int): Int =
    (available.value / rowHeight.value).toInt().coerceIn(1, max)
