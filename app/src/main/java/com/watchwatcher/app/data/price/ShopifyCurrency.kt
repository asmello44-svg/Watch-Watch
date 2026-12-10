package com.watchwatcher.app.data.price

import okhttp3.Headers

/**
 * The currency a Shopify store's answer is priced in. Stores that sell abroad convert their prices for the
 * shopper's country, so a store whose home currency is the pound can answer in dollars. Every answer sets
 * a `cart_currency` cookie naming the currency it used, so the app reads that rather than assuming the
 * store's home currency.
 */
object ShopifyCurrency {
    private val CART_CURRENCY = Regex("(?i)(?:^|;\\s*)cart_currency=([A-Za-z]{3})(?:;|$)")

    fun fromHeaders(headers: Headers): String? =
        headers.values("Set-Cookie").firstNotNullOfOrNull { CART_CURRENCY.find(it)?.groupValues?.get(1)?.uppercase() }
}
