# Google Play listing and form answers

Everything to type into Play Console for Watch-Watcher. The pictures are in this folder; to redraw
them, see [PUBLISHING.md](../../PUBLISHING.md#redrawing-the-store-pictures).

## Store listing (Grow users → Store presence → Main store listing)

**App name** (30 characters max)

    Watch-Watcher

**Short description** (80 characters max)

    Track your watch collection, follow prices and read watch news in one app.

**Full description** (4,000 characters max)

    Watch-Watcher is a home for your wristwatches: the ones you own, the ones you want, and what they cost today.

    YOUR COLLECTION
    • Add watches from a database of more than 2,000 current models, with specs and official photos
    • Record serial numbers, box and papers, certificates, where you bought each watch and what you paid
    • See your collection's value, which watches you wear most, and when each one is due for a service
    • Check a watch's accuracy in seconds per day against network time
    • Keep receipts and warranty cards with each watch, with a reminder before a warranty ends
    • Make an insurance report as a PDF, with photos, serial numbers and values

    WANTED LIST AND PRICES
    • Keep a Wanted list and follow the price of any watch
    • Prices come from authorized dealers, brand stores and established pre-owned dealers — no auction or marketplace listings
    • Get a notification when a watch drops in price, goes on sale or reaches your target
    • Choose your preferred dealer, and compare two watches side by side

    SEARCH, REVIEWS AND NEWS
    • Search by brand, model, reference number or nickname, and filter by size, movement and material
    • Read reviews from respected watch publications and open video reviews
    • Follow new releases, reviews, auctions and industry news in the News tab
    • New releases from brands that sell direct are added to the database automatically

    MADE FOR ANDROID
    • Material 3 Expressive design with light and dark themes and several color palettes
    • Home screen widgets in three sizes
    • Works on phones, tablets and larger screens

    PRIVATE BY DESIGN
    No account, no ads and no tracking. Your collection stays on your phone.

    Watch-Watcher is independent and isn't affiliated with, or endorsed by, any watch brand, shop or publication. Brand names, product photos, prices, reviews and news belong to their owners.

**Graphics**

| Field | File |
|---|---|
| App icon (512 × 512) | `icon-512.png` |
| Feature graphic (1024 × 500) | `feature-graphic.png` |
| Phone screenshots (1080 × 1920) | `phone-1.png` … `phone-6.png`, in that order |

**Category** (Store settings): App · Lifestyle. Tags, if asked: Collecting, Shopping.

**Contact details** (Store settings): email `trialbycombatindustries@gmail.com` (shown publicly). Website, optional: `https://github.com/asmello44-svg/Watch-Watch`.

## App content (Policy and programs → App content)

**Privacy policy**

    https://github.com/asmello44-svg/Watch-Watch/blob/main/docs/privacy-policy.md

**App access:** All functionality is available without special access. (There's no sign-in in the Play version.)

**Ads:** No, my app does not contain ads.

**Content rating** (IARC questionnaire)
- Email: `trialbycombatindustries@gmail.com`. Category: **All other app types**.
- Violence, fear, sexuality, language, controlled substances, crude humor, gambling: **No** to every question.
- Do users interact or exchange content with each other? **No.**
- Does the app share the user's current physical location with other users? **No.**
- Does the app allow users to purchase digital goods? **No.**
- Does the app give unrestricted access to the internet, such as a web browser? **No.** (Links open in the phone's own browser.)
- Expected result: Everyone / PEGI 3.

**Target audience and content:** ages **18 and over** only. The app isn't designed for children, and choosing 18+ keeps it out of the Families program rules. "Could your store listing unintentionally appeal to children?" **No.**

**News apps:** Is your app a news app? **No.** (Collecting and price tracking are its main purpose; the News tab links to other publications' stories.)

**Data safety**
- Does your app collect or share any of the required user data types? **No.**
- Is all of the user data collected by your app encrypted in transit? **Yes** (every connection uses HTTPS).
- Do you provide a way for users to request that their data be deleted? Not asked when nothing is collected. If it is: data lives only on the phone, and uninstalling the app or clearing its storage deletes it.

  Why "No" is right: Google counts data as collected when it leaves the phone for the developer or a third party. Watch-Watcher has no server, account or analytics. It sends watch names and reference numbers to shops, brand sites and news feeds to get prices, specs and stories, and those requests contain nothing about the person. Firebase push messaging is switched off in the Play version (there's no `google-services.json`). If you later add sign-in, Firebase, analytics or crash reporting, update this form before releasing that version.

**Government apps:** No. **Financial features:** none. **Health apps:** No.

**Advertising ID:** the app doesn't use it. Answer **No**.
