package page.nostos.shared.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WritingCitationsTest {
    private val book = "019b6f3e-4444-7000-8000-000000000001"
    private val noteA = "019b6f3e-4444-7000-8000-0000000000aa"
    private val noteB = "019b6f3e-4444-7000-8000-0000000000bb"

    @Test
    fun parseHrefReadsBookPageRoleAndSourceNote() {
        val parsed =
            assertNotNull(
                WritingCitations.parseHref(
                    "nostos:cite/$book?p=42&as=quote&src=$noteA",
                ),
            )
        assertEquals(book, parsed.bookId)
        assertEquals(42, parsed.page)
        assertEquals("quote", parsed.role)
        assertEquals(noteA, parsed.noteId)

        val escaped = assertNotNull(WritingCitations.parseHref("nostos:cite/$book?p=3&amp;as=reference&amp;src=$noteB"))
        assertEquals(3, escaped.page)
        assertEquals("reference", escaped.role)
        assertEquals(noteB, escaped.noteId)

        assertNull(WritingCitations.parseHref("https://example.com/nostos:cite/$book"))
        assertNull(WritingCitations.parseHref("nostos:cite/"))
        assertNull(WritingCitations.parseHref("javascript:alert(1)"))

        val bookOnly = assertNotNull(WritingCitations.parseHref("nostos:cite/$book?p=0&as=unknown"))
        assertNull(bookOnly.page)
        assertNull(bookOnly.role)
        assertNull(bookOnly.noteId)
    }

    @Test
    fun citationsComeFromMarkdownAndHtmlButNotCodeOrNonCiteLinks() {
        val markdown =
            """
            A claim [(Kant, 1790)](nostos:cite/$book?p=12&as=reference&src=$noteA).
            Again [(Kant, 1790)](nostos:cite/$book?as=bib&src=$noteB).
            Odd [(x)](nostos:cite/$book?src=not-a-uuid).
            Spoof [link](https://example.com).
            ```
            [inside](nostos:cite/$book?src=$noteB)
            ```
            Inline `[code](nostos:cite/$book?src=$noteB)` stays code.
            """.trimIndent()
        val citations = WritingCitations.citations(markdown)
        assertEquals(3, citations.size)
        assertEquals(listOf(noteA, noteB, "not-a-uuid"), citations.map { it.noteId })
        assertEquals(setOf(noteA), WritingCitations.citedNoteIds(markdown))

        val html =
            """
            <p>Claim <a href="nostos:cite/$book?p=9&amp;as=quote&amp;src=$noteA">(Kant)</a>
            and <a href="nostos:cite/$book?as=bib&amp;src=$noteB">bib</a>.</p>
            <pre><code><a href="nostos:cite/$book?src=$noteB">kept code</a></code></pre>
            """.trimIndent()
        assertEquals(setOf(noteA), WritingCitations.citedNoteIds(html))
        val htmlCitation = WritingCitations.citations(html).first()
        assertEquals(9, htmlCitation.page)
        assertEquals("quote", htmlCitation.role)
        assertEquals(noteA, htmlCitation.noteId)
        assertTrue(htmlCitation.href.startsWith("nostos:cite/$book?"))
    }

    @Test
    fun htmlHrefIsDecodedAndCleaned() {
        assertEquals(
            "nostos:cite/$book?p=2&as=note&src=$noteA",
            WritingCitations.htmlHref(" nostos:cite/$book?p=2&amp;as=note&amp;src=$noteA "),
        )
        assertFalse(WritingCitations.citedNoteIds("<p>No citations here.</p>").isNotEmpty())
    }
}
