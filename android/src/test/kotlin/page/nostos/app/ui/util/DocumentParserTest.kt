package page.nostos.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentParserTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000001"
    private val noteId = "019b6f3e-4444-7000-8000-0000000000aa"

    private fun DocumentBlock.textOf(): String =
        when (this) {
            is DocumentBlock.Heading -> content.joinToString("") { it.text }
            is DocumentBlock.Paragraph -> content.joinToString("") { it.text }
            else -> ""
        }

    @Test
    fun parsesTipTapHtmlIntoBlocks() {
        val html =
            """
                      <h1>Title</h1>
                      <p>Hello <strong>bold</strong> and <em>italic</em><br>next line with <a href="https://nostos.test/page">site</a>
                      and <a href="nostos:cite/$bookId?p=4&amp;as=quote&amp;src=$noteId">(Plato, p. 4)</a>.</p>
                      <h2>Section</h2>
                      <ul><li>First</li><li>Second <code>code</code></li></ul>
                      <ol start="3"><li>Third</li></ol>
                      <blockquote><p>Quoted words</p></blockquote>
                      <pre><code>line one
                      ${"  "}line two</code></pre>
                      <table>
                        <thead><tr><th>Name</th><th>Note</th></tr></thead>
                        <tbody><tr><td>Plato</td><td>Phaedrus</td></tr></tbody>
                      </table>
                      <img src="https://nostos.test/img.png" alt="Diagram">
                      <hr>
            """.trimIndent()
        val blocks = parseDocument(html)
        val heading1 = blocks.filterIsInstance<DocumentBlock.Heading>().first()
        assertEquals(1, heading1.level)
        assertEquals("Title", heading1.textOf())
        val paragraphs = blocks.filterIsInstance<DocumentBlock.Paragraph>()
        val firstParagraph = paragraphs.first()
        assertEquals("Hello bold and italic\nnext line with site and (Plato, p. 4).", firstParagraph.textOf())
        val bold = firstParagraph.content.single { it.text == "bold" }
        assertTrue(bold.bold)
        val italic = firstParagraph.content.single { it.text == "italic" }
        assertTrue(italic.italic)
        val site = firstParagraph.content.single { it.text == "site" }
        assertEquals("https://nostos.test/page", site.link)
        val citation = firstParagraph.content.single { it.text == "(Plato, p. 4)" }
        assertNotNull(WritingCitationsBridge.parse(citation.link))
        assertEquals(4, WritingCitationsBridge.parse(citation.link)?.page)

        val heading2 = blocks.filterIsInstance<DocumentBlock.Heading>()[1]
        assertEquals(2, heading2.level)
        val lists = blocks.filterIsInstance<DocumentBlock.ListBlock>()
        assertEquals(2, lists.size)
        assertFalse(lists[0].ordered)
        assertEquals(listOf("First", "Second code"), lists[0].items.map { it.first().textOf() })
        assertTrue(
            lists[0]
                .items[1]
                .first()
                .asParagraph()
                .content
                .single { it.text == "code" }
                .code,
        )
        assertTrue(lists[1].ordered)
        assertEquals(3, lists[1].start)
        assertEquals(
            "Third",
            lists[1]
                .items
                .single()
                .first()
                .textOf(),
        )

        val quote = blocks.filterIsInstance<DocumentBlock.Quote>().single()
        assertEquals("Quoted words", quote.blocks.single().textOf())
        val code = blocks.filterIsInstance<DocumentBlock.Code>().single()
        assertEquals("line one\n  line two", code.text)

        val table = blocks.filterIsInstance<DocumentBlock.Table>().single()
        assertEquals(2, table.rows.size)
        assertTrue(table.rows[0].header)
        assertFalse(table.rows[1].header)
        assertEquals(
            "Name",
            table.rows[0]
                .cells[0]
                .first()
                .textOf(),
        )
        assertEquals(
            "Phaedrus",
            table.rows[1]
                .cells[1]
                .first()
                .textOf(),
        )

        val image = blocks.filterIsInstance<DocumentBlock.Image>().single()
        assertEquals("https://nostos.test/img.png", image.src)
        assertEquals("Diagram", image.alt)
        assertTrue(blocks.any { it is DocumentBlock.Rule })
    }

    private fun DocumentBlock.asParagraph(): DocumentBlock.Paragraph = this as DocumentBlock.Paragraph

    @Test
    fun htmlSanitisesScriptsStylesUnsafeLinksAndImages() {
        val html =
            """
            <p>Safe <a href="javascript:alert(1)">bad link</a>
            <a href="data:text/html,boom">data link</a>
            <a href="nostos:cite/$bookId?src=$noteId">citation</a>
            <strong>bold</strong><u>under</u><s>strike</s></p>
            <script>alert('x')</script>
            <style>body { color: red }</style>
            <iframe src="https://evil.test"></iframe>
            <img src="javascript:alert(1)" alt="bad">
            <img src="data:image/png;base64,AAAA" alt="tiny">
            <svg><text>hidden</text></svg>
            <form><input value="secret"></form>
            <custom-tag>kept words</custom-tag>
            """.trimIndent()
        val blocks = parseDocument(html)
        val text =
            blocks.joinToString(" ") { block ->
                when (block) {
                    is DocumentBlock.Paragraph -> block.content.joinToString("") { it.text }
                    is DocumentBlock.Image -> block.alt
                    is DocumentBlock.Heading -> block.content.joinToString("") { it.text }
                    else -> ""
                }
            }
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("color: red"))
        assertFalse(text.contains("evil.test"))
        assertFalse(text.contains("hidden"))
        assertFalse(text.contains("secret"))
        assertTrue(text.contains("kept words"))
        val paragraph = blocks.filterIsInstance<DocumentBlock.Paragraph>().first { it.textOf().contains("bad link") }
        assertTrue(paragraph.textOf().contains("bad link"))
        assertTrue(paragraph.textOf().contains("data link"))
        assertTrue(paragraph.content.none { it.link?.startsWith("javascript") == true || it.link?.startsWith("data:") == true })
        val citation = paragraph.content.single { it.text == "citation" }
        assertTrue(citation.link?.startsWith("nostos:cite/") == true)
        assertTrue(paragraph.content.single { it.text == "bold" }.bold)
        assertTrue(paragraph.content.single { it.text == "under" }.underline)
        assertTrue(paragraph.content.single { it.text == "strike" }.strike)
        val images = blocks.filterIsInstance<DocumentBlock.Image>()
        assertEquals(1, images.size)
        assertEquals("tiny", images.single().alt)
        assertTrue(images.single().src.startsWith("data:image/png;base64,"))
    }

    @Test
    fun parsesMarkdownDocumentWithCitationsListsQuotesCodeAndTables() {
        val markdown =
            """
            # Heading

            A paragraph with **bold**, *italic*, `code` and a [link](https://nostos.test) plus a citation [(Voltaire, 1759)](nostos:cite/$bookId?p=12&as=quote&src=$noteId).

            - One
            - Two
              - Nested

            3. Third
            4. Fourth

            > Quoted line

            ```kotlin
            val x = 1
            ```

            | Name | Value |
            | --- | --- |
            | A | B |

            ![Map](https://nostos.test/map.png)
            """.trimIndent()
        val blocks = parseDocument(markdown)
        val h1 = blocks.filterIsInstance<DocumentBlock.Heading>().first()
        assertEquals(1, h1.level)
        assertEquals("Heading", h1.textOf())
        val paragraph = blocks.filterIsInstance<DocumentBlock.Paragraph>().first()
        val text = paragraph.textOf()
        assertTrue(text, text.contains("A paragraph with bold, italic, code and a link plus a citation (Voltaire, 1759)."))
        assertTrue(paragraph.content.any { it.text == "bold" && it.bold })
        assertTrue(paragraph.content.any { it.text == "italic" && it.italic })
        assertTrue(paragraph.content.any { it.text == "code" && it.code })
        assertEquals("https://nostos.test", paragraph.content.single { it.text == "link" }.link)
        val citation = paragraph.content.single { it.text == "(Voltaire, 1759)" }
        assertEquals(12, WritingCitationsBridge.parse(citation.link)?.page)

        val lists = blocks.filterIsInstance<DocumentBlock.ListBlock>()
        assertEquals(2, lists.size)
        assertFalse(lists[0].ordered)
        assertEquals("One", lists[0].items[0].first().textOf())
        assertTrue(lists[0].items[1].any { it is DocumentBlock.ListBlock })
        assertTrue(lists[1].ordered)
        assertEquals(3, lists[1].start)
        assertEquals("Third", lists[1].items[0].first().textOf())
        assertEquals("Fourth", lists[1].items[1].first().textOf())

        assertEquals(
            "Quoted line",
            blocks
                .filterIsInstance<DocumentBlock.Quote>()
                .single()
                .blocks
                .single()
                .textOf(),
        )
        assertEquals("val x = 1", blocks.filterIsInstance<DocumentBlock.Code>().single().text)
        val table = blocks.filterIsInstance<DocumentBlock.Table>().single()
        assertEquals(
            "Name",
            table.rows[0]
                .cells[0]
                .first()
                .textOf(),
        )
        assertEquals(
            "B",
            table.rows[1]
                .cells[1]
                .first()
                .textOf(),
        )
        val image = blocks.filterIsInstance<DocumentBlock.Image>().single()
        assertEquals("https://nostos.test/map.png", image.src)
        assertEquals("Map", image.alt)
    }

    @Test
    fun sanitisesHrefsAndImageSources() {
        assertNull(sanitizeDocumentHref("javascript:alert(1)"))
        assertNull(sanitizeDocumentHref("ftp://nostos.test/file"))
        assertNull(sanitizeDocumentHref("not a url"))
        assertEquals("https://nostos.test/a", sanitizeDocumentHref(" https://nostos.test/a "))
        assertEquals("mailto:reader@nostos.test", sanitizeDocumentHref("mailto:reader@nostos.test"))
        assertEquals("nostos:cite/$bookId?src=$noteId", sanitizeDocumentHref("nostos:cite/$bookId?src=$noteId"))
        assertNull(sanitizeDocumentImageSrc("data:text/html,boom"))
        assertNull(sanitizeDocumentImageSrc("javascript:alert(1)"))
        assertEquals("http://192.168.1.2/a.png", sanitizeDocumentImageSrc("http://192.168.1.2/a.png"))
        assertTrue(sanitizeDocumentImageSrc("data:image/jpeg;base64,AAAA")?.startsWith("data:image/jpeg") == true)
        assertEquals("&<>", decodeHtmlEntities("&amp;&lt;&gt;"))
        assertEquals("é", decodeHtmlEntities("&eacute;"))
    }

    @Test
    fun emptyContentAndPlainTextProduceReadableBlocks() {
        assertTrue(parseDocument(null).isEmpty())
        assertTrue(parseDocument("   ").isEmpty())
        val blocks = parseDocument("Just plain words.")
        assertEquals("Just plain words.", blocks.single().textOf())
    }
}

private object WritingCitationsBridge {
    fun parse(href: String?) =
        page.nostos.shared.repository.WritingCitations
            .parseHref(href)
}
