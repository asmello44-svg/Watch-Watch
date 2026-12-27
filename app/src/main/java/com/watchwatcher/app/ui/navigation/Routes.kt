package com.watchwatcher.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

@Serializable data object CollectionRoute
@Serializable data object WantedRoute
@Serializable data class DiscoverRoute(
    val query: String = "",
    val pickForTracking: Boolean = false,
    /** Picking a watch adds it to the Wanted list. */
    val pickForWanted: Boolean = false,
    val focus: Boolean = false,
)
@Serializable data object PricesRoute
@Serializable data object NewsRoute
@Serializable data object ProfileRoute
@Serializable data object SettingsRoute

/** Detail page for a catalog watch and/or a watch in the user's collection. */
@Serializable data class WatchRoute(val catalogId: String? = null, val itemId: Long = 0L, val tab: Int = 0)
@Serializable data class EditItemRoute(
    val itemId: Long = 0L,
    val catalogId: String? = null,
    val wishlist: Boolean = false,
    /** Name typed in search when the watch isn't in the database yet. */
    val prefill: String = "",
    /** Open the camera right away, to fill the form in from the watch's card or receipt. */
    val snap: Boolean = false,
)
@Serializable data class TrackerRoute(val trackerId: Long)
/** Two watches side by side; each side is "catalog:<id>", "item:<id>", or empty to choose one. */
@Serializable data class CompareRoute(val first: String = "", val second: String = "")
@Serializable data class ImportRoute(val url: String = "")
@Serializable data object FriendsRoute
@Serializable data class FriendRoute(val friendId: Long)

enum class TopLevel(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
    val shortcut: String,
) {
    Collection("Collection", CollectionRoute, Icons.Filled.Watch, Icons.Outlined.Watch, "Ctrl+1"),
    Wanted("Wanted", WantedRoute, Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder, "Ctrl+2"),
    Discover("Search", DiscoverRoute(), Icons.Filled.Search, Icons.Outlined.Search, "Ctrl+3"),
    Prices("Prices", PricesRoute, Icons.Filled.Sell, Icons.Outlined.Sell, "Ctrl+4"),
    News("News", NewsRoute, Icons.Filled.Newspaper, Icons.Outlined.Newspaper, "Ctrl+5"),
    Profile("Profile", ProfileRoute, Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, "Ctrl+6"),
}
