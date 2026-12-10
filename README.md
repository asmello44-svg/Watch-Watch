# Watch Watch

An Android app for wristwatch collectors, built with Jetpack Compose and **Material 3 Expressive**.
It adapts to phones, foldables, tablets and **Googlebook / ChromeOS** windows.

| Area | What it does |
| --- | --- |
| **Collection** | Track owned, wishlist and sold watches: purchase price and date, seller, serial, box and papers, service history, photos and notes. Log the days you wear each watch and see stats: value vs. cost, brand mix, most-worn watch and service due dates. Export and import as JSON. |
| **Watch database** | A bundled catalog of 64 popular references, updatable from a JSON catalog you host. Search by brand, model, reference (`126610LN`, `126610-ln` and `126610 LN` all match) or movement, and add watches the database doesn't have yet. |
| **Manufacturer specs** | *Refresh specs* finds the watch on the brand's own website (about 46 official domains, found through their sitemaps) and reads its schema.org/OpenGraph data and spec tables: case size, thickness, lug width, water resistance, calibre, power reserve, frequency, materials and price. You can also paste any product link. |
| **Price tracker** | Searches eBay (Browse API), Google Shopping across the web (SerpApi), Shopify-based dealer sites you add, and any listing pages you pin. Accessories, replicas and outliers are filtered out, sellers are checked against an editable list of reputable dealers, and price history is charted. |
| **Deal alerts** | Notifies you when a price hits your target, drops by your chosen percentage, reaches a new low, or a reputable seller marks the watch on sale. |
| **Overview & reviews** | Wikipedia summaries plus links to WatchBase, WatchCharts and Chrono24. Reviews come from Hodinkee, Fratello, Monochrome, aBlogtoWatch, Worn & Wound, Time+Tide, WatchTime, Revolution, Robb Report, GQ, WatchPro and Europa Star. |
| **Video reviews** | Shows YouTube reviews in the app when you add a YouTube Data API key; otherwise it links to YouTube searches. Trusted channels are listed first. Videos open in the YouTube app. |
| **News** | Launches, reviews, auctions, events and industry news from watch publications, tagged by category. Supports bookmarks and your own RSS/Atom feeds. Alerts cover launches and stories that mention brands you own or want, or your keywords. |
| **Notifications** | Local alerts from background checks (WorkManager) on separate channels: price alerts, sales, news, reminders and push. Optional Firebase Cloud Messaging for server-sent push. Tapping a notification opens the right screen. |

## Screenshots

Recorded by `AppScreenshotTest` (Robolectric + Roborazzi), which drives the real app on a phone and on a 1280×800 dp Googlebook window:

| Phone | Googlebook |
| --- | --- |
| ![Collection](docs/screenshots/phone-1-collection.png) | ![Collection](docs/screenshots/googlebook-1-collection.png) |
| ![Prices](docs/screenshots/phone-6-prices.png) | ![Watch](docs/screenshots/googlebook-4-watch.png) |

More screenshots are in [`docs/screenshots`](docs/screenshots).

## Building

Requirements: JDK 17+ and the Android SDK with platform `android-37.2` (Android 17 QPR) and build-tools 36+.

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleDebug           # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest       # unit tests + UI tour on the JVM
./gradlew :app:recordRoborazziDebug    # re-record screenshots
```

To install on a Googlebook or Chromebook, turn on Linux and ADB debugging, or sideload the APK with Developer Mode on. The app runs in resizable windows and is built for keyboard and mouse:

| Shortcut | Action |
| --- | --- |
| Ctrl + 1 … 4 | Collection, Discover, Prices, News |
| Ctrl + F / Ctrl + K | Search the watch database |
| Ctrl + N | Add a watch manually |
| Ctrl + L | Import from a link |
| Ctrl + , | Settings |

The system shortcut helper (Search + / on ChromeOS, Meta + / on Android) lists all of them. You can also share a product page from a browser to Watch Watch to import it.

Stack: Kotlin 2.4, AGP 9.5, Compose BOM 2026.12 (Material 3 1.5 Expressive, adaptive navigation suite), Navigation (type-safe routes), Room, DataStore, WorkManager, OkHttp, kotlinx.serialization, Jsoup, Coil 3 and Firebase Messaging. Minimum Android 8.0, target Android 17.

## Connecting price, video and push sources

The app works without any keys. Manufacturer specs, news, reviews, Wikipedia, dealer sites and pinned listing pages need none. To search marketplaces, add keys in **Settings**. Keys stay on the device and are excluded from cloud backup.

| Source | Where to get it | Unlocks |
| --- | --- | --- |
| eBay Browse API | [developer.ebay.com](https://developer.ebay.com/): create a production keyset (App ID + Cert ID) | eBay listings in the Wristwatches category; Authenticity Guarantee listings count as reputable |
| SerpApi | [serpapi.com](https://serpapi.com/) (free tier available) | Google Shopping results: prices from retailers across the web |
| YouTube Data API v3 | [Google Cloud console](https://console.cloud.google.com/apis/library/youtube.googleapis.com) | Video reviews inside the app |

### Firebase Cloud Messaging (optional)

Background checks already create notifications on the device. For server-sent push:

1. Create a Firebase project and add an Android app with package `com.watchwatch.app` (and `com.watchwatch.app.debug` for debug builds).
2. Download `google-services.json` into `app/`. The build turns on FCM automatically when that file exists; it is git-ignored.
3. The app subscribes to the topics `watch-news` and `catalog-updates`. The device token appears in Settings → Push notifications.

Send **data** messages with these keys:

| Key | Values |
| --- | --- |
| `type` | `price_drop`, `sale`, `target`, `news`, `launch`, `catalog_update`, `message` |
| `title`, `body` | Notification text. A `catalog_update` without a title updates silently. |
| `url` | Optional `https://` page to open |
| `tracker_id` / `catalog_id` | Optional screen to open in the app |

## The updatable watch database

`catalog/watches.json` is the catalog's source. The same file is bundled in `app/src/main/assets/catalog/`, and a unit test keeps the two copies identical. The app checks the catalog address in Settings every three days on unmetered networks, and whenever a `catalog_update` push arrives. New references are added and existing ones updated. Watches you enriched from a manufacturer page or created yourself are never overwritten.

The default address is this repository's raw GitHub URL. **While the repository is private, the app can't download it**, so it keeps using the bundled catalog. To use your own catalog, host the file anywhere public (a public repo, GitHub Pages or a gist) and paste its URL in Settings → Watch database.

```json
{
  "version": 2,
  "updatedAt": "2026-12-10",
  "watches": [
    {
      "id": "tudor-black-bay-fifty-eight-m79030n-0001",
      "brand": "Tudor", "family": "Black Bay", "model": "Black Bay Fifty-Eight", "reference": "M79030N-0001",
      "year": 2018, "caseDiameterMm": 39.0, "lugWidthMm": 20, "waterResistanceM": 200,
      "movement": "MT5402", "movementType": "Automatic", "powerReserveHours": 70,
      "manufacturerUrl": "https://www.tudorwatch.com/..."
    }
  ]
}
```

All fields except `brand` and `model` are optional. Raise `version` when you publish changes.

## Project layout

```
app/src/main/java/com/watchwatch/app/
  data/catalog       bundled + remote catalog, search
  data/specs         manufacturer sites, sitemap discovery, structured-data + spec-table extraction
  data/price         price sources, reputable-seller rules, deal detection
  data/news          RSS/Atom parsing, feeds, classification
  data/reviews       publication reviews (Google News + WordPress APIs)
  data/video         YouTube
  data/encyclopedia  Wikipedia + watch database links
  notifications      channels, deep links, FCM
  work               periodic price/news/catalog/reminder workers
  ui/…               Compose screens (Material 3 Expressive), adaptive navigation
```

Prices, reviews, news and videos belong to their publishers. The app links to the original source. Check each site's terms before using its data commercially.
