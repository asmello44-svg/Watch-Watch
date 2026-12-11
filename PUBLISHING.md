# Publishing Watch-Watcher on Google Play

A checklist from a new developer account to a public app. The answers to type into Play Console,
and the store pictures, are in [docs/play-store](docs/play-store/listing.md).

## 0. Keep the upload key safe

The Play version is signed with an **upload key**: `watch-watcher-upload-key.jks`, its password and
the alias `upload`. Every future update must be signed with it.

- Keep the key file and the password together somewhere private and backed up, such as your own
  Google Drive. Never put them in this repository: `.gitignore` already leaves out `*.jks` and
  `keystore.properties`.
- If it's ever lost or leaked, Play Console can reset it (Test and release → App integrity → Request
  upload key reset). Google keeps the key that signs the app on people's phones (Play App Signing),
  so a lost upload key doesn't lose the app.

## 1. Create a developer account

1. Go to [play.google.com/console/signup](https://play.google.com/console/signup) and sign in with
   the Google account that should own the app.
2. Choose **Yourself** (a personal account), pay the one-time US$25 fee, and complete Google's
   identity verification. It can take a few days.
3. Add `trialbycombatindustries@gmail.com` as the contact email shown on the store listing.

Personal accounts created after November 13, 2023 must run a **closed test with at least 12 testers
for 14 days in a row** before the app can go public (step 4).

## 2. Create the app

1. In Play Console, **Create app**: name **Watch-Watcher**, default language English (United States),
   **App**, **Free**. Accept the declarations.
2. Work through the **Dashboard → Set up your app** tasks using
   [docs/play-store/listing.md](docs/play-store/listing.md): privacy policy, app access, ads,
   content rating, target audience, news apps, data safety, government apps, financial features,
   health, then the store listing with the pictures from `docs/play-store/`.

The privacy policy link only works once this branch is merged into `main`.

## 3. Build the app bundle (only for later updates)

The first `app-release.aab` was built and sent with the key. To build a new one on a computer:

1. Put the key file anywhere outside the repository, and create `keystore.properties` in the
   project folder:

        storeFile=/full/path/to/watch-watcher-upload-key.jks
        storePassword=the password
        keyAlias=upload
        keyPassword=the password

2. Raise `versionCode` by one (and `versionName` as you like) in `app/build.gradle.kts`. Play refuses
   a bundle whose `versionCode` it has seen before.
3. Run `./gradlew :app:bundleRelease`. The bundle is `app/build/outputs/bundle/release/app-release.aab`.

Without `keystore.properties` the build still works but the bundle is unsigned, and Play won't take it.

## 4. Closed test: 12 testers for 14 days

1. **Test and release → Testing → Closed testing → Create track** (or use the ready-made "Alpha").
2. **Create new release.** Play App Signing is on by default: keep "Google-generated key". Upload
   `app-release.aab`, add release notes, save, and send it for review.
3. **Testers:** add at least 12 people by Gmail address (or a Google Group), then share the
   opt-in link with them. Each tester opens the link, taps **Become a tester**, and installs
   Watch-Watcher from Google Play.
4. Keep at least 12 testers opted in for 14 days in a row. Ask them to open the app now and then and
   to send feedback; Google asks about the test when you apply for production.

Testers install the Play version (`com.watchwatcher.app`). It sits alongside the preview app you
installed from Claude (`com.watchwatcher.app.debug`) rather than replacing it, and their data is separate.

## 5. Go public

1. After 14 days, **Dashboard → Apply for production** and answer the questions about your test.
   Google usually replies within 7 days.
2. Once approved: **Test and release → Production → Create new release**, add the same bundle from
   the library (or a newer one), choose countries, and send it for review.

## 6. Afterwards

- **Updates:** step 3, then a new release on the production track.
- **Google sign-in (Drive backup)** is hidden in the Play version. To bring it back:
  1. In Google Cloud (see the README's *Back up with Google*), publish the consent screen.
  2. Add an Android OAuth client for package `com.watchwatcher.app` with the **app signing key**
     SHA-1 from Play Console (Test and release → App integrity → App signing).
  3. Set `GOOGLE_SIGN_IN` to `"true"` in the `release` block of `app/build.gradle.kts`.
  4. Update the Data safety form: Drive backup sends the user's collection to their own Google Drive.
- **Android developer verification:** Google is starting to require every Android app to come from
  a verified developer, even outside Play (four countries since September 2026, worldwide in 2027).
  A verified Play Console account already covers apps you publish on Play.

## Redrawing the store pictures

1. `WATCHWATCHER_STORE_ASSETS=1 ./gradlew :app:testDebugUnitTest --tests '*AppScreenshotTest*play store*' -Proborazzi.test.record=true`
   draws the app screens and icon into `app/build/outputs/store/`.
2. `python3 tools/play_store_graphics.py` adds the captions and frames and writes `docs/play-store/`
   (needs Pillow).

Captions are in `tools/play_store_graphics.py`.
