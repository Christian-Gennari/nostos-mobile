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
    var geometry = layerGeometry(textLayerDiv);
    if (!geometry || geometry.width <= 0 || geometry.height <= 0) return [];
    var hits = [];
    for (var i = 0; i < highlights.length; i++) {
      var highlight = highlights[i];
      if (!highlight.id) continue;
      var rects = highlight.rects || [];
      for (var j = 0; j < rects.length; j++) {
        var rect = rects[j];
        var box = normalizedRectToViewport(geometry, rect.left, rect.top, rect.width, rect.height);
        if (box.right > box.left && box.bottom > box.top && x >= box.left && x <= box.right && y >= box.top && y <= box.bottom) {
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

  function parseMatrix(transform) {
    if (!transform || transform === 'none') {
      return { a: 1, b: 0, c: 0, d: 1, e: 0, f: 0 };
    }
    var match = /matrix\(([^)]+)\)/.exec(transform);
    if (!match) {
      return { a: 1, b: 0, c: 0, d: 1, e: 0, f: 0 };
    }
    var parts = match[1].split(',').map(function (part) {
      return parseFloat(part);
    });
    if (parts.length < 6 || parts.some(function (value) { return !Number.isFinite(value); })) {
      return { a: 1, b: 0, c: 0, d: 1, e: 0, f: 0 };
    }
    return { a: parts[0], b: parts[1], c: parts[2], d: parts[3], e: parts[4], f: parts[5] };
  }

  /**
   * Maps a text layer's local coordinates to the viewport, accounting for the
   * CSS rotation pdf.js applies to a rotated page's text layer. A highlight
   * rectangle is stored as fractions of the layer's own unrotated box, so a
   * rotation never changes the stored numbers.
   */
  function layerGeometry(textLayer) {
    if (!textLayer) return null;
    var width = textLayer.offsetWidth || 0;
    var height = textLayer.offsetHeight || 0;
    var pageDiv = textLayer.closest ? textLayer.closest('.page') : textLayer.parentElement;
    var pageRect = (pageDiv || textLayer).getBoundingClientRect();
    if (!width || !height) {
      width = pageRect.width;
      height = pageRect.height;
    }
    if (!width || !height) return null;
    var matrix = parseMatrix(window.getComputedStyle(textLayer).transform);
    var det = matrix.a * matrix.d - matrix.b * matrix.c;
    if (!Number.isFinite(det) || Math.abs(det) < 1e-9) {
      return null;
    }
    return {
      width: width,
      height: height,
      originX: pageRect.left,
      originY: pageRect.top,
      a: matrix.a,
      b: matrix.b,
      c: matrix.c,
      d: matrix.d,
      e: matrix.e,
      f: matrix.f,
      det: det,
    };
  }

  function viewportToLocal(geometry, x, y) {
    var dx = x - geometry.originX - geometry.e;
    var dy = y - geometry.originY - geometry.f;
    return {
      x: (geometry.d * dx - geometry.c * dy) / geometry.det,
      y: (-geometry.b * dx + geometry.a * dy) / geometry.det,
    };
  }

  function localToViewport(geometry, x, y) {
    return {
      x: geometry.originX + geometry.a * x + geometry.c * y + geometry.e,
      y: geometry.originY + geometry.b * x + geometry.d * y + geometry.f,
    };
  }

  function normalizedRectToViewport(geometry, left, top, width, height) {
    var x1 = left * geometry.width;
    var y1 = top * geometry.height;
    var x2 = (left + width) * geometry.width;
    var y2 = (top + height) * geometry.height;
    var p1 = localToViewport(geometry, x1, y1);
    var p2 = localToViewport(geometry, x2, y1);
    var p3 = localToViewport(geometry, x2, y2);
    var p4 = localToViewport(geometry, x1, y2);
    return {
      left: Math.min(p1.x, p2.x, p3.x, p4.x),
      top: Math.min(p1.y, p2.y, p3.y, p4.y),
      right: Math.max(p1.x, p2.x, p3.x, p4.x),
      bottom: Math.max(p1.y, p2.y, p3.y, p4.y),
    };
  }

  function rangeRects(range, textLayer) {
    var geometry = layerGeometry(textLayer);
    if (!geometry) return [];
    return Array.from(range.getClientRects())
      .map(function (rect) {
        if (rect.width <= 0 || rect.height <= 0) return null;
        var corners = [
          viewportToLocal(geometry, rect.left, rect.top),
          viewportToLocal(geometry, rect.right, rect.top),
          viewportToLocal(geometry, rect.right, rect.bottom),
          viewportToLocal(geometry, rect.left, rect.bottom),
        ];
        var left = Math.min(corners[0].x, corners[1].x, corners[2].x, corners[3].x);
        var right = Math.max(corners[0].x, corners[1].x, corners[2].x, corners[3].x);
        var top = Math.min(corners[0].y, corners[1].y, corners[2].y, corners[3].y);
        var bottom = Math.max(corners[0].y, corners[1].y, corners[2].y, corners[3].y);
        return {
          left: left / geometry.width,
          top: top / geometry.height,
          width: (right - left) / geometry.width,
          height: (bottom - top) / geometry.height,
        };
      })
      .filter(function (rect) {
        return rect && rect.width > 0 && rect.height > 0;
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
    layerGeometry: layerGeometry,
    normalizedRectToViewport: normalizedRectToViewport,
  };
})();
