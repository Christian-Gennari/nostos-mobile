#!/usr/bin/env node
/*
 * CFI spike harness: runs real epub.js 0.3.93 from Nostos.Frontend's
 * node_modules against reader/cfi/nostos-cfi.js in Chromium via Playwright.
 *
 * Usage:
 *   PATH=/home/dev/.nvm/versions/node/v24.15.0/bin:$PATH \
 *   lg run -- node tools/cfi-harness/run.cjs
 */
'use strict';

const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const NODE_MODULES =
  process.env.NOSTOS_FRONTEND_NODE_MODULES ||
  '/home/dev/coding/projects/nostos-rebirth/Nostos.Frontend/node_modules';
const { chromium } = require(path.join(NODE_MODULES, 'playwright'));
const JSZip = require(path.join(NODE_MODULES, 'jszip'));

const ROOT = path.resolve(__dirname, '../..');
const FIXTURES_DIR = path.join(__dirname, 'fixtures');
const CFI_SCRIPT = path.join(ROOT, 'reader/cfi/nostos-cfi.js');
const EPUBJS_DIST = path.join(NODE_MODULES, 'epubjs/dist/epub.js');
const EPUBJS_PACKAGE_VERSION = JSON.parse(
  fs.readFileSync(path.join(NODE_MODULES, 'epubjs/package.json'), 'utf8')
).version;
const PAGE_LIB = path.join(__dirname, 'page-lib.js');
const ANDROID_CASES = path.join(FIXTURES_DIR, 'android-cases.json');

const SEED = 20261222;
const CONTEXT_LENGTH = 64;

const BOOKS = [
  {
    id: 'tristram',
    file: '01-tristram-shandy.epub',
    label: 'Tristram Shandy',
    role: 'footnotes',
    seed: SEED
  },
  {
    id: 'divine-comedy',
    file: '02-divine-comedy.epub',
    label: 'The Divine Comedy',
    role: 'deep inline markup',
    seed: SEED + 1
  },
  {
    id: 'canterbury',
    file: '03-canterbury-tales.epub',
    label: 'The Canterbury Tales',
    role: 'very long chapter',
    seed: SEED + 2
  },
  {
    id: 'hebrew',
    file: '04-hebrew-stories.epub',
    label: 'הצופה לבית ישראל',
    role: 'right-to-left',
    seed: SEED + 3
  },
  {
    id: 'book-of-mormon',
    file: '05-book-of-mormon.epub',
    label: 'The Book of Mormon',
    role: 'repeated sentences',
    seed: SEED + 4,
    repeatedSentence:
      'For all this his anger is not turned away, but his hand is stretched out still.',
    repeatedQuota: 5,
    repeatedTests: [
      'For all this his anger is not turned away, but his hand is stretched out still.'
    ],
    androidCases: false
  }
];

const EDGE_BOOK = {
  id: 'edge-cases',
  label: 'Edge cases (synthetic)',
  role: 'soft hyphens and non-BMP characters',
  seed: SEED + 5,
  repeatedSentence: 'The signal fires at dawn and fades by noon.',
  repeatedQuota: 5,
  repeatedTests: ['The signal fires at dawn and fades by noon.']
};

const INLINE_RE = /<(?:a|abbr|b|bdi|bdo|cite|code|dfn|em|i|kbd|mark|q|rp|rt|ruby|s|samp|small|span|strong|sub|sup|time|u|var|wbr)\b/i;

function hashText(text) {
  return crypto.createHash('sha256').update(text, 'utf8').digest('hex');
}

function mulberry32(seed) {
  let state = seed >>> 0;
  return function () {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function compareFlat(cleanText, readiumText) {
  let index = 0;
  const limit = Math.min(cleanText.length, readiumText.length);
  while (index < limit && cleanText[index] === readiumText[index]) {
    index++;
  }
  if (cleanText.length !== readiumText.length || index !== limit) {
    return {
      equal: false,
      cleanLength: cleanText.length,
      readiumLength: readiumText.length,
      firstDiff: index
    };
  }
  return { equal: true };
}

function resolveZipPath(opfPath, href) {
  const clean = decodeURIComponent(String(href || '').split('#')[0]);
  const dir = path.posix.dirname(opfPath);
  const candidates = [
    path.posix.normalize(path.posix.join(dir, clean)),
    path.posix.normalize(clean),
    path.posix.basename(clean)
  ];
  return candidates;
}

function looksLikeHtml(item) {
  const media = (item.mediaType || '').toLowerCase();
  if (media.includes('html')) {
    return true;
  }
  return /\.(xhtml|html|htm)$/i.test(item.href || '');
}

function generateSpineBase(spineNodeIndex, spineIndex, itemrefId) {
  const first = (spineNodeIndex + 1) * 2;
  let base = '/' + first + '/' + (spineIndex + 1) * 2;
  if (itemrefId) {
    base += '[' + itemrefId + ']';
  }
  return base;
}

async function loadEpub(page, book) {
  const fileBuffer = fs.readFileSync(path.join(FIXTURES_DIR, book.file));
  const zip = await JSZip.loadAsync(fileBuffer);
  const containerFile = zip.file('META-INF/container.xml');
  if (!containerFile) {
    throw new Error('Missing META-INF/container.xml in ' + book.file);
  }
  const containerXml = await containerFile.async('string');
  const match = containerXml.match(/full-path="([^"]+)"/);
  if (!match) {
    throw new Error('No rootfile in ' + book.file);
  }
  const opfPath = match[1];
  const opfXml = await zip.file(opfPath).async('string');
  const parsed = await page.evaluate((opf) => window.Harness.parseOpf(opf), opfXml);
  const chapters = [];
  for (const item of parsed.spineItems) {
    if (!looksLikeHtml(item) || !item.href) {
      continue;
    }
    const zipPath = resolveZipPath(opfPath, item.href).find((candidate) => zip.file(candidate));
    if (!zipPath) {
      continue;
    }
    const raw = await zip.file(zipPath).async('string');
    const textOnly = raw
      .replace(/<[^>]*>/g, ' ')
      .replace(/&[^;]+;/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    const footnoteMatches = raw.match(/epub:type="[^"]*(?:footnote|endnote)[^"]*"/gi) || [];
    const inlineMatches = raw.match(new RegExp(INLINE_RE.source, 'gi')) || [];
    chapters.push({
      key: zipPath,
      href: item.href,
      spineIndex: item.index,
      spineBase: generateSpineBase(parsed.spineNodeIndex, item.index, item.itemrefId),
      raw,
      textLength: textOnly.length,
      inlineCount: inlineMatches.length,
      footnoteCount: footnoteMatches.length,
      softHyphenCount: (raw.match(/\u00ad/g) || []).length,
      hasRepeatedSentence: book.repeatedSentence ? raw.includes(book.repeatedSentence) : false
    });
  }
  return { chapters, spineNodeIndex: parsed.spineNodeIndex };
}

function selectChaptersForBook(book, chapters) {
  const eligible = chapters.filter(
    (chapter) =>
      chapter.textLength >= 80 ||
      chapter.footnoteCount > 0 ||
      chapter.softHyphenCount > 0 ||
      chapter.hasRepeatedSentence
  );
  const maxChapters = 14;
  const chosen = new Map();
  function add(chapter) {
    if (chapter && !chosen.has(chapter.key)) {
      chosen.set(chapter.key, chapter);
    }
  }
  const byInline = eligible.slice().sort((a, b) => b.inlineCount - a.inlineCount);
  for (const chapter of byInline) {
    if (chosen.size >= 5 || chapter.inlineCount === 0) {
      break;
    }
    add(chapter);
  }
  const byFootnotes = eligible.slice().sort((a, b) => b.footnoteCount - a.footnoteCount);
  for (const chapter of byFootnotes) {
    if (chosen.size >= 7 || chapter.footnoteCount === 0) {
      break;
    }
    add(chapter);
  }
  for (const chapter of eligible) {
    if (chosen.size >= maxChapters) {
      break;
    }
    if (chapter.softHyphenCount > 0) {
      add(chapter);
    }
  }
  for (const chapter of eligible) {
    if (chapter.hasRepeatedSentence) {
      add(chapter);
    }
  }
  const longest = eligible.slice().sort((a, b) => b.textLength - a.textLength)[0];
  add(longest);

  const rng = mulberry32(book.seed);
  const remaining = eligible.filter((chapter) => !chosen.has(chapter.key));
  while (chosen.size < maxChapters && remaining.length) {
    const total = remaining.reduce((sum, chapter) => sum + Math.max(1, chapter.textLength), 0);
    let roll = rng() * total;
    let picked = 0;
    for (let i = 0; i < remaining.length; i++) {
      roll -= Math.max(1, remaining[i].textLength);
      if (roll <= 0) {
        picked = i;
        break;
      }
    }
    const [chapter] = remaining.splice(picked, 1);
    if (chapter) {
      add(chapter);
    }
  }

  return Array.from(chosen.values()).sort((a, b) => a.spineIndex - b.spineIndex);
}

function toPayload(chapters) {
  return chapters.map((chapter) => ({
    key: chapter.key,
    href: chapter.href,
    spineBase: chapter.spineBase,
    spineIndex: chapter.spineIndex,
    raw: chapter.raw
  }));
}

function printSummary(results) {
  const rows = [];
  for (const result of results) {
    for (const [direction, stats] of [
      ['phone-to-web', result.phoneToWeb],
      ['web-to-phone', result.webToPhone]
    ]) {
      rows.push({
        book: result.id,
        role: result.role,
        direction,
        total: stats.total,
        resolvedByCfi: stats.resolvedByCfi,
        repairedByQuote: stats.repairedByQuote,
        returnedNull: stats.returnedNull,
        wrongWords: stats.wrongWords,
        cfiNull: stats.cfiNull,
        cfiWrong: stats.cfiWrong,
        cfiStringsEqual: stats.cfiStringsEqual,
        quoteOnlyResolved: stats.quoteOnlyResolved,
        quoteOnlyNull: stats.quoteOnlyNull,
        quoteOnlyWrong: stats.quoteOnlyWrong
      });
    }
  }
  console.log('\n=== CFI spike summary ===');
  console.table(rows);
  for (const result of results) {
    console.log(
      `\n${result.id}: flags=${JSON.stringify(result.flags)} flatTextDiffs=${JSON.stringify(
        result.flatTextDiffs
      )}`
    );
    console.log('  positions:', JSON.stringify(result.positions));
    console.log('  phone-to-web failures:', JSON.stringify(result.phoneToWeb.failures, null, 2));
    console.log('  web-to-phone failures:', JSON.stringify(result.webToPhone.failures, null, 2));
    if (result.ambiguity) {
      console.log('  ambiguity:', JSON.stringify(result.ambiguity, null, 2));
    }
  }
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  try {
    await run(browser);
  } finally {
    await browser.close();
  }
}

async function run(browser) {
  const page = await browser.newPage();
  const consoleErrors = [];
  page.on('pageerror', (error) => consoleErrors.push(String(error)));
  await page.setContent('<!doctype html><html><head><meta charset="utf-8"><title>CFI harness</title></head><body></body></html>');
  await page.addScriptTag({ path: EPUBJS_DIST });
  await page.addScriptTag({ path: CFI_SCRIPT });
  await page.addScriptTag({ path: PAGE_LIB });
  const environment = await page.evaluate(() => ({
    userAgent: navigator.userAgent,
    epubjsVersion: window.ePub && window.ePub.VERSION ? window.ePub.VERSION : null,
    hasEpubCfi: !!(window.ePub && window.ePub.CFI),
    hasNostosCfi: !!window.NostosCfi
  }));
  environment.epubjsPackageVersion = EPUBJS_PACKAGE_VERSION;
  console.log('Environment:', JSON.stringify(environment));

  const results = [];
  for (const book of BOOKS) {
    const loaded = await loadEpub(page, book);
    const selected = selectChaptersForBook(book, loaded.chapters);
    const payload = toPayload(selected);
    const options = {
      fixture: book.file,
      repeatedSentence: book.repeatedSentence || null,
      repeatedQuota: book.repeatedQuota || 0
    };
    console.log(
      `\n[${book.id}] chapters=${loaded.chapters.length} selected=${payload.length}:`,
      payload.map((chapter) => `${chapter.key} (${chapter.spineBase})`).join(', ')
    );
    const result = await page.evaluate(
      async ({ chapters, seed, opts }) => {
        return window.Harness.runBook(chapters, seed, opts);
      },
      { chapters: payload, seed: book.seed, opts: options }
    );
    let ambiguity = null;
    if (book.repeatedTests) {
      ambiguity = await page.evaluate(
        ({ chapters, sentences }) => {
          return window.Harness.runAmbiguityTests(chapters, { sentences });
        },
        { chapters: payload, sentences: book.repeatedTests }
      );
    }
    results.push({
      id: book.id,
      label: book.label,
      role: book.role,
      file: book.file,
      selectedChapters: payload.map((chapter) => chapter.key),
      flags: result.flags,
      flatTextDiffs: result.flatTextDiffs,
      phoneToWeb: result.phoneToWeb,
      webToPhone: result.webToPhone,
      positions: result.positions,
      ambiguity
    });
  }

  // Synthetic edge-case chapter (soft hyphens and non-BMP characters).
  const edgeRaw = fs.readFileSync(path.join(FIXTURES_DIR, 'edge-cases.xhtml'), 'utf8');
  const edgePayload = [
    {
      key: 'edge-cases.xhtml',
      href: 'edge-cases.xhtml',
      spineBase: '/6/2[edge-cases]',
      spineIndex: 0,
      raw: edgeRaw
    }
  ];
  const edgeResult = await page.evaluate(
    ({ chapters, seed, opts }) => window.Harness.runBook(chapters, seed, opts),
    {
      chapters: edgePayload,
      seed: EDGE_BOOK.seed,
      opts: {
        fixture: 'edge-cases.xhtml',
        repeatedSentence: EDGE_BOOK.repeatedSentence,
        repeatedQuota: EDGE_BOOK.repeatedQuota
      }
    }
  );
  const edgeAmbiguity = await page.evaluate(
    ({ chapters, sentences }) => window.Harness.runAmbiguityTests(chapters, { sentences }),
    { chapters: edgePayload, sentences: EDGE_BOOK.repeatedTests }
  );
  results.push({
    id: EDGE_BOOK.id,
    label: EDGE_BOOK.label,
    role: EDGE_BOOK.role,
    file: 'edge-cases.xhtml',
    selectedChapters: ['edge-cases.xhtml'],
    flags: edgeResult.flags,
    flatTextDiffs: edgeResult.flatTextDiffs,
    phoneToWeb: edgeResult.phoneToWeb,
    webToPhone: edgeResult.webToPhone,
    positions: edgeResult.positions,
    ambiguity: edgeAmbiguity
  });

  // Build deterministic Android cases from The Divine Comedy's first endnotes
  // chapter. Selections are chosen without line wraps or tabs inside the
  // selection, because Readium's selection.js folds those to spaces.
  const divineBook = BOOKS[1];
  const divineLoaded = await loadEpub(page, divineBook);
  const targetChapter = divineLoaded.chapters.find((chapter) => /endnotes-1\.xhtml$/i.test(chapter.key));
  if (!targetChapter) {
    throw new Error('Could not find endnotes-1.xhtml for Android cases');
  }
  const wantedCategories = ['single', 'across-inline', 'paragraph-start', 'footnote'];
  const chosenAndroid = new Map();
  for (let seedOffset = 0; seedOffset < 80 && chosenAndroid.size < wantedCategories.length; seedOffset++) {
    const batch = await page.evaluate(
      ({ chapter, seed, plan }) => window.Harness.makeAndroidCases(chapter, seed, plan),
      {
        chapter: toPayload([targetChapter])[0],
        seed: SEED + 100 + seedOffset,
        plan: ['single', 'inline', 'paragraph-start', 'footnote']
      }
    );
    for (const item of batch) {
      if (chosenAndroid.has(item.category)) {
        continue;
      }
      if (item.cfi !== item.webCfi) {
        continue;
      }
      if (!item.quote || /[\n\r\t]/.test(item.quote.text)) {
        continue;
      }
      if (item.expectedText.length < 6 || /[\u200b\u2060]/.test(item.expectedText)) {
        continue;
      }
      chosenAndroid.set(item.category, item);
      break;
    }
  }
  const androidCases = [];
  for (const category of wantedCategories) {
    const item = chosenAndroid.get(category);
    if (!item) {
      continue;
    }
    androidCases.push({
      fixture: divineBook.file,
      category: item.category,
      chapterHref: item.chapterHref,
      spineIndex: item.spineIndex,
      spineBase: item.spineBase,
      cfi: item.cfi,
      quote: item.quote,
      expectedTextSha256: hashText(item.expectedText),
      expectedNormalizedSha256: hashText(
        item.expectedText.trim().replace(/\n/g, ' ').replace(/\s\s+/g, ' ')
      ),
      expectedTextLength: item.expectedText.length
    });
  }
  if (androidCases.length !== wantedCategories.length) {
    throw new Error('Could not build all Android cases: ' + androidCases.map((c) => c.category).join(','));
  }
  fs.writeFileSync(
    ANDROID_CASES,
    JSON.stringify(
      {
        generatedBy: 'tools/cfi-harness/run.cjs',
        epubjsVersion: EPUBJS_PACKAGE_VERSION,
        fixture: divineBook.file,
        fixtureSha256: crypto
          .createHash('sha256')
          .update(fs.readFileSync(path.join(FIXTURES_DIR, divineBook.file)))
          .digest('hex'),
        cases: androidCases
      },
      null,
      2
    ) + '\n'
  );
  console.log(`\nWrote ${androidCases.length} Android cases to ${ANDROID_CASES}`);

  printSummary(results);
  if (consoleErrors.length) {
    console.error('Page errors:', consoleErrors);
  }
  const outputPath = process.env.CFI_RESULTS_PATH;
  if (outputPath) {
    fs.writeFileSync(outputPath, JSON.stringify({ environment, results }, null, 2) + '\n');
    console.log('Wrote full results to', outputPath);
  }
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
