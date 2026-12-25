package page.nostos.shared.store

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TopicReferencesTest {
    @Test
    fun removeTurnsReferencesIntoWordsAndKeepsInvalidBrackets() {
        assertEquals("A thought about Attention.", TopicReferences.remove("A thought about [[Attention]].", "attention"))
        assertEquals("[[a|b]] and c", TopicReferences.remove("[[a|b]] and [[c]]", "c"))
        assertEquals("[[]] stays", TopicReferences.remove("[[]] stays", "x"))
        assertEquals("[[unclosed stays", TopicReferences.remove("[[unclosed stays", "x"))
        assertEquals("a stray ]] stays", TopicReferences.remove("a stray ]] stays", "x"))
        assertEquals("see [[a|b]] and x [[ open", TopicReferences.remove("see [[a|b]] and [[x]] [[ open", "x"))
        assertEquals("Virtue is virtue.", TopicReferences.remove("[[ Virtue ]] is [[virtue]].\n\n[[VIRTUE]]", "virtue"))
        assertEquals(
            "A note.\nConcepts: [[virtue]], mean, [[choice]]",
            TopicReferences.remove("A note.\nConcepts: [[virtue]], [[mean]], [[choice]]", "mean"),
        )
    }

    @Test
    fun removeDropsReferenceLinesAndTheirNeighbourBlankLine() {
        assertEquals("A note.\n\n[[a]] [[c]]", TopicReferences.remove("A note.\n\n[[a]] [[b]] [[c]]", "b"))
        assertEquals("A note.\n\n[[a]]", TopicReferences.remove("A note.\n\n[[a]], [[b]]", "b"))
        assertEquals("A note.\n\n[[b]]", TopicReferences.remove("A note.\n\n[[a]], [[b]]", "a"))
        assertEquals("A note.\n\n[[b]]\n\nMore.", TopicReferences.remove("A note.\n\n[[a]]\n\n[[b]]\n\nMore.", "a"))
        assertEquals("A note.", TopicReferences.remove("[[a]]\n\nA note.", "a"))
        assertEquals("Line one\nLine two", TopicReferences.remove("Line one\n[[a]]\nLine two", "a"))
        assertEquals("", TopicReferences.remove("[[a]]", "a"))
    }

    @Test
    fun renameRewritesInPlaceAndDropsDuplicateOnReferenceLine() {
        assertEquals(
            "On [[arete]].\n\n[[arete]] [[mean]]",
            TopicReferences.rename("On [[virtue]].\n\n[[virtue]] [[mean]]", "Virtue", "arete"),
        )
        assertEquals(
            "A note.\n\n[[Stoicism]]",
            TopicReferences.rename("A note.\n\n[[Stoics]] [[Stoicism]]", "Stoics", "Stoicism"),
        )
        assertEquals(
            "Keep [[Old Name]] words",
            TopicReferences.rename("Keep [[Old Name]] words", "Old Name", "Old Name"),
        )
    }

    @Test
    fun namesDeclaresAndReferenceLineWork() {
        assertEquals(listOf("a", "b"), TopicReferences.names("[[a]] and [[ A ]] and [[b]] and [[ ]]"))
        assertEquals(emptyList(), TopicReferences.names("open [[ no close and [[]] empty and [[a|b]] pipe and ]] stray"))
        assertTrue(TopicReferences.declares("[[ virtue ]]", "VIRTUE"))
        assertFalse(TopicReferences.declares("[[a|b]]", "a"))
        assertTrue(TopicReferences.isReferenceLine("[[a]], [[b]]"))
        assertTrue(TopicReferences.isReferenceLine("[[a]] | [[b]]"))
        assertFalse(TopicReferences.isReferenceLine("Concepts: [[a]], [[b]]"))
    }
}
