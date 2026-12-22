# Spike: PDF text selection and highlights (#7)

Date: 2026-12-22. Question: can the app select text in a PDF and make a
highlight that the Nostos web reader shows on the same words, and the reverse?
Should this be in 1.0 or after?

## Answer

**Yes, with route (d): pdf.js in a WebView, in 1.0, effort medium.** On the
Android emulator it found the same words for 70 of 70 web highlights, also on
rotated pages, across lines and at hyphenated line ends. PDFium (route c) found
55 of 70, and none of the 13 with a hyphenated line end.

Two conditions came out of the device run:

- Use the **legacy build** (`-es5` files, for Chrome 80 and later). The modern
  build stops on WebView 124 with `URL.parse is not a function`.
- **Start the worker ourselves** and pass it to `getDocument`. The fork starts
  it through an Angular service; without that it runs on the main thread, or
  fails completely with the legacy build.

## Device results (2026-12-22)

Android 15 emulator, x86_64, software rendering, Android System WebView
124.0.6367.219. `PdfSpikeTest`: `OK (1 test)`.

| Fixture | Route | Same words | Words read back under the web rects | Overlap lowest / median | Open | First page |
| --- | --- | ---: | ---: | --- | ---: | ---: |
| 911 report, 585 pages | pdf.js | 24/24 | 19/24 | 0.765 / 0.860 | 389 ms | 975 ms |
| | PDFium | 19/24 | 17/24 | 0.514 / 0.640 | 23 ms | 71 ms |
| Two-column paper | pdf.js | 24/24 | 21/24 | 0.773 / 0.792 | 33 ms | 464 ms |
| | PDFium | 18/24 | 16/24 | 0.497 / 0.669 | 11 ms | 92 ms |
| Rotated and cropped | pdf.js | 22/22 | 22/22 | 0.843 / 0.856 | 11 ms | 63 ms |
| | PDFium | 18/22 | 18/22 | 0.663 / 0.754 | 10 ms | 17 ms |

How to read this:

- The overlap is below 1.0 because the phone's text layer uses other fallback
  fonts than desktop Chrome, so its line boxes have another height and slightly
  other edges. The stored rects are fractions of the page, so a web highlight is
  drawn at the same place on the page on both.
- The 8 read-back misses have the same cause: a character at the edge of a rect
  falls just outside it. **Always store and show the selected text from the
  note. Never derive it again from the rects.**
- pdf.js is slower than PDFium. About one second to the first page of a
  585-page file on a software-rendered emulator is acceptable, but one page of
  the paper took 1.6 s. Measure on a real phone in the PDF reader issue (#16).
- Not measured: memory over a long reading session, WebView versions between 80
  and 123, and physical phones.

The numbers in the sections below are from desktop Chromium and desktop PDFium,
unless they say otherwise.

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
  The device results above replace this indicator.
- Local build checks (2026-12-22): `:android:assembleDebug` contains the
  PDFium `.so` files as stored (uncompressed) entries; `zipalign -c -P 16 -v 4`
  reports `Verification successful` for both the debug APK and the unsigned
  release APK; the release APK has no `libpdfium*.so`, no `assets/web`,
  `assets/fixtures` or `assets/reference`, and no `PdfSpikeActivity`/
  `PdfiumSpikeEngine` class strings. Debug APK is 50,896,696 bytes and release
  APK is 9,675,524 bytes in this build (the debug spike, Readium debug deps and
  PDFium/Guava account for the difference).
- `PdfSpikeTest`: launches `PdfSpikeActivity`, waits for `resultJson`, prints
  `PDF_SPIKE_TEST` lines (numbers and timings only; no book
  text), and asserts `ok`, each of the two routes ran on all three fixtures,
  at least 20 highlights were processed per fixture, overlap min/median
  values exist, and `timings.openMs` / `timings.firstPageMs` exist for every
  fixture. It does not assert a minimum overlap or word-match rate, so bad
  numbers are still reported; those remain the decision evidence.

## Run the device test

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

Expected output: `OK (1 test)` and `PDF_SPIKE_TEST` lines in logcat, one for the
environment and one per route and fixture. The test
prints no book text. The same run can start through
`./gradlew :android:connectedDebugAndroidTest`.

## Recommendation

Take **route (d), pdf.js in a WebView, into 1.0, effort medium**. It speaks the
web format, needs no NDK and no native libraries, is Apache-2.0, works from
minSdk 26 and does not use Google Play Services.

Work for the PDF reader (#16):

- ship the legacy viewer and worker, `standard_fonts`, `cmaps` and `wasm`; the
  two scripts are 5.5 MB, about 1.1 MB compressed in the APK
- a WebView host that serves only local files, with no network access
- a bridge for selection, stored highlights, position and contents
- at start, check that the WebView is version 80 or later and ask the reader to
  update it if it is not
- keep the pdf.js version equal to the one the web app ships, and run this
  harness again on every update
- measure time and memory on a physical phone

Route (c) stays the fallback if a physical phone shows a performance problem. It
is a large native project: line boxes, hyphenation, rotated order and our own
selection interface.
