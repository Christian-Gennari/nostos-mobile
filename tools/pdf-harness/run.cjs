#!/usr/bin/env node
/*
 * PDF highlight spike reference harness (issue #7).
 *
 * Opens each fixture with the real pdf.js build that Nostos.Frontend ships
 * through ngx-extended-pdf-viewer 32.1.4, renders real text layers in
 * Chromium, selects ranges, and records the web app's own
 * PdfAnnotationManager.captureHighlight() output (text + fractional rects).
 *
 * Usage (from the repository root):
 *   PATH=/home/dev/.nvm/versions/node/v24.15.0/bin:$PATH \
 *     lg run -- node tools/pdf-harness/run.cjs
 *
 * Outputs tools/pdf-harness/reference/<fixture>.json and reference/summary.json.
 */
'use strict';

const fs = require('fs');
const path = require('path');
const http = require('http');
const crypto = require('crypto');

const FRONTEND =
  process.env.NOSTOS_FRONTEND || '/home/dev/coding/projects/nostos-rebirth/Nostos.Frontend';
const { chromium } = require(path.join(FRONTEND, 'node_modules/playwright'));
const ROOT = __dirname;
const FIXTURES_DIR = path.join(ROOT, 'fixtures');
const REFERENCE_DIR = path.join(ROOT, 'reference');
const SEED = 20261222;

const MIME = {
  '.html': 'text/html',
  '.css': 'text/css',
  '.js': 'text/javascript',
  '.mjs': 'text/javascript',
  '.json': 'application/json',
  '.pdf': 'application/pdf',
  '.wasm': 'application/wasm',
  '.pfb': 'application/octet-stream',
};

function sha256File(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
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

function shuffled(items, rng) {
  const copy = items.slice();
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(rng() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

const FIXTURES = [
  {
    id: '01-911-commission-report',
    file: '01-911-commission-report.pdf',
    seed: SEED,
    targetCount: 24,
    pages: [20, 60, 100, 150, 200, 260, 320, 400, 500, 550],
    fallbackPages: [27, 45, 120, 180, 230, 280, 340, 430, 560],
    minPages: 8,
    plan: [
      { category: 'across-lines', count: 8 },
      { category: 'hyphen-line-end', count: 5 },
      { category: 'single-line', count: 11 },
    ],
  },
  {
    id: '02-sidewalk-by-design',
    file: '02-sidewalk-by-design.pdf',
    seed: SEED + 1,
    targetCount: 24,
    pages: [2, 3, 4, 5, 6, 7, 8, 9],
    fallbackPages: [1, 10],
    minPages: 6,
    plan: [
      { category: 'across-lines', count: 5 },
      { category: 'second-column', count: 8 },
      { category: 'hyphen-line-end', count: 6 },
      { category: 'single-line', count: 5 },
    ],
  },
  {
    id: '03-synthetic-rotated-crop',
    file: '03-synthetic-rotated-crop.pdf',
    seed: SEED + 2,
    targetCount: 22,
    pages: [1, 2, 3, 4],
    fallbackPages: [],
    minPages: 4,
    plan: [
      { category: 'single-line', pageNumber: 1, count: 3 },
      { category: 'across-lines', pageNumber: 1, count: 2 },
      { category: 'hyphen-line-end', pageNumber: 1, count: 2 },
      { category: 'single-line', pageNumber: 2, count: 3 },
      { category: 'across-lines', pageNumber: 2, count: 2 },
      { category: 'rotated-single-line', pageNumber: 3, count: 3 },
      { category: 'rotated-across-line', pageNumber: 3, count: 2 },
      { category: 'rotated-single-line', pageNumber: 4, count: 3 },
      { category: 'rotated-across-line', pageNumber: 4, count: 2 },
    ],
  },
];

function selectHighlights(candidates, fixture, rng) {
  const remaining = candidates.slice();
  const chosen = [];
  const seen = new Set();
  function add(item) {
    const key = item.pageNumber + '|' + item.category + '|' + item.selectedText + '|' +
      JSON.stringify(item.rects);
    if (seen.has(key)) return false;
    seen.add(key);
    chosen.push(item);
    return true;
  }
  for (const slot of fixture.plan) {
    let pool = remaining.filter((item) => item.category === slot.category);
    if (slot.pageNumber !== undefined) {
      pool = pool.filter((item) => item.pageNumber === slot.pageNumber);
    }
    const order = shuffled(pool, rng);
    let taken = 0;
    for (const item of order) {
      if (taken >= slot.count) break;
      if (add(item)) {
        taken++;
        const index = remaining.indexOf(item);
        if (index !== -1) remaining.splice(index, 1);
      }
    }
    if (taken < slot.count) {
      console.log(
        `  note: only ${taken}/${slot.count} for ${slot.category}` +
          (slot.pageNumber ? ` page ${slot.pageNumber}` : '')
      );
    }
  }
  if (chosen.length < fixture.targetCount) {
    for (const item of shuffled(remaining, rng)) {
      if (chosen.length >= fixture.targetCount) break;
      add(item);
    }
  }
  return chosen;
}


/*
 * Bundles the web app's real PdfAnnotationManager from Nostos.Frontend (with
 * a no-op @angular/core stub) into memory. It is injected only for parity
 * checks; the committed web/pdf-rects.js is this repo's own implementation of
 * the same rectangle rules.
 */
async function buildRealAnnotationManager() {
  const esbuild = require(path.join(FRONTEND, 'node_modules/esbuild'));
  const source = path.join(
    FRONTEND,
    'src/app/reader/pdf-reader/pdf-annotation-manager.ts'
  );
  const result = await esbuild.build({
    stdin: {
      contents:
        `import { PdfAnnotationManager } from ${JSON.stringify(source)};\n` +
        'globalThis.NostosRealPdfAnnotation = { PdfAnnotationManager };\n',
      resolveDir: path.dirname(source),
      sourcefile: 'real-pdf-annotation-entry.ts',
      loader: 'ts',
    },
    bundle: true,
    format: 'iife',
    platform: 'browser',
    target: ['es2020'],
    write: false,
    plugins: [
      {
        name: 'angular-core-stub',
        setup(build) {
          build.onResolve({ filter: /^@angular\/core$/ }, () => ({
            path: 'angular-core',
            namespace: 'stub',
          }));
          build.onLoad({ filter: /.*/, namespace: 'stub' }, () => ({
            contents: 'export const Injectable = () => (target) => target;',
            loader: 'js',
          }));
        },
      },
    ],
  });
  return result.outputFiles[0].text;
}

async function verifyRectParity(page, references) {
  return page.evaluate(async (refs) => {
    const real = new globalThis.NostosRealPdfAnnotation.PdfAnnotationManager();
    const mine = new globalThis.NostosPdfAnnotation.PdfAnnotationManager();
    let checked = 0;
    let exact = 0;
    const mismatches = [];
    for (const ref of refs) {
      const selected = PdfSpike.selectQuote(ref.pageNumber, ref.selectedText);
      if (!selected.found) {
        mismatches.push({ id: ref.id, reason: 'not found' });
        continue;
      }
      const realCapture = real.captureHighlight(true);
      const sameCapture =
        JSON.stringify(selected.captured.selectedText) ===
          JSON.stringify(realCapture && realCapture.selectedText) &&
        JSON.stringify(selected.captured.rects) ===
          JSON.stringify(realCapture && realCapture.rects);
      const sameReference =
        selected.captured.selectedText === ref.selectedText &&
        JSON.stringify(selected.captured.rects) === JSON.stringify(ref.rects);
      const layer = document.querySelector(
        `.page[data-page-number="${ref.pageNumber}"] .textLayer`
      );
      const highlight = {
        id: 'parity',
        pageNumber: ref.pageNumber,
        rects: ref.rects,
        colour: 'amber',
        noted: true,
      };
      mine.paint(layer, [highlight], 'amber');
      const mineHtml = layer.querySelector('.custom-highlight-layer').innerHTML;
      real.paint(layer, [highlight], 'amber');
      const realHtml = layer.querySelector('.custom-highlight-layer').innerHTML;
      const samePaint = mineHtml === realHtml;
      const highlightLayer = layer.querySelector('.custom-highlight-layer');
      if (highlightLayer) highlightLayer.remove();
      PdfSpike.clearSelection();
      checked++;
      if (sameCapture && sameReference && samePaint) {
        exact++;
      } else {
        mismatches.push({
          id: ref.id,
          sameCapture,
          sameReference,
          samePaint,
        });
      }
    }
    return { checked, exact, mismatches };
  }, references);
}

async function startServer() {
  const server = http.createServer((req, res) => {
    const raw = decodeURIComponent(req.url.split('?')[0]);
    const file = path.join(ROOT, raw === '/' ? 'web/harness.html' : raw);
    if (!file.startsWith(ROOT) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
      res.statusCode = 404;
      res.end('not found');
      return;
    }
    res.setHeader('content-type', MIME[path.extname(file)] || 'application/octet-stream');
    res.setHeader('cache-control', 'no-store');
    fs.createReadStream(file).pipe(res);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  return server;
}

async function main() {
  fs.mkdirSync(REFERENCE_DIR, { recursive: true });
  const server = await startServer();
  const port = server.address().port;
  const base = `http://127.0.0.1:${port}`;
  const browser = await chromium.launch({ headless: true });
  const summary = {
    generatedBy: 'tools/pdf-harness/run.cjs',
    seed: SEED,
    environment: {},
    fixtures: {},
  };
  try {
    const page = await browser.newPage({ viewport: { width: 1400, height: 1200 } });
    const pageErrors = [];
    page.on('pageerror', (error) => pageErrors.push(String(error)));
    await page.goto(`${base}/web/harness.html`);
    await page.evaluate(() => PdfSpike.init());
    const realManagerScript = await buildRealAnnotationManager();
    await page.addScriptTag({ content: realManagerScript });
    const env = await page.evaluate(() => PdfSpike.init());
    const ngxPackage = JSON.parse(
      fs.readFileSync(
        path.join(FRONTEND, 'node_modules/ngx-extended-pdf-viewer/package.json'),
        'utf8'
      )
    );
    summary.environment = {
      browser: browser.version(),
      userAgent: env.userAgent,
      pdfjsVersion: env.pdfjsVersion,
      ngxExtendedPdfViewer: ngxPackage.version,
      cssScale: 96 / 72,
      rectRules:
        'Mirror of Nostos.Frontend/src/app/reader/pdf-reader/pdf-annotation-manager.ts ' +
        'captureHighlight()/mergeLineRects()/roundRect() in web/pdf-rects.js, ' +
        'checked against the real class for every highlight',
    };
    console.log('Environment:', JSON.stringify(summary.environment));

    for (const fixture of FIXTURES) {
      const rng = mulberry32(fixture.seed);
      console.log(`\n[${fixture.id}]`);
      const opened = await page.evaluate(
        (url) => PdfSpike.openDocument({ url }),
        `/fixtures/${fixture.file}`
      );
      console.log(`  pages=${opened.numPages} openMs=${opened.openMs}`);
      const pageOrder = [];
      for (const p of fixture.pages.concat(fixture.fallbackPages)) {
        if (p >= 1 && p <= opened.numPages && pageOrder.indexOf(p) === -1) pageOrder.push(p);
      }
      const candidates = [];
      const scannedPages = [];
      for (const pageNumber of pageOrder) {
        if (scannedPages.length >= fixture.minPages &&
            fixture.pages.every((p) => scannedPages.indexOf(p) !== -1)) {
          break;
        }
        if (scannedPages.length >= fixture.pages.length + 2) break;
        const info = await page.evaluate((pn) => PdfSpike.renderPage(pn), pageNumber);
        if (info.textLength === 0) {
          console.log(`  page ${pageNumber}: no text layer, skipped`);
          continue;
        }
        const found = await page.evaluate((pn) => PdfSpike.captureCandidates(pn), pageNumber);
        const counts = {};
        for (const c of found) counts[c.category] = (counts[c.category] || 0) + 1;
        console.log(
          `  page ${pageNumber}: ${info.width}x${info.height} rot=${info.rotation} ` +
            `candidates=${found.length} ${JSON.stringify(counts)}`
        );
        scannedPages.push(pageNumber);
        candidates.push(...found);
      }
      if (scannedPages.length < fixture.minPages) {
        throw new Error(`${fixture.id}: only scanned ${scannedPages.length} pages`);
      }
      const chosen = selectHighlights(candidates, fixture, rng);
      if (chosen.length < 20) {
        throw new Error(`${fixture.id}: only ${chosen.length} highlights selected (need >=20)`);
      }
      const counts = {};
      for (const item of chosen) counts[item.category] = (counts[item.category] || 0) + 1;
      console.log(`  selected ${chosen.length}: ${JSON.stringify(counts)}`);

      const highlights = chosen.map((item, index) => ({
        id: `${fixture.id}-${String(index + 1).padStart(2, '0')}`,
        pageNumber: item.pageNumber,
        category: item.category,
        selectedText: item.selectedText,
        rects: item.rects,
        lineCount: item.rects.length,
      }));
      const parity = await verifyRectParity(page, highlights);
      console.log(`  rect parity with real PdfAnnotationManager: ${parity.exact}/${parity.checked}`);
      if (parity.mismatches.length) {
        throw new Error(`${fixture.id}: rect parity mismatches: ` + JSON.stringify(parity.mismatches));
      }
      const output = {
        generatedBy: 'tools/pdf-harness/run.cjs',
        seed: fixture.seed,
        fixture: fixture.file,
        fixtureSha256: sha256File(path.join(FIXTURES_DIR, fixture.file)),
        engine: summary.environment,
        highlights,
      };
      const outPath = path.join(REFERENCE_DIR, `${fixture.id}.json`);
      fs.writeFileSync(outPath, JSON.stringify(output, null, 2) + '\n');
      const fixtureSummary = {
        file: fixture.file,
        sha256: output.fixtureSha256,
        pages: opened.numPages,
        scannedPages,
        highlightCount: highlights.length,
        categoryCounts: counts,
        pageCounts: highlights.reduce((acc, h) => {
          acc[h.pageNumber] = (acc[h.pageNumber] || 0) + 1;
          return acc;
        }, {}),
        rectParity: { checked: parity.checked, exact: parity.exact },
      };
      summary.fixtures[fixture.id] = fixtureSummary;
      console.log(`  wrote ${path.relative(process.cwd(), outPath)}`);
    }
    if (pageErrors.length) {
      console.error('Page errors:', pageErrors);
      throw new Error('Page errors during reference run');
    }
  } finally {
    await browser.close();
    server.close();
  }
  const summaryPath = path.join(REFERENCE_DIR, 'summary.json');
  fs.writeFileSync(summaryPath, JSON.stringify(summary, null, 2) + '\n');
  console.log(`\nWrote ${path.relative(process.cwd(), summaryPath)}`);
  console.log('Summary:', JSON.stringify(summary.fixtures, null, 2));
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
