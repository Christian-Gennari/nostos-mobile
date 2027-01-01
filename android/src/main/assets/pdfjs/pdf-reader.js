/*
 * Nostos local PDF reader shell.
 *
 * Runs the exact pdf.js fork build the web app ships (ngx-extended-pdf-viewer
 * 32.1.4, pdf.js 6.5.1534 legacy -es5 build for WebView >= 80). The Kotlin
 * side serves only local files under https://appassets.androidplatform.net/.
 * Highlight rectangles follow the web app's PdfAnnotationManager rules in
 * pdf-rects.js; display text is always taken from saved notes, never derived
 * from rectangles here.
 */
(function () {
  'use strict';

  var BASE = new URL('./', document.baseURI).href;
  var VIEWER_FILE = 'viewer-6.5.1534-es5.mjs';
  var WORKER_FILE = 'pdf.worker-6.5.1534-es5.mjs';
  var MIN_ZOOM_PERCENT = 10;
  var MAX_ZOOM_PERCENT = 400;
  var ZOOM_STEP_PERCENT = 10;
  var MAX_CANVAS = 6;
  var PAGE_GAP = 12;
  var PAGE_PAD_TOP = 12;
  var DEFAULT_BOOK_URL = '/book.pdf';
  var FIRST_PART_BYTES = 65536;
  var SELECTION_REST_MS = 180;
  var HANDLE_DRAG_MS = 400;
  var HANDLE_SCROLL_LIMIT = 64;

  var PDF = null;
  var pdfDoc = null;
  var pdfWorker = null;
  var manager = null;
  var annotations = [];
  var annotationsOverridden = false;
  var pageSizes = new Map();
  var pageSizePromises = new Map();
  var pageEls = new Map();
  var pageLayouts = {};
  var rendered = new Map();
  var pendingRender = new Set();
  var renderTokens = new Map();
  var renderTasks = new Map();
  var wantedPages = [];

  var scroller = null;
  var pagesContainer = null;
  var numPages = 0;
  var laidOutWidth = 0;
  var ready = false;
  var zoomMode = 'page-width';
  var renderedZoomPercent = 100;
  var rotation = 0;
  var pageInverted = true;
  var dark = false;
  var singlePage = false;
  var generation = 1;
  var currentPage = 1;
  var lastReported = { pageNumber: 1, yPercent: 0 };
  var pendingJump = null;
  var renderBusy = false;
  var scrollRaf = 0;
  var reportTimer = 0;
  var selectionTimer = 0;
  var selectionPayloadText = '';
  var crossPageText = '';
  var ignoringSelection = false;
  var heldSelection = null;
  var scrollTopAtWords = 0;
  var scrolledByHand = false;
  var lastFocus = { node: null, offset: 0, time: 0 };
  var pinch = null;
  var touchTap = null;
  var lastTap = null;
  var pendingZoomPreview = null;
  var zoomPreviewRaf = 0;

  function callBridge(name, args) {
    var bridge = window.NostosPdfBridge;
    if (!bridge || typeof bridge[name] !== 'function') return null;
    try {
      return bridge[name].apply(bridge, args || []);
    } catch (err) {
      return null;
    }
  }

  function reportError(err) {
    var message = String((err && err.message) || err || 'Unknown error');
    if (message.length > 180) message = message.slice(0, 180);
    callBridge('onError', [message]);
  }

  function clearNode(node) {
    while (node && node.firstChild) node.removeChild(node.firstChild);
  }

  function clamp(value, min, max) {
    if (!Number.isFinite(value)) return min;
    return Math.min(max, Math.max(min, value));
  }

  function round5(value) {
    return Number((Math.round(value * 100000) / 100000).toFixed(5));
  }

  function loadScriptModule() {
    if (globalThis.pdfjsLib) {
      PDF = globalThis.pdfjsLib;
      return Promise.resolve();
    }
    return import(new URL(VIEWER_FILE, BASE).href).then(function () {
      PDF = globalThis.pdfjsLib;
      if (!PDF || typeof PDF.getDocument !== 'function') {
        throw new Error('pdf.js viewer module did not load');
      }
    });
  }

  // Reads one part of the book, `end` not included.
  function fetchPart(bookUrl, begin, end) {
    return fetch(bookUrl + '?part=' + begin + '-' + end).then(function (response) {
      if (!response.ok) throw new Error('The PDF part did not load');
      return response.arrayBuffer().then(function (buffer) {
        return { bytes: new Uint8Array(buffer), fileLength: Number(response.headers.get('X-File-Length')) };
      });
    });
  }

  // The WebView breaks HTTP Range requests that the app answers, so pdf.js
  // asks for its parts here instead of over Range.
  function openBook(bookUrl) {
    return fetchPart(bookUrl, 0, FIRST_PART_BYTES).then(function (first) {
      var transport = new PDF.PDFDataRangeTransport(
        first.fileLength,
        first.bytes,
        first.bytes.length >= first.fileLength,
      );
      transport.requestDataRange = function (begin, end) {
        fetchPart(bookUrl, begin, end)
          .then(function (part) {
            transport.onDataRange(begin, part.bytes);
          })
          .catch(reportError);
      };
      return transport;
    });
  }

  function startWorker() {
    if (pdfWorker) return;
    var workerUrl = new URL(WORKER_FILE, BASE).href;
    PDF.GlobalWorkerOptions.workerSrc = workerUrl;
    // The legacy build needs a worker passed explicitly through PDFWorker.
    var moduleWorker = new Worker(workerUrl, { type: 'module' });
    pdfWorker = new PDF.PDFWorker({ port: moduleWorker });
  }

  function readInitialState() {
    var raw = callBridge('getInitialState', []);
    if (typeof raw === 'string' && raw.length > 0) {
      try {
        return JSON.parse(raw);
      } catch (err) {
        // Fall through to defaults if the bridge supplied malformed JSON.
      }
    }
    if (raw && typeof raw === 'object') return raw;
    return {
      bookUrl: DEFAULT_BOOK_URL,
      initialPage: 1,
      initialYPercent: 0,
      dark: false,
      singlePage: false,
      highlights: [],
      zoom: 'page-width',
      rotation: 0,
      pageInverted: true,
    };
  }

  function applyAlgebraicStates() {
    if (!document.body) return;
    if (dark) document.body.classList.add('dark-reading');
    else document.body.classList.remove('dark-reading');
    if (pageInverted) document.body.classList.add('page-inverted');
    else document.body.classList.remove('page-inverted');
  }

  function applySinglePageState() {
    if (!scroller) return;
    if (singlePage) scroller.classList.add('single-page');
    else scroller.classList.remove('single-page');
  }

  function normaliseRotation(value) {
    var angle = Number(value) || 0;
    var wrapped = ((angle % 360) + 360) % 360;
    return (Math.round(wrapped / 90) % 4) * 90;
  }

  function currentScale() {
    var first = pageSizes.get(1) || defaultSize();
    var dims = rotatedSize(first);
    var width = (scroller ? scroller.clientWidth : 0) || window.innerWidth || 360;
    var height = (scroller ? scroller.clientHeight : 0) || window.innerHeight || 640;
    if (typeof zoomMode === 'number') {
      return clamp(zoomMode, MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT) / 100;
    }
    if (zoomMode === 'page-fit') {
      var fitWidth = width / Math.max(1, dims.width);
      var fitHeight = height / Math.max(1, dims.height);
      return Math.max(0.01, Math.min(fitWidth, fitHeight));
    }
    return Math.max(0.01, width / Math.max(1, dims.width));
  }

  function rotatedSize(size) {
    if (rotation % 180 !== 0) {
      return { width: size.height, height: size.width, rotation: size.rotation || 0 };
    }
    return { width: size.width, height: size.height, rotation: size.rotation || 0 };
  }

  function combinedRotation(pageNumber) {
    var size = pageSizes.get(pageNumber) || defaultSize();
    return (((size.rotation || 0) + rotation) % 360 + 360) % 360;
  }

  function pageScale() {
    return currentScale();
  }

  function defaultSize() {
    var first = pageSizes.get(1);
    if (first) return first;
    return { width: 612, height: 792, rotation: 0 };
  }

  function ensurePageSize(pageNumber) {
    if (pageSizes.has(pageNumber)) {
      return Promise.resolve(pageSizes.get(pageNumber));
    }
    var existing = pageSizePromises.get(pageNumber);
    if (existing) return existing;
    var promise = pdfDoc
      .getPage(pageNumber)
      .then(function (page) {
        var viewport = page.getViewport({ scale: 1 });
        var size = {
          width: viewport.width,
          height: viewport.height,
          rotation: viewport.rotation || 0,
        };
        setPageSize(pageNumber, size);
        return size;
      })
      .catch(function (err) {
        pageSizePromises.delete(pageNumber);
        throw err;
      });
    pageSizePromises.set(pageNumber, promise);
    return promise;
  }

  function setPageSize(pageNumber, size) {
    var old = pageSizes.get(pageNumber);
    if (
      old &&
      Math.abs(old.width - size.width) < 0.01 &&
      Math.abs(old.height - size.height) < 0.01 &&
      (old.rotation || 0) === (size.rotation || 0)
    ) {
      return;
    }
    pageSizes.set(pageNumber, size);
    if (!ready || !pageLayouts[pageNumber]) return;
    var position = getPosition();
    var beforeTop = pageLayouts[position.pageNumber]
      ? pageLayouts[position.pageNumber].top
      : 0;
    layoutAllPages();
    var afterTop = pageLayouts[position.pageNumber]
      ? pageLayouts[position.pageNumber].top
      : 0;
    if (Math.abs(afterTop - beforeTop) > 0.5) {
      scrollToPosition(position.pageNumber, position.yPercent);
    }
  }

  function createPageSkeleton() {
    pagesContainer = document.getElementById('pages');
    scroller = document.getElementById('scroller');
    clearNode(pagesContainer);
    pageEls.clear();
    pageLayouts = {};
    for (var pageNumber = 1; pageNumber <= numPages; pageNumber++) {
      var pageEl = document.createElement('div');
      pageEl.className = 'page';
      pageEl.setAttribute('data-page-number', String(pageNumber));
      pagesContainer.appendChild(pageEl);
      pageEls.set(pageNumber, pageEl);
    }
  }

  function layoutAllPages() {
    laidOutWidth = scroller.clientWidth || window.innerWidth;
    var scale = pageScale();
    var y = PAGE_PAD_TOP;
    for (var pageNumber = 1; pageNumber <= numPages; pageNumber++) {
      var el = pageEls.get(pageNumber);
      if (!el) continue;
      var size = rotatedSize(pageSizes.get(pageNumber) || defaultSize());
      var width = size.width * scale;
      var height = size.height * scale;
      el.style.width = width + 'px';
      el.style.height = height + 'px';
      el.style.setProperty('--scale-factor', String(scale));
      el.style.setProperty('--user-unit', '1');
      el.style.setProperty('--total-scale-factor', String(scale));
      pageLayouts[pageNumber] = {
        top: y,
        height: height,
        width: width,
      };
      y += height + PAGE_GAP;
    }
  }

  function readingOffset() {
    var height = (scroller ? scroller.clientHeight : 0) || window.innerHeight;
    return Math.min(height * 0.2, 120);
  }

  function pageAtPoint(point) {
    if (numPages <= 0) return 1;
    if (point < pageLayouts[1].top) return 1;
    var lo = 1;
    var hi = numPages;
    var found = numPages;
    while (lo <= hi) {
      var mid = Math.floor((lo + hi) / 2);
      var layout = pageLayouts[mid];
      if (!layout) break;
      if (point < layout.top) {
        hi = mid - 1;
      } else if (point >= layout.top + layout.height + PAGE_GAP) {
        lo = mid + 1;
      } else {
        found = mid;
        break;
      }
    }
    return clamp(found, 1, numPages);
  }

  function getPosition() {
    if (!scroller || numPages <= 0) {
      return { pageNumber: 1, yPercent: 0 };
    }
    var point = scroller.scrollTop + readingOffset();
    var pageNumber = pageAtPoint(point);
    var layout = pageLayouts[pageNumber];
    var yPercent = 0;
    if (layout && layout.height > 0) {
      yPercent = clamp((scroller.scrollTop - layout.top) / layout.height, 0, 1);
    }
    return { pageNumber: pageNumber, yPercent: yPercent };
  }

  function scrollToPosition(pageNumber, yPercent) {
    if (!scroller) return;
    var page = clamp(Math.round(Number(pageNumber) || 1), 1, Math.max(1, numPages));
    var layout = pageLayouts[page];
    if (!layout) return;
    var y = clamp(Number(yPercent) || 0, 0, 1);
    var top = layout.top + layout.height * y;
    scroller.scrollTop = Math.max(0, top);
    scrollTopAtWords = scroller.scrollTop;
  }

  function highlightsForPage(pageNumber) {
    var list = [];
    for (var i = 0; i < annotations.length; i++) {
      var h = annotations[i];
      if (!h || h.pageNumber !== pageNumber) continue;
      if (!h.rects || h.rects.length === 0) continue;
      list.push({
        id: h.id,
        pageNumber: h.pageNumber,
        rects: h.rects,
        colour: h.colour || 'sage',
        noted: !!h.noted,
      });
    }
    return list;
  }

  function paintPage(pageNumber) {
    var entry = rendered.get(pageNumber);
    if (!entry || !entry.textDiv) return;
    manager.paint(entry.textDiv, highlightsForPage(pageNumber), 'sage');
  }

  function repaintAllRendered() {
    rendered.forEach(function (entry, pageNumber) {
      if (entry.textDiv) paintPage(pageNumber);
    });
  }

  function bumpToken(pageNumber) {
    var token = (renderTokens.get(pageNumber) || 0) + 1;
    renderTokens.set(pageNumber, token);
    return token;
  }

  function cancelRenderTask(pageNumber) {
    var task = renderTasks.get(pageNumber);
    if (!task) return;
    renderTasks.delete(pageNumber);
    if (task.textLayer && typeof task.textLayer.cancel === 'function') {
      try {
        task.textLayer.cancel();
      } catch (err) {
        // Ignore cancel races.
      }
    }
    if (task.renderTask) {
      try {
        task.renderTask.cancel();
      } catch (err) {
        // Ignore cancel races.
      }
    }
  }

  function evictPage(pageNumber) {
    bumpToken(pageNumber);
    cancelRenderTask(pageNumber);
    pendingRender.delete(pageNumber);
    rendered.delete(pageNumber);
    var el = pageEls.get(pageNumber);
    if (el) {
      clearNode(el);
    }
  }

  /** Drawing a page again would drop the words selected on it. */
  function holdsSelection(pageNumber) {
    var entry = rendered.get(pageNumber);
    if (!entry || entry.generation !== generation) return false;
    var selection = window.getSelection();
    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) return false;
    var range = selection.getRangeAt(0);
    return entry.pageEl.contains(range.startContainer) || entry.pageEl.contains(range.endContainer);
  }

  function evictAllRendered() {
    var pages = [];
    rendered.forEach(function (entry, pageNumber) {
      pages.push(pageNumber);
    });
    pages.forEach(evictPage);
    pendingRender.forEach(function (pageNumber) {
      evictPage(pageNumber);
    });
    pendingRender.clear();
    renderTasks.forEach(function (task, pageNumber) {
      bumpToken(pageNumber);
      cancelRenderTask(pageNumber);
    });
  }

  function updateRenderedSizesForZoom() {
    rendered.forEach(function (entry, pageNumber) {
      var layout = pageLayouts[pageNumber];
      if (!layout) return;
      entry.pageEl.style.setProperty('--scale-factor', String(pageScale()));
      entry.pageEl.style.setProperty('--user-unit', '1');
      entry.pageEl.style.setProperty('--total-scale-factor', String(pageScale()));
    });
  }

  function visibleRange() {
    var top = scroller.scrollTop;
    var height = scroller.clientHeight || window.innerHeight;
    var buffer = height * 0.75;
    return {
      top: top,
      bottom: top + height,
      lo: top - buffer,
      hi: top + height + buffer,
    };
  }

  function distanceFromViewportCenter(pageNumber, top, height) {
    var layout = pageLayouts[pageNumber];
    if (!layout) return Number.MAX_VALUE;
    var pageCenter = layout.top + layout.height / 2;
    return Math.abs(pageCenter - (top + height / 2));
  }

  function updateVisiblePages() {
    if (!ready || !scroller || numPages <= 0) return;
    var range = visibleRange();
    var viewHeight = scroller.clientHeight || window.innerHeight;
    var farLo = range.lo - viewHeight * 1.5;
    var farHi = range.hi + viewHeight * 1.5;

    var toEvict = [];
    rendered.forEach(function (entry, pageNumber) {
      var layout = pageLayouts[pageNumber];
      if (
        !layout ||
        layout.top + layout.height < farLo ||
        layout.top > farHi ||
        entry.generation !== generation
      ) {
        toEvict.push(pageNumber);
      }
    });
    toEvict.forEach(function (pageNumber) {
      if (!holdsSelection(pageNumber)) evictPage(pageNumber);
    });

    var wanted = [];
    for (var pageNumber = 1; pageNumber <= numPages; pageNumber++) {
      var layout = pageLayouts[pageNumber];
      if (!layout) continue;
      if (layout.top + layout.height >= range.lo && layout.top <= range.hi) {
        wanted.push(pageNumber);
      }
    }
    wanted.sort(function (a, b) {
      return (
        distanceFromViewportCenter(a, range.top, viewHeight) -
        distanceFromViewportCenter(b, range.top, viewHeight)
      );
    });
    wantedPages = wanted.slice(0, MAX_CANVAS);

    while (rendered.size > MAX_CANVAS) {
      var farthest = -1;
      var farthestDistance = -1;
      rendered.forEach(function (entry, pageNumber) {
        if (!wantedPages.includes(pageNumber) && !holdsSelection(pageNumber)) {
          var d = distanceFromViewportCenter(pageNumber, range.top, viewHeight);
          if (d > farthestDistance) {
            farthestDistance = d;
            farthest = pageNumber;
          }
        }
      });
      if (farthest < 0) break;
      evictPage(farthest);
    }
    pumpRenderQueue();
  }

  function pickNextPageToRender() {
    for (var i = 0; i < wantedPages.length; i++) {
      var pageNumber = wantedPages[i];
      var entry = rendered.get(pageNumber);
      if (entry && entry.generation === generation) continue;
      if (pendingRender.has(pageNumber)) continue;
      if (rendered.size + pendingRender.size >= MAX_CANVAS) break;
      return pageNumber;
    }
    return null;
  }

  function pumpRenderQueue() {
    if (renderBusy || !ready) return;
    var next = pickNextPageToRender();
    if (next === null) return;
    renderBusy = true;
    var finish = function () {
      renderBusy = false;
      pumpRenderQueue();
    };
    renderPage(next).then(finish, function (err) {
      if (!isCancellation(err)) reportError(err);
      finish();
    });
  }

  function isCancellation(err) {
    return !!(err && (err.name === 'RenderingCancelledException' || err.name === 'AbortException'));
  }

  function renderPage(pageNumber) {
    var token = bumpToken(pageNumber);
    var renderGeneration = generation;
    pendingRender.add(pageNumber);
    var pageEl = pageEls.get(pageNumber);
    if (!pageEl) {
      pendingRender.delete(pageNumber);
      return Promise.resolve();
    }
    return ensurePageSize(pageNumber)
      .then(function () {
        if (token !== renderTokens.get(pageNumber) || renderGeneration !== generation) return null;
        return pdfDoc.getPage(pageNumber).then(function (page) {
          if (token !== renderTokens.get(pageNumber) || renderGeneration !== generation) return null;
          if (!wantedPages.includes(pageNumber)) return null;
          var scale = pageScale();
          var viewport = page.getViewport({ scale: scale, rotation: combinedRotation(pageNumber) });
          var ratio = Math.min(2, window.devicePixelRatio || 1);

          pageEl.style.width = viewport.width + 'px';
          pageEl.style.height = viewport.height + 'px';
          pageEl.style.setProperty('--scale-factor', String(scale));
          pageEl.style.setProperty('--user-unit', '1');
          pageEl.style.setProperty('--total-scale-factor', String(scale));
          clearNode(pageEl);

          var wrapper = document.createElement('div');
          wrapper.className = 'canvasWrapper';
          var canvas = document.createElement('canvas');
          canvas.width = Math.max(1, Math.floor(viewport.width * ratio));
          canvas.height = Math.max(1, Math.floor(viewport.height * ratio));
          wrapper.appendChild(canvas);
          pageEl.appendChild(wrapper);

          var textDiv = document.createElement('div');
          textDiv.className = 'textLayer';
          textDiv.tabIndex = 0;
          pageEl.appendChild(textDiv);

          var context = canvas.getContext('2d');
          var renderTask = page.render({
            canvasContext: context,
            viewport: viewport,
            transform: ratio !== 1 ? [ratio, 0, 0, ratio, 0, 0] : null,
          });
          var textLayer = new PDF.TextLayer({
            textContentSource: page.streamTextContent({
              includeMarkedContent: true,
              disableNormalization: true,
            }),
            container: textDiv,
            viewport: viewport,
          });
          renderTasks.set(pageNumber, { renderTask: renderTask, textLayer: textLayer });
          return Promise.all([renderTask.promise, textLayer.render()]).then(function () {
            if (token !== renderTokens.get(pageNumber) || renderGeneration !== generation) return;
            renderTasks.delete(pageNumber);
            var endOfContent = document.createElement('div');
            endOfContent.className = 'endOfContent';
            textDiv.appendChild(endOfContent);
            rendered.set(pageNumber, {
              pageEl: pageEl,
              textDiv: textDiv,
              canvas: canvas,
              textLayer: textLayer,
              endOfContent: endOfContent,
              generation: renderGeneration,
            });
            paintPage(pageNumber);
            if (readAloudMark && readAloudMark.pageNumber === pageNumber) {
              paintReadAloudMark(pageNumber, readAloudMark.rects);
              if (readAloudMark.keepInView !== false) {
                keepMarkInView(pageNumber);
              }
            }
          });
        });
      })
      .catch(function (err) {
        if (!isCancellation(err)) throw err;
      })
      .then(
        function () {
          pendingRender.delete(pageNumber);
        },
        function (err) {
          pendingRender.delete(pageNumber);
          throw err;
        },
      );
  }

  var programmaticScrollUntil = 0;

  function markProgrammaticScroll(ms) {
    var until = Date.now() + (ms || 600);
    if (until > programmaticScrollUntil) programmaticScrollUntil = until;
  }

  function scheduleReport(delay) {
    if (reportTimer) clearTimeout(reportTimer);
    reportTimer = setTimeout(function () {
      reportTimer = 0;
      reportPosition();
    }, delay);
  }

  function reportPosition() {
    if (!ready || !scroller || numPages <= 0) return;
    var pos = getPosition();
    currentPage = pos.pageNumber;
    var y = round5(pos.yPercent);
    if (
      pos.pageNumber === lastReported.pageNumber &&
      Math.abs(y - lastReported.yPercent) < 0.001
    ) {
      return;
    }
    lastReported = { pageNumber: pos.pageNumber, yPercent: y };
    var programmatic = Date.now() <= programmaticScrollUntil;
    callBridge('onPositionChanged', [pos.pageNumber, y, numPages, programmatic]);
  }

  function onScroll() {
    keepPlaceWhileSelecting(false);
    if (scrollRaf) return;
    markSelectionMoving();
    scrollRaf = window.requestAnimationFrame(function () {
      scrollRaf = 0;
      updateVisiblePages();
      scheduleReport(120);
    });
  }

  function scheduleSelectionCheck(delay) {
    if (selectionTimer) clearTimeout(selectionTimer);
    selectionTimer = setTimeout(function () {
      selectionTimer = 0;
      checkSelection();
    }, delay);
  }

  /** Tells the app once that the reported words or their place changed; the next check reports them again. */
  function markSelectionMoving() {
    if (!selectionPayloadText || ignoringSelection) return;
    selectionPayloadText = '';
    callBridge('onSelectionMoving', []);
    scheduleSelectionCheck(SELECTION_REST_MS);
  }

  /**
   * Keeps a dragged handle near the words. A text layer is loose lines with gaps
   * between them, and a finger over a gap would select to the end of the page or
   * the book. Like the pdf.js viewer, this puts the layer's empty end block
   * beside the moving end, so a gap selects nothing more. Unlike the viewer, it
   * covers the neighbour pages too, and keeps the block's own caret beside the words
   * so the browser has nowhere else to scroll to.
   */
  function guardSelectionGaps() {
    var selection = window.getSelection();
    var range =
      selection && selection.rangeCount > 0 && !selection.isCollapsed ? selection.getRangeAt(0) : null;
    if (!range) {
      rendered.forEach(resetEndOfContent);
      return;
    }
    if (selectsAcrossGapsItself()) return;
    // A dragged handle is always the focus of the selection, whichever end it is.
    var movesStart =
      selection.focusNode === range.startContainer && selection.focusOffset === range.startOffset;
    var anchor = movesStart ? range.startContainer : range.endContainer;
    if (anchor.nodeType === Node.TEXT_NODE) anchor = anchor.parentNode;
    if (!movesStart && range.endOffset === 0) {
      do {
        while (anchor && !anchor.previousSibling) anchor = anchor.parentNode;
        anchor = anchor && anchor.previousSibling;
      } while (anchor && !anchor.childNodes.length);
    }
    var layer = anchor && anchor.parentElement && anchor.parentElement.closest('.textLayer');
    if (!layer) return;
    var words = wordsOnly(range).getClientRects();
    var edge = words[movesStart ? 0 : words.length - 1] || anchor.getBoundingClientRect();
    var edgeX = movesStart ? edge.left : edge.right;
    rendered.forEach(function (entry) {
      var end = entry.endOfContent;
      var page = entry.textDiv.getBoundingClientRect();
      var caretTop = edge.top - page.top;
      if (entry.textDiv === layer) {
        var next = movesStart ? anchor : anchor.nextSibling;
        if (next !== end) anchor.parentElement.insertBefore(end, next);
      } else if (caretTop < 0) {
        if (entry.textDiv.firstChild !== end) entry.textDiv.insertBefore(end, entry.textDiv.firstChild);
      } else if (entry.textDiv.lastChild !== end) {
        entry.textDiv.appendChild(end);
      }
      entry.textDiv.classList.add('selecting');
      end.style.paddingTop = clamp(caretTop, 0, page.height - 1) + 'px';
      end.style.paddingLeft = clamp(edgeX - page.left, 0, page.width - 1) + 'px';
    });
  }

  /**
   * The browser scrolls to wherever a dragged handle lands. Near an edge that is a
   * line or two, but over a gap it can be the far end of a page, and the reader loses
   * the words. A handle's own drag sends no touches, so a touch means a real scroll.
   */
  function keepPlaceWhileSelecting(selectionEvent) {
    var selection = window.getSelection();
    var selecting = !!selection && selection.rangeCount > 0 && !selection.isCollapsed;
    var moved =
      selectionEvent ||
      selection.focusNode !== lastFocus.node ||
      selection.focusOffset !== lastFocus.offset;
    var dragging = moved || (!scrolledByHand && Date.now() - lastFocus.time < HANDLE_DRAG_MS);
    var jump = Math.abs(scroller.scrollTop - scrollTopAtWords);
    if (selecting && dragging && Date.now() > programmaticScrollUntil && jump > HANDLE_SCROLL_LIMIT) {
      scroller.scrollTop = scrollTopAtWords;
    } else {
      scrollTopAtWords = scroller.scrollTop;
    }
    if (selectionEvent) {
      scrolledByHand = false;
      lastFocus = { node: selection.focusNode, offset: selection.focusOffset, time: Date.now() };
    }
  }

  /** The pdf.js viewer leaves this to the browser from Chromium 148 on. */
  function selectsAcrossGapsItself() {
    var match = /\bChrome\/(\d+)\b/.exec(navigator.userAgent);
    return !!match && parseInt(match[1], 10) >= 148;
  }

  function resetEndOfContent(entry) {
    if (!entry.textDiv.classList.contains('selecting')) return;
    entry.textDiv.classList.remove('selecting');
    entry.endOfContent.removeAttribute('style');
    entry.textDiv.appendChild(entry.endOfContent);
  }

  function textLayerOf(node) {
    var element = node && node.nodeType === 1 ? node : node && node.parentElement;
    return element && element.closest ? element.closest('.textLayer') : null;
  }

  /** The same words without the marks and the end block a range can also run over. */
  function wordsOnly(range) {
    var root = range.commonAncestorContainer;
    if (root.nodeType === Node.TEXT_NODE) return range;
    var texts = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var first = null;
    var last = null;
    while (texts.nextNode()) {
      var text = texts.currentNode;
      if (!range.intersectsNode(text) || !text.data.trim()) continue;
      if (text === range.startContainer && range.startOffset >= text.length) continue;
      if (text === range.endContainer && range.endOffset === 0) continue;
      first = first || text;
      last = text;
    }
    if (!first) return range;
    var words = range.cloneRange();
    if (first !== range.startContainer) words.setStart(first, 0);
    if (last !== range.endContainer) words.setEnd(last, last.length);
    return words;
  }

  function pageOf(node) {
    return parseInt(textLayerOf(node).closest('.page').getAttribute('data-page-number'), 10);
  }

  /** The words of a range with its line breaks; a range's own text joins the lines. */
  function wordsIn(range) {
    var copy = range.cloneContents();
    copy.querySelectorAll('br').forEach(function (lineBreak) {
      lineBreak.replaceWith('\n');
    });
    return copy.textContent.trim();
  }

  /** What is selected, measured on its words alone. */
  function captureSelectedWords(selection) {
    var range = wordsOnly(selection.getRangeAt(0));
    var layer = textLayerOf(range.startContainer);
    var lastLayer = textLayerOf(range.endContainer);
    var words = wordsIn(range);
    if (!layer || !lastLayer || !words) return null;
    if (layer !== lastLayer) {
      return {
        status: 'cross-page',
        firstPage: pageOf(layer),
        lastPage: pageOf(lastLayer),
        selectedText: words,
      };
    }
    var rules = globalThis.NostosPdfAnnotation;
    return {
      status: 'captured',
      pageNumber: pageOf(layer),
      rects: rules.mergeLineRects(rules.rangeRects(range, layer)).map(rules.roundRect),
      bounds: selectionBounds(range),
      selectedText: words,
    };
  }

  /** The on-screen box of the selected words, as fractions of the page view. */
  function selectionBounds(range) {
    var width = window.innerWidth || 1;
    var height = window.innerHeight || 1;
    var box = null;
    var rects = range.getClientRects();
    for (var i = 0; i < rects.length; i++) {
      var r = rects[i];
      if (r.width <= 0 || r.height <= 0) continue;
      if (r.right <= 0 || r.left >= width || r.bottom <= 0 || r.top >= height) continue;
      box = box
        ? {
            left: Math.min(box.left, r.left),
            top: Math.min(box.top, r.top),
            right: Math.max(box.right, r.right),
            bottom: Math.max(box.bottom, r.bottom),
          }
        : { left: r.left, top: r.top, right: r.right, bottom: r.bottom };
    }
    box = box || range.getBoundingClientRect();
    return {
      left: round5(box.left / width),
      top: round5(box.top / height),
      width: round5((box.right - box.left) / width),
      height: round5((box.bottom - box.top) / height),
    };
  }

  function checkSelection() {
    if (ignoringSelection) return;
    var selection = window.getSelection();
    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) {
      selectionPayloadText = '';
      crossPageText = '';
      callBridge('onSelectionCleared', []);
      return;
    }
    var range = selection.getRangeAt(0);
    if (!range || selection.toString().trim().length === 0) {
      selectionPayloadText = '';
      crossPageText = '';
      callBridge('onSelectionCleared', []);
      return;
    }
    var captured = captureSelectedWords(selection);
    if (!captured) return;
    if (captured.status === 'cross-page') {
      if (crossPageText !== captured.selectedText) {
        crossPageText = captured.selectedText;
        selectionPayloadText = '';
        callBridge('onCrossPageSelection', [
          captured.firstPage,
          captured.lastPage,
          captured.selectedText,
        ]);
      }
      return;
    }
    if (captured.status !== 'captured') return;
    if (!captured.rects || captured.rects.length === 0) return;
    var payload = {
      pageNumber: captured.pageNumber,
      rects: captured.rects,
      selectedText: captured.selectedText,
      bounds: captured.bounds,
    };
    var serialized = JSON.stringify(payload);
    if (serialized === selectionPayloadText) return;
    selectionPayloadText = serialized;
    crossPageText = '';
    callBridge('onSelectionChanged', [serialized]);
  }

  /** Takes the selection off the page while a sheet covers it, and puts it back after. */
  function holdSelection(hold) {
    var selection = window.getSelection();
    if (hold) {
      if (heldSelection || !selection || selection.rangeCount === 0 || selection.isCollapsed) return;
      heldSelection = selection.getRangeAt(0).cloneRange();
      ignoringSelection = true;
      selection.removeAllRanges();
      return;
    }
    if (!heldSelection) return;
    var range = heldSelection;
    heldSelection = null;
    ignoringSelection = false;
    if (range.startContainer.isConnected && range.endContainer.isConnected) {
      selection.removeAllRanges();
      selection.addRange(range);
    }
    scheduleSelectionCheck(0);
  }

  function clearSelection() {
    heldSelection = null;
    ignoringSelection = true;
    try {
      var selection = window.getSelection();
      if (selection) selection.removeAllRanges();
    } catch (err) {
      // Ignore selection errors.
    }
    selectionPayloadText = '';
    crossPageText = '';
    window.setTimeout(function () {
      ignoringSelection = false;
    }, 60);
  }

  function onScrollerClick(event) {
    var selection = window.getSelection();
    if (selection && !selection.isCollapsed && selection.toString().trim().length > 0) return;
    var x = event.clientX;
    var y = event.clientY;
    var foundId = null;
    rendered.forEach(function (entry, pageNumber) {
      if (foundId) return;
      var box = entry.textDiv.getBoundingClientRect();
      if (x < box.left || x > box.right || y < box.top || y > box.bottom) return;
      var hits = manager.hitTest(entry.textDiv, highlightsForPage(pageNumber), x, y);
      if (hits.length > 0) foundId = hits[0].identifier;
    });
    if (foundId) callBridge('onHighlightTapped', [foundId]);
  }

  function normaliseZoomMode(value) {
    if (typeof value === 'number' || (typeof value === 'string' && /^\d+(\.\d+)?$/.test(value.trim()))) {
      var numeric = Number(value);
      if (!isFinite(numeric) || numeric <= 0) return null;
      return clamp(Math.round(numeric), MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT);
    }
    if (value === 'page-fit' || value === 'whole-page') return 'page-fit';
    if (value === 'page-width' || value === 'fit-width') return 'page-width';
    return null;
  }

  function reportViewState() {
    if (!scroller) return;
    renderedZoomPercent = round5(pageScale() * 100);
    callBridge('onViewStateChanged', [
      JSON.stringify({
        zoom: zoomMode,
        renderedPercent: renderedZoomPercent,
        rotation: rotation,
      }),
    ]);
  }

  function setZoomValue(newZoom) {
    zoomMode = clamp(newZoom, MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT);
    layoutAllPages();
  }

  function previewZoom(percent) {
    pendingZoomPreview = clamp(percent, MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT);
    if (zoomPreviewRaf) return;
    zoomPreviewRaf = window.requestAnimationFrame(function () {
      zoomPreviewRaf = 0;
      if (pendingZoomPreview === null) return;
      var target = pendingZoomPreview;
      pendingZoomPreview = null;
      var position = getPosition();
      zoomMode = Math.round(target);
      setZoomValue(zoomMode);
      scrollToPosition(position.pageNumber, position.yPercent);
      updateRenderedSizesForZoom();
    });
  }

  function commitZoom() {
    if (pendingZoomPreview !== null) {
      var target = pendingZoomPreview;
      pendingZoomPreview = null;
      var pos = getPosition();
      zoomMode = Math.round(clamp(target, MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT));
      setZoomValue(zoomMode);
      scrollToPosition(pos.pageNumber, pos.yPercent);
    }
    generation++;
    evictAllRendered();
    layoutAllPages();
    updateVisiblePages();
    scheduleReport(0);
    reportViewState();
  }

  function applyZoomMode(value) {
    var target = normaliseZoomMode(value);
    if (target === null) return;
    if (target === zoomMode) return;
    var position = getPosition();
    zoomMode = target;
    generation++;
    evictAllRendered();
    layoutAllPages();
    scrollToPosition(position.pageNumber, position.yPercent);
    updateVisiblePages();
    scheduleReport(0);
    reportViewState();
  }

  function stepZoom(direction) {
    var base = typeof zoomMode === 'number' ? zoomMode : Math.round(renderedZoomPercent || 100);
    var next = clamp(base + direction * ZOOM_STEP_PERCENT, MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT);
    applyZoomMode(next);
  }

  function zoomIn() {
    stepZoom(1);
  }

  function zoomOut() {
    stepZoom(-1);
  }

  function fitWidth() {
    if (scroller) scroller.scrollLeft = 0;
    applyZoomMode('page-width');
  }

  function applyRotation(degrees) {
    var next = normaliseRotation(degrees);
    if (next === rotation) return;
    var position = getPosition();
    rotation = next;
    generation++;
    evictAllRendered();
    layoutAllPages();
    scrollToPosition(position.pageNumber, position.yPercent);
    updateVisiblePages();
    scheduleReport(0);
    reportViewState();
  }

  function toggleDoubleTapZoom() {
    var selection = window.getSelection();
    if (selection && !selection.isCollapsed && selection.toString().trim().length > 0) return;
    applyZoomMode(renderedZoomPercent > 105 ? 'page-width' : 200);
  }

  function touchDistance(touches) {
    var dx = touches[0].clientX - touches[1].clientX;
    var dy = touches[0].clientY - touches[1].clientY;
    return Math.sqrt(dx * dx + dy * dy);
  }

  function installGestures() {
    scroller.addEventListener('scroll', onScroll, { passive: true });
    scroller.addEventListener('click', onScrollerClick);
    scroller.addEventListener(
      'touchstart',
      function (event) {
        scrolledByHand = true;
        if (event.touches.length === 2) {
          pinch = { distance: touchDistance(event.touches), startPercent: renderedZoomPercent };
          touchTap = null;
          lastTap = null;
        } else if (event.touches.length === 1) {
          touchTap = {
            x: event.touches[0].clientX,
            y: event.touches[0].clientY,
            time: Date.now(),
            moved: false,
          };
        }
      },
      { passive: true },
    );
    scroller.addEventListener(
      'touchmove',
      function (event) {
        if (event.touches.length === 2 && pinch) {
          if (pinch.distance > 0) {
            previewZoom(pinch.startPercent * (touchDistance(event.touches) / pinch.distance));
          }
          if (event.cancelable) event.preventDefault();
        } else if (event.touches.length === 1 && touchTap) {
          var dx = event.touches[0].clientX - touchTap.x;
          var dy = event.touches[0].clientY - touchTap.y;
          if (Math.abs(dx) > 10 || Math.abs(dy) > 10) touchTap.moved = true;
        }
      },
      { passive: false },
    );
    scroller.addEventListener(
      'touchend',
      function (event) {
        if (pinch) {
          if (event.touches.length === 0) {
            pinch = null;
            commitZoom();
          }
          touchTap = null;
          return;
        }
        if (
          touchTap &&
          !touchTap.moved &&
          event.changedTouches.length === 1 &&
          Date.now() - touchTap.time < 300
        ) {
          var now = Date.now();
          var x = event.changedTouches[0].clientX;
          var y = event.changedTouches[0].clientY;
          if (
            lastTap &&
            now - lastTap.time < 320 &&
            Math.abs(lastTap.x - x) < 30 &&
            Math.abs(lastTap.y - y) < 30
          ) {
            lastTap = null;
            toggleDoubleTapZoom();
          } else {
            lastTap = { x: x, y: y, time: now };
          }
        }
        touchTap = null;
      },
      { passive: true },
    );
    scroller.addEventListener('touchend', function () {
      scheduleReport(250);
    });
    document.addEventListener('selectionchange', function () {
      keepPlaceWhileSelecting(true);
      guardSelectionGaps();
      markSelectionMoving();
      scheduleSelectionCheck(SELECTION_REST_MS);
    });
    scroller.addEventListener('mouseup', function () {
      scheduleSelectionCheck(60);
    });
    scroller.addEventListener('touchend', function () {
      scheduleSelectionCheck(220);
    });
    window.addEventListener('resize', onResize);
  }

  function onResize() {
    if (!ready || !scroller) return;
    var first = pageSizes.get(1);
    if (!first) return;
    var width = scroller.clientWidth || window.innerWidth;
    if (!width) return;
    // The keyboard and bars change only the height. Pages sized by width stay as they
    // are then, and so do the words selected on them.
    if (width === laidOutWidth && zoomMode !== 'page-fit') {
      updateVisiblePages();
      scheduleReport(0);
      markSelectionMoving();
      return;
    }
    var pos = getPosition();
    generation++;
    evictAllRendered();
    layoutAllPages();
    scrollToPosition(pos.pageNumber, pos.yPercent);
    updateVisiblePages();
    scheduleReport(0);
    reportViewState();
  }

  function flattenOutline(items, depth, out) {
    if (!items || !items.length) return Promise.resolve(out);
    var chain = Promise.resolve();
    items.forEach(function (item) {
      chain = chain.then(function () {
        var pageNumber = 1;
        var destPromise = Promise.resolve(item && item.dest);
        return destPromise
          .then(function (dest) {
            if (typeof dest === 'string') {
              return pdfDoc.getDestination(dest).catch(function () {
                return null;
              });
            }
            return dest;
          })
          .then(function (dest) {
            if (Array.isArray(dest) && dest.length > 0 && dest[0]) {
              return pdfDoc.getPageIndex(dest[0]).then(function (index) {
                pageNumber = Number(index) + 1;
              });
            }
          })
          .catch(function () {
            pageNumber = 1;
          })
          .then(function () {
            var title = item && item.title ? String(item.title).trim() : '';
            if (title) out.push({ title: title, pageNumber: pageNumber, depth: depth });
            if (item && item.items && item.items.length) {
              return flattenOutline(item.items, depth + 1, out);
            }
          });
      });
    });
    return chain.then(function () {
      return out;
    });
  }

  function loadOutline() {
    if (!pdfDoc || typeof pdfDoc.getOutline !== 'function') {
      callBridge('onOutline', ['[]']);
      return Promise.resolve();
    }
    return pdfDoc
      .getOutline()
      .then(function (outline) {
        return flattenOutline(outline || [], 0, []);
      })
      .then(function (items) {
        callBridge('onOutline', [JSON.stringify(items)]);
      })
      .catch(function () {
        callBridge('onOutline', ['[]']);
      });
  }

  function goToPosition(pageNumber, yPercent) {
    var requestedPage = Math.max(1, Math.round(Number(pageNumber) || 1));
    var y = clamp(Number(yPercent) || 0, 0, 1);
    if (!ready) {
      pendingJump = { pageNumber: requestedPage, yPercent: y };
      return;
    }
    var page = clamp(requestedPage, 1, Math.max(1, numPages));
    if (!pageSizes.has(page)) {
      ensurePageSize(page)
        .then(function () {
          layoutAllPages();
          markProgrammaticScroll(800);
          scrollToPosition(page, y);
          updateVisiblePages();
          scheduleReport(0);
        })
        .catch(reportError);
      return;
    }
    markProgrammaticScroll(800);
    scrollToPosition(page, y);
    updateVisiblePages();
    scheduleReport(0);
  }

  function setHighlights(value) {
    var parsed = value;
    if (typeof value === 'string') {
      try {
        parsed = JSON.parse(value);
      } catch (err) {
        parsed = [];
      }
    }
    annotations = Array.isArray(parsed) ? parsed : [];
    annotationsOverridden = true;
    repaintAllRendered();
  }

  function setDark(value) {
    dark = !!value;
    applyAlgebraicStates();
  }

  function setSinglePage(value) {
    singlePage = !!value;
    applySinglePageState();
  }

  function setPageInverted(value) {
    pageInverted = !!value;
    applyAlgebraicStates();
  }

  function setZoomMode(value) {
    applyZoomMode(value);
  }

  // --- Read aloud: page text for the voice, and the sentence mark ---

  var readAloudMark = null;

  function paintReadAloudMark(pageNumber, rects) {
    var entry = rendered.get(pageNumber);
    if (!entry || !entry.textDiv) return;
    var textLayerDiv = entry.textDiv;
    var layer = textLayerDiv.querySelector('.read-aloud-mark-layer');
    if (!rects || rects.length === 0) {
      if (layer && layer.parentNode) layer.parentNode.removeChild(layer);
      return;
    }
    if (!layer) {
      layer = document.createElement('div');
      layer.className = 'read-aloud-mark-layer';
      textLayerDiv.appendChild(layer);
    } else {
      clearNode(layer);
    }
    rects.forEach(function (rect) {
      var box = document.createElement('div');
      box.className = 'read-aloud-mark-box';
      box.style.left = rect.left * 100 + '%';
      box.style.top = rect.top * 100 + '%';
      box.style.width = rect.width * 100 + '%';
      box.style.height = rect.height * 100 + '%';
      layer.appendChild(box);
    });
  }

  function keepMarkInView(pageNumber) {
    if (!scroller) return;
    var entry = rendered.get(pageNumber);
    if (!entry || !entry.textDiv) return;
    var box = entry.textDiv.querySelector('.read-aloud-mark-box');
    if (!box || typeof box.getBoundingClientRect !== 'function') return;
    var mark = box.getBoundingClientRect();
    var view = scroller.getBoundingClientRect();
    if (mark.height === 0 || view.height === 0) return;
    // The transport floats over the bottom of the page, hence the larger margin there.
    var visible =
      mark.top >= view.top + 8 &&
      mark.bottom <= view.bottom - 96 &&
      mark.left >= view.left &&
      mark.left <= view.right - 40;
    if (visible) return;
    if (typeof box.scrollIntoView === 'function') {
      markProgrammaticScroll(800);
      box.scrollIntoView({ block: 'center', inline: 'nearest' });
    }
  }

  function showReadAloudMark(pageNumber, value, keepInView) {
    var shouldKeepInView = keepInView !== false;
    var rects = value;
    if (typeof value === 'string') {
      try {
        rects = JSON.parse(value);
      } catch (err) {
        rects = [];
      }
    }
    if (!Array.isArray(rects)) rects = [];
    var previous = readAloudMark;
    readAloudMark =
      rects.length > 0
        ? { pageNumber: pageNumber, rects: rects, keepInView: shouldKeepInView }
        : null;
    if (previous && previous.pageNumber !== pageNumber) {
      paintReadAloudMark(previous.pageNumber, []);
    }
    if (pageNumber > 0) {
      paintReadAloudMark(pageNumber, rects);
      if (shouldKeepInView) {
        keepMarkInView(pageNumber);
      }
    }
  }

  function clearReadAloudMark() {
    showReadAloudMark(0, []);
  }

  function getPageText(pageNumber) {
    if (!pdfDoc || !numPages) {
      callBridge('onPageText', [pageNumber, 'null']);
      return;
    }
    var number = clamp(Math.round(Number(pageNumber) || 1), 1, numPages);
    pdfDoc
      .getPage(number)
      .then(function (page) {
        return Promise.all([page.getTextContent(), Promise.resolve(page.getViewport({ scale: 1 }))]).then(function (values) {
          var content = values[0];
          var viewport = values[1];
          var items = (content && Array.isArray(content.items) ? content.items : []).map(function (item) {
            return {
              str: typeof item.str === 'string' ? item.str : '',
              transform: Array.isArray(item.transform) ? item.transform : [1, 0, 0, 1, 0, 0],
              width: typeof item.width === 'number' ? item.width : 0,
              height: typeof item.height === 'number' ? item.height : 0,
              hasEOL: item.hasEOL === true || item.hasEol === true,
            };
          });
          var payload = {
            items: items,
            geometry: {
              width: viewport.width,
              height: viewport.height,
              transform: viewport.transform,
            },
          };
          callBridge('onPageText', [number, JSON.stringify(payload)]);
        });
      })
      .catch(function () {
        callBridge('onPageText', [number, 'null']);
      });
  }

  function boot() {
    var initial = readInitialState();
    manager = new globalThis.NostosPdfAnnotation.PdfAnnotationManager();
    var initialAnnotations = Array.isArray(initial.highlights) ? initial.highlights : [];
    if (!annotationsOverridden) annotations = initialAnnotations;
    dark = initial.dark === true ? true : initial.dark === false ? false : dark;
    singlePage = !!initial.singlePage;
    rotation = normaliseRotation(initial.rotation);
    var parsedZoom = normaliseZoomMode(initial.zoom);
    zoomMode = parsedZoom === null ? 'page-width' : parsedZoom;
    pageInverted = initial.pageInverted !== false;
    applyAlgebraicStates();

    scroller = document.getElementById('scroller');
    pagesContainer = document.getElementById('pages');
    installGestures();
    applySinglePageState();

    var initialPage = Math.max(1, Math.round(Number(initial.initialPage) || 1));
    var initialY = clamp(Number(initial.initialYPercent) || 0, 0, 1);
    var bookUrl = initial.bookUrl || DEFAULT_BOOK_URL;

    return loadScriptModule()
      .then(function () {
        startWorker();
        return openBook(new URL(bookUrl, location.href).href);
      })
      .then(function (transport) {
        var params = {
          range: transport,
          worker: pdfWorker,
          cMapUrl: new URL('cmaps/', BASE).href,
          cMapPacked: true,
          standardFontDataUrl: new URL('standard_fonts/', BASE).href,
          wasmUrl: new URL('wasm/', BASE).href,
        };
        return PDF.getDocument(params).promise;
      })
      .then(function (doc) {
        pdfDoc = doc;
        numPages = doc.numPages;
        if (!numPages || numPages < 1) throw new Error('The PDF has no pages');
        initialPage = clamp(initialPage, 1, numPages);
        var jumpPage = pendingJump ? clamp(pendingJump.pageNumber, 1, numPages) : null;
        return Promise.all([
          ensurePageSize(1),
          initialPage !== 1 ? ensurePageSize(initialPage) : null,
          jumpPage && jumpPage !== 1 && jumpPage !== initialPage ? ensurePageSize(jumpPage) : null,
        ]);
      })
      .then(function () {
        createPageSkeleton();
        layoutAllPages();
        var jump = pendingJump || { pageNumber: initialPage, yPercent: initialY };
        jump.pageNumber = clamp(jump.pageNumber, 1, numPages);
        pendingJump = null;
        markProgrammaticScroll(1000);
        scrollToPosition(jump.pageNumber, jump.yPercent);
        ready = true;
        lastReported = { pageNumber: 0, yPercent: -1 };
        currentPage = jump.pageNumber;
        updateVisiblePages();
        reportViewState();
        callBridge('onDocumentReady', [numPages]);
        scheduleReport(0);
        loadOutline();
      })
      .catch(reportError);
  }

  globalThis.NostosPdfReader = {
    goToPosition: goToPosition,
    setHighlights: setHighlights,
    setDark: setDark,
    setSinglePage: setSinglePage,
    setPageInverted: setPageInverted,
    setRotation: applyRotation,
    setZoom: setZoomMode,
    clearSelection: clearSelection,
    holdSelection: holdSelection,
    zoomIn: zoomIn,
    zoomOut: zoomOut,
    fitWidth: fitWidth,
    getPageText: getPageText,
    showReadAloudMark: showReadAloudMark,
    clearReadAloudMark: clearReadAloudMark,
    getState: function () {
      return {
        ready: ready,
        pageNumber: currentPage,
        numPages: numPages,
        zoom: zoomMode,
        renderedPercent: renderedZoomPercent,
        rotation: rotation,
        pageInverted: pageInverted,
        dark: dark,
        singlePage: singlePage,
        rendered: rendered.size,
        pending: pendingRender.size,
      };
    },
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () {
      boot();
    });
  } else {
    boot();
  }
})();
