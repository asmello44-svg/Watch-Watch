package com.watchwatch.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

@Serializable data object CollectionRoute
@Serializable data class DiscoverRoute(val query: String = "", val pickForTracking: Boolean = false, val focus: Boolean = false)
@Serializable data object PricesRoute
@Serializable data object NewsRoute
@Serializable data object SettingsRoute

/** Detail page for a catalog watch and/or a watch in the user's collection. */
@Serializable data class WatchRoute(val catalogId: String? = null, val itemId: Long = 0L, val tab: Int = 0)
@Serializable data class EditItemRoute(
    val itemId: Long = 0L,
    val catalogId: String? = null,
    val wishlist: Boolean = false,
    /** Name typed in search when the watch isn't in the database yet. */
    val prefill: String = "",
)
@Serializable data class TrackerRoute(val trackerId: Long)
@Serializable data class ImportRoute(val url: String = "")

enum class TopLevel(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
    val shortcut: String,
) {
    Collection("Collection", CollectionRoute, Icons.Filled.Watch, Icons.Outlined.Watch, "Ctrl+1"),
    Discover("Discover", DiscoverRoute(), Icons.Filled.TravelExplore, Icons.Outlined.TravelExplore, "Ctrl+2"),
    Prices("Prices", PricesRoute, Icons.Filled.Sell, Icons.Outlined.Sell, "Ctrl+3"),
    News("News", NewsRoute, Icons.Filled.Newspaper, Icons.Outlined.Newspaper, "Ctrl+4"),
}
