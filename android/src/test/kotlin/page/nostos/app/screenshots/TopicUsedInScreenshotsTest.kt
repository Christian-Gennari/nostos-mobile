package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.brain.BrainTopicDetailView
import page.nostos.app.ui.screens.documents.DocumentActions
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.screens.notes.BrainCoTopic
import page.nostos.app.ui.screens.notes.BrainTopicDetail
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicWritingUsage

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class TopicUsedInScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private val topic =
        Topic(
            id = "topic-1",
            name = "Attention",
            normalizedName = "ATTENTION",
            description = "What we choose to keep in front of us.",
            kindId = null,
            kindSource = null,
        )

    private val state =
        NotesUiState(
            loaded = true,
            selectedTopicId = topic.id,
            topicDetail =
                BrainTopicDetail(
                    topic = topic,
                    kind = null,
                    noteCount = 0,
                    bookCount = 0,
                    notes = emptyList(),
                    oftenWith = listOf(BrainCoTopic(NoteTopic("topic-2", "Memory"), 2)),
                    usedIn =
                        listOf(
                            TopicWritingUsage("doc-1", "The quiet essay", 1_790_100_000_000L),
                            TopicWritingUsage("doc-2", "Notes on attention", 1_790_000_000_000L),
                            TopicWritingUsage("doc-3", "Reading notes", 1_789_900_000_000L),
                            TopicWritingUsage("doc-4", "A longer essay title", 1_789_800_000_000L),
                            TopicWritingUsage("doc-5", "Morning pages", 1_789_700_000_000L),
                        ),
                ),
        )

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun topicUsedInStates() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                CompositionLocalProvider(LocalDocumentActions provides DocumentActions()) {
                    BrainTopicDetailView(
                        state = state,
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
        capture("topic-used-in-light.png", ThemeMode.Light)
        capture("topic-used-in-dark.png", ThemeMode.Dark)
        capture("topic-used-in-200-light.png", ThemeMode.Light, scale = 2f)
    }
}
