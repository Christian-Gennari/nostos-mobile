package page.nostos.app.ui.screens.brain

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.documents.DocumentActions
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.screens.notes.BrainCoTopic
import page.nostos.app.ui.screens.notes.BrainTopicDetail
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicWritingUsage

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class TopicUsedInSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun usage(count: Int): List<TopicWritingUsage> =
        (0 until count).map { index ->
            TopicWritingUsage(
                id = "doc-$index",
                name = "Essay $index",
                updatedAtMillis = 1_790_000_000_000L - index * 1_000L,
            )
        }

    private fun renderUsedIn(
        items: List<TopicWritingUsage>,
        onOpen: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.background)) {
                    BrainTopicUsedIn(
                        usage = items,
                        onOpen = onOpen,
                        modifier = Modifier.padding(NostosSpacing.screen),
                    )
                }
            }
        }
    }

    @Test
    fun showsAtMostThreeChipsNewestFirstAndHidesEmptyUsage() {
        var opened: String? = null
        renderUsedIn(usage(5), onOpen = { opened = it })
        composeRule.onNodeWithText(strings.getString(R.string.brain_topic_used_in)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-chip-doc-0").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("brain-topic-used-in-chip-doc-1").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-chip-doc-2").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-chip-doc-3").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-topic-used-in-more").assertIsDisplayed()
        composeRule.onNodeWithText("+2").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription("2 more documents")
            .assertIsDisplayed()
        assertEquals("doc-0", opened)
    }

    @Test
    fun moreChipMenuListsTheRestAndOpensTheChosenDocument() {
        var opened: String? = null
        renderUsedIn(usage(6), onOpen = { opened = it })
        composeRule.onNodeWithTag("brain-topic-used-in-more").performClick()
        composeRule.onNodeWithTag("brain-topic-used-in-item-doc-3").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-item-doc-4").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-item-doc-5").assertIsDisplayed()
        composeRule.onNodeWithText("Essay 4").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("doc-4", opened)
        assertEquals("3 more documents", strings.resources.getQuantityString(R.plurals.brain_topic_used_in_more, 3, 3))
    }

    @Test
    fun emptyUsageRendersNothing() {
        renderUsedIn(emptyList())
        composeRule.onNodeWithTag("brain-topic-used-in").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.brain_topic_used_in)).assertDoesNotExist()
    }

    @Test
    fun topicDetailOpensTheDocumentFromItsUsedInRow() {
        val opened = mutableListOf<String>()
        val topic =
            Topic(
                id = "topic-1",
                name = "Attention",
                normalizedName = "ATTENTION",
                description = null,
                kindId = null,
                kindSource = null,
            )
        val detail =
            BrainTopicDetail(
                topic = topic,
                kind = null,
                noteCount = 0,
                bookCount = 0,
                notes = emptyList(),
                oftenWith = listOf(BrainCoTopic(NoteTopic("topic-2", "Memory"), 2)),
                usedIn = usage(4),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                CompositionLocalProvider(
                    LocalDocumentActions provides
                        DocumentActions(
                            onOpenDocument = { opened += it },
                        ),
                ) {
                    BrainTopicDetailView(
                        state =
                            NotesUiState(
                                loaded = true,
                                selectedTopicId = topic.id,
                                topicDetail = detail,
                                allEntries = emptyList<NoteEntry>(),
                            ),
                        onBack = {},
                        onSaveDescription = { _, _ -> },
                        onSetKind = { _, _ -> },
                        onSelectWith = {},
                        onShowOnMap = {},
                        onOpenNote = { _, _ -> },
                        onOpenTopic = {},
                        onEditNote = {},
                        onDeleteNote = {},
                        onPlayClip = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("brain-topic-used-in").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-used-in-chip-doc-1").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("doc-1"), opened)
        assertTrue(
            composeRule
                .onNodeWithText("Essay 0")
                .fetchSemanticsNode()
                .config
                .toString()
                .isNotEmpty(),
        )
    }
}
