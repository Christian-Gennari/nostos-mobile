# Spike: PDF text selection and highlights (#7)

Date: 2026-12-22. Question: can the app select text in a PDF and make a
highlight that the Nostos web reader shows on the same words, and the reverse?
Should this be in 1.0 or after?

## Answer

**Yes, with route (d), pdf.js in a WebView.** pdf.js is the web reader's own
engine, so its text layer, line boxes and web format agree with the web reader
by construction. In Chromium, the Playwright harness compared our copy of the
rect rules with the real `PdfAnnotationManager` for all 70 reference
highlights: 70/70 exact. The reference highlights also round-trip through the
same pdf.js text layer in Chromium: 70/70 found and same words both ways,
70/70 words read back under the stored rectangles, and rect-area overlap
(IoU) 1.0 (lowest and median). The Android WebView run is **not yet proven**;
the instrumented test that measures it is built but was not run.

Route (c), a PDFium binding with our own page view, is workable but does not
match the web geometry out of the box. A desktop PDFium check (pypdfium2
5.16.0, the same mapping algorithm as `PdfiumSpikeEngine`, not the Android
binding) found the same words for 68/70 highlights, read back 60/70, and
measured rect-area overlap lowest/median 0.497/0.625 (911 report),
0.497/0.664 (two-column paper), and 0.660/0.754 (synthetic): PDFium's
character boxes are glyph-tight while the web stores pdf.js line boxes, and
PDFium reverses line order on the `/Rotate 90` page, losing 2 of 4
rotated-across-line highlights. That work is real and not yet on device.

**Recommendation: route (d), pdf.js in a WebView, in 1.0, effort medium**,
conditional on the emulator run below passing. If the team keeps the native
Readium/PDFium reader for 1.0 instead, put PDF text highlights after 1.0
(route (c) is large to adapt; see the table).

## What the web format really is

Read from `Nostos.Frontend/src/app/reader/pdf-reader/pdf-annotation-manager.ts`,
`pdf-reader.component.ts`, `pdf-document-helpers.ts` and
`Nostos.Product/Services/Ruelle/RuelleSyncService.cs`, then checked by the
reference data:

- A saved PDF highlight stores `cfiRange = JSON.stringify({pageNumber, rects})`
  on the note and `selectedText` as a separate note field (with
  `sourceAnchorKind: "pdf_page"`, `sourceAnchorValue: String(pageNumber)`
  and `kind: "passage"` where it is a passage). `pageNumber` is the 1-based
  physical PDF page (`data-page-number`), not the printed page label.
- Each rect is `{left, top, width, height}` rounded with `toFixed(5)`, in
  fractions of the page's rendered box with origin top-left.
- The denominator is the `.textLayer` bounding rect, which pdf.js sizes to the
  **displayed page viewport**: the intersection of CropBox and MediaBox with
  `/Rotate` applied. It is not the MediaBox. Checked on the synthetic fixture:
  page 2 has MediaBox `[0 0 612 792]` and CropBox `[72 144 540 720]`; a glyph
  at x=72 maps to `left: 0` and the page's first line maps to `top: 0.01638`
  (of the 468x576 CropBox view), not to MediaBox-relative fractions. Rotated
  pages are measured in the displayed landscape box: pages 3 and 4 (`/Rotate
  90` and `/Rotate 270`) give tall vertical rects on the rotated text lines.
- `mergeLineRects` merges same-line `Range.getClientRects()` boxes, then
  `roundRect` rounds the merged result; that gives one rect per selected line
  for normal horizontal text (2 lines produce 2 rects; the ceiling is not a
  fixed limit per highlight, it is one per selected line).
- **Correction to the brief:** a selection across pages is **not** stored
  without rects. `captureHighlight()` returns `{status: "cross-page",
  selectedText}` and `pdf-reader.component.ts` shows "Highlights can only
  cover one PDF page at a time" and offers nothing; the selection is left in
  place and no note is saved. Notes with `rects: []` do exist for another
  reason: a page note/progress or a quote whose page is known but has no
  located geometry (`{pageNumber, yPercent: 0, rects: []}`), and quotes are
  located from the rendered text layer when their page is drawn
  (`quoteRects`, `NoteLocationCoordinator`). Server side, `pdf_page` is
  accepted as an exact device anchor when `sourceAnchorValue` is a positive
  page integer (`IsExactDevicePage` in `RuelleSyncService.cs`); the server does
  not validate or rewrite rect geometry.

## Route comparison

Primary sources: Google Maven metadata/POM/AAR manifests and
<https://developer.android.com/jetpack/androidx/releases/pdf>; Maven Central
metadata/POM/AARs and GitHub source for Readium and io.legere; JitPack POMs
and GitHub source for marain87; `Nostos.Frontend/node_modules/ngx-extended-pdf-viewer`
(`package.json`, `pdfjs-provenance.json`, `assets/`). Sizes are the committed
or published artifacts as downloaded on 2026-12-22.

| | (a) AndroidX PDF viewer `androidx.pdf` | (b) Readium PDFium adapter + own selection/overlay | (c) PDFium binding with text pages + own Compose view | (d) pdf.js in a WebView |
| --- | --- | --- | --- | --- |
| Exact version and release state | `androidx.pdf:pdf-viewer` / `pdf-viewer-fragment` / `pdf-core` / `pdf-document-service` **1.0.0-beta01**, beta (2026-08-26); no stable or RC in Maven metadata | `org.readium.kotlin-toolkit:readium-adapter-pdfium` **3.4.0**, stable release (Maven Central latest/release 3.4.0, metadata updated 2026-09-11) | `io.legere:pdfiumandroid` **2.0.3** stable used here (latest metadata `3.0.4-alpha01`, alpha) | `ngx-extended-pdf-viewer` **32.1.4**, stable npm, Apache-2.0; bundles pdf.js fork build **6.5.1534** (upstream pdf.js **6.5.438** per `pdfjs-provenance.json`) |
| minSdk | **28** (AAR manifest and `pdf-viewer/build.gradle`); API 26–27 cannot install. Full selection/text operations need SDK extension 13 (`OperationSupportedAboveSAndSdkExt13`); image selection needs extension 19 | **24** (AAR manifests); fine for minSdk 26 | **24** (AAR manifests); fine for minSdk 26 | App **26**; needs a current Android System WebView (ES modules, dynamic import, `Promise.withResolvers`, CSS `round()` or pdf.js's calc fallback). WebView version is logged by the emulator run |
| Licence (app is GPL-3.0) | Apache-2.0 (POM) — compatible | Readium BSD-3-Clause; marain87 PdfiumAndroid LICENSE is Apache-2.0 plus PDFium BSD-3-Clause — compatible | Apache-2.0 binding (POM) + PDFium BSD-3-Clause native library — compatible | Apache-2.0 (ngx-extended-pdf-viewer and pdf.js) — compatible |
| APK size cost per ABI | No `.so`; AARs total **1,775,208 bytes** (viewer 1,290,390 + core 104,554 + document-service 255,612 + fragment 124,652), same on every ABI, plus Material Components/RecyclerView/autofill deps | JitPack `com.github.marain87:PdfiumAndroid:1.9.8` AAR 9,676,733 bytes all ABIs; native `.so` per ABI: arm64 **5,090,608**, armeabi-v7a **3,398,760**, x86 **4,786,780**, x86_64 **4,757,352** bytes; plus AndroidPdfViewer/Readium classes | `pdfiumandroid` 377,258 + `-api` 44,512 bytes; `pdfiumandroid-core` 9,787,161 bytes all ABIs; native `.so` per ABI: arm64 **5,179,904**, armeabi-v7a **3,399,516**, x86 **4,776,632**, x86_64 **4,802,008** bytes; runtime also pulls Guava 33.6.0-android | No `.so`; assets same on every ABI. Full Latin+CJK set **4,753,870 bytes**: viewer 1,412,831 + worker 1,375,246 + `standard_fonts` 798,046 + `cmaps` 1,167,747. Debug subset here (no cmaps) 3,586,123 bytes |
| Text selection | Built-in viewer selection on devices with the platform PDF text APIs; `PdfDocument.getSelectionBounds(pageNumber, PointF, PointF): PageSelection`; API 26–27 no | **Not exposed.** `PdfNavigatorFragment` has no selection/decoration API; `PdfiumCore` in PdfiumAndroid 1.9.8 has render/links/bookmarks only. Needs a JNI fork (NDK) of the binding | **Yes** from binding APIs: `PdfPage.openTextPage()`, `PdfTextPage.textPageCountChars/GetUnicode/GetCharBox/GetRectsForRanges/GetBoundedText/FindStart`; selection UI is ours | **Built in**: pdf.js text layer spans and DOM Selection; same gestures/logic as the web reader |
| Character boxes | Selection bounds only (`TextSelection(text, List<PdfRect> bounds)`); no public per-character box API | Underlying `libpdfium.cr.so` exports FPDFText_CountChars/GetCharBox, but the Java binding does not. NDK wrapper needed | **Yes**: `textPageGetCharBox(i)` gives glyph-tight PDF user-space `RectF`; we convert with CropBox∩MediaBox + `/Rotate` | **Yes**: DOM `Range.getClientRects()` on text-layer spans; per-character range gives character rects; matches web rect rules exactly |
| Custom highlight overlay | `AnnotationsView` / `EditablePdfViewerFragment` draw PDF annotations (`HighlightAnnotation`) and `androidx.ink` tools; no API to feed arbitrary app fractional web rects as a simple overlay; would convert web rects to PDF highlight annotations or draw own overlay | None in Readium's PDF navigator; AndroidPdfViewer custom drawing hook only, no Readium decoration API for PDF | Ours: Compose/Canvas overlay; spike draws stored rects with `PdfiumPageView`/Canvas | Ours, reusing the web DOM/CSS highlight layer; spike `pdf-rects.js` painted 70/70 stored highlights and matched the real web `paint()` HTML 70/70 |
| 16 KB page size | No app native libraries; framework PdfRenderer handles alignment (OK) | 64-bit `libpdfium.cr.so`/`libpdfiumandroid.so` LOAD segments `0x4000` aligned (readelf); fork README says NDK updated for 16 KB in 1.9.6 | 64-bit `.so` LOAD segments `0x4000` aligned (readelf); 32-bit `0x1000` as expected | No app native libraries; WebView/renderer is the system WebView (OK) |
| No Google Play Services | Base viewer has no GMS; optional `pdf-ocr-play-services` artifact pulls `play-services-mlkit-text-recognition:19.0.1` (do not add it) | Yes (pure PDFium + AndroidX) | Yes (binding + Guava only) | Yes (system WebView, no GMS) |
| Other findings | Also needs `minCompileSdk=36`, `minCompileSdkExtension=19` AAR metadata (our compileSdk 37.2 meets it); beta APIs; API 28–32 rendering is backported but text operations remain guarded by platform SDK extension 13 | Depends on JitPack (`com.github.marain87`, not Maven Central); README calls PdfiumAndroid unmaintained and limits LCP PDFs to ~40 MB; Readium's adapter navigator only wraps page rendering | pdfiumandroid 3.0.4-alpha01 is newer but alpha; 2.0.3 stable chosen; real-device results pending | Needs WebView version check; 585-page fixture open/first page timings must be measured on the emulator; memory is a WebView risk to verify |

Route (b) would need the NDK (JNI wrappers for the text page functions), so per
the brief it is compared on paper only. Route (a) is already ruled out for
minSdk 26 by its minSdk 28 manifest.

## Fixtures

| File | Pages | Size | Licence / source | Role |
| --- | ---: | ---: | --- | --- |
| `01-911-commission-report.pdf` | 585 | 2,475,163 bytes | US Government work, public domain; GPO <https://www.govinfo.gov/content/pkg/GPO-911REPORT/pdf/GPO-911REPORT.pdf> | Large 500+ page fixture |
| `02-sidewalk-by-design.pdf` | 10 | 568,219 bytes | CC BY 4.0; arXiv:2612.35364v1 | Two-column paper with hyphenated line ends |
| `03-synthetic-rotated-crop.pdf` | 4 | 2,335 bytes | Generated by `tools/pdf-harness/make_synthetic_pdf.py` | CropBox ≠ MediaBox, `/Rotate 90`, `/Rotate 270`, line-end hyphen |

Full URLs, hashes and regeneration are in `tools/pdf-harness/fixtures/SOURCES.md`.
All fixtures are below 5 MB. The 911 report is encrypted with RC4 and an empty
user password; extraction/copying is allowed and both pdf.js and PDFium open
it without a password prompt.

## Reference data (web side, real pdf.js in Chromium)

Harness: `tools/pdf-harness/run.cjs`, Playwright 1.66.0 with Chromium
160.0.8195.19, real pdf.js build 6.5.1534 from
`ngx-extended-pdf-viewer` 32.1.4, fixed seeds 20261222 / +1 / +2, viewport CSS
scale 96/72 (1.3333), `PdfAnnotationManager` rules mirrored in
`tools/pdf-harness/web/pdf-rects.js` and checked against the real web class
for every selected highlight (70/70 exact).

Reproduce from the repository root:

```sh
PATH=/home/dev/.nvm/versions/node/v24.15.0/bin:$PATH \
  lg run --mem 4G -- node tools/pdf-harness/run.cjs
```

| Fixture | Highlights saved | Categories (count) | Scanned pages |
| --- | ---: | --- | --- |
| 911 Commission Report | 24 | across-lines 8, hyphen-line-end 5, single-line 11 | 20, 60, 100, 150, 200, 260, 320, 400, 500, 550 |
| Sidewalk paper | 24 | across-lines 5, hyphen-line-end 6, second-column 8, single-line 5 | 2–9 |
| Synthetic rotated/CropBox | 22 | single-line 6, across-lines 4, hyphen-line-end 2, rotated-single-line 6, rotated-across-line 4 | 1–4 |

All 70 highlights are in `tools/pdf-harness/reference/*.json` with
`pageNumber`, category, selected text and rounded rects; `summary.json` has
the environment, counts, hashes and parity. Every across-lines highlight has
2 rects; every hyphen-line-end highlight contains a real hyphenated word
split across lines (for example `inter-\nnational`, `report, interro-\ngation`,
`under-\ncommunicates`); the second-column highlights lie in the right column;
the rotated highlights use the vertical coordinates from the rotated page
view (including one negative-left rect on page 4 where the CropBox clips the
top of the text). The web rect-area overlap metric is pairwise intersection
area of the two rect unions divided by their union area (IoU).

A Chromium re-run of the shared route-(d) code against these reference JSONs
gave: 70/70 found, 70/70 same words, 70/70 readback, 70/70 painted, overlap
lowest 1.0 and median 1.0; 37, 37 and 32 highlight boxes were painted. The
Headless Chromium timings were 585-page open 116.2 ms / first page 190.0 ms,
10-page open 25.3 ms / first page 90.0 ms, synthetic open 6.8 ms / first page
18.7 ms. These are desktop Chromium numbers, not phone numbers.

## The debug spike in Android (`android/src/debug`)

- `PdfSpikeActivity`: debug-only host; nothing added to `src/main` or release.
  It serves `tools/pdf-harness/` (assets source folder on the debug variant
  only) at `https://appassets.androidplatform.net` through
  `WebViewClient.shouldInterceptRequest` and runs both routes.
- Route (d), WebView: loads `web/harness.html` (pdf.js 6.5.1534 +
  `pdf-rects.js` + `pdf-spike.js`), opens each fixture, finds each reference
  quote in the phone text layer, selects it, calls the web rect rules, paints
  the stored web highlight, and reads back the words under the stored rects.
- Route (c), PDFium: `PdfiumSpikeEngine` uses `io.legere:pdfiumandroid:2.0.3`
  (`debugImplementation` only), opens each fixture with `PdfiumCore`, opens
  text pages, converts glyph boxes with CropBox∩MediaBox + `/Rotate`, merges
  boxes per line, draws stored highlights with `PdfiumPageView`/Canvas, and
  reads words under the stored rects. It maps PDFium's U+FFFE dehyphenation
  marker to `- ` for matching, since PDFium joins hyphenated line ends.
- Desktop indicator only (pypdfium2 5.16.0 running the same mapping algorithm,
  not the Android binding and not the test result):

  | Fixture | Found / total | Readback same words | Overlap lowest / median |
  | --- | ---: | ---: | --- |
  | 911 Commission Report | 24/24 | 19/24 | 0.5138 / 0.6252 |
  | Sidewalk paper | 24/24 | 21/24 | 0.4970 / 0.6640 |
  | Synthetic | 20/22 | 20/22 | 0.6598 / 0.7535 |

  The two synthetic misses are the `/Rotate 90` rotated-across-line
  highlights (PDFium text order reverses the lines). Readback misses are
  edge characters whose glyph-box centre falls just outside the pdf.js rect
  (and the two rotated misses). The box height difference is the main overlap
  loss: PDFium gives tight glyph boxes while the web stores pdf.js line boxes.
  **These numbers are not yet proven on the Android binding.**
- Local build checks (2026-12-22): `:android:assembleDebug` contains the
  PDFium `.so` files as stored (uncompressed) entries; `zipalign -c -P 16 -v 4`
  reports `Verification successful` for both the debug APK and the unsigned
  release APK; the release APK has no `libpdfium*.so`, no `assets/web`,
  `assets/fixtures` or `assets/reference`, and no `PdfSpikeActivity`/
  `PdfiumSpikeEngine` class strings. Debug APK is 50,896,696 bytes and release
  APK is 9,675,524 bytes in this build (the debug spike, Readium debug deps and
  PDFium/Guava account for the difference).
- `PdfSpikeTest`: launches `PdfSpikeActivity`, waits for `resultJson`, prints
  exactly one line `PDF_SPIKE_TEST {...}` (numbers and timings only; no book
  text), and asserts `ok`, each of the two routes ran on all three fixtures,
  at least 20 highlights were processed per fixture, overlap min/median
  values exist, and `timings.openMs` / `timings.firstPageMs` exist for every
  fixture. It does not assert a minimum overlap or word-match rate, so bad
  numbers are still reported; those remain the decision evidence.

## What the emulator run must confirm (all **not yet proven**)

1. `PDF_SPIKE_TEST` arrives with `"ok":true`; each fixture has `webview` and
   `pdfium` entries with `count` >= 20, `timings.openMs` and
   `timings.firstPageMs`; for `01-911-commission-report` (585 pages) both
   routes log real open and first-rendered-page times (and `numPages:585`).
2. Route (d) on the emulator's Android System WebView: `webViewEnvironment`
   shows pdf.js `6.5.1534`, the WebView version is recent enough for ES
   modules/dynamic import/`Promise.withResolvers`, the asset interceptor
   serves `.mjs`, `.pdf`, `.json` and `standard_fonts`, and the text-layer
   words/rects and readback match the web reference on device (expected near
   100% and overlap near 1.0; any Android font-metric or CSS `round()`
   fallback difference will show up here).
3. Route (c) on the emulator's x86_64/arm64 ABI: native `libpdfium.so` /
   `libpdfiumandroid.so` load, the debug APK's `.so` entries are 16 KB
   aligned, the PDFium numbers match or explain the desktop indicator, and
   the U+FFFE, rotated-order and edge-glyph effects are visible in the JSON.
4. The 585-page file renders its first page in an acceptable time and does
   not run out of memory in either route; compare the two routes' `openMs`
   and `firstPageMs`.
5. `:android:assembleRelease` contains none of the debug activity, debug
   assets or PDFium native libraries (verified locally by inspecting the
   built release APK; see below).

Install and run (from the repository root, with the Android env set):

```sh
export JAVA_HOME=/home/dev/.jdks/temurin-17 ANDROID_HOME=/home/dev/Android/Sdk
./gradlew :android:assembleDebug :android:assembleDebugAndroidTest
adb install -r android/build/outputs/apk/debug/android-debug.apk
adb install -r android/build/outputs/apk/androidTest/debug/android-debug-androidTest.apk
adb shell am instrument -w \
  -e class page.nostos.app.debug.PdfSpikeTest \
  page.nostos.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Expected output: `OK (1 test)` and one `PDF_SPIKE_TEST {...}` line. The test
prints no book text. The same run can start through
`./gradlew :android:connectedDebugAndroidTest`.

## Recommendation

Take **route (d), pdf.js in a WebView, into 1.0, effort medium**, provided the
emulator run confirms the WebView route on device. It is the only route that
already speaks the web format exactly (70/70 rect parity, 70/70 round-trip in
Chromium), needs no NDK or native libraries, has Apache-2.0 licences, works on
minSdk 26 with an updatable System WebView, has no Google Play Services, and
keeps the offline asset cost around 3.6 MB (Latin fixtures, debug subset) to
4.8 MB (with cmaps) on every ABI. The work is to ship the pdf.js assets in the
reader, keep a WebView host with the local asset interceptor, bridge selection
and the stored-highlight JSON with the note flow, check the minimum WebView
version, and verify the 500-page performance/memory budget on device. If the
emulator run fails on WebView version or performance, keep PDF text highlights
after 1.0 and revisit route (c) as a larger native project (glyph-to-line box
conversion, hyphenation/rotation ordering, Compose page view). If route (d) is
accepted, update `docs/architecture.md`'s PDF engine row before milestone 1
starts; it still names Readium/PDFium today.
