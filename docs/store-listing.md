# Store listing and submission pack

Owner-ready Google Play Store and F-Droid submission material for **Nostos**
(`page.nostos.app`), for issues #37 (store listing, graphics and submission
pack) and #39 (F-Droid free-software preparation). Facts below match the code
at this branch: `minSdk` 26, `targetSdk` 36, `compileSdk` 37.2,
`versionCode` default `1`, `versionName` default `0.1.0` (the release workflow
supplies the tag version), GPL-3.0-or-later, no Google Play Services and no
proprietary dependencies.

All listing text is in `fastlane/metadata/android/`. That layout is read by
both `fastlane supply` (Google Play) and F-Droid.

## 1. Store listing copy and limits

Character counts were measured on the exact file contents, without a trailing
newline.

| Locale | File | Characters | Limit | Status |
| --- | --- | ---: | ---: | --- |
| `en-US` | `title.txt` | 6 | 30 | OK |
| `en-US` | `short_description.txt` | 62 | 80 | OK |
| `en-US` | `full_description.txt` | 1588 | 4000 | OK |
| `sv-SE` | `title.txt` | 6 | 30 | OK |
| `sv-SE` | `short_description.txt` | 62 | 80 | OK |
| `sv-SE` | `full_description.txt` | 1623 | 4000 | OK |

| Locale | Title | Short description |
| --- | --- | --- |
| `en-US` | Nostos | Read, listen, and keep your notes offline, synced with Nostos. |
| `sv-SE` | Nostos | Läs, lyssna och spara anteckningar offline, synkat med Nostos. |

Full descriptions cover EPUB and PDF reading, highlights and margin notes,
audiobooks with chapters, sleep timer, 30-second clips and Android Auto, quick
capture, share target, offline photo quotes, ISBN scanning, offline search
across books, notes and topics, the To read list, self-hosted Nostos servers
and existing Nostos Cloud accounts, GPL-3.0 free software, and zero ads,
trackers, telemetry or Google Play Services.

**Google Play Payments check:** the listing files contain zero price, plan,
subscription, trial, checkout, purchase or upgrade language. The Swedish copy
uses the app's own Swedish terms (`Markeringar`, `Anteckningar`, `Ämnen`,
`Ljudböcker`, `Fotocitat`, `Snabbanteckning`, `Att läsa`) and contains no
payment terms (`pris`, `köp`, `abonnemang`, `prenumerera`, `betalning`).

Initial release notes are in `en-US/changelogs/1.txt` and
`sv-SE/changelogs/1.txt`. The `1.txt` file maps to `versionCode` 1.

## 2. Graphics and screenshots

Every generated file is ready for owner approval. All graphics were visually
inspected and checked with ImageMagick `identify`.

| Asset | Files | Dimensions | Format |
| --- | --- | --- | --- |
| App icon | `en-US/images/icon.png`, `sv-SE/images/icon.png` | 512 × 512 | 8-bit RGBA PNG (32-bit), rounded corners, rendered from `brand/app-icon.svg` |
| Feature graphic | `en-US/images/featureGraphic.png`, `sv-SE/images/featureGraphic.png` | 1024 × 500 | 8-bit TrueColor RGB PNG, no alpha channel (opaque) |
| Phone screenshots | `en-US/images/phoneScreenshots/`, `sv-SE/images/phoneScreenshots/` | 412 × 915, 360 × 780, 360 × 800 | 8-bit sRGB PNG, every file at least 360 px wide |
| 10-inch screenshots | `en-US/images/tenInchScreenshots/`, `sv-SE/images/tenInchScreenshots/` | 900 × 1200 | 8-bit sRGB PNG |

Feature graphic design: warm paper `#F6F2EA`, `#E4DDD2` hairline frame and
divider, forest green `#293E32` mark and accent rule, `Nostos` in Newsreader
Semibold `#1D2620`, tagline and subtitle in Hanken Grotesk, and two rounded,
soft-shadowed phone previews on the right.

- English: mark + `Nostos`, `Read, listen, and keep what matters.`,
  `Offline-first for your library.`, previews from `home-light.png` and
  `player-light.png`.
- Swedish: mark + `Nostos`, `Läs, lyssna och spara det viktiga.`,
  `Offline-först för ditt bibliotek.`, previews from `home-sv-light.png` and
  `player-sv-light.png`.

Phone screenshot mapping (source files in `android/screenshots/`):

| Locale | Listing file | Source |
| --- | --- | --- |
| `en-US` | `1_home.png` | `home-412-light.png` |
| `en-US` | `2_library.png` | `library-412-light.png` |
| `en-US` | `3_book.png` | `book-412-light.png` |
| `en-US` | `4_player.png` | `player-light.png` |
| `en-US` | `5_notes.png` | `notes-light.png` |
| `en-US` | `6_capture.png` | `capture-note-light.png` |
| `sv-SE` | `1_home.png` | `home-sv-light.png` |
| `sv-SE` | `2_library.png` | `library-sv-light.png` |
| `sv-SE` | `3_player.png` | `player-sv-light.png` |
| `sv-SE` | `4_downloads.png` | `downloads-sv-light.png` |
| `sv-SE` | `5_book.png` | `book-light.png` |
| `sv-SE` | `6_notes.png` | `notes-light.png` |

The Swedish listing uses all four existing Swedish phone renders
(`home-sv-light`, `library-sv-light`, `player-sv-light`,
`downloads-sv-light`) and two existing English renders for the remaining
slots. A fifth Swedish image, `library-sheet-sv-light.png`, is a bottom-sheet
state; no Swedish book, notes or capture screenshots exist in
`android/screenshots/`.

Tablet screenshots `1_home.png`, `2_library.png` and `3_notes.png` come from
`home-tablet-light.png`, `library-tablet-light.png` and
`notes-tablet-dark.png`. Only three `*-tablet-*.png` renders exist; if Play
Console demands a fourth tablet screenshot for a device type, render one more
tablet state before uploading.

## 3. Privacy policy for the Android app

Draft text ready to publish at `https://nostos.page/privacy` and to enter as
the Play Console privacy policy URL. Effective 23 December 2026.

> **Nostos for Android — Privacy Policy**
>
> Nostos for Android (`page.nostos.app`) is free software under GPL-3.0. It is
> a reading, listening and note-keeping app that syncs with a Nostos server
> that you choose: either your own self-hosted server or an existing Nostos
> Cloud account at `https://app.nostos.page`. This policy explains what the
> app stores and sends.
>
> **Data on your phone.** The app stores your library details, downloaded
> EPUB, PDF and audiobook files, highlights, notes, topics, photo quotes, your
> To read list, reading and listening positions, download settings, display
> preferences and your chosen server address and phone name in app-private
> storage (`nostos.db`, `nostos-capture.db` and app files). The pairing token
> is encrypted with AES-256-GCM under a key in the Android Keystore and kept in
> `noBackupFilesDir`. The app disables Android backup and device transfer, so
> this data does not leave your phone in a system backup. You can remove all
> local data in the app with **Settings → Unpair this phone**; uninstalling the
> app also removes it.
>
> **Server communication.** The app talks only to the server you choose. When
> you pair, the app opens that server's `/pair` page in a browser tab (the app
> never sees your password) and sends your chosen phone name, a generated
> device public key and pairing requests. After pairing, the app sends and
> receives your library, notes, highlights, topics, quotes, reading list,
> reading and listening positions, device name and file downloads or uploads
> that you start, using the server's `/mobile/v1` routes. HTTPS is the default.
> Plain HTTP is allowed only for private-network addresses after a clear
> warning; certificates are validated and never bypassed. If you use a
> self-hosted server, its owner controls that server's data and retention. If
> you use Nostos Cloud, Nostos Cloud stores the same library data for your
> account.
>
> **Optional Open Library lookup.** When you scan an ISBN barcode or tap
> **Look up ISBN**, the app sends that ISBN in an HTTPS request to Open Library
> (`https://openlibrary.org/api/books`) to fetch book title, author, publisher
> and page-count metadata. No account, device identifier or note is sent. The
> lookup is optional and does not run for any other action.
>
> **Camera and photo quotes.** The app asks for camera permission only when
> you choose a photo quote or an ISBN barcode scan. A photo quote image is
> decoded and read on your phone with the bundled Tesseract text-recognition
> models. A temporary image stays in the app's private cache. If you select the
> quote yourself, only the text you choose to save is synced, as a note. If you
> instead tell Nostos what to keep, the text of the page and your words go to
> your Nostos server and the AI service it uses, which find the passage. The
> image itself is sent there only if you allowed that and no ebook in your
> library holds the page. Nostos does not store it. The choice is off at first
> and stays under **Settings → Read page photos with AI**. Barcode scanning uses CameraX and ZXing on the phone; camera
> frames are not stored or uploaded. The ISBN is used locally and, if you scan
> or look it up, sent to Open Library as described above.
>
> **Microphone.** The app asks for microphone permission only when you tap the
> microphone in Ask Nostos or **Speak** for a photographed page. The recording
> goes to your Nostos server to be written out as text, and is deleted from the
> phone.
>
> **No ads, analytics or trackers.** The app has no advertising, no analytics,
> no telemetry, no crash-reporting SDK, no Google Play Services, no Firebase
> and no advertising identifier. We do not sell or share your data with third
> parties. The only network destinations are your chosen Nostos server, the
> optional Open Library ISBN lookup, and GitHub for app updates.
>
> **App updates.** If you installed the app from GitHub, it asks GitHub
> (`api.github.com`) for a newer version when it starts, at most once every 12
> hours, and when you check for updates in its settings. GitHub receives your IP
> address and the app's version number, but no account, library or notes. If you
> choose to update, the app downloads the new version from GitHub.
>
> **Your choices and deletion.** **Settings → Unpair this phone** removes
> books, notes, changes, token and keys from the phone; the app warns you first
> if unsynced changes would be lost. Downloaded files can be removed in
> **Downloads and storage** without removing notes or progress. To delete
> server data, delete your account or data on your self-hosted server, or, for
> Nostos Cloud, sign in at `https://app.nostos.page` and use the account
> settings there. You can revoke a paired phone token in Nostos under
> **Settings → Devices**.
>
> **Children.** Nostos is not directed to children and collects no personal
> information from children.
>
> **Changes and contact.** We will update this page when the app's data
> practices change. Questions or requests: open an issue at
> `https://github.com/Christian-Gennari/nostos-mobile/issues` or use the
> contact details on `https://nostos.page`.

## 4. Google Play Data Safety form

Complete the form as follows. Re-check the Play Console wording at submission
because Google changes the labels regularly.

**Overview**

| Question | Answer |
| --- | --- |
| Does your app collect or share any of the required user data types? | **Yes** |
| Is all of the user data collected by your app encrypted in transit? | **Yes** — HTTPS/TLS for Nostos Cloud and public servers. Plain HTTP is an explicit, warned option only for private-network self-hosted servers; disclose that exception here if the form offers a notes field. |
| Does your app provide a way for users to request that their data be deleted? | **Yes** |
| Has your app been independently validated against a global security standard? | **No** |
| Is your app a government app? | **No** |
| Is your app a news app? | **No** |
| Does your app target children? | **No** |

**Data types**

| Category | Data type | Collected | Shared | Required or optional | Purpose | Notes |
| --- | --- | --- | --- | --- | --- | --- |
| Personal info | User IDs | Yes | No | Required | App functionality | Opaque account id from `/mobile/v1/account` when the server supports accounts; stored locally and used for sync. |
| Personal info | Other info | Yes | No | Required | App functionality | User-chosen phone name/device label sent to the chosen server for device pairing. |
| Files and docs | Files and docs | Yes | No | Optional | App functionality | EPUB/PDF files the user explicitly shares to Nostos and book files uploaded to the chosen server. Downloaded book files are received from the server. |
| Photos and videos | Photos | Yes | No | Optional | App functionality | Off by default. One photographed book page, sent to the chosen server and its AI service only when the user allowed it and no ebook holds the page. Not stored. Otherwise photos are processed on-device. |
| Audio files | Voice or sound recordings | Yes | No | Optional | App functionality | Spoken words for Ask Nostos or a photographed page, sent to the chosen server to be transcribed. |
| App activity | Other user-generated content | Yes | No | Required | App functionality | Highlights, notes, topics, photo quote text, To read list entries and collection membership synced with the chosen server. |
| App activity | Other actions | Yes | No | Required | App functionality | Reading/listening positions, library sync state and download state synced with the chosen server. |
| Device or other IDs | Device or other IDs | Yes | No | Required | App functionality | Generated pairing public key, pairing id and opaque device token used to pair and authenticate this phone with the chosen server. No advertising ID. |

**Data types NOT collected or shared** (mark none): Location; Financial info;
Health and fitness; Messages; Calendar;
Contacts; Web browsing history; App info and performance (crash logs,
diagnostics, other performance data); Installed apps.

**Deletion**

- In-app: **Settings → Unpair this phone** deletes books, notes, changes,
  token and keys on the phone. The app warns before discarding unsynced
  changes.
- Self-hosted server: the user deletes account data on their own server.
- Nostos Cloud: delete the account or data in the Cloud account settings at
  `https://app.nostos.page`.
- Play Console data deletion URL field: enter `https://app.nostos.page`
  (owner: confirm the exact account-deletion path on the Cloud app before
  submitting the form).

**Data safety notes for the reviewer**

- No ads, analytics, crash-reporting or attribution SDKs are present.
- Only `https://app.nostos.page` (Nostos Cloud) and the user-entered server
  address receive user data; `https://openlibrary.org/api/books` receives only
  an ISBN when the user explicitly scans or looks it up.
- Camera permission is used for barcode scanning and page photos. Camera frames
  stay on the device; a page photo is sent only as described above.
- Microphone permission is requested only when the user taps to speak.
- The app never requests location, contacts, storage or advertising-ID
  permissions.

## 5. Permissions and foreground service declarations

Exact permissions in `android/src/main/AndroidManifest.xml`:

| Permission | Why the app needs it | Play Console note |
| --- | --- | --- |
| `android.permission.INTERNET` | Sync with the chosen Nostos server, download books, optional Open Library ISBN lookup. | Core functionality. |
| `android.permission.ACCESS_NETWORK_STATE` | Detect connectivity for offline-first sync, Wi-Fi-only downloads and retry scheduling. | Core functionality. |
| `android.permission.FOREGROUND_SERVICE` | Run audiobook playback in a foreground service. | Pair with the `mediaPlayback` declaration below. |
| `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Android 14+ foreground service type for audiobook playback. | Declare the `mediaPlayback` type in Play Console. |
| `android.permission.WAKE_LOCK` | Keep the CPU awake during active audiobook playback and background downloads. | Core functionality. |
| `android.permission.CAMERA` | Optional photo quote OCR and ISBN barcode scanning; never used in the background. | Runtime prompt only on user action. Camera is declared `required="false"` (`android.hardware.camera.any`). |
| `android.permission.RECORD_AUDIO` | Optional spoken words for Ask Nostos and photographed pages; never used in the background. | Runtime prompt only on user action. |

No storage, notification, location, contacts or advertising-ID permissions
are requested. File access uses the system picker and `FileProvider`.

**Foreground service declaration (`mediaPlayback`)**

- Service: `page.nostos.app.player.NostosAudioService`.
- Manifest attributes: `android:foregroundServiceType="mediaPlayback"`,
  `android:permission="android.permission.BIND_MEDIA_BROWSER_SERVICE"`,
  `android:exported="true"`.
- Intent filters: `androidx.media3.session.MediaLibraryService`,
  `android.media.browse.MediaBrowserService` and
  `android.media.action.MEDIA_PLAY_FROM_SEARCH`.
- Use case description for the Play Console declaration: *Plays audiobooks
  that the user starts from the app or Android Auto. Playback continues in the
  background with a media notification, lock-screen and Bluetooth controls.
  The service stops when playback ends or the user pauses/stops. It is not
  started at boot and never starts without a user action.*
- Data used: downloaded audiobook files and playback position only.

**Android Auto**

- `NostosAudioService` carries
  `<meta-data android:name="com.google.android.gms.car.application"
  android:resource="@xml/automotive_app_desc" />`.
- `res/xml/automotive_app_desc.xml` declares `<uses name="media" />`.
- Play Console: complete the Android Auto / media app declaration under
  **Advanced settings → Android Auto** (or the current equivalent) for media
  browsing and playback. No Automotive App Library dependency or Google Play
  Services library is included; the `com.google.android.gms.car.application`
  metadata name is only the platform Android Auto contract marker.

## 6. App access instructions for the Play reviewer

Paste the text below under **App content → App access**. Replace
`DEMO_SERVER_URL` with the HTTPS URL of the dedicated demo Nostos server, for
example `https://demo.nostos.page`.

> **App access:** The app requires a Nostos server to sync a library. For
> review, use our dedicated demo server at `DEMO_SERVER_URL`. No account,
> password or payment is needed.
>
> 1. Install and open Nostos.
> 2. Tap **Use my own server**.
> 3. Enter `DEMO_SERVER_URL` and tap **Continue**. The app checks the server
>    and opens the pairing screen.
> 4. Keep or change the phone name and tap **Get pairing code**.
> 5. A browser tab opens the server's pairing page with the code filled in.
>    Tap **Approve** on that page. No login or payment is required.
> 6. Return to the app. It completes pairing and starts syncing the demo
>    library (public-domain EPUB, PDF and audiobook samples).
> 7. Open **Library** to browse books, open one to read or listen, highlight
>    text, add a note, and use **Capture** for a quick note or photo quote.
>    Turn on airplane mode to verify offline reading, notes and search.
> 8. To test optional camera features, allow camera permission when prompted.
>    Camera and photo features are optional.

**Owner checklist before submission (provision the demo server):**

- [ ] Deploy a dedicated Nostos server (self-hosted, no accounts) at the HTTPS
      address used for `DEMO_SERVER_URL`, with a valid certificate and no
      redirect to a login or checkout.
- [ ] Confirm `/pair?code=...&return=app` approves a phone in one tap without an
      account and returns to the app; confirm no pricing, plan or checkout
      content appears on `/pair` or any page reachable from it.
- [ ] Seed the library with public-domain EPUB, PDF and audiobook files and a
      few sample highlights/notes so every tab shows content.
- [ ] Keep the demo server online for the whole review period and monitor it.
- [ ] Test the complete flow on a clean device install of the release bundle
      from a browser tab, including airplane-mode reading and dictation-free
      input.
- [ ] Replace `DEMO_SERVER_URL` in the pasted instructions and in any review
      notes.

## 7. Google Play Payments policy audit

Scope checked: `android/src/main/res/values/strings.xml`,
`android/src/main/res/values-sv/strings.xml`, all Kotlin files under
`android/src/main/kotlin/` and `shared/src/`, all store listing files under
`fastlane/metadata/android/`, and the screenshots copied for the listing.

Findings:

- **No checkout or billing in the app.** No Play Billing library, no billing
  permission, no in-app purchase, subscription, trial, plan, price, upgrade
  button or checkout link. `releaseRuntimeClasspath` has no `billing`,
  `play-services`, `gms`, `firebase` or `mlkit` artifact.
- **No payment wording.** A case-insensitive search across English and Swedish
  string resources and all listing files for payment terms (`price`, `plan`,
  `subscription`, `trial`, `purchase`, `checkout`, `billing`, `upgrade`,
  `stripe`, `paddle`, Swedish `pris`, `köp`, `abonnemang`, `prenumerera`,
  `betalning`, `uppgradera`) returns zero matches. Store copy and screenshots
  show no prices.
- **Pairing Custom Tab carries the return marker.** `PairingGateway.kt` builds
  the pairing page URL as
  `"${originUrl.trimEnd('/')}/pair?code=...&return=app"` in `pairingPageUrl`.
  `PairingBrowser.kt` opens that URL in a Custom Tab, falling back to a plain
  browser `ACTION_VIEW` intent. This applies to both Nostos Cloud
  (`https://app.nostos.page`, from `NostosCloud.kt`) and self-hosted servers.
  The Cloud `/pair` page must therefore suppress pricing, plan and checkout UI
  when `return=app` is present, because pages opened from the app count under
  Google Play's Payments policy.
- **Play Console owner verification:** before submission, pair with Nostos
  Cloud from a release build and confirm that the `/pair?code=...&return=app`
  page shows only the approval flow, with no link to plans, pricing, checkout
  or an upgrade path. Confirm the same for the demo server. Re-read Google
  Play's Payments policy and Reader app policy at submission time.
- **External destinations.** The only app-built URLs are the chosen Nostos
  server origin and the optional ISBN lookup at
  `https://openlibrary.org/api/books`. Neither is a payment destination.
  `NostosCloud.kt` holds the single Cloud origin constant.
- **Listing classification.** Nostos is a reader app for content the user
  reads or listens to from their own server or existing Cloud account. It
  does not sell digital content, subscriptions or access, and the listing must
  not add sign-up offers, pricing or checkout links.

## 8. F-Droid and free-software audit (#39)

**APK dependency info disabled.** `android/build.gradle.kts` now contains:

```kotlin
dependenciesInfo {
    includeInApk = false
    includeInBundle = false
}
```

This prevents Android Gradle Plugin from embedding the encrypted
`DependencyInfoBlock` in the APK/AAB. F-Droid's scanner treats that block as a
non-free blob; disabling it keeps the APK free-software clean and remains valid
for Google Play (the block is only an AGP dependency metadata block, not a
Play requirement).

**Release dependency check.** Command run from the worktree with the local
low-memory Gradle recipe:

```sh
export JAVA_HOME=/home/dev/.jdks/temurin-17 ANDROID_HOME=/home/dev/Android/Sdk
/home/dev/.local/bin/lg run --mem 3G -- ./gradlew --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx1400m -Dfile.encoding=UTF-8" \
  -Pkotlin.compiler.execution.strategy=in-process \
  :android:dependencies --configuration releaseRuntimeClasspath
```

Result: `BUILD SUCCESSFUL` (1 actionable task executed). The report has 1,611
lines. Filtering it with

```sh
grep -niE "com.google.android.gms|com.google.firebase|play-services|mlkit|billing|ads" deps-release.txt
```

returns **zero matches**. The release runtime graph contains no
`com.google.android.gms`, `com.google.firebase`, `play-services`, ML Kit,
billing or ads artifacts.

**License and free-software status.**

- App code is GPL-3.0-or-later (`LICENSE`, `README.md`). The Nostos name and
  logo are covered by the Nostos trademark policy referenced in `README.md`.
- No Google Play Services, Firebase, analytics or proprietary SDKs.
- Third-party libraries are free software: Readium Kotlin toolkit
  (BSD-3-Clause), Media3/ExoPlayer (Apache-2.0), Ktor (Apache-2.0), Room (Apache-2.0),
  Tesseract4Android (Apache-2.0), ZXing core (Apache-2.0), CameraX (Apache-2.0),
  Coil (Apache-2.0) and pdf.js (Apache-2.0). `pdfiumandroid` is debug-only and
  not in the release graph.
- Android Auto support uses only the platform media-service contract and
  `res/xml/automotive_app_desc.xml`; it does not pull in a Google Play Services
  library.

**F-Droid layout.** Fastlane metadata follows the layout F-Droid reads:
`fastlane/metadata/android/<locale>/title.txt`, `short_description.txt`,
`full_description.txt`, `changelogs/<versionCode>.txt` and
`images/{icon.png,featureGraphic.png,phoneScreenshots,tenInchScreenshots}`.
Locales present: `en-US` and `sv-SE`.

**Reproducible build notes.**

- `dependenciesInfo` is disabled for APK and bundle outputs so no encrypted
  dependency metadata block is added.
- Versions are pinned in `gradle/libs.versions.toml` with the Gradle wrapper
  and Kotlin/AGP versions committed in the repository.
- F-Droid normally builds and signs with its own key, so users cannot switch
  between F-Droid and another channel without reinstalling (documented in
  `docs/release.md`). F-Droid buildserver reproduction still requires its own
  build verification after 1.0 (#39 is a post-1.0 tracking issue and is not
  closed by this preparation).
- Release APK verification:
  `./gradlew :android:assembleRelease :android:verifyReleaseBaselineProfile`
  passed and verified that `android-release-unsigned.apk` packages
  `assets/dexopt/baseline.prof` and `baseline.profm`. A byte scan of that APK
  finds **no `DependencyInfoBlock`** and no `com.google.android.gms` /
  `com.google.firebase` strings. The unsigned APK has no APK Signing Block;
  repeat the `DependencyInfoBlock` check on the signed release APK produced by
  the release workflow (`apksigner verify --verbose` plus a signing-block
  scan).
