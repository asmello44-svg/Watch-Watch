# Watch-Watcher

An Android app for wristwatch collectors, built with Jetpack Compose and **Material 3 Expressive**.
It adapts to phones, foldables, tablets and **Googlebook / ChromeOS** windows.

| Area | What it does |
| --- | --- |
| **Collection** | Track owned and sold watches: purchase price and date, serial number, service history, photos and notes. Record where it came from: the shop or seller, how it was bought (boutique, authorized dealer, pre-owned dealer, private sale, auction, gift or inherited), box and papers with the date on the papers, certifications (certified pre-owned, COSC, METAS, certificate of authenticity, appraisal) and what else came with it (hang tags, extra links, spare strap, receipt, service papers, pouch, manual). It shows on the watch's page and in the insurance report. Log the days you wear each watch and see stats: value vs. cost, brand mix, most-worn watch and service due dates. Keep photos of receipts, warranty cards and certificates with each watch, and get a reminder a month before a warranty ends. Export and import as JSON. |
| **Snap to add** | *Snap its card or receipt* in the Collection tab's add menu, or *Take photo* in the form: photograph a warranty card, receipt, tag or caseback and the app reads the brand, reference, serial number, purchase date and dealer into the form for you to check before saving. The reference is matched against the watch database, so the model, specs and picture come with it. Anything unclear is left empty. The text is read on the phone (Google's on-device text recognition), and the photo is kept with the watch's documents, not sent anywhere. |
| **Accuracy** | *Check accuracy* on a watch you own: tap *Now* when the seconds hand reaches 12, set the minute your watch showed, and the app compares it with network time (the phone clock where that isn't available). Over a run of checks it works out the rate in seconds per day and says whether that's chronometer-level, normal for the movement, or worth having regulated; quartz watches are judged by quartz standards. Start a new run after setting the watch or a service. |
| **Insurance report** | In the Profile tab, *Share PDF* or *Save to Files* makes a PDF of the watches you own: photo, reference, serial number, purchase price, date and shop, estimated value, condition, box and papers, service and warranty dates, followed by a page for each receipt or warranty card. US Letter in the US and Canada, A4 elsewhere. |
| **Compare** | Put two watches side by side from a watch's page or the Wanted list, choosing from your watches or the whole database. Specs line up row by row, and the side with more water resistance, a longer power reserve or a lower price is marked. |
| **Home screen widgets** | Three widgets, each resizable, in the app's palette in light and dark mode, with live previews in the widget picker. **Watch-Watcher** goes from a one-row strip to a full panel: the watch you're wearing today, or one to wear next (never worn first, then the one worn longest ago) with a *Wear* button, then the best deals on your Wanted list with watch photos and, when there's room, your collection's value and wrist time. **Today's watch** is a 1×1 to 4×4 photo of today's or next watch with a check button. **Wanted deals** lists your Wanted watches, deals first, with price, shop and discount. They update when you log a wear or prices change. |
| **Gestures** | Swipe left or right to move between the main tabs, and between a watch's sections. Long-press a watch card for quick actions: wear today, edit, compare, add to your collection or Wanted list, track its price, mark as sold. Pull down on Search to update the watch database, and on a watch's page to check its prices, reviews and videos again. Tap a watch photo to view it full screen: pinch or double-tap to zoom, drag down to close. Back returns through the screens you opened in the tab you're on, then leaves the app, rather than jumping to Collection. Tapping the tab you're already in, from a screen you opened, goes back to that tab's first screen. |
| **Wanted** | Its own tab for the watches you want. Each one gets a price tracker automatically and shows the best price at a reputable shop, your target with a progress bar, sale badges and a link to buy at your preferred dealer. *I bought it* moves the watch into your collection with the price and shop filled in. |
| **Sharing** | Share a watch from its page or its long-press menu as a drawn card (photo, name, key specs), a link, a QR code or a note in **Google Keep**. Ask friends *which one?* with two watches side by side, or send your whole Owned or Wanted list as a message, a picture, a QR code or a Keep note. Only the watches' names and public facts are shared: never serial numbers, prices you paid, notes or papers. |
| **Friends** | In the Profile tab, without accounts or a server: lists travel as messages or QR codes. *Scan a code*, *Paste a list*, or share a friend's message straight to the app, and it shows what they own and want, gift ideas, and what you have in common. Scanning a watch's QR code opens that watch. A newer list from the same friend replaces the old one. |
| **Profile** | Its own tab with your Google account (or a *Sign in with Google* button) and backup status, a summary of your watches (owned, estimated value, wanted, prices followed) and your **preferred dealer**. |
| **Search** | Find specific models by brand, collection, model name, reference (`126610LN`, `126610-ln` and `126610 LN` all match) or collector nickname ("Pepsi", "BB58", "Snowflake", "Glassbox"). Suggestions appear as you type. Filter by size, movement, case material and features (chronograph, GMT, date, diver). When a model isn't in the database, the matching watches your shops list (Henne Jewelers, Louis Anthony Jewelers, Teddy Baldassarre, Watches of Switzerland and any you add) are shown with prices and a pre-owned label where it applies, and you can search the brand's own website and share the page back to add it with official specs. |
| **Watch database** | A bundled catalog of 7,067 watches from 152 brands, updatable from a JSON catalog you host. It includes the current **Rolex** collection (150 models, with Rolex's suggested US prices, specs and official photos from Henne Jewelers, an Official Rolex Jeweler, as rolex.com refuses apps), the current **Patek Philippe** collection (129 wristwatches, mostly from patek.com, with specs and official photos; Patek publishes no prices), the current **Tudor** collection (211 models, with US prices and official photos from Henne Jewelers, an authorized Tudor dealer, as tudorwatch.com refuses apps), the current **Cartier** collection (202 models, with US prices and specs from Watches of Switzerland, an official Cartier retailer, as cartier.com refuses apps), the current **Longines** collection (315 models, with US prices, specs and official photos from Watches of Switzerland and Teddy Baldassarre, authorized Longines retailers, as longines.com refuses apps), the current **Omega** collection (411 models: Speedmaster, Seamaster, Constellation and De Ville, with US prices, specs and official photos from Watches of Switzerland, an authorized Omega retailer, as omegawatches.com refuses apps), the current **Grand Seiko** (142 models, from grand-seiko.com and Teddy Baldassarre), **Seiko** (its current US lineup of 365 models from seikowatches.com, with US prices: Prospex, Presage, Seiko 5 Sports, King Seiko, Astron and more), **Kurono Tokyo** (36 of Hajime Asaoka's limited releases from kuronotokyo.com, from the 2019 Bunkyo Tokyo to the 2026 Diver's), **Shinola** (154 models from shinola.com, with US prices, specs and Shinola's own photos: Runwell, Canfield, Birdy, Monster, Derby, Detrola, Duck, Vinton and more) and **NOMOS Glashütte** (262 models, from nomos-glashuette.com and Teddy Baldassarre) lineups with official US prices; the collections sold by Teddy Baldassarre and Watches of Switzerland, both authorized dealers, with their US prices, specs and photos: **Breitling** (167), **Tissot** (161), **TAG Heuer** (150), **Hamilton** (121), **Mido** (120), **Oris** (108), **IWC** (91), **Citizen** (88), **Bulova**, **Hublot**, **Blancpain**, **Vacheron Constantin**, **Frederique Constant**, **Glashütte Original**, **Marathon**, **Doxa**, **Baume & Mercier**, **Certina**, **Jaeger-LeCoultre**, **Mühle Glashütte**, **Ulysse Nardin**, **MeisterSinger**, **Zenith**, **Panerai**, **H. Moser & Cie**, **Ball**, **Victorinox**, **Rado**, **Louis Erard**, **Parmigiani Fleurier**, **Chanel**, **Accutron**, **Squale**, **Raymond Weil**, **Maurice Lacroix**, **Junghans**, **Gallet**, **Breguet**, **MB&F**, **Alpina**, **Orient**, **Timex**, **Laco**, **Arnold & Son** and **RGM**; **F.P. Journe**'s current collection (24 models from fpjourne.com, which publishes no prices); independents **Naoya Hida**, **Berneron**, **Fleming** and **J.N. Shapiro**; and microbrands read from their own stores, with specs from their product pages: **Baltic**, **Farer**, **Vaer**, **Nodus**, **Zelos**, **Unimatic**, **anOrdain**, **Brew**, **Serica**, **Furlan Marri**, **Lorier**, **Halios**, **Trafford Watch Co.**, **Wren**, **Studio Underd0g**, **Monta**, **Kuoe Kyoto**, **Kiwame Tokyo**, **Oak & Oscar**, **Beaubleu**, **Cincinnati Watch Company**, **Dennison**, **DuFrane**, **echo/neutra**, **Hegid**, **Traska**, **Isotope** and **Albishorn**; and every brand in Teddy Baldassarre's guide to microbrand watches that still sells watches (1,307 models, from the brands' own stores unless noted): **Astor & Banks**, **BA111OD**, **Fears**, **H.G.P.**, **Henry Archer**, **Héron**, **Jack Mason**, **Lorca**, **Markwell**, **Prevail**, **RZE** (which now includes Vostra Designs), **Sheffield**, **Sunrex**, **TSAO Baltimore**, **Marin Instruments**, **Nezumi Studios**, **Airain**, **Sherpa**, **Autodromo**, **Bravur**, **Carpenter**, **Dan Henry**, **MKII**, **Maen**, **Massena LAB**, **Melbourne Watch Co.**, **Mercer**, **Norqain**, **Ocean Crawler**, **Christopher Ward**, **Second Hour**, **Orion**, **Minase**, **Eza**, **Magrette**, **Elka**, **Bausele**, **Islander**, **Momentum**, **Ollech & Wajs** (no prices: its store page isn't readable here), **Paulin**, **Raven**, **Spinnaker**, **Straton Watch Co.**, **Straum**, **Tornek-Rayville**, **Vero**, **Vortic**, **Weiss**, **William Wood**, **Xeric**, **Reservoir**, **Scurfa**, **Laventure** (currently sold out, so no prices), **Circula**, **Lüm-Tec**, and **Formex** and **Sternglas** (from Teddy Baldassarre, an authorized dealer for both). |
| **New releases** | Once a day the app checks the brands' own online stores (the 65 that publish a product list) and adds watches they have just put on sale to the watch database, with picture, price and whatever specs their page gives. New ones appear in a *New releases* row on the Search screen and in a notification on the *Launches & news* channel. The first check only notes what each store already sells. Straps, display stands, jewelry, clocks, travel cases, gift cards, event tickets and made-to-order configurations are skipped, listings in French are read too, and a watch the database already has (even under another address, or as a members-only copy) isn't added twice. Turn it off, or check right away, in Settings → Watch database. Brands without such a store (Rolex, F.P. Journe and the other big houses) get new models through watch database updates and the News tab. |
| **Watch pictures** | 7,011 of the 7,067 watches come with a picture: the brand's own product shot (Patek Philippe, Grand Seiko, NOMOS, Audemars Piguet, the microbrands, Seiko, Tissot and others), or the brand's official photo as published by its authorized dealers (Rolex and Tudor via Henne Jewelers, Cartier, Longines and Omega via Watches of Switzerland, Breitling, Tissot, Oris, Zenith and others via Teddy Baldassarre) where the brand's site refuses apps. Watches without one are looked up on the brand's product page when you open them or add them, and in a daily background pass on Wi-Fi. Lists load a smaller copy of each photo where the image server offers one (Shopify shops, Grand Seiko, Seiko, Wix sites). Product shots are shown whole on a white plate; your own photo of a watch always comes first and fills the frame. The app names itself (Watch-Watcher) to every site it reads; a site that refuses apps is left alone. |
| **Manufacturer specs** | *Refresh specs* finds the watch on the brand's own website (about 135 official domains, found through their sitemaps) and reads its schema.org/OpenGraph data and spec tables: case size, thickness, lug width, water resistance, calibre, power reserve, frequency, materials and price. You can also paste any product link. |
| **Price tracker** | **Reputable businesses only.** Prices come from the brand's official site, your preferred dealer and other authorized and pre-owned dealers (searched directly when their site offers Shopify's product search; otherwise *Where to buy* opens the shop's own search), Google Shopping limited to your shop list (optional SerpApi key) and shop pages you pin. eBay, Chrono24, Amazon, Walmart and other marketplaces are blocked everywhere, even if you add them yourself. The one exception is Bezel, for pre-owned watches (below). Shops that sell abroad convert their prices for the app and say which currency they used, so prices are read in that currency rather than the shop's home currency. Accessories, replicas and outliers are filtered out, and price history is charted. |
| **Pre-owned** | **Bezel** is the preferred place to look for pre-owned watches: it comes first in *Where to buy* and at the top of *Pre-owned* in the Prices tab, where one tap searches it for what you typed or for a watch on your Wanted list. Sellers list on Bezel, and it checks every watch itself before shipping it to the buyer. Its terms don't let apps read its pages, so it opens in your browser and its watches and prices don't show inside the app. Below it are the pre-owned and vintage watches in stock at **Analog:Shift** (New York; part of Watches of Switzerland) with photos and prices: sort by just in, marked down or price, filter by brand, search, and see which match your Wanted list. Below it are links to other established dealers (The 1916 Company, Bob's Watches, Watchfinder & Co., SwissWatchExpo, DavidSW, European Watch Company and Wind Vintage), which open their own sites because they don't offer their stock to apps. Pick a different preferred pre-owned dealer in Profile. |
| **Shops** | A directory of boutiques and authorized dealers, including **Henne Jewelers** (Pittsburgh; authorized Rolex, Tudor and TAG Heuer dealer), **Louis Anthony Jewelers** (Pittsburgh; authorized Rolex and Tudor dealer), **Teddy Baldassarre** (authorized dealer for Tudor, Omega, IWC, Grand Seiko, Breitling, Zenith, Oris, NOMOS and more) and **Watches of Switzerland** (official retailer for Cartier, Omega, Tudor, Breitling, Patek Philippe, TAG Heuer, IWC, Grand Seiko and more; its online Rolex listings are Rolex Certified Pre-Owned). **Preferred dealer**: pick any dealer on your list, or *the brand's own store*, in the Profile tab or Settings → Shops (Henne Jewelers until you change it). It's listed first and marked *Your dealer* in *Where to buy*, in the offers for a watch, in dealer search results and on Wanted cards; the best deal is still the lowest price. Turn shops on or off and add your own local jeweler by name or website in Settings. Shops added in app updates are switched on even if you've customised your list. Each watch has a *Where to buy* list: the brand boutique, then your preferred dealer, then dealers for that brand. Microbrands that sell direct have their own store searched for live prices, only for their own watches (Farer, Vaer, Zelos, Unimatic, anOrdain, Brew, Serica, Lorier, Halios, Trafford, Wren, Studio Underd0g, Monta, Kiwame Tokyo, Oak & Oscar, Beaubleu, Cincinnati Watch Company, Dennison, DuFrane, echo/neutra, Hegid, Traska and Isotope, plus 40 brands from Teddy Baldassarre's microbrand guide, such as Fears, Norqain, Maen, Vortic and Lüm-Tec); Baltic, Nodus, Furlan Marri, Kuoe Kyoto, Albishorn, Christopher Ward, Circula, Reservoir, Scurfa, Laventure, Elka, Minase, Islander, Ollech & Wajs and the other brands whose stores don't publish a product list get a link to their store. Teddy Baldassarre is also listed as an authorized dealer for Formex and Sternglas. |
| **Deal alerts** | Notifies you when a price hits your target, drops by your chosen percentage, reaches a new low, or a reputable shop marks the watch on sale. Each deal is announced once, whether it was found by a background check or while you had the app open, and a new sale after the price recovers is announced again. Prices are only compared in your currency (Settings → Currency). |
| **Pre-owned alerts** | Twice a day the app looks through Analog:Shift's stock for watches on your Wanted list and notifies you when one is there, with its price and reference. A listing without a reference is matched by name, and the alert says to check it. Each piece is announced once; tapping several opens the Pre-owned section on just those. Turn it off under Settings → Notifications. |
| **Overview & reviews** | An *At a glance* summary written from the watch's record in the watch database (size, case, movement, functions, water resistance), plus links to WatchBase and WatchCharts. Reviews come from Fratello, Monochrome, aBlogtoWatch, Worn & Wound, Time+Tide, WatchTime, Teddy Baldassarre, Revolution, Robb Report, GQ, WatchPro and Europa Star. |
| **Video reviews** | Shows YouTube reviews in the app when you add a YouTube Data API key; otherwise it links to YouTube searches. Trusted channels are listed first. Videos open in the YouTube app. |
| **Videos** | *Videos* in the News tab gathers new and popular videos from 19 watch channels (Teddy Baldassarre, Nico Leonard, Bark and Jack, The Urban Gentry, Fratello, Wristwatch Revival, Andrew Morgan and more), read from the feed YouTube publishes for each channel. Sort by popular now or newest, filter by reviews, how things work or stories and by creator, or search. With a YouTube key in Settings you also get each channel's all-time hits. No single channel fills the list, and shorts are left out. Videos open in the YouTube app. |
| **Guides** | *Guides* in the News tab links to 801 of Teddy Baldassarre's articles (buying guides, brand histories, how movements work, reviews), searchable and sorted by topic. A watch's page shows the guides about it or its brand. They open on teddybaldassarre.com. |
| **News** | Launches, reviews, auctions, events and industry news from watch publications (Fratello, Monochrome, aBlogtoWatch, Worn & Wound, Time+Tide, WatchTime and Teddy Baldassarre), tagged by category. Supports bookmarks and your own RSS/Atom feeds. Alerts cover launches and stories that mention brands you own or want, or your keywords. |
| **Google backup** | *Sign in with Google* in Settings backs up your collection, Wanted list, wear days, accuracy checks, price tracking (targets, pinned shop pages and price history), watches you added, saved stories and settings to a hidden Watch-Watcher folder in your own Google Drive. It backs up when you leave the app and once a day, and restores automatically when you sign in after reinstalling or on a new phone or Googlebook. If the backup and the device hold different watches, it asks which to keep instead of overwriting either. API keys and photos from your gallery aren't included. Receipt and warranty-card photos stay on the device; Android's own backup and phone-to-phone transfer carry them over. Needs a one-time setup with Google (see below). |
| **Colors & themes** | Settings → Appearance offers 11 palettes named after dials and materials (Horology teal, Ocean blue, Racing green, Burgundy, Champagne gold, Sunburst orange, Salmon dial, Amethyst, Ice blue, Mint, Steel) or your wallpaper's colors on Android 12+, each in three styles: *Calm*, *Vibrant* and *Expressive*. Schemes are generated with Material's color system, so every combination keeps readable contrast in light and dark mode; in dark mode, cards stay dark with light text. The status bar icons, the launch screen and the window behind the app follow the app's own light or dark setting, not only the phone's. The main tabs have a color wash in the palette's colors, and brand marks use them too. |
| **Motion** | Tabs slide side by side like pages, in the direction of the tab you pick. A sideways swipe moves both tabs with your finger and, when you let go, finishes or springs back from where your finger left them and at its speed; past the first or last tab the page only gives a little. Tabs you haven't opened yet are prepared in the background during a quiet moment, so even the first visit slides smoothly. Screens you open slide in over the one below, which drifts back a little, and slide back out on Back; a tab's first screen moves the same way as the others, and the bottom bar stays put. A watch's sections slide a short way in the direction you swipe or tap, without resizing the page, and its large photo starts from the sharp thumbnail instead of a blank plate. Loading indicators only appear if loading takes longer than a moment, so quick loads don't flash a spinner. Pictures appear on their white plate without a colored flash first. List screens read only the fields they show, and a baseline profile has Android compile the app's own code ahead of time. Debug builds run without the compiler's optimizations, so motion is only smooth in an optimized build (`assemblePreview` or `assembleRelease`). |
| **Notifications** | Local alerts from price checks, the pre-owned stock check, background news syncs and the daily new-release check (WorkManager) on separate channels: price alerts, sales, pre-owned arrivals, news, reminders and push. Optional Firebase Cloud Messaging for server-sent push. Tapping a notification opens the right screen. |

## Screenshots

Recorded by `AppScreenshotTest` (Robolectric + Roborazzi), which drives the real app on the Android 17 (API 37) runtime, on a phone and on a 1280×800 dp Googlebook window:

| Phone | Googlebook |
| --- | --- |
| ![Wanted](docs/screenshots/phone-02-wanted.png) | ![Wanted](docs/screenshots/googlebook-02-wanted.png) |
| ![Search suggestions](docs/screenshots/phone-04-search-suggestions.png) | ![Search by nickname](docs/screenshots/googlebook-05-search-nickname.png) |
| ![Where to buy](docs/screenshots/phone-08-where-to-buy.png) | ![Collection](docs/screenshots/googlebook-01-collection.png) |
| ![Colors and palettes](docs/screenshots/phone-16-colors.png) | ![Search](docs/screenshots/googlebook-03-search.png) |
| ![Profile](docs/screenshots/phone-17-profile.png) | ![Preferred dealer](docs/screenshots/googlebook-18-dealer-picker.png) |
| ![Accuracy](docs/screenshots/phone-20-accuracy.png) | ![Compare](docs/screenshots/phone-21-compare.png) |
| ![Compare prices](docs/screenshots/phone-22-compare-prices.png) | ![Insurance report](docs/screenshots/phone-23-insurance-report.png) |
| ![Collection in dark mode](docs/screenshots/phone-24-dark-collection.png) | ![Wanted in dark mode](docs/screenshots/phone-25-dark-wanted.png) |
| ![Share a watch](docs/screenshots/phone-28-share-watch.png) | ![Friends](docs/screenshots/googlebook-32-in-common.png) |
| ![Pre-owned](docs/screenshots/phone-36-pre-owned.png) | ![Guides](docs/screenshots/googlebook-35-guides.png) |
| ![Snap to add](docs/screenshots/phone-38-snap-to-add.png) | ![QR code](docs/screenshots/googlebook-29-watch-qr.png) |

The widgets, rendered by `WidgetScreenshotTest` with sample data and a drawn sample dial in place of a watch photo (light and dark, at several sizes):

![Widgets](docs/screenshots/widgets.png)

More screenshots are in [`docs/screenshots`](docs/screenshots).

## Back up with Google (one-time setup)

Google only lets an app use Google sign-in once the app is registered in a Google Cloud project. Registering is free and takes about 10 minutes at [console.cloud.google.com](https://console.cloud.google.com/), signed in with your Google account:

1. **Create a project**, for example "Watch-Watcher".
2. **APIs & Services → Library**: search for **Google Drive API** and click **Enable**.
3. **Google Auth Platform → Branding** (the OAuth consent screen): click **Get started**, name the app "Watch-Watcher", pick your email as the support email, choose **External** as the audience, add your contact email and finish.
4. **Data Access → Add or remove scopes**: add `https://www.googleapis.com/auth/drive.appdata` ("See, create, and delete its own configuration data in your Google Drive"), then **Update** and **Save**. This is the only access the app asks for: its own hidden folder, not your files.
5. **Clients → Create client**: choose **Android**, then enter
   - Package name: `com.watchwatcher.app.debug` (the test build installed from an APK; use `com.watchwatcher.app` for a release build)
   - SHA-1 certificate fingerprint: `35:DA:9A:6F:EB:CE:23:33:F6:14:90:B7:23:AD:50:55:49:4B:A9:C3`
6. **Audience**: click **Publish app**. While an app is in *Testing*, Google ends its access after 7 days, and only accounts listed under *Test users* can sign in. The app only asks for its own folder, which Google lists as a non-sensitive scope.
   If **Publish app** is greyed out (Google's console sometimes does this for personal apps even when Branding is filled in), stay in *Testing* instead: under **Test users**, click **Add users**, enter the Google account you'll back up with, and click **Save**. Sign-in then works for that account, but Google asks you to sign in again about once a week.
7. In Watch-Watcher, open **Settings → Sign in with Google**.

The SHA-1 belongs to the key that signed the APK (`keytool -list -v -keystore ~/.android/debug.keystore -storepass android` shows it). If the app is ever signed with a different key, add another Android client with the new fingerprint. Until the app is registered, signing in shows "Google sign-in isn't set up for this copy of Watch-Watcher yet." or "Google couldn't sign you in (error 8)", depending on the phone.

## Glitch-proofing

Behaviour that's easy to get wrong in an Android app. Repeat taps, typing in the compare search, the search keyboard after rotating, overlapping gestures, the bottom bar on watch pages and the theme of the system bars are checked by tests in `GestureNavigationTest` and `SystemBarsTest`.

- **Repeat taps.** A quick double tap on a watch opens it once, and a double tap on a back arrow goes back one screen (never past a tab's first screen, which would leave an empty window). Taps only count once a screen has finished moving.
- **Typing.** Search boxes show each letter as you type it, without waiting for results, so fast typing doesn't drop letters or move the cursor.
- **Keyboard.** It closes when you change screens or tabs, opens by itself only the first time you reach a search box (not again after rotating or coming back from a watch), and text boxes on Settings, a price tracker, the import screen and the edit screen scroll above it instead of hiding behind it.
- **Gestures that overlap.** Swiping a carousel or a row of chips scrolls it instead of switching tabs.
- **Theme.** The status bar icons, launch screen and window background follow the app's own light or dark setting.
- **Rotation.** Typed text in dialogs and open confirmation dialogs survive rotating the phone or resizing a window.
- **Large text.** With a large system font, the bottom bar's labels shrink to fit on one line instead of breaking mid-word.
- **Spinners.** Loading indicators only appear if loading takes more than a moment, and pull-to-refresh always stops, even when a check fails.

## Android 17

The app targets and compiles against Android 17 (`targetSdk 37`, `compileSdk 37.2`), with a minimum of Android 8.0. It was checked against the Android 17 behavior changes:

- **Adaptive layouts.** Android 17 ignores orientation and resizability restrictions on large screens. The app sets none: it uses a bottom bar, navigation rail or expanded rail depending on window size, and resizes freely in desktop windows.
- **Predictive back and edge-to-edge** are on (`enableOnBackInvokedCallback`, `enableEdgeToEdge`).
- **Network.** All traffic is HTTPS (cleartext is off by default). Certificate Transparency, on by default for apps targeting 17, is met by the sites the app uses. The app doesn't use the local network, so it doesn't need `ACCESS_LOCAL_NETWORK`.
- **Code.** No reflection on `static final` fields, no dynamically loaded native code and no `MessageQueue` internals. Notification `PendingIntent`s are immutable.
- **16 KB pages.** The APK passes `zipalign -c -P 16`.
- **Tests.** `Android17SmokeTest` starts the app on the API 37 runtime and opens every tab, and the screenshot tour runs on API 37 too.

## Building

Requirements: JDK 17+ and the Android SDK with platform `android-37.2` (Android 17 QPR) and build-tools 36+.

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleDebug           # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assemblePreview         # optimized like a release, signed with the debug key: installs over the debug app and keeps its data
./gradlew :app:testDebugUnitTest       # unit tests + UI tour on the JVM
./gradlew :app:recordRoborazziDebug    # re-record screenshots
```

To check the real online sources (watch database, news feeds, reviews, brand sites, shop search and shop prices), run the live check. It needs internet access and writes its findings to `app/build/live-data-check.txt`:

```bash
WATCHWATCHER_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*LiveDataSourcesCheck' --rerun
```

To install on a Googlebook or Chromebook, turn on Linux and ADB debugging, or sideload the APK with Developer Mode on. The app runs in resizable windows and is built for keyboard and mouse:

| Shortcut | Action |
| --- | --- |
| Ctrl + 1 … 6 | Collection, Wanted, Search, Prices, News, Profile |
| Ctrl + F / Ctrl + K | Search for a model |
| Ctrl + N | Add a watch manually |
| Ctrl + L | Import from a link |
| Ctrl + , | Settings |

The system shortcut helper (Search + / on ChromeOS, Meta + / on Android) lists all of them. You can also share a product page from a browser to Watch-Watcher to import it.

Stack: Kotlin 2.4, AGP 9.5, Compose BOM 2026.12 (Material 3 1.5 Expressive, adaptive navigation suite), Navigation (type-safe routes), Room, DataStore, WorkManager, OkHttp, kotlinx.serialization, Jsoup, Coil 3 and Firebase Messaging. Minimum Android 8.0, target Android 17.

## Connecting price, video and push sources

The app works without any keys. Manufacturer specs, official brand prices, shop websites (including Henne Jewelers), pinned shop pages, news and reviews need none. Optional keys go in **Settings**. They stay on the device and are excluded from cloud backup.

| Source | Where to get it | Unlocks |
| --- | --- | --- |
| SerpApi | [serpapi.com](https://serpapi.com/) (free tier available) | Google Shopping results, limited to the reputable shops on your list (marketplace sellers are dropped) |
| YouTube Data API v3 | [Google Cloud console](https://console.cloud.google.com/apis/library/youtube.googleapis.com) | Video reviews inside the app |

### Firebase Cloud Messaging (optional)

Background checks already create notifications on the device. For server-sent push:

1. Create a Firebase project and add an Android app with package `com.watchwatcher.app` (and `com.watchwatcher.app.debug` for debug builds).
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

The default address is `catalog/watches.json` on this repository's `main` branch, read through raw GitHub. **While the repository is private, or before the file is on `main`, the app can't download it**: "Update now" says so, and the app keeps using the bundled catalog. To use your own catalog, host the file anywhere public (a public repo, GitHub Pages or a gist) and paste its URL in Settings → Watch database.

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

To retire a duplicate, remove it from `watches` and list it under `merged`, old id → the id that replaces it: `"merged": { "brew-metric-star-chronograph-watch": "brew-metric-star-chronograph" }`. Watches in people's collections and price trackers linked to the old entry move to the one kept, and the old entry disappears from search. A unit test fails if the bundled file lists one watch twice (one name extending another's for the same reference, or two entries for one product page).

## Project layout

```
app/src/main/java/com/watchwatcher/app/
  data/catalog       bundled + remote catalog, search, nicknames, suggestions, At a glance summaries
  data/specs         manufacturer sites, sitemap discovery, structured-data + spec-table extraction
  data/price         shop directory and preferred dealer, marketplace blocking, price sources, deal detection
  data/news          RSS/Atom parsing, feeds, classification
  data/reviews       publication reviews (Google News + WordPress APIs)
  data/video         YouTube
  data/backup        Google sign-in and the backup in the app's Google Drive folder
  data/accuracy      accuracy checks against network time, rate and verdict
  data/report        the insurance report PDF
  widget             the home screen widgets (Glance)
  notifications      channels, deep links, FCM
  work               periodic price/news/catalog/reminder/backup workers
  ui/…               Compose screens (Material 3 Expressive), adaptive navigation, Wanted and Profile tabs, Compare
```

Prices, reviews, news and videos belong to their publishers. The app links to the original source. Check each site's terms before using its data commercially.
