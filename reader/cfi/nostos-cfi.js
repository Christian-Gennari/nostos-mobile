/*
 * nostos-cfi.js
 *
 * One dependency-free script for the chapter web view. It converts between DOM
 * Ranges and EPUB CFI strings that match epub.js 0.3.93, and resolves a quote
 * when a CFI fails or lands on other words.
 *
 * Public API (window.NostosCfi, and module.exports in Node):
 *   cfiFromRange(range, spineBase) -> string | null
 *   rangeFromCfi(cfi, document) -> Range | null
 *   rangeFromQuote({text, before, after}, document) -> Range | null
 *
 * Readium Kotlin toolkit 3.4.0 (readium/navigator) injects these elements into
 * an EPUB chapter; they are skipped when counting CFI steps and when scanning
 * chapter text:
 *   - div#r2-decoration-<n> (and its r2-decoration-<n>-<m> descendants),
 *     appended to <body> by _scripts/src/decorator.js getDecorations().
 *   - div#readium-virtual-page (contains U+200B), appended to <body> by
 *     _scripts/src/utils.js appendVirtualColumnIfNeeded().
 *   - meta[name=viewport] with user-scalable=no and shrink-to-fit=no,
 *     appended to <head> by _scripts/src/index-reflowable.js.
 *   - link[href*="/readium/readium-css/"] and
 *     script[src*="/readium/scripts/readium-"] injected into <head> by
 *     HtmlInjector.kt and ReadiumCss.kt.
 * Readium also injects plain <style> elements into <head> (audio/overflow
 * fixes, font faces and decoration templates) and modifies attributes of
 * <html> and <body>. Those do not change the body's element/text structure, so
 * they do not affect CFI paths inside chapter content; head <style> elements
 * have no identifying marker and are left alone.
 */
(function (root, factory) {
  var api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  }
  if (root) {
    root.NostosCfi = api;
  }
})(typeof globalThis !== 'undefined' ? globalThis : (typeof window !== 'undefined' ? window : this), function () {
  'use strict';

  var ELEMENT_NODE = 1;
  var TEXT_NODE = 3;
  var DOCUMENT_NODE = 9;

  function attr(node, name) {
    return node && typeof node.getAttribute === 'function' ? node.getAttribute(name) : null;
  }

  function localName(node) {
    return String(node.localName || node.nodeName || '').toLowerCase();
  }

  /**
   * True when the element was injected by Readium (or is one of its two
   * runtime decoration containers) and must not take part in CFI steps or
   * quote text.
   */
  function isReadiumInjected(node) {
    if (!node || node.nodeType !== ELEMENT_NODE) {
      return false;
    }
    var id = attr(node, 'id');
    if (id === 'readium-virtual-page') {
      return true;
    }
    if (id && id.indexOf('r2-decoration-') === 0) {
      return true;
    }
    var tag = localName(node);
    if (tag === 'script') {
      var src = attr(node, 'src') || '';
      if (src.indexOf('/readium/scripts/readium-') !== -1) {
        return true;
      }
    } else if (tag === 'link') {
      var href = attr(node, 'href') || '';
      if (href.indexOf('/readium/readium-css/') !== -1) {
        return true;
      }
    } else if (tag === 'meta') {
      if (String(attr(node, 'name') || '').toLowerCase() === 'viewport') {
        var content = attr(node, 'content') || '';
        if (content.indexOf('user-scalable=no') !== -1 && content.indexOf('shrink-to-fit=no') !== -1) {
          return true;
        }
      }
    }
    return false;
  }

  function elementChildren(parent) {
    var out = [];
    if (!parent) {
      return out;
    }
    var nodes = parent.childNodes;
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      if (node.nodeType === ELEMENT_NODE && !isReadiumInjected(node)) {
        out.push(node);
      }
    }
    return out;
  }

  function textNodeChildren(parent) {
    var out = [];
    if (!parent) {
      return out;
    }
    var nodes = parent.childNodes;
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      if (node.nodeType === TEXT_NODE) {
        out.push(node);
      }
    }
    return out;
  }

  function nodeId(node) {
    if (node.nodeType === TEXT_NODE) {
      return undefined;
    }
    return attr(node, 'id') || '';
  }

  function position(node) {
    var parent = node.parentNode;
    if (!parent) {
      return -1;
    }
    var siblings;
    if (node.nodeType === ELEMENT_NODE) {
      siblings = elementChildren(parent);
    } else {
      siblings = textNodeChildren(parent);
    }
    return siblings.indexOf(node);
  }

  function step(node) {
    return {
      id: nodeId(node),
      tagName: node.tagName,
      type: node.nodeType === TEXT_NODE ? 'text' : 'element',
      index: position(node)
    };
  }

  function equalStep(a, b) {
    if (!a || !b) {
      return false;
    }
    return a.index === b.index && a.id === b.id && a.type === b.type;
  }

  function pathTo(node, offset) {
    var segment = {
      steps: [],
      terminal: {
        offset: null,
        assertion: null
      }
    };
    var currentNode = node;
    while (currentNode && currentNode.parentNode && currentNode.parentNode.nodeType !== DOCUMENT_NODE) {
      var st = step(currentNode);
      if (st) {
        segment.steps.unshift(st);
      }
      currentNode = currentNode.parentNode;
    }
    if (offset != null && offset >= 0) {
      segment.terminal.offset = offset;
      if (!segment.steps.length || segment.steps[segment.steps.length - 1].type !== 'text') {
        segment.steps.push({ type: 'text', index: 0 });
      }
    }
    return segment;
  }

  function parseStep(stepStr) {
    var hasBrackets = stepStr.match(/\[(.*)\]/);
    var id = hasBrackets && hasBrackets[1] ? hasBrackets[1] : null;
    var num = parseInt(stepStr, 10);
    if (isNaN(num)) {
      return undefined;
    }
    if (num % 2 === 0) {
      return { type: 'element', index: num / 2 - 1, id: id };
    }
    return { type: 'text', index: (num - 1) / 2, id: id };
  }

  function parseTerminal(terminalStr) {
    var assertion = terminalStr.match(/\[(.*)\]/);
    var characterOffset;
    var textLocationAssertion;
    if (assertion && assertion[1]) {
      characterOffset = parseInt(terminalStr.split('[')[0], 10);
      textLocationAssertion = assertion[1];
    } else {
      characterOffset = parseInt(terminalStr, 10);
    }
    if (typeof characterOffset !== 'number' || isNaN(characterOffset)) {
      characterOffset = null;
    }
    return {
      offset: characterOffset,
      assertion: textLocationAssertion == null ? null : textLocationAssertion
    };
  }

  function parseComponent(componentStr) {
    var component = {
      steps: [],
      terminal: {
        offset: null,
        assertion: null
      }
    };
    if (typeof componentStr !== 'string') {
      return component;
    }
    var parts = componentStr.split(':');
    var steps = parts[0].split('/');
    if (parts.length > 1) {
      component.terminal = parseTerminal(parts[1]);
    }
    if (steps[0] === '') {
      steps.shift();
    }
    component.steps = steps.map(function (part) {
      return parseStep(part);
    });
    return component;
  }

  function joinSteps(steps) {
    if (!steps) {
      return '';
    }
    return steps
      .map(function (part) {
        if (!part) {
          return '';
        }
        var segment = '';
        if (part.type === 'element') {
          segment += (part.index + 1) * 2;
        }
        if (part.type === 'text') {
          segment += 1 + 2 * part.index;
        }
        if (part.id) {
          segment += '[' + part.id + ']';
        }
        return segment;
      })
      .join('/');
  }

  function segmentString(segment) {
    var out = '/';
    out += joinSteps(segment.steps);
    if (segment.terminal && segment.terminal.offset != null) {
      out += ':' + segment.terminal.offset;
    }
    if (segment.terminal && segment.terminal.assertion != null) {
      out += '[' + segment.terminal.assertion + ']';
    }
    return out;
  }

  function parseCfi(cfiStr) {
    var cfi = {
      spinePos: -1,
      range: false,
      base: {},
      path: {},
      start: null,
      end: null
    };
    if (typeof cfiStr !== 'string') {
      return null;
    }
    if (cfiStr.indexOf('epubcfi(') === 0 && cfiStr[cfiStr.length - 1] === ')') {
      cfiStr = cfiStr.slice(8, cfiStr.length - 1);
    }
    var indirection = cfiStr.split('!');
    var baseComponent = indirection[0];
    if (!baseComponent) {
      return null;
    }
    cfi.base = parseComponent(baseComponent);
    if (!cfi.base.steps.length || !cfi.base.steps[1]) {
      return null;
    }
    var pathComponent;
    if (indirection[1]) {
      pathComponent = indirection[1].split(',')[0];
    } else {
      return null;
    }
    cfi.path = parseComponent(pathComponent);
    var ranges = cfiStr.split(',');
    if (ranges.length === 3) {
      cfi.range = true;
      cfi.start = parseComponent(ranges[1]);
      cfi.end = parseComponent(ranges[2]);
    }
    cfi.spinePos = cfi.base.steps[1].index;
    return cfi;
  }

  function cfiFromRange(range, spineBase) {
    if (!range || !range.startContainer || !range.endContainer) {
      return null;
    }
    var base;
    if (typeof spineBase === 'string') {
      base = parseComponent(spineBase);
    } else if (spineBase && spineBase.steps) {
      base = spineBase;
    } else {
      return null;
    }
    var cfi = {
      range: false,
      base: base,
      path: {},
      start: null,
      end: null
    };
    var start = range.startContainer;
    var end = range.endContainer;
    var startOffset = range.startOffset;
    var endOffset = range.endOffset;

    if (range.collapsed) {
      cfi.path = pathTo(start, startOffset);
    } else {
      cfi.range = true;
      var startPath = pathTo(start, startOffset);
      var endPath = pathTo(end, endOffset);
      var common = [];
      var len = startPath.steps.length;
      var i;
      for (i = 0; i < len; i++) {
        if (equalStep(startPath.steps[i], endPath.steps[i])) {
          if (i === len - 1) {
            // epub.js only keeps this step when the two terminal objects are
            // the same instance. pathTo creates two objects, so it never does.
          } else {
            common.push(startPath.steps[i]);
          }
        } else {
          break;
        }
      }
      startPath.steps = startPath.steps.slice(common.length);
      endPath.steps = endPath.steps.slice(common.length);
      cfi.path = { steps: common, terminal: null };
      cfi.start = startPath;
      cfi.end = endPath;
    }
    return (
      'epubcfi(' +
      segmentString(cfi.base) +
      '!' +
      segmentString(cfi.path) +
      (cfi.range && cfi.start ? ',' + segmentString(cfi.start) : '') +
      (cfi.range && cfi.end ? ',' + segmentString(cfi.end) : '') +
      ')'
    );
  }

  function findNode(steps, doc) {
    if (!doc || !doc.documentElement) {
      return null;
    }
    var container = doc.documentElement;
    for (var i = 0; i < steps.length; i++) {
      var current = steps[i];
      if (!current) {
        return null;
      }
      if (current.type === 'element') {
        var children = elementChildren(container);
        var child = children[current.index];
        if (!child) {
          return null;
        }
        if (current.id) {
          if ((attr(child, 'id') || '') !== current.id) {
            return null;
          }
        }
        container = child;
      } else if (current.type === 'text') {
        var texts = textNodeChildren(container);
        container = texts[current.index];
        if (!container) {
          return null;
        }
      } else {
        return null;
      }
    }
    return container;
  }

  // Same purpose as epub.js fixMiss(): recover when a terminal offset lands
  // past the end of the addressed text node.
  function fixMiss(steps, offset, doc) {
    if (!steps.length) {
      return null;
    }
    var parent = findNode(steps.slice(0, -1), doc);
    if (!parent) {
      return null;
    }
    var last = steps[steps.length - 1];
    if (!last) {
      return null;
    }
    if (last.type === 'element') {
      return { container: findNode(steps, doc), offset: offset };
    }
    var remaining = offset;
    var textIndex = -1;
    var nodes = parent.childNodes;
    for (var i = 0; i < nodes.length; i++) {
      var child = nodes[i];
      if (child.nodeType === ELEMENT_NODE && isReadiumInjected(child)) {
        continue;
      }
      if (child.nodeType !== TEXT_NODE) {
        if (child.nodeType === ELEMENT_NODE) {
          // Reflected in the element step index, not the text node index.
        }
        continue;
      }
      textIndex++;
      if (textIndex < last.index) {
        continue;
      }
      var length = child.data.length;
      if (remaining > length) {
        remaining -= length;
        continue;
      }
      return { container: child, offset: remaining };
    }
    return null;
  }

  function setBoundary(range, isStart, container, offset) {
    try {
      if (offset != null) {
        if (isStart) {
          range.setStart(container, offset);
        } else {
          range.setEnd(container, offset);
        }
      } else if (isStart) {
        range.setStart(container, 0);
      } else {
        range.setEnd(container, 0);
      }
      return true;
    } catch (e) {
      return false;
    }
  }

  function rangeFromCfi(cfi, doc) {
    if (typeof cfi !== 'string' || !doc) {
      return null;
    }
    var parsed = parseCfi(cfi);
    if (!parsed) {
      return null;
    }
    var range;
    try {
      range = doc.createRange();
    } catch (e) {
      return null;
    }
    var start = parsed.range ? parsed.start : parsed.path;
    var startSteps = parsed.range ? parsed.path.steps.concat(parsed.start.steps) : parsed.path.steps;
    var startContainer = findNode(startSteps, doc);
    if (!startContainer) {
      return null;
    }
    if (!setBoundary(range, true, startContainer, start.terminal.offset)) {
      var missedStart = fixMiss(startSteps, start.terminal.offset, doc);
      if (!missedStart || !missedStart.container) {
        return null;
      }
      if (!setBoundary(range, true, missedStart.container, missedStart.offset)) {
        return null;
      }
    }
    if (parsed.range) {
      var endSteps = parsed.path.steps.concat(parsed.end.steps);
      var endContainer = findNode(endSteps, doc);
      if (!endContainer) {
        return null;
      }
      if (!setBoundary(range, false, endContainer, parsed.end.terminal.offset)) {
        var missedEnd = fixMiss(endSteps, parsed.end.terminal.offset, doc);
        if (!missedEnd || !missedEnd.container) {
          return null;
        }
        if (!setBoundary(range, false, missedEnd.container, missedEnd.offset)) {
          return null;
        }
      }
    } else {
      // Single-point CFI: keep the Range collapsed at the address, as epub.js
      // does with setStart() alone.
      range.collapse(true);
    }
    return range;
  }

  // ---------------------------------------------------------------------------
  // Quote fallback
  // ---------------------------------------------------------------------------

  function buildRawTextModel(doc) {
    var body = doc.body || (doc.querySelector ? doc.querySelector('body') : null) || doc.documentElement;
    var nodes = [];
    var pieces = [];
    var length = 0;

    function walk(node) {
      if (node.nodeType === ELEMENT_NODE) {
        if (isReadiumInjected(node)) {
          return;
        }
        for (var child = node.firstChild; child; child = child.nextSibling) {
          walk(child);
        }
      } else if (node.nodeType === TEXT_NODE) {
        var data = node.data;
        if (!data) {
          return;
        }
        nodes.push({ node: node, start: length, end: length + data.length });
        pieces.push(data);
        length += data.length;
      }
    }

    if (body) {
      walk(body);
    }
    return {
      doc: doc,
      text: pieces.join(''),
      nodes: nodes
    };
  }

  function locateRawEnd(model, index) {
    if (index === model.text.length) {
      var last = model.nodes[model.nodes.length - 1];
      return { node: last.node, offset: last.node.data.length };
    }
    var low = 0;
    var high = model.nodes.length - 1;
    while (low <= high) {
      var mid = (low + high) >> 1;
      var segment = model.nodes[mid];
      if (index < segment.start) {
        high = mid - 1;
      } else if (index >= segment.end) {
        low = mid + 1;
      } else {
        return { node: segment.node, offset: index - segment.start };
      }
    }
    return null;
  }

  function rangeAtRawOffsets(model, start, end) {
    if (start < 0 || end > model.text.length || start >= end) {
      return null;
    }
    var startPoint = locateRawEnd(model, start);
    var lastPoint = locateRawEnd(model, end - 1);
    if (!startPoint || !lastPoint) {
      return null;
    }
    var range = model.doc.createRange();
    range.setStart(startPoint.node, startPoint.offset);
    range.setEnd(lastPoint.node, lastPoint.offset + 1);
    if (range.collapsed) {
      return null;
    }
    return range;
  }

  function normalizeString(value) {
    if (!value) {
      return '';
    }
    var str = String(value);
    var out = '';
    var i = 0;
    while (i < str.length) {
      var ch = str[i];
      if (ch === '\u00ad') {
        i++;
        continue;
      }
      if (/\s/.test(ch)) {
        var j = i + 1;
        while (j < str.length && (str[j] === '\u00ad' || /\s/.test(str[j]))) {
          j++;
        }
        out += ' ';
        i = j;
        continue;
      }
      out += ch;
      i++;
    }
    return out;
  }

  function normalizeWithMap(rawText) {
    var out = '';
    var mapStart = [];
    var mapEnd = [];
    var i = 0;
    while (i < rawText.length) {
      var ch = rawText[i];
      if (ch === '\u00ad') {
        i++;
        continue;
      }
      if (/\s/.test(ch)) {
        var j = i + 1;
        while (j < rawText.length && (rawText[j] === '\u00ad' || /\s/.test(rawText[j]))) {
          j++;
        }
        out += ' ';
        mapStart.push(i);
        mapEnd.push(j);
        i = j;
        continue;
      }
      out += ch;
      mapStart.push(i);
      mapEnd.push(i + 1);
      i++;
    }
    return { text: out, mapStart: mapStart, mapEnd: mapEnd };
  }

  function contextScore(normText, start, end, before, after) {
    var beforeMatched = 0;
    var beforeLimit = Math.min(before.length, start);
    while (
      beforeMatched < beforeLimit &&
      before[before.length - 1 - beforeMatched] === normText[start - 1 - beforeMatched]
    ) {
      beforeMatched++;
    }
    var afterMatched = 0;
    var afterLimit = Math.min(after.length, normText.length - end);
    while (afterMatched < afterLimit && after[afterMatched] === normText[end + afterMatched]) {
      afterMatched++;
    }
    return {
      fullBefore: beforeMatched === before.length && start >= before.length,
      fullAfter: afterMatched === after.length && end + after.length <= normText.length
    };
  }

  function rangeFromQuote(quote, doc) {
    if (!quote || !doc) {
      return null;
    }
    var text = typeof quote.text === 'string' ? quote.text : '';
    var needle = normalizeString(text).trim();
    if (!needle) {
      return null;
    }
    var before = normalizeString(typeof quote.before === 'string' ? quote.before : '');
    var after = normalizeString(typeof quote.after === 'string' ? quote.after : '');
    var rawModel = buildRawTextModel(doc);
    if (!rawModel.nodes.length) {
      return null;
    }
    var normalized = normalizeWithMap(rawModel.text);
    var normText = normalized.text;
    var candidates = [];
    var pos = normText.indexOf(needle);
    while (pos !== -1) {
      var rawStart = normalized.mapStart[pos];
      var rawEnd = normalized.mapEnd[pos + needle.length - 1];
      while (rawStart < rawEnd && /\s/.test(rawModel.text[rawStart])) {
        rawStart++;
      }
      while (rawEnd > rawStart && /\s/.test(rawModel.text[rawEnd - 1])) {
        rawEnd--;
      }
      if (rawEnd > rawStart) {
        candidates.push({
          normStart: pos,
          normEnd: pos + needle.length,
          rawStart: rawStart,
          rawEnd: rawEnd
        });
      }
      pos = normText.indexOf(needle, pos + 1);
    }
    if (!candidates.length) {
      return null;
    }
    var chosen = null;
    if (candidates.length === 1) {
      chosen = candidates[0];
    } else {
      var fullMatches = [];
      for (var i = 0; i < candidates.length; i++) {
        var candidate = candidates[i];
        var score = contextScore(
          normText,
          candidate.normStart,
          candidate.normEnd,
          before,
          after
        );
        if (score.fullBefore && score.fullAfter) {
          fullMatches.push(candidate);
        }
      }
      if (fullMatches.length === 1) {
        chosen = fullMatches[0];
      } else {
        return null;
      }
    }
    return rangeAtRawOffsets(rawModel, chosen.rawStart, chosen.rawEnd);
  }

  return {
    cfiFromRange: cfiFromRange,
    rangeFromCfi: rangeFromCfi,
    rangeFromQuote: rangeFromQuote,
    isReadiumInjected: isReadiumInjected
  };
});
