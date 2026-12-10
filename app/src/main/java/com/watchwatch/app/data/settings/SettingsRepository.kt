package com.watchwatch.app.data.settings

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
import com.watchwatch.app.BuildConfig
import com.watchwatch.app.data.news.NewsFeeds
import com.watchwatch.app.data.price.ReputableSellers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val currency: String = "USD",
    val priceCheckIntervalHours: Int = 6,
    val newsCheckIntervalHours: Int = 3,
    val notifyPriceDrops: Boolean = true,
    val notifySales: Boolean = true,
    val notifyNews: Boolean = true,
    val notifyLaunchesOnlyForMyBrands: Boolean = false,
    val notifyServiceReminders: Boolean = true,
    val saleThresholdPercent: Int = 5,
    val reputableOnly: Boolean = true,
    val trustedSellers: Set<String> = ReputableSellers.DEFAULT,
    val shopifyDealers: Set<String> = emptySet(),
    val disabledFeedIds: Set<String> = emptySet(),
    val customFeeds: Set<String> = emptySet(),
    val newsKeywords: Set<String> = emptySet(),
    val ebayClientId: String = "",
    val ebayClientSecret: String = "",
    val ebayMarketplace: String = "EBAY_US",
    val serpApiKey: String = "",
    val youtubeApiKey: String = "",
    val catalogUrl: String = BuildConfig.DEFAULT_CATALOG_URL,
    val lastCatalogSync: Long = 0,
    val catalogVersion: Int = 0,
    val fcmToken: String = "",
    val onboardingDone: Boolean = false,
) {
    val hasEbay: Boolean get() = ebayClientId.isNotBlank() && ebayClientSecret.isNotBlank()
    val hasSerpApi: Boolean get() = serpApiKey.isNotBlank()
    val hasYoutube: Boolean get() = youtubeApiKey.isNotBlank()
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val currency = stringPreferencesKey("currency")
        val priceInterval = intPreferencesKey("price_interval_h")
        val newsInterval = intPreferencesKey("news_interval_h")
        val notifyPriceDrops = booleanPreferencesKey("notify_price_drops")
        val notifySales = booleanPreferencesKey("notify_sales")
        val notifyNews = booleanPreferencesKey("notify_news")
        val notifyMyBrandsOnly = booleanPreferencesKey("notify_my_brands_only")
        val notifyService = booleanPreferencesKey("notify_service")
        val saleThreshold = intPreferencesKey("sale_threshold")
        val reputableOnly = booleanPreferencesKey("reputable_only")
        val trustedSellers = stringSetPreferencesKey("trusted_sellers")
        val shopifyDealers = stringSetPreferencesKey("shopify_dealers")
        val disabledFeeds = stringSetPreferencesKey("disabled_feeds")
        val customFeeds = stringSetPreferencesKey("custom_feeds")
        val newsKeywords = stringSetPreferencesKey("news_keywords")
        val ebayClientId = stringPreferencesKey("ebay_client_id")
        val ebayClientSecret = stringPreferencesKey("ebay_client_secret")
        val ebayMarketplace = stringPreferencesKey("ebay_marketplace")
        val serpApiKey = stringPreferencesKey("serpapi_key")
        val youtubeApiKey = stringPreferencesKey("youtube_key")
        val catalogUrl = stringPreferencesKey("catalog_url")
        val lastCatalogSync = longPreferencesKey("last_catalog_sync")
        val catalogVersion = intPreferencesKey("catalog_version")
        val fcmToken = stringPreferencesKey("fcm_token")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            dynamicColor = p[Keys.dynamicColor] ?: d.dynamicColor,
            currency = p[Keys.currency] ?: d.currency,
            priceCheckIntervalHours = p[Keys.priceInterval] ?: d.priceCheckIntervalHours,
            newsCheckIntervalHours = p[Keys.newsInterval] ?: d.newsCheckIntervalHours,
            notifyPriceDrops = p[Keys.notifyPriceDrops] ?: d.notifyPriceDrops,
            notifySales = p[Keys.notifySales] ?: d.notifySales,
            notifyNews = p[Keys.notifyNews] ?: d.notifyNews,
            notifyLaunchesOnlyForMyBrands = p[Keys.notifyMyBrandsOnly] ?: d.notifyLaunchesOnlyForMyBrands,
            notifyServiceReminders = p[Keys.notifyService] ?: d.notifyServiceReminders,
            saleThresholdPercent = p[Keys.saleThreshold] ?: d.saleThresholdPercent,
            reputableOnly = p[Keys.reputableOnly] ?: d.reputableOnly,
            trustedSellers = p[Keys.trustedSellers] ?: d.trustedSellers,
            shopifyDealers = p[Keys.shopifyDealers] ?: d.shopifyDealers,
            disabledFeedIds = p[Keys.disabledFeeds] ?: d.disabledFeedIds,
            customFeeds = p[Keys.customFeeds] ?: d.customFeeds,
            newsKeywords = p[Keys.newsKeywords] ?: d.newsKeywords,
            ebayClientId = p[Keys.ebayClientId] ?: d.ebayClientId,
            ebayClientSecret = p[Keys.ebayClientSecret] ?: d.ebayClientSecret,
            ebayMarketplace = p[Keys.ebayMarketplace] ?: d.ebayMarketplace,
            serpApiKey = p[Keys.serpApiKey] ?: d.serpApiKey,
            youtubeApiKey = p[Keys.youtubeApiKey] ?: d.youtubeApiKey,
            catalogUrl = p[Keys.catalogUrl] ?: d.catalogUrl,
            lastCatalogSync = p[Keys.lastCatalogSync] ?: d.lastCatalogSync,
            catalogVersion = p[Keys.catalogVersion] ?: d.catalogVersion,
            fcmToken = p[Keys.fcmToken] ?: d.fcmToken,
            onboardingDone = p[Keys.onboardingDone] ?: d.onboardingDone,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.themeMode] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[Keys.dynamicColor] = enabled }
    suspend fun setCurrency(currency: String) = edit { it[Keys.currency] = currency }
    suspend fun setPriceInterval(hours: Int) = edit { it[Keys.priceInterval] = hours }
    suspend fun setNewsInterval(hours: Int) = edit { it[Keys.newsInterval] = hours }
    suspend fun setNotifyPriceDrops(v: Boolean) = edit { it[Keys.notifyPriceDrops] = v }
    suspend fun setNotifySales(v: Boolean) = edit { it[Keys.notifySales] = v }
    suspend fun setNotifyNews(v: Boolean) = edit { it[Keys.notifyNews] = v }
    suspend fun setNotifyMyBrandsOnly(v: Boolean) = edit { it[Keys.notifyMyBrandsOnly] = v }
    suspend fun setNotifyService(v: Boolean) = edit { it[Keys.notifyService] = v }
    suspend fun setSaleThreshold(percent: Int) = edit { it[Keys.saleThreshold] = percent }
    suspend fun setReputableOnly(v: Boolean) = edit { it[Keys.reputableOnly] = v }
    suspend fun setTrustedSellers(sellers: Set<String>) = edit { it[Keys.trustedSellers] = sellers }
    suspend fun setShopifyDealers(domains: Set<String>) = edit { it[Keys.shopifyDealers] = domains }
    suspend fun setNewsKeywords(keywords: Set<String>) = edit { it[Keys.newsKeywords] = keywords }
    suspend fun setCustomFeeds(urls: Set<String>) = edit { it[Keys.customFeeds] = urls }
    suspend fun setEbayCredentials(clientId: String, secret: String, marketplace: String) = edit {
        it[Keys.ebayClientId] = clientId.trim()
        it[Keys.ebayClientSecret] = secret.trim()
        it[Keys.ebayMarketplace] = marketplace.trim().ifBlank { "EBAY_US" }
    }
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

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
