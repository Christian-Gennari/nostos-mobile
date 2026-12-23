package page.nostos.app.ui.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.ui.components.buildTopicLinkedString
import page.nostos.app.ui.theme.NostosPens
import page.nostos.shared.repository.Topic

class TopicMentionsTest {
    private val pens =
        NostosPens(
            sage = Color.Green,
            amber = Color.Yellow,
            blue = Color.Blue,
            rose = Color.Magenta,
            ink = Color.Black,
        )

    @Test
    fun hidesBracketsFromMentionsAndKeepsTheRestOfTheText() {
        val parts = parseTopicMentions("Try [[Attention]] and [[ Moral luck ]] today.")
        assertEquals(listOf("Try ", "Attention", " and ", "Moral luck", " today."), parts.map { it.text })
        assertEquals(listOf(null, "Attention", null, "Moral luck", null), parts.map { it.topicName })
        assertEquals(listOf("attention", "moral luck"), parts.mapNotNull { it.topicName }.map(::topicNameKey).map { it.lowercase() })
    }

    @Test
    fun mentionedKeysMatchTopicsRegardlessOfCaseAndSpace() {
        val keys = mentionedTopicKeys("Read [[attention]]", "and [[ Moral Luck ]]")
        assertEquals(setOf("ATTENTION", "MORAL LUCK"), keys)
        val topics = listOf(Topic("t1", "Attention", "ATTENTION", null, null, null))
        assertEquals(mapOf("ATTENTION" to "t1"), topicIdsByName(topics))
    }

    @Test
    fun buildsAccentLinkWithoutBracketsAndKeepsSearchMark() {
        var clicked: String? = null
        val annotated =
            buildTopicLinkedString(
                text = "Read [[Attention]] now",
                linkColor = Color.Red,
                pens = pens,
                query = "att",
                onOpenTopic = { clicked = it },
            )
        assertEquals("Read Attention now", annotated.text)
        assertFalse(annotated.text.contains("[["))
        val links = annotated.getLinkAnnotations(0, annotated.length)
        assertEquals(1, links.size)
        val link = links.single().item as LinkAnnotation.Clickable
        assertEquals(Color.Red, link.styles?.style?.color)
        assertNotNull(link.linkInteractionListener)
        link.linkInteractionListener?.onClick(link)
        assertEquals("Attention", clicked)
        assertTrue(annotated.spanStyles.any { it.item.background == Color.Yellow })
        assertTrue(annotated.spanStyles.any { it.item.color == Color.Black })
    }
}
