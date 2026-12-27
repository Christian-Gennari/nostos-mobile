package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.discover.DiscoverPickTier
import page.nostos.app.ui.discover.DiscoverPickUi
import page.nostos.app.ui.discover.DiscoverScreen
import page.nostos.app.ui.discover.DiscoverShelfUi
import page.nostos.app.ui.discover.DiscoverUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.DiscoverCollectionOption
import page.nostos.shared.repository.DiscoverMood
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverPreferences
import page.nostos.shared.repository.DiscoverShelfPick

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DiscoverScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Preview {
        Main,
        Tune,
        Offline,
        Empty,
    }

    private var preview by mutableStateOf(Preview.Main)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private val spotlightPick =
        DiscoverPick(
            key = "editorial:room",
            title = "A Room of One's Own",
            author = "Virginia Woolf",
            isbn = "9780141018980",
            publishedDate = "1929",
            lengthLabel = "~4 h · 172 pages",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = "A sharp, generous essay on what a woman needs to write: money, space, and a room of her own.",
            signal = "Beside The Rings of Saturn on your shelf",
            recommendedBy = "Nostos editors",
            isInstantDownload = true,
            coverUrl = null,
            readingListTier = null,
        )

    private val tablePickOne =
        DiscoverPick(
            key = "editorial:saturn",
            title = "The Rings of Saturn",
            author = "W. G. Sebald",
            lengthLabel = "~9 h",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = "A walking tour through decay, memory and the quiet edges of England.",
            signal = "While you read Middlemarch",
            recommendedBy = "Nostos editors",
            isInstantDownload = false,
        )

    private val tablePickTwo =
        DiscoverPick(
            key = "editorial:meditations",
            title = "Meditations",
            author = "Marcus Aurelius",
            lengthLabel = "~5 h",
            formatLabel = "Audiobook",
            mediaKind = "audiobook",
            sourceLabel = "Editorial shelf",
            why = "Essays on attention, craft and the patience of the natural world.",
            signal = "Because you kept a note about attention",
            recommendedBy = "Nostos editors",
            isInstantDownload = true,
            coverUrl = "/mobile/v1/books/${SampleData.MEDITATIONS_ID}/cover",
            readingListTier = "someday",
        )

    private val tablePickThree =
        DiscoverPick(
            key = "editorial:dalloway",
            title = "Mrs Dalloway",
            author = "Virginia Woolf",
            lengthLabel = "~5 h · 194 pages",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = "One London day and the whole weather of a life.",
            signal = "Because you finished Nausea",
            recommendedBy = "Nostos editors",
            isInstantDownload = false,
            coverUrl = null,
        )

    private val mainState =
        DiscoverUiState(
            selectedMood = DiscoverMood.All,
            loaded = true,
            preferences =
                DiscoverPreferences(
                    useLibrary = true,
                    useNotes = true,
                    includeShelves = true,
                    instantOnly = false,
                    includeAudio = true,
                    excludedCollectionIds = emptyList(),
                    dismissedCount = 1,
                ),
            libraryBookCount = 24,
            usingLibrarySignals = true,
            spotlight =
                DiscoverPickUi(
                    pick = spotlightPick,
                    tier = DiscoverPickTier.None,
                ),
            table =
                listOf(
                    DiscoverPickUi(
                        pick = tablePickOne,
                        tier = DiscoverPickTier.NextUp,
                        localEntryId = "entry-next",
                    ),
                    DiscoverPickUi(
                        pick = tablePickTwo,
                        tier = DiscoverPickTier.Someday,
                        localEntryId = "entry-someday",
                    ),
                    DiscoverPickUi(
                        pick = tablePickThree,
                        tier = DiscoverPickTier.None,
                    ),
                ),
            waitingOnShelves =
                listOf(
                    DiscoverShelfUi(
                        pick =
                            DiscoverShelfPick(
                                kind = "library",
                                title = "Middlemarch",
                                author = "George Eliot",
                                why = "Unread on your shelf",
                                originLabel = "Unread",
                                bookId = SampleData.MIDDLEMARCH_ID,
                                coverUrl = "/mobile/v1/books/${SampleData.MIDDLEMARCH_ID}/cover",
                                coverVersion = "c-e9588f92",
                                format = "ebook",
                            ),
                        bookId = SampleData.MIDDLEMARCH_ID,
                    ),
                    DiscoverShelfUi(
                        pick =
                            DiscoverShelfPick(
                                kind = "reading-list",
                                title = "Invisible Cities",
                                author = "Italo Calvino",
                                why = "On your Someday list",
                                originLabel = "To read",
                                readingListEntryId = "list-entry-1",
                                format = "ebook",
                            ),
                        entryId = "list-entry-1",
                    ),
                ),
            collections =
                listOf(
                    DiscoverCollectionOption(id = "classics", name = "Classics", bookCount = 8),
                    DiscoverCollectionOption(id = "victorian", name = "Victorian", bookCount = 5),
                    DiscoverCollectionOption(id = "work", name = "Work", bookCount = 12),
                ),
            fetchedAtMillis = SampleData.NOW_MILLIS,
        )

    private val offlineState =
        DiscoverUiState(
            loaded = false,
            stale = true,
            preferences = DiscoverPreferences.Default,
        )

    private val emptyState =
        mainState.copy(
            spotlight = null,
            table = emptyList(),
            waitingOnShelves = emptyList(),
            preferences = mainState.preferences.copy(dismissedCount = 6),
        )

    private fun currentState(): DiscoverUiState =
        when (preview) {
            Preview.Main -> mainState
            Preview.Tune -> mainState.copy(tuneOpen = true)
            Preview.Offline -> offlineState
            Preview.Empty -> emptyState
        }

    private fun capture(
        name: String,
        previewValue: Preview,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            preview = previewValue
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun discoverScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                DiscoverScreen(
                    state = currentState(),
                    onBack = {},
                    onSelectMood = {},
                    onRefresh = {},
                    onOpenTune = {},
                    onCloseTune = {},
                    onSetUseLibrary = {},
                    onSetUseNotes = {},
                    onSetIncludeShelves = {},
                    onSetInstantOnly = {},
                    onSetIncludeAudio = {},
                    onToggleCollectionExcluded = {},
                    onResetPreferences = {},
                    onSavePick = { _, _ -> },
                    onDismissPick = {},
                    onOpenBook = {},
                    onOpenToRead = {},
                )
            }
        }

        capture("discover-light.png", Preview.Main, ThemeMode.Light)
        capture("discover-dark.png", Preview.Main, ThemeMode.Dark)
        capture("discover-200-light.png", Preview.Main, ThemeMode.Light, scale = 2f)

        capture("discover-tune-light.png", Preview.Tune, ThemeMode.Light)
        capture("discover-tune-dark.png", Preview.Tune, ThemeMode.Dark)

        capture("discover-offline-light.png", Preview.Offline, ThemeMode.Light)
        capture("discover-offline-dark.png", Preview.Offline, ThemeMode.Dark)
        capture("discover-empty-light.png", Preview.Empty, ThemeMode.Light)
        capture("discover-empty-dark.png", Preview.Empty, ThemeMode.Dark)

        captureScrolled("discover-table-dark.png", ThemeMode.Dark, "Mrs Dalloway")
        captureScrolled("discover-waiting-light.png", ThemeMode.Light, "Invisible Cities")
        captureScrolled("discover-waiting-dark.png", ThemeMode.Dark, "Invisible Cities")
        captureScrolled("discover-more-200-light.png", ThemeMode.Light, "More on the table", scale = 2f)
    }

    private fun captureScrolled(
        name: String,
        themeMode: ThemeMode,
        text: String,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            preview = Preview.Main
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover-list").performScrollToNode(hasText(text))
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }
}
