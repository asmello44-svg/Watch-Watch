package com.watchwatcher.app.data.settings

import kotlinx.serialization.Serializable

/** The settings saved with a Google backup. Every field has a default, so older backups still load. */
@Serializable
data class BackupSettings(
    val themeMode: String = ThemeMode.SYSTEM.name,
    /** Kept so backups made before color palettes still load; no longer used. */
    val dynamicColor: Boolean = true,
    val palette: String = AppPalette.HOROLOGY.name,
    val colorStyle: String = ColorStyle.EXPRESSIVE.name,
    val currency: String = "USD",
    val priceCheckIntervalHours: Int = 6,
    val newsCheckIntervalHours: Int = 3,
    val notifyPriceDrops: Boolean = true,
    val notifySales: Boolean = true,
    val notifyNews: Boolean = true,
    val notifyLaunchesOnlyForMyBrands: Boolean = false,
    val notifyServiceReminders: Boolean = true,
    val saleThresholdPercent: Int = 5,
    val trustedSellers: Set<String> = emptySet(),
    val knownShops: Set<String> = emptySet(),
    val shopSites: Set<String> = emptySet(),
    /** Null in backups made before the preferred dealer setting; restoring one keeps this device's choice. */
    val preferredDealer: String? = null,
    val preferredPreOwned: String? = null,
    val disabledFeedIds: Set<String> = emptySet(),
    val customFeeds: Set<String> = emptySet(),
    val newsKeywords: Set<String> = emptySet(),
    val catalogUrl: String = "",
    /** Null in backups made before the new-release check; restoring one keeps this device's choice. */
    val autoAddReleases: Boolean? = null,
    /** Who the user's shared lists come from. Null in older backups, and until the user shares a list. */
    val shareName: String? = null,
    val shareId: String? = null,
    /** Null in backups made before pre-owned alerts; restoring one keeps this device's choice. */
    val notifyPreOwned: Boolean? = null,
)
