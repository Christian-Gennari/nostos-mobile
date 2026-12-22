# Spike: one highlight, two readers (#6)

Date: 2026-12-22. Engines: epub.js 0.3.93 (`Nostos.Frontend/node_modules/epubjs`)
and Readium Kotlin toolkit 3.4.0 (`EpubNavigatorFragment`).

Question: can a highlight move both ways between epub.js and Readium on the
same words of the same EPUB?

## Answer

**Yes.** On the same EPUB file, 300 selections (50 in each of five real books
plus 50 synthetic edge cases) moved phone to web and web to phone in both
directions: every selection resolved by CFI to the exact text and the exact
DOM position, and 0 landed on wrong words. The CFI strings made by
`reader/cfi/nostos-cfi.js` in a DOM with Readium's injected elements were
identical to epub.js's own strings for all 300 phone-to-web selections.
Reading positions (collapsed CFIs at 24 paragraph starts, 4 per book/document)
also opened on the same exact DOM boundary in both directions, 24/24 each way.

The caveat is the shape of the data, not CFI: a Readium `Locator` does not
contain a CFI or a DOM offset. Converting in either direction needs the
chapter DOM in a web view, and a `Locator` from `currentSelection()` carries
only `text.before/highlight/after` plus progression. The quote fallback is
therefore the safety net when files differ or a CFI comes from another
edition. It never guesses: with ambiguous context it returns null.

## What changed

- `reader/cfi/nostos-cfi.js`: `cfiFromRange(range, spineBase)`,
  `rangeFromCfi(cfi, document)`, `rangeFromQuote({text, before, after}, document)`.
- `tools/cfi-harness/`: Playwright harness, five fixture EPUBs with
  `SOURCES.md`, synthetic `edge-cases.xhtml`, and generated `android-cases.json`.
- `android/src/debug/`: debug-only `CfiSpikeActivity` plus debug-only assets
  (the same `reader/cfi/nostos-cfi.js` via an assets source folder, and the
  fixtures directory). Not in release.
- `android/src/androidTest/`: `CfiSpikeTest`.

## Readium 3.4.0 injected elements

Read from the 3.4.0 source of `readium/navigator`:

- `epub/css/ReadiumCss.kt` injects text into `<head>` before parsing:
  `<link rel="stylesheet" href="…/readium/readium-css/ReadiumCSS-before.css">`,
  `<style>audio[controls] { width: revert; height: revert; }</style>`, an
  overflow `<style>`, an optional `ReadiumCSS-default.css` link when the book
  has no styles, `ReadiumCSS-after.css` and optional font `<style>` before
  `</head>`. It also adds `style`, `dir` and `lang`/`xml:lang` attributes to
  `<html>` and `<body>`.
- `epub/HtmlInjector.kt` adds
  `<script src="…/readium/scripts/readium-reflowable.js">` before `</head>`
  (and a `user-select: none` `<style>` only for protected books).
- `_scripts/src/index-reflowable.js` appends
  `<meta name="viewport" content="width=device-width, initial-scale=1.0,
  maximum-scale=1.0, user-scalable=no, shrink-to-fit=no">` to `<head>` on
  DOMContentLoaded.
- `_scripts/src/decorator.js` `registerTemplates()` appends a `<style>` with
  decoration classes to `<head>`. `getDecorations(group)` appends
  `<div id="r2-decoration-N" data-group="…">` to `<body>`; each decoration
  adds `<div id="r2-decoration-N-M" data-style="…">` and positioned line
  elements carrying `data-writing-mode`.
- `_scripts/src/utils.js` `appendVirtualColumnIfNeeded()` appends
  `<div id="readium-virtual-page">&#8203;</div>` to `<body>` when a paginated
  two-column spread has an odd column count. `setProperty()` only writes
  custom properties on `<html>`.

`nostos-cfi.js` ignores, in both CFI step counts and quote text:
`#r2-decoration-*` (containers, items and descendants),
`#readium-virtual-page`, Readium CSS `<link>` elements
(`/readium/readium-css/`), the Readium reflowable `<script>`
(`/readium/scripts/readium-`), and Readium's injected viewport `<meta>`
(`user-scalable=no` and `shrink-to-fit=no`). Inline `<style>` elements in
`<head>` have no identifying marker; they are left alone and only affect
`<head>` child indices, never body CFI paths or quote text.

## Results: natural pipeline (50 selections per book and direction)

Each selection was generated with a fixed seed in a clean DOM built the way
epub.js renders a chapter (XML parse, then HTML parse of the serialized XHTML).
The phone DOM is an XHTML parse with the Readium 3.4.0 head/body injections
above, including decoration containers and the virtual page. `spineBase` is
built with epub.js's `generateChapterComponent()` (e.g. `/6/14`; the synthetic
edge chapter uses `/6/2[edge-cases]`).

- Phone to web: `nostos-cfi.js` makes the CFI in the Readium DOM; real epub.js
  `new ePub.CFI(cfi).toRange(cleanDoc)` resolves it in the clean DOM.
- Web to phone: real epub.js `new ePub.CFI(range, spineBase).toString()` makes
  the CFI in the clean DOM; `nostos-cfi.js` resolves it in the Readium DOM.
- "Exact" means equal selected text, equal start/end flat text offsets, and
  equal canonical DOM paths/offsets (ignoring Readium-injected elements).

| Book | Role | Direction | Total | Resolved by CFI | Repaired by quote | Returned null | Wrong words |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: |
| Tristram Shandy | footnotes | phone to web | 50 | 50 | 0 | 0 | 0 |
| Tristram Shandy | footnotes | web to phone | 50 | 50 | 0 | 0 | 0 |
| The Divine Comedy | deep inline markup | phone to web | 50 | 50 | 0 | 0 | 0 |
| The Divine Comedy | deep inline markup | web to phone | 50 | 50 | 0 | 0 | 0 |
| The Canterbury Tales | very long chapter | phone to web | 50 | 50 | 0 | 0 | 0 |
| The Canterbury Tales | very long chapter | web to phone | 50 | 50 | 0 | 0 | 0 |
| הצופה לבית ישראל | right-to-left (Hebrew) | phone to web | 50 | 50 | 0 | 0 | 0 |
| הצופה לבית ישראל | right-to-left (Hebrew) | web to phone | 50 | 50 | 0 | 0 | 0 |
| The Book of Mormon | repeated sentence | phone to web | 50 | 50 | 0 | 0 | 0 |
| The Book of Mormon | repeated sentence | web to phone | 50 | 50 | 0 | 0 | 0 |
| edge-cases (synthetic) | soft hyphens and non-BMP | phone to web | 50 | 50 | 0 | 0 | 0 |
| edge-cases (synthetic) | soft hyphens and non-BMP | web to phone | 50 | 50 | 0 | 0 | 0 |

Additional checks from the same runs:

| Check | Result |
| --- | --- |
| Phone CFI string equals epub.js CFI string for the same range (Readium DOM vs clean DOM) | 50/50 for every book and edge document (300/300) |
| Reading positions: collapsed CFI at paragraph start, phone to web | 4/4 exact DOM boundary for every book and edge document (24/24) |
| Reading positions: collapsed CFI at paragraph start, web to phone | 4/4 exact DOM boundary for every book and edge document (24/24) |
| Reading position CFI strings equal epub.js's point CFI string | 24/24 |
| CFI resolved to null in natural runs | 0/600 |
| CFI landed on different text or position in natural runs | 0/600 |
| Final wrong words (any non-null result not exact) | 0/600 |
| Clean/Readium flat text comparison | identical except one trailing newline at body end in the HTML-parsed clean DOM (all chapters, first difference at the last offset); every selection is before it and no result is affected |

Fixture and selection coverage (per direction; the same 50 per book are used in
both directions):

| Book | single text node | across inline | across paragraphs | footnote/endnote | paragraph start | paragraph end | soft hyphen | non-BMP | repeated |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Tristram Shandy | 11 | 11 | 10 | 8 | 4 | 4 | 2 | 0 | 0 |
| The Divine Comedy | 12 | 11 | 11 | 8 | 4 | 4 | 0 | 0 | 0 |
| The Canterbury Tales | 12 | 11 | 11 | 8 | 4 | 4 | 0 | 0 | 0 |
| הצופה לבית ישראל | 15 | 14 | 13 | 0 (no notes in book) | 4 | 4 | 0 | 0 | 0 |
| The Book of Mormon | 10 | 14 | 13 | 0 (no notes in book) | 4 | 4 | 0 | 0 | 5 |
| edge-cases (synthetic) | 5 | 10 | 10 | 8 | 4 | 4 | 2 | 2 | 5 |

The Book of Mormon has no inline markup inside its main body chapters; its
front matter has eight paragraphs with `<strong>`/`<span>` tags, and the
across-inline selections use those blocks. No public-domain book checked for
this spike had a non-BMP character, and only Tristram Shandy had soft hyphens
(29 U+00AD in `chapter-7-35.xhtml`, covered by its two soft-hyphen selections).
The synthetic `edge-cases.xhtml` exists so soft hyphens and non-BMP characters
(𝔘, 😀, 𐐷, 𠀀) are tested in both directions with the same 50-selection
battery; it is reported separately and is not one of the five fixture books.

## Quote fallback and failures

No natural selection failed, so the natural table has 0 repaired by quote and
0 returned null. The fallback was exercised by dropping the CFI (quote-only),
by forcing a wrong CFI that resolves to another passage, and by ambiguity tests.

Quote-only (CFI ignored, same 50 selections per book and direction):

| Book | Resolved exact | Returned null | Wrong words |
| --- | ---: | ---: | ---: |
| Tristram Shandy | 50/50 each direction | 0 | 0 |
| The Divine Comedy | 50/50 each direction | 0 | 0 |
| The Canterbury Tales | 50/50 each direction | 0 | 0 |
| הצופה לבית ישראל | 50/50 each direction | 0 | 0 |
| The Book of Mormon | 50/50 each direction | 0 | 0 |
| edge-cases (synthetic) | 48/50 each direction | 2/50 each direction | 0 |

Forced wrong CFI (the CFI is shifted 23 characters; the engine must reject it
and use the quote, or return null):

| Book | Wrong CFI rejected | Repaired by quote | Returned null | Wrong words |
| --- | ---: | ---: | ---: | ---: |
| Tristram Shandy | 50/50 each direction | 50/50 | 0 | 0 |
| The Divine Comedy | 50/50 each direction | 50/50 | 0 | 0 |
| The Canterbury Tales | 50/50 each direction | 50/50 | 0 | 0 |
| הצופה לבית ישראל | 50/50 each direction | 50/50 | 0 | 0 |
| The Book of Mormon | 50/50 each direction | 50/50 | 0 | 0 |
| edge-cases (synthetic) | 50/50 each direction | 48/50 | 2/50 | 0 |

Every null and every non-exact case in these tables is explained:

1. **edge-cases paragraphs 4 and 5 (2 quote-only nulls and 2 forced-CFI
   nulls per direction).** Both paragraphs are byte-for-byte identical around
   “The signal fires at dawn and fades by noon.”, including more than 64
   characters before and after. Both places fit and context cannot choose, so
   `rangeFromQuote()` returns null. It never picks one. The CFI still resolves
   both paragraphs exactly in the natural run.
2. **Ambiguity tests on The Book of Mormon.** “For all this his anger is not
   turned away, but his hand is stretched out still.” occurs in 5 paragraphs
   with different line wrapping. With each occurrence's actual quote context,
   both DOMs resolve 5/5 exactly. A whitespace-normalized quote (line wraps
   folded to spaces) also resolves 5/5 with context. The same sentence with no
   context returns null 5/5 (and 5/5 normalized), because five places fit.
3. **Ambiguity tests on edge-cases.** The sentence occurs 5 times in 4 distinct
   quote contexts; 3 unique contexts resolve exactly, the 2 identical-context
   occurrences return null (normal context and normalized context); a bare
   sentence returns null 5/5.
4. **Natural failures.** There were none. The clean and Readium DOMs differ by
   one trailing newline at the end of body (HTML parser vs XML parser) and by
   Readium's injected elements; `nostos-cfi.js` filters the injected elements
   and no selection touched the trailing newline. Element id assertions,
   `spineBase` assertions (`/6/2[edge-cases]`), UTF-16 offsets around apostrophes,
   soft hyphens, non-BMP surrogate pairs and Hebrew text all matched epub.js
   exactly. The one remaining risk is a real Readium WebView injection that
   differs from the 3.4.0 source; the Android instrumented test checks the
   script in the real navigator, and it passes (see below).

To reproduce the Playwright results:

```sh
PATH=/home/dev/.nvm/versions/node/v24.15.0/bin:$PATH \
  lg run --mem 4G -- node tools/cfi-harness/run.cjs
```

## CFI to Readium Locator, and back

**CFI -> Readium Locator (web to phone).** Load the chapter and inject
`reader/cfi/nostos-cfi.js`. Resolve the stored CFI with
`NostosCfi.rangeFromCfi(cfi, document)`. Verify that the range's text and
position match the stored `{text, before, after}`; if it is null or on other
words, resolve `NostosCfi.rangeFromQuote(quote, document)` and verify again.
Never accept a mismatch. Then either:

- Select the range in the chapter (`window.getSelection().removeAllRanges();
  addRange(range)`) and read `EpubNavigatorFragment.currentSelection()?.locator`.
  Readium's `selection.js` fills `locator.text.highlight/before/after` and
  `currentLocator` supplies `href`, `mediaType`, and progression/position.
  This is what `CfiSpikeActivity` does.
- Or build a `Locator` directly from the chapter `Link` (`href`, `XHTML`
  media type) plus `Locator.Text(before, highlight, after)`; Readium's
  decorator anchors it with Hypothesis `TextQuoteAnchor` rooted at
  `locations.cssSelector` if given, otherwise `document.body`. The highlight
  must be the normalized selected words; keep the surrounding context long
  enough to disambiguate repeats.

Draw it with `EpubNavigatorFragment.applyDecorations(listOf(Decoration(id,
locator, Decoration.Style.Highlight(tint))), group)`. `Decoration` accepts a
Readium `Locator`; it does not accept a CFI. In 3.4.0 the decorator refuses to
draw a locator it cannot resolve (it logs and adds no item), so check the DOM
(`#r2-decoration-*`) or `readium.getDecorations(group).items`.

**Readium Locator -> CFI (phone to web).** A Locator from `currentSelection()`
has no DOM range or offset, only `href` and text context. Find its chapter in
`publication.readingOrder` to get the spine index `pos`; the CFI base is
`/` + `(spineNodeIndex + 1) * 2` + `/` + `(pos + 1) * 2`, plus `[itemrefId]`
when the OPF `<itemref>` has an `id` (epub.js `generateChapterComponent`;
OPF `<spine>` is normally the third element, `spineNodeIndex = 2`, hence
`/6/...`). In the chapter web view, resolve the Locator's text with
`NostosCfi.rangeFromQuote(locator.text, document)` (or from
`locations.fragments`/`cssSelector` when present) into a Range, then call
`NostosCfi.cfiFromRange(range, spineBase)`. Store all three fields the
architecture requires: CFI range, selected text, and ~64 characters before
and after. On the web side epub.js resolves the CFI; if the words differ,
the stored quote is the fallback.

## Android instrumented check

**Passed on 2026-12-22** at commit 52bc6f4: `OK (1 test)`, 4 of 4 cases with
every flag true, on an Android 15 emulator with Android System WebView
124.0.6367.219. This covers one chapter of one book in the real navigator; the
wide coverage is the Playwright run above.

The debug activity opens `02-divine-comedy.epub` (`endnotes-1.xhtml`)
with `EpubNavigatorFragment`, injects the same `nostos-cfi.js` asset, resolves
four web CFIs made by epub.js, checks their text hashes, selects each range to
get a Readium Locator, applies a highlight decoration, and reads the text back
from the decoration's Range. The test `CfiSpikeTest` asserts `ok` and each case.

Build and install (from the repository root, with the Android env set):

```sh
export JAVA_HOME=/home/dev/.jdks/temurin-17 ANDROID_HOME=/home/dev/Android/Sdk
./gradlew :android:assembleDebug :android:assembleDebugAndroidTest
adb install -r android/build/outputs/apk/debug/android-debug.apk
adb install -r android/build/outputs/apk/androidTest/debug/android-debug-androidTest.apk
```

Run the one test:

```sh
adb shell am instrument -w \
  -e class page.nostos.app.debug.CfiSpikeTest \
  page.nostos.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Expected: `OK (1 test)` and instrumentation output containing
`CFI_SPIKE_TEST {"ok":true,...}` with four cases — `single`,
`across-inline`, `paragraph-start`, `footnote` — each `ok:true`,
`usedCfi:true`, `cfiMatchesWeb:true`, `textMatches:true`, `selected:true`,
`locatorMatches:true`, `decorationDrawn:true`, `readbackMatches:true`.
Failure exits with a JUnit assertion and the failing case JSON. The test prints
no book text.

The same run can be started through Gradle with
`./gradlew :android:connectedDebugAndroidTest`.
