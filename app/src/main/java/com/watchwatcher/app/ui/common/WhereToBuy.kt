package com.watchwatcher.app.ui.common

import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.settings.AppSettings

/**
 * Links to search for a watch at reputable shops only: the brand's boutique, the user's preferred
 * dealer and the authorized and pre-owned dealers they keep on their list.
 */
@Composable
fun WhereToBuy(brand: String, model: String, reference: String, modifier: Modifier = Modifier, limit: Int = 6) {
    val settings by appContainer().settings.settings.collectAsStateWithLifecycle(AppSettings())
    val context = LocalContext.current
    var preOwned by rememberSaveable { mutableStateOf(false) }
    val links = remember(brand, model, reference, preOwned, settings.trustedSellers, settings.dealer, settings.preOwnedDealer) {
        if (preOwned) PriceRepository.preOwnedLinks(brand, model, reference, settings.trustedSellers, settings.preOwnedDealer)
        else PriceRepository.shopLinks(brand, model, reference, settings.trustedSellers, settings.dealer)
    }.take(limit)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Where to buy", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            if (preOwned) "Pre-owned from businesses that check every watch before you get it. Never eBay, Chrono24 or the like."
            else "Reputable shops only: brand boutiques and authorized dealers.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConnectedChoice(listOf(false, true), preOwned, { if (it) "Pre-owned" else "New" }, { preOwned = it }, Modifier.fillMaxWidth())
        links.forEach { link ->
            Surface(
                onClick = { context.openUrl(link.url) },
                shape = MaterialTheme.shapes.large,
                color = if (link.preferred) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (link.preferred) Icons.Outlined.Verified else Icons.Outlined.Storefront, null)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (link.preferred) "${link.name} · Your ${if (preOwned) "pre-owned dealer" else "dealer"}" else link.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        link.subtitle?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open", Modifier.size(18.dp))
                }
            }
        }
    }
}
