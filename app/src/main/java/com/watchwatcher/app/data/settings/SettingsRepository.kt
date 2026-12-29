package com.watchwatcher.app.data.settings

import kotlinx.coroutines.flow.distinctUntilChanged
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.watchwatcher.app.BuildConfig
import com.watchwatcher.app.data.news.NewsFeeds
import com.watchwatcher.app.data.price.Shops
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The app's color palettes, each grown from one seed color. [WALLPAPER] follows the phone's wallpaper (Android 12+). */
enum class AppPalette(val label: String, val seed: Long) {
    HOROLOGY("Horology teal", 0xFF0F6B5C),
    OCEAN("Ocean blue", 0xFF1559C7),
    RACING_GREEN("Racing green", 0xFF1E6B2E),
    BURGUNDY("Burgundy", 0xFF8C1D40),
    CHAMPAGNE("Champagne gold", 0xFFB8892E),
    SUNBURST("Sunburst orange", 0xFFE5600B),
    SALMON("Salmon dial", 0xFFE47A62),
    AMETHYST("Amethyst", 0xFF6B3FC0),
    ICE_BLUE("Ice blue", 0xFF4FA8D8),
    MINT("Mint", 0xFF2FB58A),
    STEEL("Steel", 0xFF5A6B78),
    WALLPAPER("Your wallpaper", 0xFF0F6B5C),
}

/** How strongly the palette colors the app. */
enum class ColorStyle(val label: String) { CALM("Calm"), VIBRANT("Vibrant"), EXPRESSIVE("Expressive") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val palette: AppPalette = AppPalette.HOROLOGY,
    val colorStyle: ColorStyle = ColorStyle.EXPRESSIVE,
    val currency: String = "USD",
    val priceCheckIntervalHours: Int = 6,
    val newsCheckIntervalHours: Int = 3,
    val notifyPriceDrops: Boolean = true,
    val notifySales: Boolean = true,
    val notifyNews: Boolean = true,
    val notifyLaunchesOnlyForMyBrands: Boolean = false,
    val notifyServiceReminders: Boolean = true,
    /** Tell the user when a watch they want is in stock at Analog:Shift. */
    val notifyPreOwned: Boolean = true,
    val saleThresholdPercent: Int = 5,
    /** Reputable shops (directory names plus names the user adds). */
    val trustedSellers: Set<String> = Shops.DEFAULT_NAMES,
    /** Shop websites the user added (domains), searched directly when they run on Shopify. */
    val shopSites: Set<String> = emptySet(),
    /** Dealer listed first wherever a watch can be bought: a shop name, [Shops.BRAND_STORE_CHOICE], or blank for none. */
    val preferredDealer: String = Shops.DEFAULT_PREFERRED,
    val preferredPreOwned: String = Shops.DEFAULT_PRE_OWNED,
    val disabledFeedIds: Set<String> = emptySet(),
    val customFeeds: Set<String> = emptySet(),
    val newsKeywords: Set<String> = emptySet(),
    val serpApiKey: String = "",
    val youtubeApiKey: String = "",
    val catalogUrl: String = BuildConfig.DEFAULT_CATALOG_URL,
    val lastCatalogSync: Long = 0,
    /** Add watches the brands release in their own stores to the database, and say so. */
    val autoAddReleases: Boolean = true,
    val lastReleaseCheck: Long = 0,
    val catalogVersion: Int = 0,
    val fcmToken: String = "",
    val onboardingDone: Boolean = false,
    val shopsHintDismissed: Boolean = false,
    /** The Google account backups go to, or blank when signed out. */
    val googleEmail: String = "",
    val googleName: String = "",
    /** The name friends see on a list shared from here. Blank until the user shares one. */
    val shareName: String = "",
    val lastBackupAt: Long = 0,
    /** Hash of what was last uploaded, so unchanged data isn't sent again. */
    val backupHash: String = "",
    /** Drive's modified time for the backup this device last wrote or restored. */
    val backupRemoteModified: String = "",
    val backupError: String = "",
    /** Another device changed the backup since this one last saw it; the user decides which copy wins. */
    val backupConflict: Boolean = false,
) {
    val hasSerpApi: Boolean get() = serpApiKey.isNotBlank()
    val hasYoutube: Boolean get() = youtubeApiKey.isNotBlank()
    /** The preferred dealer in effect; blank when none, or when it's switched off in the user's shops. */
    val dealer: String by lazy { Shops.effectivePreferred(preferredDealer, trustedSellers) }

    /** Where the user looks first for pre-owned watches; empty when they have no preference. */
    val preOwnedDealer: String by lazy { Shops.effectivePreOwned(preferredPreOwned, trustedSellers) }

    /** Whether a price comes from one of the user's two preferred dealers. */
    fun isYourDealer(seller: String?, url: String?, brand: String): Boolean =
        Shops.isPreferredOffer(seller, url, brand, dealer) || Shops.isPreferredOffer(seller, url, brand, preOwnedDealer)
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private const val MAX_RECENT_RELEASES = 30

class SettingsRepository(private val context: Context) {

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val palette = stringPreferencesKey("palette")
        val colorStyle = stringPreferencesKey("color_style")
        val currency = stringPreferencesKey("currency")
        val priceInterval = intPreferencesKey("price_interval_h")
        val newsInterval = intPreferencesKey("news_interval_h")
        val notifyPriceDrops = booleanPreferencesKey("notify_price_drops")
        val notifySales = booleanPreferencesKey("notify_sales")
        val notifyNews = booleanPreferencesKey("notify_news")
        val notifyMyBrandsOnly = booleanPreferencesKey("notify_my_brands_only")
        val notifyService = booleanPreferencesKey("notify_service")
        val notifyPreOwned = booleanPreferencesKey("notify_pre_owned")
        val saleThreshold = intPreferencesKey("sale_threshold")
        val trustedSellers = stringSetPreferencesKey("trusted_sellers")
        val shopSites = stringSetPreferencesKey("shop_sites")
        val preferredDealer = stringPreferencesKey("preferred_dealer")
        val preferredPreOwned = stringPreferencesKey("preferred_pre_owned")
        val knownShops = stringSetPreferencesKey("known_shops")
        val disabledFeeds = stringSetPreferencesKey("disabled_feeds")
        val customFeeds = stringSetPreferencesKey("custom_feeds")
        val newsKeywords = stringSetPreferencesKey("news_keywords")
        val serpApiKey = stringPreferencesKey("serpapi_key")
        val youtubeApiKey = stringPreferencesKey("youtube_key")
        val catalogUrl = stringPreferencesKey("catalog_url")
        val lastCatalogSync = longPreferencesKey("last_catalog_sync")
        val autoAddReleases = booleanPreferencesKey("auto_add_releases")
        val lastReleaseCheck = longPreferencesKey("last_release_check")
        /** Per brand store: "brand<TAB>time of the newest product seen". */
        val releaseMarks = stringSetPreferencesKey("release_marks")
        /** Catalog ids of watches added by the release check, newest first, one per line. */
        val recentReleases = stringPreferencesKey("recent_releases")
        /** "itemId:warrantyUntil" for warranties already announced as ending soon. */
        val warrantyNotified = stringSetPreferencesKey("warranty_notified")
        /** Ids of Analog:Shift listings already announced (or added to Wanted from the shop itself). */
        val preOwnedNotified = stringSetPreferencesKey("pre_owned_notified")
        val catalogVersion = intPreferencesKey("catalog_version")
        val fcmToken = stringPreferencesKey("fcm_token")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val shopsHintDismissed = booleanPreferencesKey("shops_hint_dismissed")
        val googleEmail = stringPreferencesKey("google_email")
        val googleName = stringPreferencesKey("google_name")
        val shareName = stringPreferencesKey("share_name")
        val shareId = stringPreferencesKey("share_id")
        val lastBackupAt = longPreferencesKey("last_backup_at")
        val backupHash = stringPreferencesKey("backup_hash")
        val backupRemoteModified = stringPreferencesKey("backup_remote_modified")
        val backupError = stringPreferencesKey("backup_error")
        val backupConflict = booleanPreferencesKey("backup_conflict")
    }

    /** Emits when a setting changes, not every time something else is written to the same file. */
    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            palette = p[Keys.palette]?.let { runCatching { AppPalette.valueOf(it) }.getOrNull() } ?: d.palette,
            colorStyle = p[Keys.colorStyle]?.let { runCatching { ColorStyle.valueOf(it) }.getOrNull() } ?: d.colorStyle,
            currency = p[Keys.currency] ?: d.currency,
            priceCheckIntervalHours = p[Keys.priceInterval] ?: d.priceCheckIntervalHours,
            newsCheckIntervalHours = p[Keys.newsInterval] ?: d.newsCheckIntervalHours,
            notifyPriceDrops = p[Keys.notifyPriceDrops] ?: d.notifyPriceDrops,
            notifySales = p[Keys.notifySales] ?: d.notifySales,
            notifyNews = p[Keys.notifyNews] ?: d.notifyNews,
            notifyLaunchesOnlyForMyBrands = p[Keys.notifyMyBrandsOnly] ?: d.notifyLaunchesOnlyForMyBrands,
            notifyServiceReminders = p[Keys.notifyService] ?: d.notifyServiceReminders,
            notifyPreOwned = p[Keys.notifyPreOwned] ?: d.notifyPreOwned,
            saleThresholdPercent = p[Keys.saleThreshold] ?: d.saleThresholdPercent,
            trustedSellers = p[Keys.trustedSellers]?.let { Shops.withNewShops(it, p[Keys.knownShops]) } ?: d.trustedSellers,
            shopSites = p[Keys.shopSites] ?: d.shopSites,
            preferredDealer = p[Keys.preferredDealer] ?: d.preferredDealer,
            preferredPreOwned = p[Keys.preferredPreOwned] ?: d.preferredPreOwned,
            disabledFeedIds = p[Keys.disabledFeeds] ?: d.disabledFeedIds,
            customFeeds = p[Keys.customFeeds] ?: d.customFeeds,
            newsKeywords = p[Keys.newsKeywords] ?: d.newsKeywords,
            serpApiKey = p[Keys.serpApiKey] ?: d.serpApiKey,
            youtubeApiKey = p[Keys.youtubeApiKey] ?: d.youtubeApiKey,
            catalogUrl = p[Keys.catalogUrl] ?: d.catalogUrl,
            lastCatalogSync = p[Keys.lastCatalogSync] ?: d.lastCatalogSync,
            autoAddReleases = p[Keys.autoAddReleases] ?: d.autoAddReleases,
            lastReleaseCheck = p[Keys.lastReleaseCheck] ?: d.lastReleaseCheck,
            catalogVersion = p[Keys.catalogVersion] ?: d.catalogVersion,
            fcmToken = p[Keys.fcmToken] ?: d.fcmToken,
            onboardingDone = p[Keys.onboardingDone] ?: d.onboardingDone,
            shopsHintDismissed = p[Keys.shopsHintDismissed] ?: d.shopsHintDismissed,
            googleEmail = p[Keys.googleEmail] ?: d.googleEmail,
            googleName = p[Keys.googleName] ?: d.googleName,
            shareName = p[Keys.shareName] ?: d.shareName,
            lastBackupAt = p[Keys.lastBackupAt] ?: d.lastBackupAt,
            backupHash = p[Keys.backupHash] ?: d.backupHash,
            backupRemoteModified = p[Keys.backupRemoteModified] ?: d.backupRemoteModified,
            backupError = p[Keys.backupError] ?: d.backupError,
            backupConflict = p[Keys.backupConflict] ?: d.backupConflict,
        )
    }.distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    /** Watches added by the new-release check, newest first. */
    val recentReleases: Flow<List<String>> = context.dataStore.data.map { p ->
        p[Keys.recentReleases].orEmpty().lines().filter { it.isNotBlank() }
    }.distinctUntilChanged()

    suspend fun releaseMarks(): Map<String, Long> = context.dataStore.data.first()[Keys.releaseMarks].orEmpty()
        .mapNotNull { e -> e.split('\t').takeIf { it.size == 2 }?.let { (b, t) -> t.toLongOrNull()?.let { b to it } } }
        .toMap()

    /** Remembers how far one store's list has been read. */
    suspend fun setReleaseMark(brand: String, mark: Long) = edit { p ->
        p[Keys.releaseMarks] = p[Keys.releaseMarks].orEmpty().filterNot { it.startsWith("$brand\t") }.toSet() + "$brand\t$mark"
    }

    suspend fun setReleasesChecked(at: Long) = edit { it[Keys.lastReleaseCheck] = at }

    suspend fun addRecentReleases(ids: List<String>) = edit {
        val current = it[Keys.recentReleases].orEmpty().lines().filter { l -> l.isNotBlank() }
        it[Keys.recentReleases] = (ids.reversed() + current).distinct().take(MAX_RECENT_RELEASES).joinToString("\n")
    }

    suspend fun setShareName(name: String) = edit { it[Keys.shareName] = name.trim() }

    /** A made-up id for this user's shared lists, so a friend's app replaces the old list with the new one. */
    suspend fun shareId(): String {
        context.dataStore.data.first()[Keys.shareId]?.let { return it }
        edit { if (it[Keys.shareId] == null) it[Keys.shareId] = java.util.UUID.randomUUID().toString().replace("-", "").take(12) }
        return context.dataStore.data.first()[Keys.shareId].orEmpty()
    }

    suspend fun setAutoAddReleases(v: Boolean) = edit { it[Keys.autoAddReleases] = v }

    /**
     * Of [keys] ("itemId:warrantyUntil"), the ones not announced yet.
     * A changed warranty date makes a new key, so the new date gets its own reminder.
     */
    suspend fun newWarrantyNotices(keys: Set<String>): Set<String> = keys - context.dataStore.data.first()[Keys.warrantyNotified].orEmpty()

    /**
     * Records [announced] as shown. Only keys in [current] (warranties still ending soon) are kept,
     * so the set doesn't grow forever. Call it only once the reminder was really shown, so a reminder
     * that couldn't be posted (notifications off) is tried again next time.
     */
    suspend fun recordWarrantyNotices(current: Set<String>, announced: Set<String>) = edit {
        it[Keys.warrantyNotified] = it[Keys.warrantyNotified].orEmpty().intersect(current) + announced
    }

    /** Of these Analog:Shift listings, the ones not announced yet. */
    suspend fun newPreOwnedNotices(listings: Set<Long>): Set<Long> {
        val known = context.dataStore.data.first()[Keys.preOwnedNotified].orEmpty()
        return listings.filterTo(HashSet()) { it.toString() !in known }
    }

    /**
     * Records [announced] as shown, and forgets listings that have left the shop. As with warranties,
     * call it only for a notification that was really shown.
     */
    suspend fun recordPreOwnedNotices(inStock: Set<Long>, announced: Set<Long>) = edit { p ->
        val known = p[Keys.preOwnedNotified].orEmpty().filterTo(HashSet()) { it.toLongOrNull() in inStock }
        p[Keys.preOwnedNotified] = known + announced.map { it.toString() }
    }

    /** The user already knows this listing: they picked it in the shop themselves. */
    suspend fun markPreOwnedKnown(listing: Long) = edit { it[Keys.preOwnedNotified] = it[Keys.preOwnedNotified].orEmpty() + listing.toString() }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.themeMode] = mode.name }
    suspend fun setPalette(palette: AppPalette) = edit { it[Keys.palette] = palette.name }
    suspend fun setColorStyle(style: ColorStyle) = edit { it[Keys.colorStyle] = style.name }
    suspend fun setCurrency(currency: String) = edit { it[Keys.currency] = currency }
    suspend fun setPriceInterval(hours: Int) = edit { it[Keys.priceInterval] = hours }
    suspend fun setNewsInterval(hours: Int) = edit { it[Keys.newsInterval] = hours }
    suspend fun setNotifyPriceDrops(v: Boolean) = edit { it[Keys.notifyPriceDrops] = v }
    suspend fun setNotifySales(v: Boolean) = edit { it[Keys.notifySales] = v }
    suspend fun setNotifyNews(v: Boolean) = edit { it[Keys.notifyNews] = v }
    suspend fun setNotifyMyBrandsOnly(v: Boolean) = edit { it[Keys.notifyMyBrandsOnly] = v }
    suspend fun setNotifyService(v: Boolean) = edit { it[Keys.notifyService] = v }
    suspend fun setNotifyPreOwned(v: Boolean) = edit { it[Keys.notifyPreOwned] = v }
    suspend fun setSaleThreshold(percent: Int) = edit { it[Keys.saleThreshold] = percent }
    suspend fun setTrustedSellers(sellers: Set<String>) = edit {
        it[Keys.trustedSellers] = sellers
        it[Keys.knownShops] = Shops.DEFAULT_NAMES
    }
    suspend fun setShopSites(domains: Set<String>) = edit { it[Keys.shopSites] = domains }
    suspend fun setPreferredDealer(dealer: String) = edit { it[Keys.preferredDealer] = dealer }
    suspend fun setPreferredPreOwned(dealer: String) = edit { it[Keys.preferredPreOwned] = dealer }

    /** Back to the built-in shop directory: every directory shop on, and shops the user added removed. */
    suspend fun resetShops() = edit {
        it[Keys.trustedSellers] = Shops.DEFAULT_NAMES
        it[Keys.knownShops] = Shops.DEFAULT_NAMES
        it[Keys.shopSites] = emptySet()
    }
    suspend fun dismissShopsHint() = edit { it[Keys.shopsHintDismissed] = true }
    suspend fun setNewsKeywords(keywords: Set<String>) = edit { it[Keys.newsKeywords] = keywords }
    suspend fun setSerpApiKey(key: String) = edit { it[Keys.serpApiKey] = key.trim() }
    suspend fun setYoutubeApiKey(key: String) = edit { it[Keys.youtubeApiKey] = key.trim() }
    suspend fun setCatalogUrl(url: String) = edit { it[Keys.catalogUrl] = url.trim() }
    suspend fun setCatalogSynced(at: Long, version: Int) = edit {
        it[Keys.lastCatalogSync] = at
        it[Keys.catalogVersion] = version
    }
    suspend fun setFcmToken(token: String) = edit { it[Keys.fcmToken] = token }
    suspend fun setOnboardingDone() = edit { it[Keys.onboardingDone] = true }

    suspend fun setFeedEnabled(feedId: String, enabled: Boolean) = edit {
        val current = it[Keys.disabledFeeds] ?: emptySet()
        it[Keys.disabledFeeds] = if (enabled) current - feedId else current + feedId
    }

    suspend fun addCustomFeed(url: String) = edit {
        it[Keys.customFeeds] = (it[Keys.customFeeds] ?: emptySet()) + url.trim()
    }

    suspend fun removeCustomFeed(url: String) = edit {
        it[Keys.customFeeds] = (it[Keys.customFeeds] ?: emptySet()) - url
        it[Keys.disabledFeeds] = (it[Keys.disabledFeeds] ?: emptySet()) - NewsFeeds.customFeedId(url)
    }

    /** The preferences worth keeping in a Google backup. API keys and per-device state are left out. */
    suspend fun backupSettings(): BackupSettings {
        val s = current()
        return BackupSettings(
            themeMode = s.themeMode.name,
            palette = s.palette.name,
            colorStyle = s.colorStyle.name,
            currency = s.currency,
            priceCheckIntervalHours = s.priceCheckIntervalHours,
            newsCheckIntervalHours = s.newsCheckIntervalHours,
            notifyPriceDrops = s.notifyPriceDrops,
            notifySales = s.notifySales,
            notifyNews = s.notifyNews,
            notifyLaunchesOnlyForMyBrands = s.notifyLaunchesOnlyForMyBrands,
            notifyServiceReminders = s.notifyServiceReminders,
            notifyPreOwned = s.notifyPreOwned,
            saleThresholdPercent = s.saleThresholdPercent,
            trustedSellers = s.trustedSellers,
            knownShops = Shops.DEFAULT_NAMES,
            shopSites = s.shopSites,
            preferredDealer = s.preferredDealer,
            preferredPreOwned = s.preferredPreOwned,
            disabledFeedIds = s.disabledFeedIds,
            customFeeds = s.customFeeds,
            newsKeywords = s.newsKeywords,
            catalogUrl = s.catalogUrl,
            autoAddReleases = s.autoAddReleases,
            shareName = s.shareName.ifBlank { null },
            shareId = context.dataStore.data.first()[Keys.shareId],
        )
    }

    suspend fun restoreSettings(b: BackupSettings) = edit { p ->
        runCatching { ThemeMode.valueOf(b.themeMode) }.getOrNull()?.let { p[Keys.themeMode] = it.name }
        runCatching { AppPalette.valueOf(b.palette) }.getOrNull()?.let { p[Keys.palette] = it.name }
        runCatching { ColorStyle.valueOf(b.colorStyle) }.getOrNull()?.let { p[Keys.colorStyle] = it.name }
        p[Keys.currency] = b.currency
        p[Keys.priceInterval] = b.priceCheckIntervalHours
        p[Keys.newsInterval] = b.newsCheckIntervalHours
        p[Keys.notifyPriceDrops] = b.notifyPriceDrops
        p[Keys.notifySales] = b.notifySales
        p[Keys.notifyNews] = b.notifyNews
        p[Keys.notifyMyBrandsOnly] = b.notifyLaunchesOnlyForMyBrands
        p[Keys.notifyService] = b.notifyServiceReminders
        b.notifyPreOwned?.let { p[Keys.notifyPreOwned] = it }
        p[Keys.saleThreshold] = b.saleThresholdPercent
        // Shops added to the app after the backup was made are switched on, as after an update.
        p[Keys.trustedSellers] = b.trustedSellers
        p[Keys.knownShops] = b.knownShops
        p[Keys.shopSites] = b.shopSites
        b.preferredDealer?.let { p[Keys.preferredDealer] = it }
        // A backup from before Bezel became the first choice would bring back the old default.
        b.preferredPreOwned?.takeIf { Shops.BEZEL.name in b.knownShops }?.let { p[Keys.preferredPreOwned] = it }
        p[Keys.disabledFeeds] = b.disabledFeedIds
        p[Keys.customFeeds] = b.customFeeds
        p[Keys.newsKeywords] = b.newsKeywords
        if (b.catalogUrl.isNotBlank()) p[Keys.catalogUrl] = b.catalogUrl
        b.autoAddReleases?.let { p[Keys.autoAddReleases] = it }
        b.shareName?.let { p[Keys.shareName] = it }
        b.shareId?.let { p[Keys.shareId] = it }
    }

    suspend fun setGoogleAccount(email: String, name: String) = edit {
        if (it[Keys.googleEmail] != email) clearBackupState(it)
        it[Keys.googleEmail] = email
        it[Keys.googleName] = name
    }

    suspend fun signOutGoogle() = edit {
        it.remove(Keys.googleEmail)
        it.remove(Keys.googleName)
        clearBackupState(it)
    }

    suspend fun recordBackup(at: Long, hash: String, remoteModified: String) = edit {
        it[Keys.lastBackupAt] = at
        it[Keys.backupHash] = hash
        it[Keys.backupRemoteModified] = remoteModified
        it.remove(Keys.backupError)
        it.remove(Keys.backupConflict)
    }

    suspend fun setBackupError(message: String?) = edit {
        if (message == null) it.remove(Keys.backupError) else it[Keys.backupError] = message
    }

    suspend fun setBackupConflict(conflict: Boolean) = edit { it[Keys.backupConflict] = conflict }

    private fun clearBackupState(p: androidx.datastore.preferences.core.MutablePreferences) {
        listOf(Keys.lastBackupAt, Keys.backupHash, Keys.backupRemoteModified, Keys.backupError, Keys.backupConflict).forEach { p.remove(it) }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
