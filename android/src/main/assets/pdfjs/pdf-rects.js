/*
 * PDF highlight rectangle rules for spike #7.
 *
 * This is a small, self-contained mirror of the pure DOM geometry in
 * Nostos.Frontend/src/app/reader/pdf-reader/pdf-annotation-manager.ts
 * (captureHighlight, mergeLineRects, roundRect, rangeRects, paint), written
 * for this GPL-3.0 repository. The Playwright harness compares its output
 * against the real web class for every reference highlight. Shared by:
 * - tools/pdf-harness/run.cjs (Chromium reference data), and
 * - PdfSpikeActivity route (d) (the debug WebView).
 */
(function () {
  'use strict';

  /** Rectangles on one line become one, so the mark reads as a line of text. */
  function mergeLineRects(rects) {
    var merged = [];
    for (var i = 0; i < rects.length; i++) {
      var rect = rects[i];
      if (rect.width <= 0 || rect.height <= 0) continue;
      var line = merged[merged.length - 1];
      if (
        line &&
        Math.abs(line.top - rect.top) < rect.height / 2 &&
        rect.left >= line.left
      ) {
        var right = Math.max(line.left + line.width, rect.left + rect.width);
        var bottom = Math.max(line.top + line.height, rect.top + rect.height);
        line.top = Math.min(line.top, rect.top);
        line.width = right - line.left;
        line.height = bottom - line.top;
      } else {
        merged.push({
          left: rect.left,
          top: rect.top,
          width: rect.width,
          height: rect.height,
        });
      }
    }
    return merged;
  }

  /** A stored highlight needs no more precision than this; it keeps the note small. */
  function roundRect(rect) {
    return {
      left: Number(rect.left.toFixed(5)),
      top: Number(rect.top.toFixed(5)),
      width: Number(rect.width.toFixed(5)),
      height: Number(rect.height.toFixed(5)),
    };
  }

  function highlightFillRef(colour) {
    return 'var(--highlight-' + colour + ')';
  }

  function PdfAnnotationManager() {}

  PdfAnnotationManager.prototype.paint = function (textLayerDiv, highlights, colour) {
    var defaultColour = colour || 'sage';
    var highlightLayer = textLayerDiv.querySelector('.custom-highlight-layer');
    if (!highlightLayer) {
      highlightLayer = document.createElement('div');
      highlightLayer.className = 'custom-highlight-layer';
      textLayerDiv.appendChild(highlightLayer);
    } else {
      highlightLayer.replaceChildren();
    }

    highlights.forEach(function (h) {
      var markColour = h.colour || defaultColour;
      var group = document.createElement('div');
      group.className = 'highlight-group';
      if (h.id) group.setAttribute('data-note-id', h.id);
      (h.rects || []).forEach(function (rect) {
        var div = document.createElement('div');
        div.className = 'highlight-box';
        div.style.setProperty('--hl', highlightFillRef(markColour));
        div.style.setProperty('--hl-hover', 'var(--highlight-' + markColour + '-hover)');
        div.style.left = rect.left * 100 + '%';
        div.style.top = rect.top * 100 + '%';
        div.style.width = rect.width * 100 + '%';
        div.style.height = rect.height * 100 + '%';
        group.appendChild(div);
      });
      highlightLayer.appendChild(group);
      if (h.noted) {
        group.classList.add('has-note');
        (h.rects || []).forEach(function (rect) {
          var rule = document.createElement('div');
          rule.className = 'highlight-note-rule';
          rule.style.left = rect.left * 100 + '%';
          rule.style.top = (rect.top + rect.height) * 100 + '%';
          rule.style.width = rect.width * 100 + '%';
          highlightLayer.appendChild(rule);
        });
      }
    });
  };

  PdfAnnotationManager.prototype.captureHighlight = function (keepSelection) {
    if (keepSelection === undefined) keepSelection = false;
    var selection = window.getSelection();
    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) {
      return null;
    }
    var range = selection.getRangeAt(0);
    var selectedText = selection.toString().trim();
    if (!selectedText) return null;

    var startTextLayer = getClosestTextLayer(range.startContainer);
    var endTextLayer = getClosestTextLayer(range.endContainer);
    if (!startTextLayer || !endTextLayer) return null;
    var startPageNumber = getPageNumberFromLayer(startTextLayer);
    var endPageNumber = getPageNumberFromLayer(endTextLayer);
    if (!startPageNumber || !endPageNumber) return null;

    if (startPageNumber !== endPageNumber) {
      if (!keepSelection) selection.removeAllRanges();
      return { status: 'cross-page', selectedText: selectedText };
    }

    var rects = mergeLineRects(rangeRects(range, startTextLayer)).map(roundRect);
    if (!keepSelection) selection.removeAllRanges();
    return {
      status: 'captured',
      pageNumber: startPageNumber,
      rects: rects,
      selectedText: selectedText,
    };
  };

  PdfAnnotationManager.prototype.hitTest = function (textLayerDiv, highlights, x, y) {
    var page = textLayerDiv.getBoundingClientRect();
    if (!page || page.width <= 0 || page.height <= 0) return [];
    var hits = [];
    for (var i = 0; i < highlights.length; i++) {
      var highlight = highlights[i];
      if (!highlight.id) continue;
      var rects = highlight.rects || [];
      for (var j = 0; j < rects.length; j++) {
        var rect = rects[j];
        var left = page.left + rect.left * page.width;
        var top = page.top + rect.top * page.height;
        var right = left + rect.width * page.width;
        var bottom = top + rect.height * page.height;
        if (right > left && bottom > top && x >= left && x <= right && y >= top && y <= bottom) {
          hits.push({ identifier: highlight.id });
          break;
        }
      }
    }
    return hits;
  };

  PdfAnnotationManager.prototype.captureSelectionText = function () {
    var selection = window.getSelection();
    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) return null;
    var range = selection.getRangeAt(0);
    var startTextLayer = getClosestTextLayer(range.startContainer);
    var endTextLayer = getClosestTextLayer(range.endContainer);
    if (!startTextLayer || !endTextLayer) return null;
    var selectedText = selection.toString().trim();
    return selectedText || null;
  };

  function rangeRects(range, textLayer) {
    var pageRect = textLayer.getBoundingClientRect();
    return Array.from(range.getClientRects()).map(function (r) {
      return {
        left: (r.left - pageRect.left) / pageRect.width,
        top: (r.top - pageRect.top) / pageRect.height,
        width: r.width / pageRect.width,
        height: r.height / pageRect.height,
      };
    });
  }

  function getClosestTextLayer(node) {
    var current = node;
    while (current) {
      if (
        current instanceof Element &&
        current.classList.contains('textLayer')
      ) {
        return current;
      }
      current = current.parentNode;
    }
    return null;
  }

  function getPageNumberFromLayer(textLayer) {
    var pageDiv = textLayer.closest('.page');
    if (pageDiv && pageDiv.hasAttribute('data-page-number')) {
      return parseInt(pageDiv.getAttribute('data-page-number'), 10);
    }
    return null;
  }

  globalThis.NostosPdfAnnotation = {
    PdfAnnotationManager: PdfAnnotationManager,
    mergeLineRects: mergeLineRects,
    roundRect: roundRect,
    rangeRects: rangeRects,
  };
})();
