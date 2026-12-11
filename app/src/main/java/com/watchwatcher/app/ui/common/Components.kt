package com.watchwatcher.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.watchwatcher.app.Features
import coil3.request.crossfade
import coil3.request.ImageRequest
import coil3.compose.LocalPlatformContext
import com.watchwatcher.app.data.net.PictureUrls
import com.watchwatcher.app.ui.theme.WatchTheme

private val artShapes = listOf(
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Cookie12Sided,
    MaterialShapes.Sunny,
    MaterialShapes.Cookie7Sided,
    MaterialShapes.SoftBurst,
    MaterialShapes.Flower,
    MaterialShapes.Clover8Leaf,
    MaterialShapes.Cookie6Sided,
)

/** Expressive shape used to frame a brand when no photo is available. */
@Composable
fun brandShape(brand: String): Shape =
    artShapes[(brand.lowercase().hashCode() and Int.MAX_VALUE) % artShapes.size].toShape()

/**
 * Watch picture: a photo when we have one, otherwise an expressive "bezel" shape carrying
 * the brand's initials.
 *
 * Product photos from brand and dealer sites are shot on white, so they are shown whole on a
 * white plate (no cropped crowns or straps); the owner's own photos fill the frame.
 */
@Composable
fun WatchArt(
    brand: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    contentScale: ContentScale = ContentScale.Crop,
    pictureSizePx: Int = PictureUrls.THUMBNAIL_PX,
) {
    // Photos from other websites are left out of the Play version: the brand mark stands in.
    val shown = Features.shownPhoto(imageUrl)
    val productPhoto = isProductPhoto(shown)
    // A picture that can't be loaded shows the brand mark instead.
    var failed by remember(shown) { mutableStateOf(false) }
    val showPicture = !shown.isNullOrBlank() && !failed
    // Product shots sit on white from the start, so they fade in without a colored flash.
    val plate = if (showPicture && productPhoto) Modifier.background(Color.White) else Modifier.background(brandGradient(brand))
    Box(modifier.clip(shape).then(plate), contentAlignment = Alignment.Center) {
        if (!showPicture || !productPhoto) BrandMark(brand, Modifier.fillMaxSize(0.72f))
        if (showPicture) {
            val sized = if (productPhoto) PictureUrls.sized(shown, pictureSizePx) else shown
            val photoModifier = if (productPhoto) Modifier.fillMaxSize().padding(productPhotoInset(shape)) else Modifier.fillMaxSize()
            val fit = if (productPhoto) ContentScale.Fit else contentScale
            // A large photo (a watch page's) is a different download from the list's copy. Until it
            // arrives, the list's copy, usually already on the phone, stands in, so the page doesn't
            // slide in with an empty plate.
            val standIn = if (productPhoto && pictureSizePx > PictureUrls.THUMBNAIL_PX) PictureUrls.sized(shown, PictureUrls.THUMBNAIL_PX)?.takeIf { it != sized } else null
            var arrived by remember(sized) { mutableStateOf(false) }
            var sharp by remember(sized) { mutableStateOf(false) }
            // It goes once the large photo has finished fading in over it.
            if (standIn != null && arrived && !sharp) LaunchedEffect(sized) { delay(STAND_IN_FADE_MS); sharp = true }
            if (standIn != null && !sharp) {
                val context = LocalPlatformContext.current
                AsyncImage(
                    model = remember(standIn) { ImageRequest.Builder(context).data(standIn).crossfade(false).build() },
                    contentDescription = null,
                    contentScale = fit,
                    modifier = photoModifier,
                )
            }
            // AsyncImage rather than SubcomposeAsyncImage: subcomposition is too slow for scrolling lists.
            AsyncImage(
                model = sized,
                contentDescription = brand,
                contentScale = fit,
                modifier = photoModifier,
                onSuccess = { arrived = true },
                onError = { failed = true },
            )
        }
    }
}

/** Longer than the photo's fade-in (Coil's 200 ms crossfade). */
private const val STAND_IN_FADE_MS = 400L

/** A photo from the web (brand or dealer product shot) rather than one the owner took. */
fun isProductPhoto(url: String?): Boolean =
    url != null && (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true))

private fun productPhotoInset(shape: Shape): Dp = if (shape == CircleShape) 4.dp else 6.dp

/** Three-color pairs a brand is assigned to, so each brand keeps its own colors. */
@Composable
private fun brandColors(brand: String): Triple<Color, Color, Color> {
    val c = MaterialTheme.colorScheme
    val sets = listOf(
        Triple(c.primaryContainer, c.tertiaryContainer, c.onPrimaryContainer),
        Triple(c.tertiaryContainer, c.secondaryContainer, c.onTertiaryContainer),
        Triple(c.secondaryContainer, c.primaryContainer, c.onSecondaryContainer),
        Triple(c.primaryFixedDim, c.tertiaryFixed, c.onPrimaryFixed),
        Triple(c.tertiaryFixedDim, c.primaryFixed, c.onTertiaryFixed),
    )
    return sets[(brand.lowercase().hashCode() and Int.MAX_VALUE) % sets.size]
}

@Composable
fun brandGradient(brand: String): Brush {
    val (a, b, _) = brandColors(brand)
    return Brush.linearGradient(listOf(a.copy(alpha = 0.55f), b.copy(alpha = 0.35f)))
}

@Composable
fun BrandMark(brand: String, modifier: Modifier = Modifier) {
    val (from, to, content) = brandColors(brand)
    val initials = brand.split(' ', '-', '.').filter { it.isNotBlank() && it.first().isLetterOrDigit() }.take(2).joinToString("") { it.first().uppercase() }
    Box(modifier.clip(brandShape(brand)).background(Brush.linearGradient(listOf(from, to))), contentAlignment = Alignment.Center) {
        Text(initials, color = content, style = MaterialTheme.typography.headlineMediumEmphasized, fontWeight = FontWeight.Black)
    }
}

/** Color wash behind the large headers on the main tabs: the palette's container colors fading into the page. */
@Composable
fun headerBrush(): Brush {
    val c = MaterialTheme.colorScheme
    // A clean fade from the palette's container color into the page (mixing in the tertiary color
    // gave a muddy band halfway down).
    return Brush.verticalGradient(listOf(c.primaryContainer, lerp(c.primaryContainer, c.surface, 0.55f), c.surface))
}

/** The same wash for screens without a large header: color at the top of the page, fading out a third of the way down. */
@Composable
fun pageWashBrush(): Brush {
    val c = MaterialTheme.colorScheme
    return Brush.verticalGradient(
        0f to c.primaryContainer,
        0.16f to lerp(c.primaryContainer, c.surface, 0.5f),
        0.38f to c.surface,
    )
}

/** Top-bar colors that let [headerBrush] show through, turning solid once content scrolls under the bar. */
@Composable
fun colorfulTopBarColors(): TopAppBarColors {
    val c = MaterialTheme.colorScheme
    return TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = c.primaryContainer,
        titleContentColor = c.onPrimaryContainer,
        actionIconContentColor = c.onPrimaryContainer,
        navigationIconContentColor = c.onPrimaryContainer,
        subtitleContentColor = c.onPrimaryContainer.copy(alpha = 0.8f),
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        action?.invoke(this)
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = MaterialTheme.shapes.large,
) {
    Surface(modifier, shape = shape, color = container) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            supporting?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = supportingColor) }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(112.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction, shapes = androidx.compose.material3.ButtonDefaults.shapes()) { Text(actionLabel) }
        }
    }
}

@Composable
fun LoadingBlock(modifier: Modifier = Modifier, label: String? = null) {
    // Most screens load in a few frames. Showing the spinner straight away made it flash for an
    // instant while a tab slid in, so it only fades in when loading takes noticeably long.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_GRACE_MS)
        shown = true
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "loading")
    Column(
        modifier.fillMaxWidth().padding(32.dp).graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ContainedLoadingIndicator()
        label?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** How long a screen may take to load before a spinner appears. */
const val LOADING_GRACE_MS = 350L

@Composable
fun MessageCard(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container), shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ReputableBadge(note: String?, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = WatchTheme.extended.gainContainer) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.Verified, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurface)
            Text(note ?: "Reputable", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun DealBadge(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialShapes.Pill.toShape(), color = WatchTheme.extended.deal, contentColor = WatchTheme.extended.onDeal) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMediumEmphasized, fontSize = 12.sp)
    }
}

/** Expressive connected button group acting as a single-choice segmented control. */
@Composable
fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                // Compact padding, and only the selected segment shows its icon, so labels fit on phones.
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                if (option == selected) icon?.let { Icon(it(option), null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)) }
                Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SpecRow(label: String, value: String?, modifier: Modifier = Modifier) {
    if (value.isNullOrBlank()) return
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodyLargeEmphasized, modifier = Modifier.weight(0.58f))
    }
}

@Composable
fun ContentCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = container) {
        Column(Modifier.padding(padding), content = content)
    }
}

/** Constrains page content to a readable width on laptops and large tablets. */
fun Modifier.readableWidth(max: Dp = 1100.dp): Modifier = this.widthIn(max = max)
