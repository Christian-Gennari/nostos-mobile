package page.nostos.app.ui.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import page.nostos.shared.repository.Topic

class PdfNoteTextTest {
    private val topics =
        listOf(
            Topic("id-attention", "Attention", "ATTENTION", null, null, null),
            Topic("id-memory", "Memory", "MEMORY", null, null, null),
            Topic("id-freedom", "Freedom", "FREEDOM", null, null, null),
        )
    private val names = listOf("Memory", "Attention", "Freedom")

    @Test
    fun activeMentionDetectsUnclosedTopicAtCursor() {
        assertEquals(ActiveTopicMention(4, "att"), activeTopicMention("See [[att", 9))
        assertNull(activeTopicMention("See [[att]] done", 16))
        assertNull(activeTopicMention("No mention", 10))
        assertNull(activeTopicMention("See [[att\nnext", 13))
        assertNull(activeTopicMention("See [[att|alias", 14))
        assertNull(activeTopicMention("See [[att", 0))
    }

    @Test
    fun suggestionsFilterTopicsByOpenMentionCaseInsensitively() {
        assertEquals(listOf("Attention"), topicSuggestionsFor("A note [[att", 12, names))
        assertEquals(listOf("Attention", "Freedom", "Memory").sorted(), topicSuggestionsFor("[[", 2, names).sorted())
        assertEquals(emptyList<String>(), topicSuggestionsFor("No mention here", 15, names))
        assertEquals(emptyList<String>(), topicSuggestionsFor("[[zzz", 5, names))
    }

    @Test
    fun replacingMentionInsertsBracketsAndTrailingSpaceAtCursor() {
        val replaced = replaceActiveTopicMention("See [[att", 9, "Attention")
        assertEquals("See [[Attention]] " to 18, replaced)
        assertNull(replaceActiveTopicMention("No mention", 10, "Attention"))
    }

    @Test
    fun mentionedTopicsKeepExplicitLinksAndDropRemovedMentionLinks() {
        val all =
            mentionedTopicIds(
                content = "A note about [[Attention]].",
                topics = topics,
                existingTopicIds = listOf("id-attention", "id-memory", "id-freedom", "unknown-id"),
                existingContent = "Old note with [[Attention]] and [[Memory]] and [[Freedom]].",
            )
        assertEquals(listOf("id-attention", "unknown-id"), all)
    }

    @Test
    fun newContentTopicsMapOnlyKnownNames() {
        val ids =
            mentionedTopicIds(
                content = "About [[memory]] and [[Unknown topic]]",
                topics = topics,
            )
        assertEquals(listOf("id-memory"), ids)
    }
}
