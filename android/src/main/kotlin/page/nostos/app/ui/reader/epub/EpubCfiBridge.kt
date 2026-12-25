package page.nostos.app.ui.reader.epub

/**
 * Pure CFI and JavaScript bridge helpers shared by the reader host and tests.
 *
 * The JavaScript side always uses `window.NostosCfi` from `reader/cfi/nostos-cfi.js`,
 * injected into each loaded chapter. Every script returns a plain object so the
 * Activity can parse it with `org.json` without a string-of-JSON double decode.
 */
object EpubCfiBridge {
    const val CONTEXT_LENGTH = 64
    const val READY_SCRIPT = "(function(){return {hasScript: !!window.NostosCfi};})()"
    private const val SELECTION_CONTEXT = 64

    /**
     * epub.js chapter component: `/6/2` for spine item 0, `/6/4` for spine item 1.
     * The spine node is the third OPF child (element index 2), so its CFI step is
     * `(2 + 1) * 2 = 6`; the itemref at index `spineIndex` has step `(index + 1) * 2`.
     */
    fun spineBase(
        spineIndex: Int,
        spineNodeIndex: Int = 2,
        itemrefId: String? = null,
    ): String {
        require(spineIndex >= 0) { "spineIndex must be non-negative" }
        require(spineNodeIndex >= 0) { "spineNodeIndex must be non-negative" }
        val base = "/${(spineNodeIndex + 1) * 2}/${(spineIndex + 1) * 2}"
        val id = itemrefId?.trim()?.takeIf { it.isNotEmpty() }
        return if (id != null) "$base[$id]" else base
    }

    /**
     * Reads the reading-order index from an `epubcfi(...)` base component, or
     * null when the string is not a CFI or has malformed steps.
     */
    fun parseSpineIndex(cfi: String?): Int? {
        val raw = cfi?.trim() ?: return null
        if (raw.isEmpty()) return null
        var body = raw
        if (body.startsWith("epubcfi(") && body.endsWith(")")) {
            body = body.substring("epubcfi(".length, body.length - 1)
        }
        val base = body.substringBefore('!')
        val parts = base.split('/')
        // parts[0] is empty for the leading slash; parts[1] is the spine node step,
        // parts[2] is the itemref step. A bare base may have the wrapper trimmed.
        if (parts.size < 3) return null
        val stepText = parts[2].substringBefore('[').trim()
        val step = stepText.toIntOrNull() ?: return null
        if (step <= 0 || step % 2 != 0) return null
        return step / 2 - 1
    }

    /** True when [locator] looks like an epub.js CFI string. */
    fun isCfi(locator: String?): Boolean = locator?.trim()?.startsWith("epubcfi(") == true

    /** Strips a fragment so TOC, spine hrefs and current locators compare cleanly. */
    fun normalizeHref(href: String?): String =
        href
            ?.substringBefore('#')
            ?.trim()
            ?.trimStart('/')
            .orEmpty()

    /** Script that captures the current selection as a CFI, text and 64-char context. */
    fun selectionCaptureScript(spineBase: String): String =
        """
        (function(){
          var N = window.NostosCfi;
          if (!N) { return {found:false}; }
          var sel = window.getSelection();
          if (!sel || sel.rangeCount === 0 || sel.isCollapsed) { return {found:false}; }
          var range = sel.getRangeAt(0);
          if (!range || range.collapsed) { return {found:false}; }
          var text = range.toString();
          var cfi = N.cfiFromRange(range, ${jsString(spineBase)});
          if (!cfi || !text) { return {found:false}; }
          var pre = document.createRange();
          pre.selectNodeContents(document.body);
          try { pre.setEnd(range.startContainer, range.startOffset); } catch (e) {}
          var post = document.createRange();
          post.selectNodeContents(document.body);
          try { post.setStart(range.endContainer, range.endOffset); } catch (e) {}
          return {
            found: true,
            cfi: cfi,
            text: text,
            before: pre.toString().slice(-$SELECTION_CONTEXT),
            after: post.toString().slice(0, $SELECTION_CONTEXT)
          };
        })()
        """.trimIndent()

    /**
     * Resolves a stored anchor in the current chapter: CFI first (only accepted
     * when the words still match), then the quote with context fallback.
     */
    fun resolveAnchorScript(
        spineBase: String,
        cfi: String?,
        text: String?,
        before: String?,
        after: String?,
    ): String =
        """
        (function(){
          var N = window.NostosCfi;
          if (!N) { return {found:false}; }
          var cfi = ${jsString(cfi)};
          var quote = {text: ${jsString(text)}, before: ${jsString(before)}, after: ${jsString(after)}};
          function norm(s){ return String(s || '').replace(/\s+/g, ' ').trim(); }
          var range = null;
          var usedCfi = false;
          if (cfi && cfi.indexOf('epubcfi(') === 0) {
            try { range = N.rangeFromCfi(cfi, document); } catch (e) { range = null; }
            if (range) {
              var expected = norm(quote.text);
              var actual = norm(range.toString());
              if (expected && actual && actual !== expected) {
                range = null;
              } else if (expected && !actual) {
                range = null;
              } else {
                usedCfi = true;
              }
            }
          }
          if (!range && quote.text) {
            try { range = N.rangeFromQuote(quote, document); } catch (e) { range = null; }
          }
          if (!range) { return {found:false}; }
          var pre = document.createRange();
          pre.selectNodeContents(document.body);
          try { pre.setEnd(range.startContainer, range.startOffset); } catch (e) {}
          var post = document.createRange();
          post.selectNodeContents(document.body);
          try { post.setStart(range.endContainer, range.endOffset); } catch (e) {}
          var actualText = range.toString();
          if (!actualText) { actualText = quote.text || ''; }
          return {
            found: true,
            usedCfi: usedCfi,
            cfi: N.cfiFromRange(range, ${jsString(spineBase)}),
            text: actualText,
            before: pre.toString().slice(-$CONTEXT_LENGTH),
            after: post.toString().slice(0, $CONTEXT_LENGTH),
            collapsed: range.collapsed
          };
        })()
        """.trimIndent()

    /**
     * Finds the stored anchor in the current chapter and answers its words with
     * context, enough for a navigable Locator. A collapsed CFI is widened to the
     * next character that shows. The page's selection is left alone: one that
     * stayed behind would swallow the reader's first tap.
     */
    fun locateAnchorScript(
        spineBase: String,
        cfi: String?,
        text: String?,
        before: String?,
        after: String?,
    ): String =
        """
        (function(){
          var N = window.NostosCfi;
          if (!N) { return {found:false}; }
          var cfi = ${jsString(cfi)};
          var quote = {text: ${jsString(text)}, before: ${jsString(before)}, after: ${jsString(after)}};
          function norm(s){ return String(s || '').replace(/\s+/g, ' ').trim(); }
          var range = null;
          var usedCfi = false;
          if (cfi && cfi.indexOf('epubcfi(') === 0) {
            try { range = N.rangeFromCfi(cfi, document); } catch (e) { range = null; }
            if (range) {
              var expected = norm(quote.text);
              var actual = norm(range.toString());
              if (expected && actual && actual !== expected) {
                range = null;
              } else if (expected && !range.collapsed && !actual) {
                range = null;
              } else {
                usedCfi = true;
              }
            }
          }
          if (!range && quote.text) {
            try { range = N.rangeFromQuote(quote, document); } catch (e) { range = null; }
          }
          if (!range) { return {found:false}; }
          function expand(node, offset) {
            var root = document.body;
            var point = document.createRange();
            point.setStart(node, offset);
            point.collapse(true);
            var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
            var current;
            while ((current = walker.nextNode())) {
              if (current.parentNode && N.isReadiumInjected(current.parentNode)) { continue; }
              var data = current.data || '';
              for (var i = 0; i < data.length; i++) {
                if (/\s/.test(data[i])) { continue; }
                if (point.comparePoint(current, i) < 0) { continue; }
                range.setStart(current, i);
                range.setEnd(current, i + 1);
                return;
              }
            }
          }
          if (range.collapsed) {
            expand(range.startContainer, range.startOffset);
          }
          if (!range || range.collapsed) { return {found:false}; }
          var pre = document.createRange();
          pre.selectNodeContents(document.body);
          try { pre.setEnd(range.startContainer, range.startOffset); } catch (e) {}
          var post = document.createRange();
          post.selectNodeContents(document.body);
          try { post.setStart(range.endContainer, range.endOffset); } catch (e) {}
          return {
            found: true,
            usedCfi: usedCfi,
            cfi: N.cfiFromRange(range, ${jsString(spineBase)}),
            text: range.toString(),
            before: pre.toString().slice(-$CONTEXT_LENGTH),
            after: post.toString().slice(0, $CONTEXT_LENGTH),
            collapsed: false
          };
        })()
        """.trimIndent()

    /**
     * Builds a collapsed CFI at the first visible text node for saving the
     * reading position as an epub.js-compatible CFI.
     */
    fun pointCfiScript(spineBase: String): String =
        """
        (function(){
          var N = window.NostosCfi;
          if (!N) { return {found:false}; }
          var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
          var node;
          while ((node = walker.nextNode())) {
            if (!node.data || !node.data.trim()) { continue; }
            if (node.parentNode && N.isReadiumInjected(node.parentNode)) { continue; }
            var textRange = document.createRange();
            textRange.selectNodeContents(node);
            var rects = textRange.getClientRects();
            var visible = false;
            for (var i = 0; i < rects.length; i++) {
              var r = rects[i];
              if (r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < window.innerHeight &&
                  r.right > 0 && r.left < window.innerWidth) {
                visible = true;
                break;
              }
            }
            if (!visible) { continue; }
            var range = document.createRange();
            range.setStart(node, 0);
            range.collapse(true);
            var cfi = N.cfiFromRange(range, ${jsString(spineBase)});
            if (!cfi) { return {found:false}; }
            var pre = document.createRange();
            pre.selectNodeContents(document.body);
            try { pre.setEnd(node, 0); } catch (e) {}
            return {found: true, cfi: cfi, before: pre.toString().slice(-$CONTEXT_LENGTH)};
          }
          return {found:false};
        })()
        """.trimIndent()

    /** Escapes an arbitrary Kotlin string into a safe JavaScript string literal. */
    internal fun jsString(value: String?): String {
        if (value == null) return "null"
        val out = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '\\' -> {
                    out.append("\\\\")
                }

                '"' -> {
                    out.append("\\\"")
                }

                '\n' -> {
                    out.append("\\n")
                }

                '\r' -> {
                    out.append("\\r")
                }

                '\t' -> {
                    out.append("\\t")
                }

                '<' -> {
                    out.append("\\u003c")
                }

                '>' -> {
                    out.append("\\u003e")
                }

                '&' -> {
                    out.append("\\u0026")
                }

                '\u2028' -> {
                    out.append("\\u2028")
                }

                '\u2029' -> {
                    out.append("\\u2029")
                }

                else -> {
                    if (ch.code < 0x20) {
                        out.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
        return out.toString()
    }
}
