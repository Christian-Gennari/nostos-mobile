/*
 * Browser-side pdf.js spike helpers for issue #7.
 *
 * Shared by:
 * - tools/pdf-harness/run.cjs (Playwright/Chromium reference data), and
 * - android/src/debug PdfSpikeActivity route (d) (pdf.js in a WebView).
 *
 * It uses the exact pdf.js build that Nostos.Frontend ships through
 * ngx-extended-pdf-viewer 32.1.4 (viewer-6.5.1534.min.mjs /
 * pdf.worker-6.5.1534.min.mjs), or the legacy build of the same version
 * (`init({ bundle: 'legacy' })`, the `-es5` files, compiled for Chrome 80 and
 * later) that a phone's older WebView needs, and our mirror of the web rect rules in
 * pdf-rects.js (checked against the real PdfAnnotationManager by run.cjs).
 */
(function () {
  'use strict';

  var CSS_SCALE = 96 / 72; // pdf.js PixelsPerInch.PDF_TO_CSS_UNITS
  var PDF = null;
  var pdfWorker = null;
  var pdfDoc = null;
  var manager = null;
  var vendorBase = null;
  var pages = new Map();
  var timings = { openStart: null, openMs: null, firstPageMs: null, pageRenderMs: {} };
  var openStartedAt = null;
  var openUrl = null;

  function normalizeText(text) {
    return String(text == null ? '' : text)
      .replace(/\s+/g, ' ')
      .trim();
  }

  /*
   * Same words, allowing a line-end hyphen's line break to be present
   * ("inter-\nnational") or absent ("inter-national"). Every other character
   * and word gap must match after whitespace is collapsed.
   */
  function sameWords(a, b) {
    var na = normalizeText(a);
    var nb = normalizeText(b);
    if (na === nb) return true;
    return na.replace(/- /g, '-') === nb.replace(/- /g, '-');
  }

  function median(values) {
    var sorted = values.slice().sort(function (a, b) { return a - b; });
    if (sorted.length === 0) return null;
    var mid = Math.floor(sorted.length / 2);
    return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
  }

  function round5(value) {
    return Number(value.toFixed(5));
  }

  function shaLength(text) {
    return text.length;
  }

  async function init(options) {
    options = options || {};
    vendorBase = new URL(options.vendorBase || 'vendor/pdfjs/', document.baseURI).href;
    if (!globalThis.NostosPdfAnnotation || !globalThis.NostosPdfAnnotation.PdfAnnotationManager) {
      throw new Error('pdf-rects.js was not loaded before pdf-spike.js');
    }
    if (!manager) {
      manager = new globalThis.NostosPdfAnnotation.PdfAnnotationManager();
    }
    var suffix = options.bundle === 'legacy' ? '-es5.mjs' : '.min.mjs';
    if (!globalThis.pdfjsLib) {
      await import(new URL('viewer-6.5.1534' + suffix, vendorBase).href);
    }
    PDF = globalThis.pdfjsLib;
    if (!PDF || typeof PDF.getDocument !== 'function') {
      throw new Error('pdf.js viewer module did not set globalThis.pdfjsLib');
    }
    PDF.GlobalWorkerOptions.workerSrc = new URL(
      'pdf.worker-6.5.1534' + suffix,
      vendorBase
    ).href;
    return {
      pdfjsVersion: PDF.version || null,
      workerSrc: PDF.GlobalWorkerOptions.workerSrc,
      userAgent: navigator.userAgent,
    };
  }

  function base64ToBytes(base64) {
    var binary = atob(base64);
    var len = binary.length;
    var bytes = new Uint8Array(len);
    for (var i = 0; i < len; i++) bytes[i] = binary.charCodeAt(i);
    return bytes;
  }

  async function openDocument(source) {
    if (!PDF) await init();
    if (!pdfWorker) {
      // The fork starts its worker through an Angular service. Without that
      // service it silently runs everything on the main thread, so hand it a port.
      pdfWorker = new PDF.PDFWorker({
        port: new Worker(PDF.GlobalWorkerOptions.workerSrc, { type: 'module' }),
      });
    }
    var params = {
      standardFontDataUrl: new URL('standard_fonts/', vendorBase).href,
      worker: pdfWorker,
    };
    if (source && source.url) {
      params.url = source.url;
      openUrl = source.url;
    } else if (source && source.data) {
      params.data = typeof source.data === 'string' ? base64ToBytes(source.data) : source.data;
      openUrl = null;
    } else {
      throw new Error('openDocument needs {url} or {data}');
    }
    if (pdfDoc) {
      try { await pdfDoc.cleanup(); } catch (e) {}
      pdfDoc = null;
    }
    pages.clear();
    var viewer = document.getElementById('viewer');
    if (viewer) viewer.replaceChildren();
    var started = performance.now();
    timings = { openStart: started, openMs: null, firstPageMs: null, pageRenderMs: {} };
    openStartedAt = started;
    var task = PDF.getDocument(params);
    pdfDoc = await task.promise;
    timings.openMs = performance.now() - started;
    return {
      numPages: pdfDoc.numPages,
      openMs: Number(timings.openMs.toFixed(1)),
      fingerprint:
        pdfDoc.fingerprints && pdfDoc.fingerprints.length ? pdfDoc.fingerprints[0] : null,
    };
  }

  async function renderPage(pageNumber, options) {
    if (!pdfDoc) throw new Error('No document is open');
    options = options || {};
    var page = await pdfDoc.getPage(pageNumber);
    var viewport = page.getViewport({ scale: CSS_SCALE });
    var pageDiv = document.createElement('div');
    pageDiv.className = 'page';
    pageDiv.setAttribute('data-page-number', String(pageNumber));
    pageDiv.style.width = viewport.width + 'px';
    pageDiv.style.height = viewport.height + 'px';
    pageDiv.style.setProperty('--scale-factor', String(CSS_SCALE));
    pageDiv.style.setProperty('--user-unit', '1');
    pageDiv.style.setProperty('--total-scale-factor', String(CSS_SCALE));

    var canvasWrapper = document.createElement('div');
    canvasWrapper.className = 'canvasWrapper';
    var canvas = document.createElement('canvas');
    var outputScale = Math.min(2, window.devicePixelRatio || 1);
    canvas.width = Math.floor(viewport.width * outputScale);
    canvas.height = Math.floor(viewport.height * outputScale);
    canvas.style.width = viewport.width + 'px';
    canvas.style.height = viewport.height + 'px';
    canvasWrapper.appendChild(canvas);
    pageDiv.appendChild(canvasWrapper);

    var textDiv = document.createElement('div');
    textDiv.className = 'textLayer';
    textDiv.tabIndex = 0;
    pageDiv.appendChild(textDiv);

    var viewer = document.getElementById('viewer') || document.body;
    viewer.appendChild(pageDiv);

    var started = performance.now();
    var textLayer = new PDF.TextLayer({
      textContentSource: page.streamTextContent({
        includeMarkedContent: true,
        disableNormalization: true,
      }),
      container: textDiv,
      viewport: viewport,
    });
    var context = canvas.getContext('2d');
    var renderTask = page.render({
      canvasContext: context,
      viewport: viewport,
      transform: outputScale !== 1 ? [outputScale, 0, 0, outputScale, 0, 0] : null,
    });
    await Promise.all([renderTask.promise, textLayer.render()]);
    var endOfContent = document.createElement('div');
    endOfContent.className = 'endOfContent';
    textDiv.appendChild(endOfContent);
    var elapsed = performance.now() - started;
    timings.pageRenderMs[pageNumber] = Number(elapsed.toFixed(1));
    if (timings.firstPageMs === null && openStartedAt !== null) {
      timings.firstPageMs = Number((performance.now() - openStartedAt).toFixed(1));
    }
    var entry = {
      page: page,
      pageDiv: pageDiv,
      textDiv: textDiv,
      textLayer: textLayer,
      viewport: viewport,
      canvas: canvas,
    };
    pages.set(pageNumber, entry);
    return {
      pageNumber: pageNumber,
      width: viewport.width,
      height: viewport.height,
      rotation: viewport.rotation,
      renderMs: Number(elapsed.toFixed(1)),
      spanCount: textDiv.querySelectorAll(':scope > span').length,
      textLength: textDiv.textContent.length,
    };
  }

  function getPage(pageNumber) {
    var entry = pages.get(pageNumber);
    if (!entry) throw new Error('Page ' + pageNumber + ' is not rendered');
    return entry;
  }

  function layerRect(pageNumber) {
    return getPage(pageNumber).textDiv.getBoundingClientRect();
  }

  function textNodes(pageNumber) {
    var entry = getPage(pageNumber);
    var walker = document.createTreeWalker(entry.textDiv, NodeFilter.SHOW_TEXT);
    var out = [];
    for (var node = walker.nextNode(); node; node = walker.nextNode()) {
      if (node.data && node.data.length > 0) out.push(node);
    }
    return out;
  }

  function nodeBox(node) {
    var range = document.createRange();
    range.selectNodeContents(node);
    var rects = Array.from(range.getClientRects()).filter(function (r) {
      return r.width > 0 && r.height > 0;
    });
    if (rects.length === 0) return null;
    var left = Math.min.apply(null, rects.map(function (r) { return r.left; }));
    var top = Math.min.apply(null, rects.map(function (r) { return r.top; }));
    var right = Math.max.apply(null, rects.map(function (r) { return r.right; }));
    var bottom = Math.max.apply(null, rects.map(function (r) { return r.bottom; }));
    return { left: left, top: top, right: right, bottom: bottom, width: right - left, height: bottom - top };
  }

  function wordSpans(text) {
    var words = [];
    var re = /\S+/g;
    var m;
    while ((m = re.exec(text))) {
      words.push({ start: m.index, end: m.index + m[0].length, text: m[0] });
    }
    return words;
  }

  function setSelectionByNodes(pageNumber, nodes, startNodeIndex, startOffset, endNodeIndex, endOffset) {
    var startNode = nodes[startNodeIndex];
    var endNode = nodes[endNodeIndex];
    if (!startNode || !endNode) throw new Error('Selection node index out of range');
    var range = document.createRange();
    range.setStart(startNode, startOffset);
    range.setEnd(endNode, endOffset);
    var selection = window.getSelection();
    selection.removeAllRanges();
    selection.addRange(range);
    return range;
  }

  function clearSelection() {
    var selection = window.getSelection();
    if (selection) selection.removeAllRanges();
  }

  function captureCurrentSelection(pageNumber) {
    var result = manager.captureHighlight(true);
    if (!result) return null;
    if (result.status !== 'captured') return result;
    return {
      status: 'captured',
      pageNumber: result.pageNumber,
      selectedText: result.selectedText,
      rects: result.rects,
    };
  }

  /*
   * Searchable text of a page's text layer. Whitespace runs (including the
   * spaces pdf.js inserts at line breaks via <br>) collapse to one space. Each
   * normalized character remembers the DOM node and offset it came from.
   */
  function buildSearchIndex(pageNumber) {
    var entry = getPage(pageNumber);
    var nodes = textNodes(pageNumber);
    var nodeIndexByNode = new Map();
    nodes.forEach(function (node, index) { nodeIndexByNode.set(node, index); });
    var items = [];
    function walk(parent) {
      var child = parent.firstChild;
      while (child) {
        if (child.nodeType === Node.TEXT_NODE) {
          if (child.data && child.data.length > 0) {
            items.push({ kind: 'text', node: child, nodeIndex: nodeIndexByNode.get(child) });
          }
        } else if (child.nodeType === Node.ELEMENT_NODE) {
          if (child.localName === 'br') {
            items.push({ kind: 'break' });
          } else if (!child.classList || !child.classList.contains('endOfContent')) {
            walk(child);
          }
        }
        child = child.nextSibling;
      }
    }
    walk(entry.textDiv);

    var norm = '';
    var map = [];
    var pendingSpace = false;
    var pendingRawStart = null;
    var pendingRawEnd = null;
    function flushSpace() {
      if (!pendingSpace || norm.length === 0) {
        pendingSpace = false;
        return;
      }
      if (norm[norm.length - 1] !== ' ') {
        norm += ' ';
        map.push({
          rawStart: pendingRawStart || pendingRawEnd,
          rawEnd: pendingRawEnd || pendingRawStart,
          syntheticSpace: true,
        });
      }
      pendingSpace = false;
    }
    for (var i = 0; i < items.length; i++) {
      var item = items[i];
      if (item.kind === 'break') {
        if (norm.length > 0) pendingSpace = true;
        continue;
      }
      var data = item.node.data;
      for (var off = 0; off < data.length; off++) {
        var ch = data[off];
        if (/\s/.test(ch)) {
          if (norm.length > 0) {
            pendingSpace = true;
            if (!pendingRawStart) pendingRawStart = { nodeIndex: item.nodeIndex, offset: off };
            pendingRawEnd = { nodeIndex: item.nodeIndex, offset: off + 1 };
          }
          continue;
        }
        if (pendingSpace) {
          flushSpace();
          pendingRawStart = null;
          pendingRawEnd = null;
        }
        norm += ch;
        map.push({
          rawStart: { nodeIndex: item.nodeIndex, offset: off },
          rawEnd: { nodeIndex: item.nodeIndex, offset: off + 1 },
          syntheticSpace: false,
        });
      }
    }
    return { norm: norm, map: map, nodes: nodes };
  }

  function occurrenceOffsets(haystack, needle) {
    var found = [];
    if (!needle) return found;
    var at = 0;
    while (true) {
      var i = haystack.indexOf(needle, at);
      if (i === -1) break;
      found.push(i);
      at = i + 1;
    }
    return found;
  }

  function selectQuote(pageNumber, quote) {
    var index = buildSearchIndex(pageNumber);
    var needle = normalizeText(quote);
    if (!needle) return { found: false, reason: 'empty quote' };
    var found = occurrenceOffsets(index.norm, needle);
    if (found.length === 0) {
      return { found: false, reason: 'not found', occurrences: 0 };
    }
    if (found.length > 1) {
      return { found: false, reason: 'ambiguous', occurrences: found.length };
    }
    var startPos = found[0];
    var endPos = startPos + needle.length;
    var start = index.map[startPos];
    var end = index.map[endPos - 1];
    var range = document.createRange();
    range.setStart(index.nodes[start.rawStart.nodeIndex], start.rawStart.offset);
    range.setEnd(index.nodes[end.rawEnd.nodeIndex], end.rawEnd.offset);
    var selection = window.getSelection();
    selection.removeAllRanges();
    selection.addRange(range);
    var captured = captureCurrentSelection(pageNumber);
    if (!captured || captured.status !== 'captured') {
      return { found: false, reason: 'capture failed', captured: captured };
    }
    return { found: true, captured: captured };
  }

  function rectsIntersectionArea(aRects, bRects) {
    var area = 0;
    for (var i = 0; i < aRects.length; i++) {
      var a = aRects[i];
      var ax1 = a.left;
      var ay1 = a.top;
      var ax2 = a.left + a.width;
      var ay2 = a.top + a.height;
      for (var j = 0; j < bRects.length; j++) {
        var b = bRects[j];
        var bx1 = b.left;
        var by1 = b.top;
        var bx2 = b.left + b.width;
        var by2 = b.top + b.height;
        var w = Math.max(0, Math.min(ax2, bx2) - Math.max(ax1, bx1));
        var h = Math.max(0, Math.min(ay2, by2) - Math.max(ay1, by1));
        area += w * h;
      }
    }
    return area;
  }

  function rectsArea(rects) {
    var area = 0;
    for (var i = 0; i < rects.length; i++) {
      area += Math.max(0, rects[i].width) * Math.max(0, rects[i].height);
    }
    return area;
  }

  function rectOverlap(aRects, bRects) {
    var inter = rectsIntersectionArea(aRects, bRects);
    var union = rectsArea(aRects) + rectsArea(bRects) - inter;
    if (union <= 0) return aRects.length === 0 && bRects.length === 0 ? 1 : 0;
    return inter / union;
  }

  /*
   * Characters whose glyph-box centre lies inside at least one stored rect,
   * read in DOM order. A single space is inserted wherever matched characters
   * are separated in the text stream (word gaps and line breaks).
   */
  function readWordsUnderRects(pageNumber, rects) {
    var entry = getPage(pageNumber);
    var box = entry.textDiv.getBoundingClientRect();
    var targets = rects
      .filter(function (r) { return r.width > 0 && r.height > 0; })
      .map(function (r) {
        return {
          left: box.left + r.left * box.width,
          top: box.top + r.top * box.height,
          right: box.left + (r.left + r.width) * box.width,
          bottom: box.top + (r.top + r.height) * box.height,
        };
      });
    if (targets.length === 0) return { text: '', matchedChars: 0 };

    var stream = [];
    function walk(parent) {
      var child = parent.firstChild;
      while (child) {
        if (child.nodeType === Node.TEXT_NODE) {
          var data = child.data || '';
          for (var i = 0; i < data.length; i++) {
            var range = document.createRange();
            range.setStart(child, i);
            range.setEnd(child, i + 1);
            var rectsOfChar = Array.from(range.getClientRects());
            var r = rectsOfChar[0] || range.getBoundingClientRect();
            var matched = false;
            if (r && r.width > 0 && r.height > 0) {
              var cx = (r.left + r.right) / 2;
              var cy = (r.top + r.bottom) / 2;
              for (var t = 0; t < targets.length; t++) {
                var target = targets[t];
                if (cx >= target.left && cx <= target.right && cy >= target.top && cy <= target.bottom) {
                  matched = true;
                  break;
                }
              }
            }
            stream.push({ ch: data[i], matched: matched });
          }
        } else if (child.nodeType === Node.ELEMENT_NODE) {
          if (child.localName === 'br') {
            stream.push({ ch: '\n', matched: false, isBreak: true });
          } else if (!child.classList || !child.classList.contains('endOfContent')) {
            walk(child);
          }
        }
        child = child.nextSibling;
      }
    }
    walk(entry.textDiv);

    var text = '';
    var lastMatched = -1;
    var matchedChars = 0;
    for (var k = 0; k < stream.length; k++) {
      if (!stream[k].matched) continue;
      if (lastMatched !== -1 && k - lastMatched > 1) text += ' ';
      text += stream[k].ch;
      lastMatched = k;
      matchedChars++;
    }
    return { text: text, matchedChars: matchedChars };
  }

  function paintHighlight(pageNumber, highlight) {
    var entry = getPage(pageNumber);
    var colour = highlight.colour || 'amber';
    manager.paint(
      entry.textDiv,
      [
        {
          id: highlight.id || 'spike-' + pageNumber,
          pageNumber: pageNumber,
          rects: highlight.rects || [],
          colour: colour,
        },
      ],
      colour
    );
    return {
      boxes: entry.textDiv.querySelectorAll('.highlight-box').length,
      groups: entry.textDiv.querySelectorAll('.highlight-group').length,
    };
  }

  /*
   * Group text nodes into visual lines for an unrotated page. Each line has
   * its nodes in reading order; two-column pages produce separate left and
   * right lines because a gutter is much wider than a word space.
   */
  function visualLines(pageNumber) {
    var entry = getPage(pageNumber);
    var layerBox = entry.textDiv.getBoundingClientRect();
    var nodes = textNodes(pageNumber);
    var described = [];
    nodes.forEach(function (node, index) {
      var box = nodeBox(node);
      if (box && box.width > 0 && box.height > 0) {
        described.push({ index: index, node: node, text: node.data, box: box });
      }
    });
    if (described.length === 0) return [];
    var heights = described.map(function (d) { return d.box.height; }).sort(function (a, b) { return a - b; });
    var medianHeight = heights[Math.floor(heights.length / 2)] || 12;
    var byTop = described.slice().sort(function (a, b) {
      var ac = a.box.top + a.box.height / 2;
      var bc = b.box.top + b.box.height / 2;
      return ac - bc || a.box.left - b.box.left;
    });
    var rows = [];
    byTop.forEach(function (d) {
      var cy = d.box.top + d.box.height / 2;
      var row = rows[rows.length - 1];
      if (!row || Math.abs(cy - row.center) > medianHeight * 0.5) {
        rows.push({ center: cy, items: [d] });
      } else {
        row.items.push(d);
        row.center = (row.center * (row.items.length - 1) + cy) / row.items.length;
      }
    });
    var lines = [];
    var gapLimit = Math.max(8, medianHeight * 1.6);
    rows.forEach(function (row) {
      var items = row.items.slice().sort(function (a, b) { return a.box.left - b.box.left; });
      var current = null;
      items.forEach(function (d) {
        if (!current || d.box.left - current.right > gapLimit) {
          current = { items: [], left: d.box.left, right: d.box.right, top: d.box.top, bottom: d.box.bottom, center: row.center };
          lines.push(current);
        }
        current.items.push(d);
        current.left = Math.min(current.left, d.box.left);
        current.right = Math.max(current.right, d.box.right);
        current.top = Math.min(current.top, d.box.top);
        current.bottom = Math.max(current.bottom, d.box.bottom);
      });
    });
    lines.forEach(function (line) {
      line.width = line.right - line.left;
      line.height = line.bottom - line.top;
      line.tokens = [];
      line.items.forEach(function (item) {
        var words = wordSpans(item.text);
        words.forEach(function (word) {
          line.tokens.push({
            nodeIndex: item.index,
            start: word.start,
            end: word.end,
            text: word.text,
            box: item.box,
          });
        });
      });
      line.rightColumn = line.left > layerBox.left + layerBox.width * 0.5;
      line.pageLeft = layerBox.left;
      line.pageWidth = layerBox.width;
    });
    lines.sort(function (a, b) { return a.top - b.top || a.left - b.left; });
    return lines;
  }

  function nextLineInColumn(lines, index) {
    var line = lines[index];
    var best = null;
    for (var i = 0; i < lines.length; i++) {
      var other = lines[i];
      if (other === line) continue;
      if (other.top < line.bottom - line.height * 0.25) continue;
      if (other.top - line.bottom > line.height * 2.5) continue;
      var overlap = Math.min(line.right, other.right) - Math.max(line.left, other.left);
      var minWidth = Math.min(line.width, other.width);
      if (overlap < minWidth * 0.5) continue;
      if (!best || other.top < best.top) best = other;
    }
    return best;
  }

  function descriptorKey(a, b, c, d) {
    return a + ':' + b + '-' + c + ':' + d;
  }

  function selectAndCapture(nodes, startNode, startOffset, endNode, endOffset, category) {
    setSelectionByNodes(0, nodes, startNode, startOffset, endNode, endOffset);
    var captured = captureCurrentSelection(0);
    clearSelection();
    if (!captured || captured.status !== 'captured') return null;
    return {
      category: category,
      start: [startNode, startOffset],
      end: [endNode, endOffset],
      captured: captured,
    };
  }

  function groupPhrases(tokens, maxSpan) {
    var phrases = [];
    for (var i = 0; i < tokens.length; i++) {
      for (var n = 1; n <= maxSpan && i + n <= tokens.length; n++) {
        var first = tokens[i];
        var last = tokens[i + n - 1];
        phrases.push({
          startNode: first.nodeIndex,
          startOffset: first.start,
          endNode: last.nodeIndex,
          endOffset: last.end,
          textLength: tokens.slice(i, i + n).reduce(function (s, t) { return s + t.text.length; }, 0),
        });
      }
    }
    return phrases;
  }

  function captureCandidates(pageNumber, options) {
    options = options || {};
    var entry = getPage(pageNumber);
    var nodes = textNodes(pageNumber);
    var index = buildSearchIndex(pageNumber);
    var rotation = entry.viewport.rotation || 0;
    var rawCandidates = [];
    var seen = new Set();

    function add(label, startNode, startOffset, endNode, endOffset, extra) {
      var key = label + '|' + descriptorKey(startNode, startOffset, endNode, endOffset);
      if (seen.has(key)) return;
      seen.add(key);
      rawCandidates.push({
        label: label,
        startNode: startNode,
        startOffset: startOffset,
        endNode: endNode,
        endOffset: endOffset,
        extra: extra || {},
      });
    }

    if (rotation !== 0) {
      // Rotated page: select inside single nodes and across adjacent nodes in
      // DOM order, since geometry runs along the rotated axis.
      for (var ni = 0; ni < nodes.length; ni++) {
        var words = wordSpans(nodes[ni].data);
        for (var s = 0; s < words.length; s += 2) {
          var span = Math.min(words.length, s + 2);
          add('rotated-single-line', ni, words[s].start, ni, words[span - 1].end, { rotation: rotation });
        }
        if (ni + 1 < nodes.length) {
          var w1 = wordSpans(nodes[ni].data);
          var w2 = wordSpans(nodes[ni + 1].data);
          if (w1.length && w2.length) {
            var lastWord = w1[w1.length - 1];
            add('rotated-across-line', ni, lastWord.start, ni + 1, w2[0].end, { rotation: rotation });
            if (w2.length > 1) {
              add('rotated-across-line', ni, lastWord.start, ni + 1, w2[1].end, { rotation: rotation });
            }
          }
        }
      }
    } else {
      var lines = visualLines(pageNumber);
      lines.forEach(function (line, li) {
        var tokens = line.tokens;
        if (tokens.length === 0) return;
        var singleCategory = line.rightColumn ? 'second-column' : 'single-line';
        for (var ti = 0; ti < tokens.length; ti++) {
          var first = tokens[ti];
          var maxEnd = Math.min(tokens.length, ti + 4);
          for (var tj = ti; tj < maxEnd; tj++) {
            var last = tokens[tj];
            if (tj > ti && (tj - ti + 1) > 3) continue;
            if (ti % 2 !== 0) continue; // deterministic subset
            add(
              singleCategory,
              first.nodeIndex,
              first.start,
              last.nodeIndex,
              last.end,
              { lineIndex: li }
            );
          }
        }
        var next = nextLineInColumn(lines, li);
        if (next && next.top > line.top) {
          var lastLineTokens = line.tokens;
          var nextTokens = next.tokens;
          if (lastLineTokens.length && nextTokens.length) {
            var prevWords = lastLineTokens.slice(-2);
            var nextWords = nextTokens.slice(0, 2);
            var acrossCategory = line.rightColumn && next.rightColumn ? 'second-column' : 'across-lines';
            add(
              acrossCategory,
              prevWords[0].nodeIndex,
              prevWords[0].start,
              nextWords[0].nodeIndex,
              nextWords[0].end,
              { lineIndex: li, lines: 2 }
            );
            if (nextWords.length > 1) {
              add(
                acrossCategory,
                prevWords[prevWords.length - 1].nodeIndex,
                prevWords[prevWords.length - 1].start,
                nextWords[1].nodeIndex,
                nextWords[1].end,
                { lineIndex: li, lines: 2 }
              );
            }
          }
          // Hyphenated line end: line i ends with '-' and line j starts with lowercase.
          var lastToken = line.tokens[line.tokens.length - 1];
          var nextToken = next.tokens[0];
          if (
            lastToken &&
            nextToken &&
            /-$/.test(lastToken.text) &&
            lastToken.text.length >= 3 &&
            /^[a-z]/.test(nextToken.text)
          ) {
            add(
              'hyphen-line-end',
              lastToken.nodeIndex,
              lastToken.start,
              nextToken.nodeIndex,
              nextToken.end,
              { lineIndex: li, lines: 2 }
            );
            var beforeHyphen = line.tokens[line.tokens.length - 2];
            if (beforeHyphen) {
              add(
                'hyphen-line-end',
                beforeHyphen.nodeIndex,
                beforeHyphen.start,
                nextToken.nodeIndex,
                nextToken.end,
                { lineIndex: li, lines: 2 }
              );
            }
            if (next.tokens.length > 1) {
              add(
                'hyphen-line-end',
                lastToken.nodeIndex,
                lastToken.start,
                next.tokens[1].nodeIndex,
                next.tokens[1].end,
                { lineIndex: li, lines: 2 }
              );
            }
          }
        }
      });
    }

    var results = [];
    rawCandidates.forEach(function (cand) {
      setSelectionByNodes(pageNumber, nodes, cand.startNode, cand.startOffset, cand.endNode, cand.endOffset);
      var captured = captureCurrentSelection(pageNumber);
      if (!captured || captured.status !== 'captured') return;
      var normalized = normalizeText(captured.selectedText);
      if (normalized.length < 6 || normalized.length > 180) return;
      if (captured.rects.length === 0) return;
      if (occurrenceOffsets(index.norm, normalized).length !== 1) {
        clearSelection();
        return;
      }
      results.push({
        category: cand.label,
        pageNumber: pageNumber,
        selectedText: captured.selectedText,
        rects: captured.rects,
        rotation: rotation,
        lines: captured.rects.length,
        start: cand.start,
        end: cand.end,
        extra: cand.extra,
      });
      clearSelection();
    });
    return results.map(function (r) {
      return {
        category: r.category,
        pageNumber: r.pageNumber,
        selectedText: r.selectedText,
        rects: r.rects,
        rotation: r.rotation,
        lines: r.lines,
      };
    });
  }

  function emptyStats() {
    return {
      count: 0,
      phoneFound: 0,
      phoneSameWords: 0,
      phoneOverlaps: [],
      phoneOverlapMin: null,
      phoneOverlapMedian: null,
      painted: 0,
      boxes: 0,
      readbackSameWords: 0,
    };
  }

  function finishStats(stats) {
    stats.phoneOverlapMin = stats.phoneOverlaps.length
      ? Number(Math.min.apply(null, stats.phoneOverlaps).toFixed(5))
      : null;
    stats.phoneOverlapMedian =
      stats.phoneOverlaps.length > 0
        ? Number(median(stats.phoneOverlaps).toFixed(5))
        : null;
    delete stats.phoneOverlaps;
    return stats;
  }

  function runReferences(references) {
    if (!pdfDoc) throw new Error('No document is open');
    var started = performance.now();
    var stats = emptyStats();
    var byCategory = {};
    var byPage = {};
    var pagesToRender = [];
    references.forEach(function (ref) {
      if (pagesToRender.indexOf(ref.pageNumber) === -1) pagesToRender.push(ref.pageNumber);
    });
    return (async function () {
      for (var p = 0; p < pagesToRender.length; p++) {
        if (!pages.has(pagesToRender[p])) await renderPage(pagesToRender[p]);
      }
      for (var i = 0; i < references.length; i++) {
        var ref = references[i];
        if (!byCategory[ref.category]) byCategory[ref.category] = [];
        if (!byPage[ref.pageNumber]) byPage[ref.pageNumber] = [];
        var cat = { count: 0, phoneSameWords: 0, readbackSameWords: 0, overlaps: [] };
        var pageCat = { count: 0, phoneSameWords: 0, readbackSameWords: 0, overlaps: [] };

        // Phone to web: find the reference words in the phone text layer,
        // select them, and capture the phone's web-format highlight.
        var selected = selectQuote(ref.pageNumber, ref.selectedText);
        stats.count++;
        cat.count++;
        pageCat.count++;
        if (selected.found) {
          stats.phoneFound++;
          var phone = selected.captured;
          var same = sameWords(phone.selectedText, ref.selectedText);
          if (same) {
            stats.phoneSameWords++;
            cat.phoneSameWords++;
            pageCat.phoneSameWords++;
          }
          var overlap = rectOverlap(phone.rects, ref.rects);
          stats.phoneOverlaps.push(overlap);
          cat.overlaps.push(overlap);
          pageCat.overlaps.push(overlap);
        }
        clearSelection();

        // Web to phone: draw the stored web highlight and read back the
        // words under its rectangles from the phone's text layer.
        var painted = paintHighlight(ref.pageNumber, {
          id: 'ref-' + i,
          rects: ref.rects,
          colour: 'amber',
        });
        if (painted.boxes > 0) {
          stats.painted++;
          stats.boxes += painted.boxes;
        }
        var readback = readWordsUnderRects(ref.pageNumber, ref.rects);
        if (sameWords(readback.text, ref.selectedText)) {
          stats.readbackSameWords++;
          cat.readbackSameWords++;
          pageCat.readbackSameWords++;
        }
        byCategory[ref.category].push(cat);
        byPage[ref.pageNumber].push(pageCat);
      }

      function aggregate(list) {
        return list.map(function (item) { return item; });
      }
      var byCategorySummary = {};
      Object.keys(byCategory).forEach(function (key) {
        var list = byCategory[key];
        var total = { count: 0, phoneSameWords: 0, readbackSameWords: 0, overlaps: [] };
        list.forEach(function (item) {
          total.count++;
          total.phoneSameWords += item.phoneSameWords;
          total.readbackSameWords += item.readbackSameWords;
          total.overlaps = total.overlaps.concat(item.overlaps);
        });
        byCategorySummary[key] = finishStats({
          count: total.count,
          phoneFound: total.count,
          phoneSameWords: total.phoneSameWords,
          phoneOverlaps: total.overlaps,
          painted: total.count,
          boxes: total.count,
          readbackSameWords: total.readbackSameWords,
        });
      });
      var byPageSummary = {};
      Object.keys(byPage).forEach(function (key) {
        var list = byPage[key];
        var total = { count: 0, phoneSameWords: 0, readbackSameWords: 0, overlaps: [] };
        list.forEach(function (item) {
          total.count++;
          total.phoneSameWords += item.phoneSameWords;
          total.readbackSameWords += item.readbackSameWords;
          total.overlaps = total.overlaps.concat(item.overlaps);
        });
        byPageSummary[key] = finishStats({
          count: total.count,
          phoneFound: total.count,
          phoneSameWords: total.phoneSameWords,
          phoneOverlaps: total.overlaps,
          painted: total.count,
          boxes: total.count,
          readbackSameWords: total.readbackSameWords,
        });
      });

      var summary = finishStats(stats);
      summary.byCategory = byCategorySummary;
      summary.byPage = byPageSummary;
      summary.elapsedMs = Number((performance.now() - started).toFixed(1));
      summary.timings = {
        openMs: timings.openMs === null ? null : Number(timings.openMs.toFixed(1)),
        firstPageMs: timings.firstPageMs,
        pageRenderMs: timings.pageRenderMs,
      };
      return summary;
    })();
  }

  globalThis.PdfSpike = {
    init: init,
    openDocument: openDocument,
    renderPage: renderPage,
    getTimings: function () { return timings; },
    getNumPages: function () { return pdfDoc ? pdfDoc.numPages : 0; },
    captureCandidates: captureCandidates,
    selectQuote: selectQuote,
    captureCurrentSelection: captureCurrentSelection,
    clearSelection: clearSelection,
    paintHighlight: paintHighlight,
    readWordsUnderRects: readWordsUnderRects,
    rectOverlap: rectOverlap,
    normalizeText: normalizeText,
    sameWords: sameWords,
    runReferences: runReferences,
    getLayerInfo: function (pageNumber) {
      var entry = getPage(pageNumber);
      var rect = entry.textDiv.getBoundingClientRect();
      return {
        pageNumber: pageNumber,
        width: rect.width,
        height: rect.height,
        rotation: entry.viewport.rotation,
        spanCount: entry.textDiv.querySelectorAll(':scope > span').length,
        textLength: entry.textDiv.textContent.length,
      };
    },
    debugLines: function (pageNumber) {
      return visualLines(pageNumber).map(function (line) {
        return {
          top: Number(line.top.toFixed(1)),
          left: Number(line.left.toFixed(1)),
          right: Number(line.right.toFixed(1)),
          bottom: Number(line.bottom.toFixed(1)),
          rightColumn: line.rightColumn,
          text: line.tokens.map(function (t) { return t.text; }).join(' '),
        };
      });
    },
  };
})();
