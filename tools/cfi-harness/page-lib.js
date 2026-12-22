/*
 * Browser-side test helpers for tools/cfi-harness/run.cjs.
 * Loaded after epub.js (dist/epub.js) and reader/cfi/nostos-cfi.js.
 */
(function () {
  'use strict';

  var XHTML_NS = 'http://www.w3.org/1999/xhtml';
  var CONTEXT_LENGTH = 64;
  var INLINE_TAGS = {
    a: 1, abbr: 1, b: 1, bdi: 1, bdo: 1, cite: 1, code: 1, dfn: 1, em: 1,
    i: 1, kbd: 1, mark: 1, q: 1, rp: 1, rt: 1, ruby: 1, s: 1, samp: 1,
    small: 1, span: 1, strong: 1, sub: 1, sup: 1, time: 1, u: 1, var: 1, wbr: 1
  };
  var BLOCK_TAGS = {
    p: 1, li: 1, h1: 1, h2: 1, h3: 1, h4: 1, h5: 1, h6: 1,
    blockquote: 1, td: 1, th: 1, pre: 1, dt: 1, dd: 1, figcaption: 1
  };

  function isInjected(node) {
    return window.NostosCfi.isReadiumInjected(node);
  }

  function localName(node) {
    return String(node.localName || node.nodeName || '').toLowerCase();
  }

  function parseXml(raw) {
    var doc = new DOMParser().parseFromString(raw, 'application/xhtml+xml');
    var err = doc.querySelector('parsererror');
    if (err) {
      throw new Error('XHTML parse error: ' + err.textContent.slice(0, 300));
    }
    return doc;
  }

  function makeCleanDoc(raw) {
    var xml = parseXml(raw);
    var serialized = new XMLSerializer().serializeToString(xml);
    return new DOMParser().parseFromString(serialized, 'text/html');
  }

  function makeElement(xml, tag, attrs, text) {
    var el = xml.createElementNS(XHTML_NS, tag);
    if (attrs) {
      Object.keys(attrs).forEach(function (key) {
        el.setAttribute(key, attrs[key]);
      });
    }
    if (text != null) {
      el.textContent = text;
    }
    return el;
  }

  function makeReadiumDoc(raw) {
    var xml = parseXml(raw);
    var html = xml.documentElement;
    var head = xml.querySelector('head');
    var body = xml.querySelector('body');
    if (!head || !body) {
      throw new Error('Missing head or body');
    }

    // ReadiumCss.injectHtml: attributes on html and injected stylesheets.
    html.setAttribute(
      'style',
      '--RS__viewportWidth: 400px; --USER__fontSize: 100%; --USER__view: readium-paged-on;'
    );
    if (!html.getAttribute('dir')) {
      html.setAttribute('dir', 'ltr');
    }
    if (!body.getAttribute('dir')) {
      body.setAttribute('dir', html.getAttribute('dir') || 'ltr');
    }

    var before = [
      makeElement(xml, 'link', {
        rel: 'stylesheet',
        type: 'text/css',
        href: 'https://readium_assets/readium/readium-css/ReadiumCSS-before.css'
      }),
      makeElement(xml, 'style', null, 'audio[controls] { width: revert; height: revert; }'),
      makeElement(
        xml,
        'style',
        null,
        ':root[style], :root { overflow: visible !important; }\n' +
          ':root[style] > body, :root > body { overflow: visible !important; }'
      )
    ];
    var hasStyles =
      raw.indexOf('<link ') !== -1 ||
      raw.indexOf(' style=') !== -1 ||
      /<style.*?>/i.test(raw);
    if (!hasStyles) {
      before.push(
        makeElement(xml, 'link', {
          rel: 'stylesheet',
          type: 'text/css',
          href: 'https://readium_assets/readium/readium-css/ReadiumCSS-default.css'
        })
      );
    }
    for (var i = before.length - 1; i >= 0; i--) {
      head.insertBefore(before[i], head.firstChild);
    }
    head.appendChild(
      makeElement(xml, 'link', {
        rel: 'stylesheet',
        type: 'text/css',
        href: 'https://readium_assets/readium/readium-css/ReadiumCSS-after.css'
      })
    );
    head.appendChild(
      makeElement(xml, 'script', {
        type: 'text/javascript',
        src: 'https://readium_assets/readium/scripts/readium-reflowable.js'
      })
    );
    // index-reflowable.js appends a viewport meta on DOMContentLoaded.
    head.appendChild(
      makeElement(xml, 'meta', {
        name: 'viewport',
        content:
          'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, shrink-to-fit=no'
      })
    );
    // decorator.js registerTemplates() appends a style to head.
    head.appendChild(
      makeElement(
        xml,
        'style',
        null,
        '.r2-highlight-1 { margin: 0; padding: 0; box-sizing: border-box; }'
      )
    );

    // decorator.js getDecorations() appends its group container to body.
    var group = makeElement(xml, 'div', {
      id: 'r2-decoration-0',
      'data-group': 'spike',
      style: 'pointer-events: none;'
    });
    var item = makeElement(xml, 'div', {
      id: 'r2-decoration-0-0',
      'data-style': 'highlight',
      style: 'pointer-events: none;'
    });
    group.appendChild(item);
    var line = makeElement(xml, 'div', {
      class: 'r2-highlight-1',
      style: 'background-color: rgba(255, 255, 0, 0.3) !important;'
    });
    line.setAttribute('data-writing-mode', 'horizontal-tb');
    item.appendChild(line);
    body.appendChild(group);

    // utils.js appendVirtualColumnIfNeeded() appends a virtual page to body.
    var virtualPage = makeElement(xml, 'div', {
      id: 'readium-virtual-page',
      style: 'break-before: column;'
    });
    virtualPage.textContent = '\u200b';
    body.appendChild(virtualPage);

    return xml;
  }

  function isText(node) {
    return node && node.nodeType === 3;
  }

  function isElement(node) {
    return node && node.nodeType === 1;
  }

  function buildModel(doc) {
    var root = doc.body || (doc.querySelector ? doc.querySelector('body') : null) || doc.documentElement;
    var segments = [];
    var byNode = new Map();
    var pieces = [];
    var length = 0;

    function walk(node) {
      if (isElement(node)) {
        if (isInjected(node)) {
          return;
        }
        for (var child = node.firstChild; child; child = child.nextSibling) {
          walk(child);
        }
      } else if (isText(node)) {
        var data = node.data;
        if (!data) {
          return;
        }
        var segment = {
          node: node,
          start: length,
          end: length + data.length,
          parent: node.parentNode
        };
        segments.push(segment);
        byNode.set(node, segment);
        pieces.push(data);
        length += data.length;
      }
    }
    if (root) {
      walk(root);
    }
    return {
      doc: doc,
      root: root,
      text: pieces.join(''),
      segments: segments,
      byNode: byNode
    };
  }

  function elementPath(element) {
    var path = [];
    var current = element;
    while (current && isElement(current) && current.parentNode && isElement(current.parentNode)) {
      var parent = current.parentNode;
      var siblings = [];
      for (var child = parent.firstChild; child; child = child.nextSibling) {
        if (isElement(child) && !isInjected(child)) {
          siblings.push(child);
        }
      }
      path.unshift(siblings.indexOf(current));
      current = parent;
    }
    return path;
  }

  function canonicalEndpoint(node, offset) {
    if (isText(node)) {
      var parent = node.parentNode;
      var texts = [];
      for (var child = parent.firstChild; child; child = child.nextSibling) {
        if (isText(child)) {
          texts.push(child);
        }
      }
      return {
        kind: 'text',
        path: elementPath(parent),
        textIndex: texts.indexOf(node),
        offset: offset
      };
    }
    if (isElement(node)) {
      var count = 0;
      var seen = 0;
      for (var c = node.firstChild; c; c = c.nextSibling) {
        if (isElement(c) && isInjected(c)) {
          continue;
        }
        if (seen >= offset) {
          break;
        }
        seen++;
        count++;
      }
      return {
        kind: 'element',
        path: elementPath(node),
        childIndex: count,
        offset: offset
      };
    }
    return null;
  }

  function textLengthOfSubtree(node) {
    if (isText(node)) {
      return node.data.length;
    }
    if (!isElement(node) || isInjected(node)) {
      return 0;
    }
    var total = 0;
    for (var child = node.firstChild; child; child = child.nextSibling) {
      total += textLengthOfSubtree(child);
    }
    return total;
  }

  function flatIndexAt(model, node, offset) {
    if (isText(node)) {
      var segment = model.byNode.get(node);
      return segment ? segment.start + offset : null;
    }
    if (!isElement(node)) {
      return null;
    }
    var result = null;
    var count = 0;
    var found = false;
    function walk(current) {
      if (found) {
        return;
      }
      if (isText(current)) {
        if (current === node) {
          result = count + offset;
          found = true;
          return;
        }
        var segment = model.byNode.get(current);
        if (segment) {
          count += current.data.length;
        }
        return;
      }
      if (!isElement(current) || isInjected(current)) {
        return;
      }
      if (current === node) {
        var seen = 0;
        for (var child = current.firstChild; child && seen < offset; child = child.nextSibling) {
          if (isElement(child) && isInjected(child)) {
            continue;
          }
          count += textLengthOfSubtree(child);
          seen++;
        }
        result = count;
        found = true;
        return;
      }
      for (var c = current.firstChild; c && !found; c = c.nextSibling) {
        walk(c);
      }
    }
    walk(model.root);
    return result;
  }

  function locate(model, index) {
    var segments = model.segments;
    var low = 0;
    var high = segments.length - 1;
    while (low <= high) {
      var mid = (low + high) >> 1;
      var segment = segments[mid];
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

  function rangeAtOffsets(model, start, end) {
    if (start < 0 || end > model.text.length || start >= end) {
      return null;
    }
    var a = locate(model, start);
    var last = locate(model, end - 1);
    if (!a || !last) {
      return null;
    }
    var b = { node: last.node, offset: last.offset + 1 };
    var range = model.doc.createRange();
    range.setStart(a.node, a.offset);
    range.setEnd(b.node, b.offset);
    return range;
  }

  function describeRange(model, range) {
    if (!range) {
      return null;
    }
    var flatStart = flatIndexAt(model, range.startContainer, range.startOffset);
    var flatEnd = flatIndexAt(model, range.endContainer, range.endOffset);
    return {
      text: range.toString(),
      flatStart: flatStart,
      flatEnd: flatEnd,
      canonicalStart: canonicalEndpoint(range.startContainer, range.startOffset),
      canonicalEnd: canonicalEndpoint(range.endContainer, range.endOffset),
      collapsed: range.collapsed
    };
  }

  function sameEndpoint(a, b) {
    if (!a || !b) {
      return false;
    }
    return JSON.stringify(a) === JSON.stringify(b);
  }

  function sameCanonical(a, b) {
    return sameEndpoint(a && a.canonicalStart, b && b.canonicalStart) &&
      sameEndpoint(a && a.canonicalEnd, b && b.canonicalEnd);
  }

  function firstDiff(a, b) {
    var limit = Math.min(a.length, b.length);
    for (var i = 0; i < limit; i++) {
      if (a[i] !== b[i]) {
        return i;
      }
    }
    return a.length === b.length ? -1 : limit;
  }

  function checkRange(model, range, expected) {
    if (!range) {
      return { ok: false, nullRange: true };
    }
    var actual;
    try {
      actual = describeRange(model, range);
    } catch (e) {
      return { ok: false, error: String(e).slice(0, 120) };
    }
    var textOk = actual.text === expected.text;
    var flatOk = actual.flatStart === expected.flatStart && actual.flatEnd === expected.flatEnd;
    var positionOk = sameCanonical(actual, expected);
    var result = {
      ok: textOk && flatOk && positionOk && !actual.collapsed,
      textOk: textOk,
      flatOk: flatOk,
      positionOk: positionOk,
      collapsed: actual.collapsed,
      expectedLength: expected.text.length,
      actualLength: actual.text.length,
      firstTextDiff: textOk ? -1 : firstDiff(expected.text, actual.text),
      expectedFlat: [expected.flatStart, expected.flatEnd],
      actualFlat: [actual.flatStart, actual.flatEnd]
    };
    if (!positionOk) {
      result.expectedStart = expected.canonicalStart;
      result.actualStart = actual.canonicalStart;
      result.expectedEnd = expected.canonicalEnd;
      result.actualEnd = actual.canonicalEnd;
    }
    return result;
  }

  function quoteFromModel(model, start, end) {
    return {
      text: model.text.slice(start, end),
      before: model.text.slice(Math.max(0, start - CONTEXT_LENGTH), start),
      after: model.text.slice(end, Math.min(model.text.length, end + CONTEXT_LENGTH))
    };
  }

  function mulberry32(seed) {
    var state = seed >>> 0;
    return function () {
      state = (state + 0x6d2b79f5) >>> 0;
      var t = state;
      t = Math.imul(t ^ (t >>> 15), t | 1);
      t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  function randomInt(rng, n) {
    if (n <= 1) {
      return 0;
    }
    return Math.floor(rng() * n);
  }

  function pick(rng, list) {
    if (!list.length) {
      return null;
    }
    return list[randomInt(rng, list.length)];
  }

  function isHighSurrogate(code) {
    return code >= 0xd800 && code <= 0xdbff;
  }

  function isLowSurrogateCode(code) {
    return code >= 0xdc00 && code <= 0xdfff;
  }

  function splitsPair(data, index) {
    if (index <= 0 || index >= data.length) {
      return false;
    }
    return isHighSurrogate(data.charCodeAt(index - 1)) && isLowSurrogateCode(data.charCodeAt(index));
  }

  function fixStart(data, index) {
    if (splitsPair(data, index)) {
      return index - 1;
    }
    return index;
  }

  function fixEnd(data, index) {
    if (splitsPair(data, index)) {
      return index + 1;
    }
    return index;
  }

  function hasNonWhitespace(text) {
    return /\S/.test(text);
  }

  function trimDataRange(data, start, end) {
    var s = fixStart(data, start);
    var e = fixEnd(data, end);
    while (s < e && /\s/.test(data[s])) {
      s++;
    }
    while (e > s && /\s/.test(data[e - 1])) {
      e--;
    }
    if (splitsPair(data, s)) {
      s--;
      if (s < 0) {
        s = 0;
      }
    }
    if (splitsPair(data, e)) {
      e++;
    }
    return [s, e];
  }

  function randomTextRangeInData(data, rng, minLen, maxLen) {
    if (!hasNonWhitespace(data)) {
      return null;
    }
    for (var attempt = 0; attempt < 20; attempt++) {
      var start = randomInt(rng, data.length);
      while (start < data.length && /\s/.test(data[start])) {
        start++;
      }
      if (start >= data.length) {
        start = 0;
        while (start < data.length && /\s/.test(data[start])) {
          start++;
        }
      }
      start = fixStart(data, start);
      var span = minLen + randomInt(rng, Math.max(1, maxLen - minLen + 1));
      var end = Math.min(data.length, start + span);
      end = fixEnd(data, end);
      var trimmed = trimDataRange(data, start, end);
      if (trimmed[1] - trimmed[0] >= 3 && hasNonWhitespace(data.slice(trimmed[0], trimmed[1]))) {
        return trimmed;
      }
    }
    return null;
  }

  function rangeInSegment(chapter, segment, startInData, endInData) {
    return rangeAtOffsets(chapter.cleanModel, segment.start + startInData, segment.start + endInData);
  }

  function escapeRegExp(value) {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  function findSentenceOccurrences(model, sentence) {
    var words = String(sentence || '').trim().split(/\s+/).filter(Boolean);
    if (!words.length) {
      return [];
    }
    var pattern = words.map(escapeRegExp).join('\\s+');
    var re = new RegExp(pattern, 'g');
    var out = [];
    var match;
    while ((match = re.exec(model.text))) {
      out.push({ start: match.index, end: match.index + match[0].length });
    }
    return out;
  }

  function shiftedRange(model, expected, delta) {
    var length = model.text.length;
    if (!length) {
      return null;
    }
    var span = Math.max(4, expected.flatEnd - expected.flatStart);
    var start = expected.flatStart + delta;
    if (start < 0) {
      start = expected.flatStart - delta;
    }
    if (start < 0) {
      start = 0;
    }
    if (start >= length - 2) {
      start = Math.max(0, length - span - 1);
    }
    var end = Math.min(length, start + span);
    if (end <= start) {
      return null;
    }
    var range = rangeAtOffsets(model, start, end);
    var described = describeRange(model, range);
    if (!described) {
      return null;
    }
    if (described.flatStart === expected.flatStart && described.flatEnd === expected.flatEnd &&
        described.text === expected.text) {
      // Shift again if the first shift landed on the same text boundary.
      var altStart = Math.max(0, start - span - 3);
      var altEnd = Math.min(length, altStart + span);
      if (altEnd <= altStart) {
        return null;
      }
      range = rangeAtOffsets(model, altStart, altEnd);
      described = describeRange(model, range);
      if (!described || (described.flatStart === expected.flatStart &&
          described.flatEnd === expected.flatEnd && described.text === expected.text)) {
        return null;
      }
    }
    return range;
  }

  function closestBlock(node) {
    var current = isElement(node) ? node : node.parentNode;
    while (current && isElement(current)) {
      if (BLOCK_TAGS[localName(current)]) {
        return current;
      }
      current = current.parentNode;
    }
    return null;
  }

  function footnoteType(element) {
    var value = element.getAttribute('epub:type') || '';
    if (!value && element.getAttributeNS) {
      value = element.getAttributeNS('http://www.idpf.org/2007/ops', 'type') || '';
    }
    return value;
  }

  function isFootnoteElement(element) {
    if (!isElement(element)) {
      return false;
    }
    var id = element.getAttribute('id') || '';
    var tag = localName(element);
    if (tag === 'li' && id.indexOf('note-') === 0) {
      return true;
    }
    var type = footnoteType(element);
    if (/(^|\s)(footnote|endnote)(\s|$)/.test(type)) {
      return true;
    }
    return false;
  }

  function closestFootnote(node) {
    var current = isElement(node) ? node : node.parentNode;
    while (current && isElement(current)) {
      if (isFootnoteElement(current)) {
        return current;
      }
      current = current.parentNode;
    }
    return null;
  }

  function containsElement(range) {
    try {
      var fragment = range.cloneContents();
      if (fragment.querySelector && fragment.querySelector('*')) {
        return true;
      }
      for (var child = fragment.firstChild; child; child = child.nextSibling) {
        if (isElement(child)) {
          return true;
        }
      }
    } catch (e) {
      return false;
    }
    return false;
  }

  function buildBookState(chapters) {
    return chapters.map(function (chapter) {
      var cleanDoc = makeCleanDoc(chapter.raw);
      var readiumDoc = makeReadiumDoc(chapter.raw);
      var cleanModel = buildModel(cleanDoc);
      var readiumModel = buildModel(readiumDoc);
      return {
        key: chapter.key,
        href: chapter.href,
        spineBase: chapter.spineBase,
        spineIndex: chapter.spineIndex,
        cleanDoc: cleanDoc,
        readiumDoc: readiumDoc,
        cleanModel: cleanModel,
        readiumModel: readiumModel,
        segments: [],
        blocks: [],
        inlineBlocks: [],
        footnoteBlocks: [],
        footnoteElements: []
      };
    });
  }

  function indexBlocks(state) {
    state.forEach(function (chapter) {
      var blockByElement = new Map();
      var model = chapter.cleanModel;
      model.segments.forEach(function (segment) {
        var blockEl = closestBlock(segment.node);
        if (!blockEl) {
          return;
        }
        var block = blockByElement.get(blockEl);
        if (!block) {
          block = {
            chapter: chapter,
            el: blockEl,
            segments: [],
            footnote: closestFootnote(blockEl),
            text: ''
          };
          blockByElement.set(blockEl, block);
          chapter.blocks.push(block);
        }
        segment.block = block;
        segment.chapter = chapter;
        segment.footnote = block.footnote;
        block.segments.push(segment);
        chapter.segments.push(segment);
      });

      chapter.blocks.forEach(function (block) {
        if (!block.segments.length) {
          return;
        }
        block.flatStart = block.segments[0].start;
        block.flatEnd = block.segments[block.segments.length - 1].end;
        if (block.footnote) {
          chapter.footnoteBlocks.push(block);
        }
        if (block.segments.length >= 2) {
          chapter.inlineBlocks.push(block);
        }
      });

      var footnoteSet = new Set();
      chapter.footnoteBlocks.forEach(function (block) {
        footnoteSet.add(block.footnote);
      });
      chapter.footnoteElements = Array.from(footnoteSet);
    });
  }

  function flattenChapters(states, picker) {
    var out = [];
    states.forEach(function (chapter) {
      var items = picker(chapter);
      if (items && items.length) {
        out.push({ chapter: chapter, items: items });
      }
    });
    return out;
  }

  function pickWeighted(rng, groups) {
    var total = 0;
    groups.forEach(function (group) {
      total += group.items.length;
    });
    if (!total) {
      return null;
    }
    var roll = rng() * total;
    for (var i = 0; i < groups.length; i++) {
      roll -= groups[i].items.length;
      if (roll <= 0) {
        return groups[i];
      }
    }
    return groups[groups.length - 1];
  }

  function makeRangeFromRangeInBlock(chapter, block, which, rng, texts) {
    // texts is unused, kept for call-site clarity.
    if (which === 'start') {
      for (var i = 0; i < block.segments.length; i++) {
        var seg = block.segments[i];
        var data = seg.node.data;
        var s = 0;
        while (s < data.length && /\s/.test(data[s])) {
          s++;
        }
        if (s >= data.length) {
          continue;
        }
        s = fixStart(data, s);
        var span = 6 + randomInt(rng, 20);
        var e = trimDataRange(data, s, Math.min(data.length, s + span));
        if (e[1] > e[0] && hasNonWhitespace(data.slice(e[0], e[1]))) {
          return rangeInSegment(chapter, seg, e[0], e[1]);
        }
      }
      return null;
    }
    for (var j = block.segments.length - 1; j >= 0; j--) {
      var seg2 = block.segments[j];
      var data2 = seg2.node.data;
      var last = data2.length - 1;
      while (last >= 0 && /\s/.test(data2[last])) {
        last--;
      }
      if (last < 0) {
        continue;
      }
      var end = last + 1;
      if (isHighSurrogate(data2.charCodeAt(last)) && last + 1 < data2.length) {
        end = last + 2;
      }
      var span2 = 5 + randomInt(rng, 18);
      var s2 = Math.max(0, last - span2);
      var trimmed = trimDataRange(data2, s2, end);
      if (trimmed[1] > trimmed[0] && hasNonWhitespace(data2.slice(trimmed[0], trimmed[1]))) {
        return rangeInSegment(chapter, seg2, trimmed[0], trimmed[1]);
      }
    }
    return null;
  }

  function generateSelections(states, seed, options) {
    options = options || {};
    var rng = mulberry32(seed);
    var allBlocks = [];
    var allSegments = [];
    var inlineGroups = [];
    var footnoteGroups = [];
    states.forEach(function (chapter) {
      chapter.blocks.forEach(function (block) {
        allBlocks.push(block);
      });
      chapter.segments.forEach(function (segment) {
        allSegments.push(segment);
      });
      if (chapter.inlineBlocks.length) {
        inlineGroups.push({ chapter: chapter, items: chapter.inlineBlocks });
      }
      chapter.footnoteElements.forEach(function (el) {
        footnoteGroups.push({ chapter: chapter, element: el });
      });
    });

    var hasFootnotes = footnoteGroups.length > 0;
    var hasSoftHyphen = states.some(function (chapter) {
      return chapter.cleanModel.text.indexOf('\u00ad') !== -1;
    });
    var hasNonBmp = states.some(function (chapter) {
      return /[\u{10000}-\u{10FFFF}]/u.test(chapter.cleanModel.text);
    });
    var repeatedSentence = options.repeatedSentence || null;

    var plan = [];
    function add(category, count) {
      for (var i = 0; i < count; i++) {
        plan.push(category);
      }
    }
    if (options.planOverride) {
      plan = options.planOverride.slice();
    } else {
      add('single', 10);
      add('inline', 10);
      add('paragraphs', 10);
      if (hasFootnotes) {
        add('footnote', 8);
      } else {
        add('single', 3);
        add('inline', 3);
        add('paragraphs', 2);
      }
      add('paragraph-start', 4);
      add('paragraph-end', 4);
      if (repeatedSentence && options.repeatedQuota) {
        // Replace part of the single-text quota with the repeated sentence.
        var remaining = options.repeatedQuota;
        for (var r = 0; r < plan.length && remaining > 0; r++) {
          if (plan[r] === 'single') {
            plan[r] = 'repeated';
            remaining--;
          }
        }
        while (remaining > 0) {
          plan.push('repeated');
          remaining--;
        }
      }
      while (plan.length < 46) {
        plan.push('single');
      }
      var rest = 50 - plan.length;
      var softSlots = hasSoftHyphen ? Math.min(2, rest) : 0;
      add('soft-hyphen', softSlots);
      rest = 50 - plan.length;
      var nonBmpSlots = hasNonBmp ? Math.min(2, rest) : 0;
      add('non-bmp', nonBmpSlots);
      rest = 50 - plan.length;
      var filler = ['single', 'inline', 'paragraphs'];
      for (var f = 0; f < rest; f++) {
        plan.push(filler[f % filler.length]);
      }
    }

    var selections = [];
    var selectedKeys = new Set();
    var attempts = 0;

    function makeSelection(category, range, chapter) {
      if (!range || range.collapsed) {
        return false;
      }
      var expected = describeRange(chapter.cleanModel, range);
      if (!expected || !expected.text || !hasNonWhitespace(expected.text)) {
        return false;
      }
      if (expected.flatStart == null || expected.flatEnd == null) {
        return false;
      }
      var key = chapter.key + ':' + expected.flatStart + ':' + expected.flatEnd;
      if (selectedKeys.has(key)) {
        return false;
      }
      selectedKeys.add(key);
      selections.push({
        category: category,
        chapter: chapter,
        range: range,
        expected: expected
      });
      return true;
    }

    function randomSegment(predicate) {
      for (var tries = 0; tries < 500; tries++) {
        var segment = pick(rng, allSegments);
        if (!segment) {
          return null;
        }
        if (!predicate || predicate(segment)) {
          // Verify block segments still carry offsets.
          if (segment.chapter && segment.node && hasNonWhitespace(segment.node.data)) {
            return segment;
          }
        }
      }
      return null;
    }

    function makeSingle(categoryFilter) {
      for (var attempt = 0; attempt < 30; attempt++) {
        var segment = randomSegment(function (seg) {
          if (categoryFilter === 'soft') {
            return seg.node.data.indexOf('\u00ad') !== -1;
          }
          if (categoryFilter === 'nonbmp') {
            return /[\u{10000}-\u{10FFFF}]/u.test(seg.node.data);
          }
          return true;
        });
        if (!segment) {
          return false;
        }
        var data = segment.node.data;
        var rangeInData;
        if (categoryFilter === 'soft') {
          var idx = data.indexOf('\u00ad');
          var s = Math.max(0, idx - (8 + randomInt(rng, 12)));
          var e = Math.min(data.length, idx + (8 + randomInt(rng, 12)));
          rangeInData = trimDataRange(data, s, e);
        } else if (categoryFilter === 'nonbmp') {
          var re = /[\u{10000}-\u{10FFFF}]/gu;
          var matches = [];
          var m;
          while ((m = re.exec(data))) {
            matches.push(m.index);
          }
          var astral = pick(rng, matches);
          if (astral == null) {
            return false;
          }
          var as = Math.max(0, astral - (5 + randomInt(rng, 8)));
          var ae = Math.min(data.length, astral + 2 + (4 + randomInt(rng, 8)));
          rangeInData = trimDataRange(data, as, ae);
          astral = fixStart(data, astral);
          if (rangeInData[0] > astral) {
            rangeInData[0] = astral;
          }
          if (rangeInData[1] < astral + 2) {
            rangeInData[1] = Math.min(data.length, astral + 2);
          }
        } else {
          rangeInData = randomTextRangeInData(data, rng, 6, 48);
        }
        if (!rangeInData) {
          continue;
        }
        var range = rangeInSegment(segment.chapter, segment, rangeInData[0], rangeInData[1]);
        var category =
          categoryFilter === 'soft' ? 'soft-hyphen' : categoryFilter === 'nonbmp' ? 'non-bmp' : 'single';
        if (makeSelection(category, range, segment.chapter)) {
          return true;
        }
      }
      return false;
    }

    function makeInline() {
      if (!inlineGroups.length) {
        return false;
      }
      var group = pickWeighted(rng, inlineGroups);
      if (!group) {
        return false;
      }
      var block = pick(rng, group.items);
      var chapter = group.chapter;
      var segs = block.segments;
      for (var tries = 0; tries < 30; tries++) {
        var i = randomInt(rng, segs.length);
        var j = i + 1 + randomInt(rng, Math.min(3, segs.length - i - 1));
        if (j >= segs.length) {
          continue;
        }
        var segA = segs[i];
        var segB = segs[j];
        var dataA = segA.node.data;
        var dataB = segB.node.data;
        if (!hasNonWhitespace(dataA) || !hasNonWhitespace(dataB)) {
          continue;
        }
        // Prefer the end of A and the start of B so ranges stay short.
        var aStart = Math.max(0, dataA.length - (8 + randomInt(rng, 25)));
        var aRange = trimDataRange(dataA, aStart, dataA.length);
        var bEnd = Math.min(dataB.length, 8 + randomInt(rng, 25));
        var bRange = trimDataRange(dataB, 0, bEnd);
        if (!hasNonWhitespace(dataA.slice(aRange[0], aRange[1])) ||
            !hasNonWhitespace(dataB.slice(bRange[0], bRange[1]))) {
          continue;
        }
        var range = rangeAtOffsets(
          chapter.cleanModel,
          segA.start + aRange[0],
          segB.start + bRange[1]
        );
        if (!range || !containsElement(range)) {
          continue;
        }
        if (makeSelection('across-inline', range, chapter)) {
          return true;
        }
      }
      return false;
    }

    function nonFootnoteBlocksOf(chapter) {
      return chapter.blocks.filter(function (block) {
        return !block.footnote && block.segments.length;
      });
    }

    function makeParagraphs() {
      var groups = states
        .map(function (chapter) {
          return { chapter: chapter, items: nonFootnoteBlocksOf(chapter) };
        })
        .filter(function (group) {
          return group.items.length >= 2;
        });
      if (!groups.length) {
        return false;
      }
      for (var attempt = 0; attempt < 30; attempt++) {
        var group = pickWeighted(rng, groups);
        var blocks = group.items;
        var i = randomInt(rng, blocks.length - 1);
        var j = i + 1 + randomInt(rng, Math.min(5, blocks.length - i - 1));
        if (j >= blocks.length) {
          j = blocks.length - 1;
        }
        var first = blocks[i];
        var second = blocks[j];
        if (first === second) {
          continue;
        }
        var segA = first.segments[first.segments.length - 1 - randomInt(rng, Math.min(2, first.segments.length))];
        var segB = second.segments[randomInt(rng, Math.min(2, second.segments.length))];
        var dataA = segA.node.data;
        var dataB = segB.node.data;
        var aRange = trimDataRange(
          dataA,
          Math.max(0, dataA.length - (10 + randomInt(rng, 40))),
          dataA.length
        );
        var bRange = trimDataRange(dataB, 0, Math.min(dataB.length, 10 + randomInt(rng, 40)));
        if (!hasNonWhitespace(dataA.slice(aRange[0], aRange[1])) ||
            !hasNonWhitespace(dataB.slice(bRange[0], bRange[1]))) {
          continue;
        }
        var range = rangeAtOffsets(
          group.chapter.cleanModel,
          segA.start + aRange[0],
          segB.start + bRange[1]
        );
        if (range && makeSelection('across-paragraphs', range, group.chapter)) {
          return true;
        }
      }
      return false;
    }

    function makeFootnote() {
      if (!footnoteGroups.length) {
        return false;
      }
      for (var attempt = 0; attempt < 40; attempt++) {
        var group = pick(rng, footnoteGroups);
        var chapter = group.chapter;
        var note = group.element;
        var segments = chapter.segments.filter(function (segment) {
          var current = isElement(segment.node) ? segment.node : segment.node.parentNode;
          while (current && isElement(current)) {
            if (current === note) {
              return true;
            }
            current = current.parentNode;
          }
          return false;
        });
        if (!segments.length) {
          continue;
        }
        var segment = pick(rng, segments);
        var data = segment.node.data;
        if (!hasNonWhitespace(data)) {
          continue;
        }
        var rangeInData = randomTextRangeInData(data, rng, 5, 40);
        if (!rangeInData) {
          continue;
        }
        var range = rangeInSegment(chapter, segment, rangeInData[0], rangeInData[1]);
        if (makeSelection('footnote', range, chapter)) {
          return true;
        }
      }
      return false;
    }

    function makeStartOrEnd(which) {
      for (var attempt = 0; attempt < 40; attempt++) {
        var block = pick(rng, allBlocks);
        if (!block) {
          continue;
        }
        var chapter = block.chapter;
        var range = makeRangeFromRangeInBlock(chapter, block, which, rng);
        if (!range) {
          continue;
        }
        var expected = describeRange(chapter.cleanModel, range);
        if (which === 'start') {
          // The first non-whitespace character of the block is the range start.
          var firstSegment = block.segments.find(function (segment) {
            return hasNonWhitespace(segment.node.data);
          });
          if (!firstSegment) {
            continue;
          }
          var firstData = firstSegment.node.data;
          var firstIdx = 0;
          while (firstIdx < firstData.length && /\s/.test(firstData[firstIdx])) {
            firstIdx++;
          }
          firstIdx = fixStart(firstData, firstIdx);
          if (expected.flatStart !== firstSegment.start + firstIdx) {
            continue;
          }
        } else {
          var lastSegment = null;
          for (var k = block.segments.length - 1; k >= 0; k--) {
            if (hasNonWhitespace(block.segments[k].node.data)) {
              lastSegment = block.segments[k];
              break;
            }
          }
          if (!lastSegment) {
            continue;
          }
          var lastData = lastSegment.node.data;
          var lastIdx = lastData.length - 1;
          while (lastIdx >= 0 && /\s/.test(lastData[lastIdx])) {
            lastIdx--;
          }
          var endFlat = lastSegment.start + lastIdx + 1;
          if (endFlat < lastSegment.end && isHighSurrogate(lastData.charCodeAt(lastIdx))) {
            endFlat++;
          }
          if (expected.flatEnd !== endFlat) {
            continue;
          }
        }
        if (makeSelection(which === 'start' ? 'paragraph-start' : 'paragraph-end', range, chapter)) {
          return true;
        }
      }
      return false;
    }

    function makeRepeated() {
      if (!repeatedSentence) {
        return false;
      }
      var candidates = [];
      states.forEach(function (chapter) {
        findSentenceOccurrences(chapter.cleanModel, repeatedSentence).forEach(function (occurrence) {
          candidates.push({
            chapter: chapter,
            start: occurrence.start,
            end: occurrence.end
          });
        });
      });
      if (!candidates.length) {
        return false;
      }
      // Cycle through occurrences before allowing repeats.
      var used = selections.filter(function (s) {
        return s.category === 'repeated';
      }).length;
      var candidate = candidates[used % candidates.length];
      var range = rangeAtOffsets(candidate.chapter.cleanModel, candidate.start, candidate.end);
      return makeSelection('repeated', range, candidate.chapter);
    }

    plan.forEach(function (category) {
      var ok = false;
      for (var tries = 0; tries < 20 && !ok; tries++) {
        attempts++;
        if (category === 'single') {
          ok = makeSingle(null);
        } else if (category === 'soft-hyphen') {
          ok = makeSingle('soft');
        } else if (category === 'non-bmp') {
          ok = makeSingle('nonbmp');
        } else if (category === 'inline') {
          ok = makeInline();
        } else if (category === 'paragraphs') {
          ok = makeParagraphs();
        } else if (category === 'footnote') {
          ok = makeFootnote();
        } else if (category === 'paragraph-start') {
          ok = makeStartOrEnd('start');
        } else if (category === 'paragraph-end') {
          ok = makeStartOrEnd('end');
        } else if (category === 'repeated') {
          ok = makeRepeated();
        }
      }
      if (!ok) {
        // Last-resort fallback: still exercise the selection rather than drop it.
        var fallback = makeSingle(null);
        if (!fallback) {
          throw new Error('Could not create selection for category ' + category);
        }
      }
    });

    return {
      selections: selections,
      flags: {
        hasFootnotes: hasFootnotes,
        hasSoftHyphen: hasSoftHyphen,
        hasNonBmp: hasNonBmp,
        plannedCategories: plan
      }
    };
  }

  function makeEmptyStats() {
    return {
      total: 0,
      resolvedByCfi: 0,
      repairedByQuote: 0,
      repairedAfterCfiNull: 0,
      repairedAfterCfiWrong: 0,
      returnedNull: 0,
      wrongWords: 0,
      cfiNull: 0,
      cfiWrong: 0,
      cfiWrongText: 0,
      cfiWrongPosition: 0,
      quoteOnlyResolved: 0,
      quoteOnlyNull: 0,
      quoteOnlyWrong: 0,
      forcedWrongCfiRejected: 0,
      forcedWrongCfiRepaired: 0,
      forcedWrongCfiNull: 0,
      forcedWrongCfiWrongWords: 0,
      cfiStringsEqual: 0,
      failures: [],
      categoryCounts: {}
    };
  }

  function evaluateRangeDirection(targetModel, range, expected) {
    return checkRange(targetModel, range, expected);
  }

  function runBook(chapters, seed, options) {
    options = options || {};
    var states = buildBookState(chapters);
    indexBlocks(states);
    var generation = generateSelections(states, seed, options);
    var selections = generation.selections;
    var phoneToWeb = makeEmptyStats();
    var webToPhone = makeEmptyStats();
    var androidCandidates = [];
    var positions = {
      total: 0,
      cfiStringsEqual: 0,
      phoneToWebExact: 0,
      webToPhoneExact: 0,
      failures: []
    };

    // Verify the flat text of clean and Readium DOM is the same for every
    // selected chapter (ignoring injected elements).
    var flatTextDiffs = [];
    states.forEach(function (chapter) {
      if (chapter.cleanModel.text !== chapter.readiumModel.text) {
        flatTextDiffs.push({
          key: chapter.key,
          cleanLength: chapter.cleanModel.text.length,
          readiumLength: chapter.readiumModel.text.length,
          firstDiff: firstDiff(chapter.cleanModel.text, chapter.readiumModel.text)
        });
      }
    });

    selections.forEach(function (selection) {
      var chapter = selection.chapter;
      var cleanModel = chapter.cleanModel;
      var readiumModel = chapter.readiumModel;
      var expectedClean = selection.expected;
      var readiumRange = rangeAtOffsets(readiumModel, expectedClean.flatStart, expectedClean.flatEnd);
      if (!readiumRange) {
        throw new Error('Could not map selection into Readium DOM: ' + chapter.key);
      }
      var expectedReadium = describeRange(readiumModel, readiumRange);
      var quoteClean = quoteFromModel(cleanModel, expectedClean.flatStart, expectedClean.flatEnd);
      var quoteReadium = quoteFromModel(readiumModel, expectedClean.flatStart, expectedClean.flatEnd);
      var category = selection.category;
      phoneToWeb.total++;
      webToPhone.total++;
      phoneToWeb.categoryCounts[category] = (phoneToWeb.categoryCounts[category] || 0) + 1;
      webToPhone.categoryCounts[category] = (webToPhone.categoryCounts[category] || 0) + 1;

      function recordFailure(stats, direction, failure) {
        if (stats.failures.length < 12) {
          stats.failures.push({
            direction: direction,
            category: category,
            chapter: chapter.key,
            cfi: failure.cfi || null,
            stage: failure.stage,
            details: failure.details
          });
        }
      }

      // Web -> phone: epub.js makes the CFI in the clean DOM.
      var webCfi;
      try {
        webCfi = new window.ePub.CFI(selection.range, chapter.spineBase).toString();
      } catch (e) {
        webCfi = null;
      }
      var readiumCfiRange = null;
      if (webCfi) {
        try {
          readiumCfiRange = window.NostosCfi.rangeFromCfi(webCfi, chapter.readiumDoc);
        } catch (e) {
          readiumCfiRange = null;
        }
      }
      var cfiCheck = evaluateRangeDirection(readiumModel, readiumCfiRange, expectedReadium);
      var cfiResolvedExact = cfiCheck.ok;
      if (!cfiResolvedExact) {
        if (!readiumCfiRange) {
          webToPhone.cfiNull++;
        } else {
          webToPhone.cfiWrong++;
          if (!cfiCheck.textOk) {
            webToPhone.cfiWrongText++;
          } else {
            webToPhone.cfiWrongPosition++;
          }
        }
        recordFailure(webToPhone, 'web-to-phone', {
          cfi: webCfi,
          stage: readiumCfiRange ? 'cfi-wrong' : 'cfi-null',
          details: cfiCheck
        });
        var quoteRangeFromWeb = null;
        try {
          quoteRangeFromWeb = window.NostosCfi.rangeFromQuote(quoteClean, chapter.readiumDoc);
        } catch (e) {
          quoteRangeFromWeb = null;
        }
        var quoteCheckWeb = evaluateRangeDirection(readiumModel, quoteRangeFromWeb, expectedReadium);
        if (quoteCheckWeb.ok) {
          webToPhone.repairedByQuote++;
          if (readiumCfiRange) {
            webToPhone.repairedAfterCfiWrong++;
          } else {
            webToPhone.repairedAfterCfiNull++;
          }
        } else if (!quoteRangeFromWeb) {
          webToPhone.returnedNull++;
        } else {
          webToPhone.wrongWords++;
          recordFailure(webToPhone, 'web-to-phone', {
            cfi: webCfi,
            stage: 'quote-wrong',
            details: quoteCheckWeb
          });
        }
      } else {
        webToPhone.resolvedByCfi++;
      }

      // Quote-only pass for web -> phone.
      var quoteOnlyWeb = null;
      try {
        quoteOnlyWeb = window.NostosCfi.rangeFromQuote(quoteClean, chapter.readiumDoc);
      } catch (e) {
        quoteOnlyWeb = null;
      }
      var quoteOnlyCheckWeb = evaluateRangeDirection(readiumModel, quoteOnlyWeb, expectedReadium);
      if (quoteOnlyCheckWeb.ok) {
        webToPhone.quoteOnlyResolved++;
      } else if (!quoteOnlyWeb) {
        webToPhone.quoteOnlyNull++;
      } else {
        webToPhone.quoteOnlyWrong++;
      }

      // Phone -> web: our script makes the CFI in the Readium DOM.
      var phoneCfi = null;
      try {
        phoneCfi = window.NostosCfi.cfiFromRange(readiumRange, chapter.spineBase);
      } catch (e) {
        phoneCfi = null;
      }
      let realCleanCfi;
      try {
        realCleanCfi = new window.ePub.CFI(selection.range, chapter.spineBase).toString();
      } catch (e) {
        realCleanCfi = null;
      }
      if (phoneCfi && realCleanCfi && phoneCfi === realCleanCfi) {
        phoneToWeb.cfiStringsEqual++;
      } else if (phoneToWeb.failures.length < 12) {
        phoneToWeb.failures.push({
          direction: 'phone-to-web',
          category: category,
          chapter: chapter.key,
          stage: 'cfi-string-mismatch',
          details: {
            ours: phoneCfi,
            epubjs: realCleanCfi
          }
        });
      }
      var cleanRangeFromPhone = null;
      if (phoneCfi) {
        try {
          cleanRangeFromPhone = new window.ePub.CFI(phoneCfi).toRange(chapter.cleanDoc);
        } catch (e) {
          cleanRangeFromPhone = null;
        }
      }
      var phoneCfiCheck = evaluateRangeDirection(cleanModel, cleanRangeFromPhone, expectedClean);
      if (phoneCfiCheck.ok) {
        phoneToWeb.resolvedByCfi++;
      } else {
        if (!cleanRangeFromPhone) {
          phoneToWeb.cfiNull++;
        } else {
          phoneToWeb.cfiWrong++;
          if (!phoneCfiCheck.textOk) {
            phoneToWeb.cfiWrongText++;
          } else {
            phoneToWeb.cfiWrongPosition++;
          }
        }
        recordFailure(phoneToWeb, 'phone-to-web', {
          cfi: phoneCfi,
          stage: cleanRangeFromPhone ? 'cfi-wrong' : 'cfi-null',
          details: phoneCfiCheck
        });
        var quoteRangeFromPhone = null;
        try {
          quoteRangeFromPhone = window.NostosCfi.rangeFromQuote(quoteReadium, chapter.cleanDoc);
        } catch (e) {
          quoteRangeFromPhone = null;
        }
        var quoteCheckPhone = evaluateRangeDirection(cleanModel, quoteRangeFromPhone, expectedClean);
        if (quoteCheckPhone.ok) {
          phoneToWeb.repairedByQuote++;
          if (cleanRangeFromPhone) {
            phoneToWeb.repairedAfterCfiWrong++;
          } else {
            phoneToWeb.repairedAfterCfiNull++;
          }
        } else if (!quoteRangeFromPhone) {
          phoneToWeb.returnedNull++;
        } else {
          phoneToWeb.wrongWords++;
          recordFailure(phoneToWeb, 'phone-to-web', {
            cfi: phoneCfi,
            stage: 'quote-wrong',
            details: quoteCheckPhone
          });
        }
      }

      // Quote-only pass for phone -> web.
      var quoteOnlyPhone = null;
      try {
        quoteOnlyPhone = window.NostosCfi.rangeFromQuote(quoteReadium, chapter.cleanDoc);
      } catch (e) {
        quoteOnlyPhone = null;
      }
      var quoteOnlyCheckPhone = evaluateRangeDirection(cleanModel, quoteOnlyPhone, expectedClean);
      if (quoteOnlyCheckPhone.ok) {
        phoneToWeb.quoteOnlyResolved++;
      } else if (!quoteOnlyPhone) {
        phoneToWeb.quoteOnlyNull++;
      } else {
        phoneToWeb.quoteOnlyWrong++;
      }

      // Forced wrong CFI (web -> phone): a CFI that resolves to another
      // passage must be rejected, then repaired by quote or returned null.
      var wrongCleanRange = shiftedRange(cleanModel, expectedClean, 23);
      if (wrongCleanRange) {
        var wrongWebCfi = new window.ePub.CFI(wrongCleanRange, chapter.spineBase).toString();
        var wrongReadiumRange = window.NostosCfi.rangeFromCfi(wrongWebCfi, chapter.readiumDoc);
        var wrongReadiumCheck = evaluateRangeDirection(readiumModel, wrongReadiumRange, expectedReadium);
        if (!wrongReadiumCheck.ok) {
          webToPhone.forcedWrongCfiRejected++;
          var repairedWeb = window.NostosCfi.rangeFromQuote(quoteClean, chapter.readiumDoc);
          var repairedWebCheck = evaluateRangeDirection(readiumModel, repairedWeb, expectedReadium);
          if (repairedWebCheck.ok) {
            webToPhone.forcedWrongCfiRepaired++;
          } else if (!repairedWeb) {
            webToPhone.forcedWrongCfiNull++;
          } else {
            webToPhone.forcedWrongCfiWrongWords++;
          }
        }
      }

      // Forced wrong CFI (phone -> web).
      var wrongReadiumRange = shiftedRange(readiumModel, expectedReadium, 23);
      if (wrongReadiumRange) {
        var wrongPhoneCfi = window.NostosCfi.cfiFromRange(wrongReadiumRange, chapter.spineBase);
        var wrongCleanResolved = null;
        if (wrongPhoneCfi) {
          try {
            wrongCleanResolved = new window.ePub.CFI(wrongPhoneCfi).toRange(chapter.cleanDoc);
          } catch (e) {
            wrongCleanResolved = null;
          }
        }
        var wrongCleanCheck = evaluateRangeDirection(cleanModel, wrongCleanResolved, expectedClean);
        if (!wrongCleanCheck.ok) {
          phoneToWeb.forcedWrongCfiRejected++;
          var repairedPhone = window.NostosCfi.rangeFromQuote(quoteReadium, chapter.cleanDoc);
          var repairedPhoneCheck = evaluateRangeDirection(cleanModel, repairedPhone, expectedClean);
          if (repairedPhoneCheck.ok) {
            phoneToWeb.forcedWrongCfiRepaired++;
          } else if (!repairedPhone) {
            phoneToWeb.forcedWrongCfiNull++;
          } else {
            phoneToWeb.forcedWrongCfiWrongWords++;
          }
        }
      }

      // Reading positions: a collapsed CFI at the start of a paragraph moves
      // both ways and opens on the same DOM boundary.
      if (category === 'paragraph-start') {
        positions.total++;
        var cleanPoint = cleanModel.doc.createRange();
        cleanPoint.setStart(selection.range.startContainer, selection.range.startOffset);
        cleanPoint.collapse(true);
        var readiumStartRange = rangeAtOffsets(
          readiumModel,
          expectedReadium.flatStart,
          Math.min(readiumModel.text.length, expectedReadium.flatStart + 1)
        );
        var readiumPoint = readiumModel.doc.createRange();
        if (readiumStartRange) {
          readiumPoint.setStart(readiumStartRange.startContainer, readiumStartRange.startOffset);
          readiumPoint.collapse(true);
        }
        var ourPointCfi = window.NostosCfi.cfiFromRange(readiumPoint, chapter.spineBase);
        var realPointCfi = new window.ePub.CFI(cleanPoint, chapter.spineBase).toString();
        if (ourPointCfi && ourPointCfi === realPointCfi) {
          positions.cfiStringsEqual++;
        }
        function pointMatches(model, range, expectedEndpoint, expectedFlat) {
          if (!range || !range.collapsed) {
            return false;
          }
          var endpoint = canonicalEndpoint(range.startContainer, range.startOffset);
          var flat = flatIndexAt(model, range.startContainer, range.startOffset);
          return (
            sameEndpoint(endpoint, expectedEndpoint) &&
            flat === expectedFlat
          );
        }
        var cleanPointResolved = null;
        if (ourPointCfi) {
          try {
            cleanPointResolved = new window.ePub.CFI(ourPointCfi).toRange(chapter.cleanDoc);
          } catch (e) {
            cleanPointResolved = null;
          }
        }
        var phonePositionOk = pointMatches(
          cleanModel,
          cleanPointResolved,
          expectedClean.canonicalStart,
          expectedClean.flatStart
        );
        if (phonePositionOk) {
          positions.phoneToWebExact++;
        } else if (positions.failures.length < 12) {
          positions.failures.push({
            direction: 'phone-to-web',
            chapter: chapter.key,
            cfi: ourPointCfi,
            expected: ourPointCfi ? realPointCfi : null
          });
        }
        var readiumPointResolved = null;
        if (realPointCfi) {
          try {
            readiumPointResolved = window.NostosCfi.rangeFromCfi(realPointCfi, chapter.readiumDoc);
          } catch (e) {
            readiumPointResolved = null;
          }
        }
        var webPositionOk = pointMatches(
          readiumModel,
          readiumPointResolved,
          expectedReadium.canonicalStart,
          expectedReadium.flatStart
        );
        if (webPositionOk) {
          positions.webToPhoneExact++;
        } else if (positions.failures.length < 12) {
          positions.failures.push({
            direction: 'web-to-phone',
            chapter: chapter.key,
            cfi: realPointCfi,
            expected: realPointCfi
          });
        }
      }

      if (options.captureAndroidCases && category === options.captureAndroidCases) {
        androidCandidates.push({
          category: category,
          fixture: options.fixture,
          chapterHref: chapter.href,
          spineBase: chapter.spineBase,
          spineIndex: chapter.spineIndex,
          cfi: phoneCfi,
          epubjsCfi: realCleanCfi,
          quote: quoteClean,
          quoteReadium: quoteReadium,
          expectedText: expectedClean.text,
          expectedFlat: [expectedClean.flatStart, expectedClean.flatEnd],
          expectedReadiumFlat: [expectedReadium.flatStart, expectedReadium.flatEnd],
          canonicalStart: expectedClean.canonicalStart,
          canonicalEnd: expectedClean.canonicalEnd
        });
      }
    });

    return {
      flags: generation.flags,
      flatTextDiffs: flatTextDiffs,
      phoneToWeb: phoneToWeb,
      webToPhone: webToPhone,
      positions: positions,
      androidCases: androidCandidates
    };
  }

  function makeAndroidCases(chapterPayload, seed, planOverride) {
    var states = buildBookState([chapterPayload]);
    indexBlocks(states);
    var generation = generateSelections(states, seed, { planOverride: planOverride });
    return generation.selections.map(function (selection) {
      var chapter = selection.chapter;
      var expected = selection.expected;
      var readiumRange = rangeAtOffsets(chapter.readiumModel, expected.flatStart, expected.flatEnd);
      var expectedReadium = describeRange(chapter.readiumModel, readiumRange);
      var phoneCfi = window.NostosCfi.cfiFromRange(readiumRange, chapter.spineBase);
      var webCfi = new window.ePub.CFI(selection.range, chapter.spineBase).toString();
      var quote = quoteFromModel(chapter.cleanModel, expected.flatStart, expected.flatEnd);
      return {
        category: selection.category,
        chapterHref: chapter.href,
        spineBase: chapter.spineBase,
        spineIndex: chapter.spineIndex,
        cfi: phoneCfi,
        webCfi: webCfi,
        quote: quote,
        expectedText: expected.text,
        expectedFlat: [expected.flatStart, expected.flatEnd],
        expectedReadium: expectedReadium
      };
    });
  }

  window.Harness = {
    parseOpf: function (opfXml) {
      var doc = new DOMParser().parseFromString(opfXml, 'application/xml');
      if (doc.querySelector('parsererror')) {
        throw new Error('OPF parse error');
      }
      var pkg = doc.documentElement;
      var spine = doc.querySelector('spine');
      var spineNodeIndex = 0;
      var index = 0;
      var found = false;
      for (var child = pkg.firstElementChild; child; child = child.nextElementSibling) {
        if (child === spine) {
          spineNodeIndex = index;
          found = true;
          break;
        }
        index++;
      }
      if (!found) {
        throw new Error('No spine in OPF');
      }
      var manifest = {};
      var items = doc.querySelectorAll('manifest > item');
      for (var i = 0; i < items.length; i++) {
        var item = items[i];
        manifest[item.getAttribute('id')] = {
          href: item.getAttribute('href'),
          mediaType: item.getAttribute('media-type'),
          properties: item.getAttribute('properties') || ''
        };
      }
      var spineItems = [];
      var refs = doc.querySelectorAll('spine > itemref');
      for (var j = 0; j < refs.length; j++) {
        var ref = refs[j];
        var idref = ref.getAttribute('idref');
        var entry = manifest[idref];
        spineItems.push({
          index: j,
          idref: idref,
          itemrefId: ref.getAttribute('id') || null,
          href: entry ? entry.href : null,
          mediaType: entry ? entry.mediaType : null,
          properties: entry ? entry.properties : ''
        });
      }
      return { spineNodeIndex: spineNodeIndex, spineItems: spineItems };
    },
    runBook: runBook,
    makeAndroidCases: makeAndroidCases,
    runAmbiguityTests: function (chapters, options) {
      options = options || {};
      var states = buildBookState(chapters);
      indexBlocks(states);
      var results = [];
      var sentences = options.sentences || [];
      var scanChapters = states.map(function (chapter) {
        return {
          chapter: chapter,
          model: chapter.cleanModel
        };
      });
      sentences.forEach(function (entry) {
        var sentence = typeof entry === 'string' ? entry : entry.sentence;
        var occurrences = [];
        scanChapters.forEach(function (item) {
          findSentenceOccurrences(item.model, sentence).forEach(function (occurrence) {
            occurrences.push({
              chapter: item.chapter,
              start: occurrence.start,
              end: occurrence.end
            });
          });
        });
        var quoteGroups = new Map();
        occurrences.forEach(function (occ) {
          var quote = quoteFromModel(occ.chapter.cleanModel, occ.start, occ.end);
          var key = JSON.stringify([quote.text, quote.before, quote.after]);
          if (!quoteGroups.has(key)) {
            quoteGroups.set(key, { quote: quote, occurrences: [] });
          }
          quoteGroups.get(key).occurrences.push(occ);
        });
        var withContextResolved = 0;
        var withContextNull = 0;
        var withContextWrong = 0;
        var identicalContextNull = 0;
        var identicalContextWrong = 0;
        quoteGroups.forEach(function (group) {
          group.occurrences.forEach(function (occ) {
            var cleanRange = rangeAtOffsets(occ.chapter.cleanModel, occ.start, occ.end);
            var cleanExpected = describeRange(occ.chapter.cleanModel, cleanRange);
            var readiumRange = rangeAtOffsets(occ.chapter.readiumModel, occ.start, occ.end);
            var readiumExpected = describeRange(occ.chapter.readiumModel, readiumRange);
            var resolvedClean = window.NostosCfi.rangeFromQuote(group.quote, occ.chapter.cleanDoc);
            var checkClean = checkRange(occ.chapter.cleanModel, resolvedClean, cleanExpected);
            var resolvedReadium = window.NostosCfi.rangeFromQuote(group.quote, occ.chapter.readiumDoc);
            var checkReadium = checkRange(occ.chapter.readiumModel, resolvedReadium, readiumExpected);
            if (group.occurrences.length === 1) {
              if (checkClean.ok && checkReadium.ok) {
                withContextResolved++;
              } else if (!resolvedClean && !resolvedReadium) {
                withContextNull++;
              } else {
                withContextWrong++;
              }
            } else {
              if (resolvedClean === null && resolvedReadium === null) {
                identicalContextNull++;
              } else {
                identicalContextWrong++;
              }
            }
          });
        });
        var bareNull = 0;
        var bareWrong = 0;
        var bareResolved = 0;
        var normalizedWithContextResolved = 0;
        var normalizedWithContextNull = 0;
        var normalizedWithContextWrong = 0;
        var normalizedBareNull = 0;
        var normalizedBareWrong = 0;
        var normalizedSentence = sentence.trim().replace(/\s+/g, ' ');
        occurrences.forEach(function (occ) {
          var bare = { text: sentence, before: '', after: '' };
          var bareClean = window.NostosCfi.rangeFromQuote(bare, occ.chapter.cleanDoc);
          var bareReadium = window.NostosCfi.rangeFromQuote(bare, occ.chapter.readiumDoc);
          if (occurrences.length > 1) {
            if (bareClean === null && bareReadium === null) {
              bareNull++;
            } else {
              bareWrong++;
            }
          } else if (bareClean && bareReadium) {
            bareResolved++;
          } else {
            bareWrong++;
          }
          // Whitespace-normalized quote: stored selectedText/copied quote often
          // folds line wraps to single spaces. Context keeps its shape folded.
          var fullQuote = quoteFromModel(occ.chapter.cleanModel, occ.start, occ.end);
          var normalizedQuote = {
            text: normalizedSentence,
            before: fullQuote.before.replace(/\s+/g, ' '),
            after: fullQuote.after.replace(/\s+/g, ' ')
          };
          var normalizedCleanRange = rangeAtOffsets(occ.chapter.cleanModel, occ.start, occ.end);
          var normalizedCleanExpected = describeRange(occ.chapter.cleanModel, normalizedCleanRange);
          var normalizedReadiumRange = rangeAtOffsets(occ.chapter.readiumModel, occ.start, occ.end);
          var normalizedReadiumExpected = describeRange(occ.chapter.readiumModel, normalizedReadiumRange);
          var normClean = window.NostosCfi.rangeFromQuote(normalizedQuote, occ.chapter.cleanDoc);
          var normCleanCheck = checkRange(occ.chapter.cleanModel, normClean, normalizedCleanExpected);
          var normReadium = window.NostosCfi.rangeFromQuote(normalizedQuote, occ.chapter.readiumDoc);
          var normReadiumCheck = checkRange(occ.chapter.readiumModel, normReadium, normalizedReadiumExpected);
          var quoteGroupKey = JSON.stringify([fullQuote.text, fullQuote.before, fullQuote.after]);
          var ambiguous = quoteGroups.get(quoteGroupKey).occurrences.length > 1;
          if (ambiguous) {
            if (normClean === null && normReadium === null) {
              normalizedWithContextNull++;
            } else {
              normalizedWithContextWrong++;
            }
          } else if (normCleanCheck.ok && normReadiumCheck.ok) {
            normalizedWithContextResolved++;
          } else if (!normClean && !normReadium) {
            normalizedWithContextNull++;
          } else {
            normalizedWithContextWrong++;
          }
          var normBare = { text: normalizedSentence, before: '', after: '' };
          var normBareClean = window.NostosCfi.rangeFromQuote(normBare, occ.chapter.cleanDoc);
          var normBareReadium = window.NostosCfi.rangeFromQuote(normBare, occ.chapter.readiumDoc);
          if (occurrences.length > 1) {
            if (normBareClean === null && normBareReadium === null) {
              normalizedBareNull++;
            } else {
              normalizedBareWrong++;
            }
          } else if (normBareClean && normBareReadium) {
            normalizedWithContextResolved++;
          } else {
            normalizedBareWrong++;
          }
        });
        results.push({
          sentenceLength: sentence.length,
          occurrences: occurrences.length,
          quoteGroups: quoteGroups.size,
          uniqueContextResolved: withContextResolved,
          uniqueContextNull: withContextNull,
          uniqueContextWrong: withContextWrong,
          identicalContextNull: identicalContextNull,
          identicalContextWrong: identicalContextWrong,
          bareQuoteReturnedNull: bareNull,
          bareQuoteReturnedRange: bareWrong,
          bareQuoteResolved: bareResolved,
          normalizedWithContextResolved: normalizedWithContextResolved,
          normalizedWithContextNull: normalizedWithContextNull,
          normalizedWithContextWrong: normalizedWithContextWrong,
          normalizedBareNull: normalizedBareNull,
          normalizedBareWrong: normalizedBareWrong
        });
      });
      // Identical-context paragraphs: the quote matches more than one place and
      // no context can choose between them, so both must return null.
      if (options.identicalContextSentence) {
        var s = options.identicalContextSentence;
        var before = options.identicalContextBefore || '';
        var after = options.identicalContextAfter || '';
        var quote = { text: s, before: before, after: after };
        var readiumClean = null;
        var readiumPhone = null;
        var firstChapter = states[0];
        if (firstChapter) {
          readiumClean = window.NostosCfi.rangeFromQuote(quote, firstChapter.cleanDoc);
          readiumPhone = window.NostosCfi.rangeFromQuote(quote, firstChapter.readiumDoc);
        }
        results.push({
          identicalContext: true,
          cleanReturnedNull: readiumClean === null,
          readiumReturnedNull: readiumPhone === null
        });
      }
      return results;
    },
    hashText: async function (text) {
      if (!window.crypto || !window.crypto.subtle) {
        return null;
      }
      var data = new TextEncoder().encode(text);
      var digest = await window.crypto.subtle.digest('SHA-256', data);
      return Array.from(new Uint8Array(digest))
        .map(function (b) {
          return b.toString(16).padStart(2, '0');
        })
        .join('');
    }
  };
})();
