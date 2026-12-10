package com.watchwatcher.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.theme.schemeFor
import com.watchwatcher.app.ui.theme.wallpaperColorsAvailable

/** The colors one palette swatch shows: its main color, a container and the accent. */
private data class Swatch(val primary: Color, val container: Color, val accent: Color)

/** Palette and style pickers for Settings → Appearance. */
@Composable
fun ColumnScope.ColorPickers(
    palette: AppPalette,
    style: ColorStyle,
    dark: Boolean,
    onPalette: (AppPalette) -> Unit,
    onStyle: (ColorStyle) -> Unit,
) {
    Text("Colors", style = MaterialTheme.typography.labelLarge)
    val context = LocalContext.current
    val palettes = AppPalette.entries.filter { it != AppPalette.WALLPAPER || wallpaperColorsAvailable }
    val swatches = remember(style, dark) {
        palettes.associateWith { p ->
            if (p == AppPalette.WALLPAPER) {
                val s = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                Swatch(s.primary, s.primaryContainer, s.tertiary)
            } else {
                val s = schemeFor(p.seed, style, dark)
                Swatch(s.primary, s.primaryContainer, s.tertiary)
            }
        }
    }
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        palettes.forEach { p ->
            val swatch = swatches.getValue(p)
            val selected = p == palette
            Column(
                Modifier
                    .width(72.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onPalette(p) })
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .then(if (selected) Modifier.border(BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface), CircleShape) else Modifier)
                        .padding(if (selected) 5.dp else 0.dp)
                        .clip(CircleShape)
                        .background(swatch.container),
                    contentAlignment = Alignment.Center,
                ) {
                    // Top half: the palette's main color; bottom right: its accent.
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().weight(1f).background(swatch.primary))
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            Box(Modifier.weight(1f).fillMaxSize().background(swatch.container))
                            Box(Modifier.weight(1f).fillMaxSize().background(swatch.accent))
                        }
                    }
                    if (selected) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                Text(
                    p.label,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    if (palette != AppPalette.WALLPAPER) {
        Text("Style", style = MaterialTheme.typography.labelLarge)
        ConnectedChoice(
            options = ColorStyle.entries,
            selected = style,
            label = { it.label },
            icon = { when (it) { ColorStyle.CALM -> Icons.Outlined.Spa; ColorStyle.VIBRANT -> Icons.Outlined.Palette; ColorStyle.EXPRESSIVE -> Icons.Outlined.AutoAwesome } },
            onSelect = onStyle,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
