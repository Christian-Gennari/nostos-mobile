package page.nostos.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SimpleHtmlTest {
    @Test
    fun rendersParagraphsBreaksEntitiesAndListsAsPlainText() {
        val html =
            """
            <p>First <i>paragraph</i> &amp; more.</p>
            <p>Second&nbsp;line<br>after a break &#8212; and &quot;quotes&quot;.</p>
            <ul><li>One</li><li>Two &lt;three&gt;</li></ul>
            """.trimIndent()
        assertEquals(
            "First paragraph & more.\n\nSecond line\nafter a break — and \"quotes\".\n\n• One\n• Two <three>",
            simpleHtmlToText(html),
        )
    }

    @Test
    fun removesScriptsStylesCommentsAndEveryTag() {
        val html =
            "<!-- hidden --><p>Keep <a href=\"https://example.com\" onclick=\"x()\">this link text</a>.</p>" +
                "<script>alert('bad')</script><style>.x{color:red}</style><div>End &amp;amp; done</div>"
        val text = simpleHtmlToText(html)
        assertEquals("Keep this link text.\n\nEnd &amp; done", text)
        assert(!text.contains("<"))
        assert(!text.contains("alert"))
        assert(!text.contains("color"))
        assert(!text.contains("hidden"))
    }

    @Test
    fun handlesBlankNullSwedishLettersAndMalformedMarkup() {
        assertEquals("", simpleHtmlToText(null))
        assertEquals("", simpleHtmlToText("   "))
        assertEquals("Ångermanland och Älvdalen", simpleHtmlToText("<p>Ångermanland och Älvdalen</p>"))
        assertEquals("Text with < not a tag", simpleHtmlToText("Text with &lt; not a tag"))
        assertEquals("Unclosed <b", simpleHtmlToText("Unclosed <b"))
        assertEquals("One\n\nTwo", simpleHtmlToText("<p>One</p>\n\n\n<p>Two</p>"))
    }
}
