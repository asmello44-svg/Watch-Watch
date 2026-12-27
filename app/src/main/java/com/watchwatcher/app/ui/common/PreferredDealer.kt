package com.watchwatcher.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.price.ShopType
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.AppSettings

/** Offers from the user's preferred dealers first; the rest keep their order. */
fun List<PriceOfferEntity>.preferredFirst(brand: String, settings: AppSettings): List<PriceOfferEntity> =
    sortedByDescending { settings.isYourDealer(it.seller, it.url, brand) }

/** The user's two preferred dealers, for new and for pre-owned watches, each with its own way to change it. */
@Composable
fun DealerPreferences(settings: AppSettings, onDealer: (String) -> Unit, onPreOwned: (String) -> Unit) {
    // Which list is open: null, "new" or "pre-owned".
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    PreferredDealerCard(settings.dealer, preOwned = false, onChange = { picking = "new" })
    PreferredDealerCard(settings.preOwnedDealer, preOwned = true, onChange = { picking = "pre-owned" })
    when (picking) {
        "new" -> PreferredDealerSheet(settings.dealer, settings.trustedSellers, preOwned = false, onPick = { onDealer(it); picking = null }, onDismiss = { picking = null })
        "pre-owned" -> PreferredDealerSheet(settings.preOwnedDealer, settings.trustedSellers, preOwned = true, onPick = { onPreOwned(it); picking = null }, onDismiss = { picking = null })
    }
}

@Composable
fun YourDealerBadge(modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.Storefront, null, Modifier.size(14.dp))
            Text("Your dealer", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** The preferred dealer in effect, with a button to change it. */
@Composable
private fun PreferredDealerCard(dealer: String, preOwned: Boolean, onChange: () -> Unit) {
    val context = LocalContext.current
    val shop = Shops.all.firstOrNull { it.name == dealer }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (shop != null) Icons.Outlined.Verified else Icons.Outlined.Storefront, null)
                Column(Modifier.weight(1f)) {
                    Text(if (preOwned) "Your pre-owned dealer" else "Your dealer", style = MaterialTheme.typography.labelLarge)
                    Text(Shops.preferredLabel(dealer), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        when {
                            shop != null -> Shops.describe(shop)
                            dealer == Shops.BRAND_STORE_CHOICE -> "Each brand's own boutique or online store"
                            preOwned -> "Pre-owned specialists are listed first"
                            else -> "Shops are listed with authorized dealers first"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(
                if (preOwned) "Listed first wherever you can buy a watch pre-owned."
                else "Listed first and marked wherever you can buy a watch. The best deal is still the lowest price.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onChange, shapes = ButtonDefaults.shapes()) { Text("Change") }
                shop?.let { TextButton(onClick = { context.openUrl(it.homepage) }) { Text("Visit ${it.domains.first()}") } }
            }
        }
    }
}

/** Picks the preferred dealer from the shops on the user's list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreferredDealerSheet(current: String, trusted: Set<String>, preOwned: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    if (!LocalTabInView.current) return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dealers = if (preOwned) Shops.preOwnedChoices(trusted) else Shops.dealerChoices(trusted)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text(if (preOwned) "Preferred pre-owned dealer" else "Preferred dealer", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        "Only shops on your list appear here. Add or remove shops in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { DealerOption("No preference", if (preOwned) "Pre-owned specialists first" else "Authorized dealers for each brand first", current == "") { onPick("") } }
            if (!preOwned) item {
                DealerOption(Shops.preferredLabel(Shops.BRAND_STORE_CHOICE), "Buy from the brand's boutique or online store", current == Shops.BRAND_STORE_CHOICE) {
                    onPick(Shops.BRAND_STORE_CHOICE)
                }
            }
            ShopType.entries.filter { it != ShopType.BOUTIQUE }.sortedByDescending { preOwned && it == ShopType.PRE_OWNED }.forEach { type ->
                val shops = dealers.filter { it.type == type }
                if (shops.isNotEmpty()) {
                    item(key = type.name) {
                        Text(
                            type.label + "s",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(shops, key = { it.name }) { shop ->
                        DealerOption(shop.name, Shops.describe(shop), current == shop.name) { onPick(shop.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DealerOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
