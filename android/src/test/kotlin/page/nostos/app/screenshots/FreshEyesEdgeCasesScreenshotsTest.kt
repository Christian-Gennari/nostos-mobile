package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.data.LibraryView
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
import page.nostos.app.player.PlayerUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.downloads.DownloadCollectionSummary
import page.nostos.app.ui.screens.downloads.DownloadsScreen
import page.nostos.app.ui.screens.downloads.DownloadsUiState
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus

/** Fresh-eyes edge cases: Swedish locale, long titles, True Black and narrow layouts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi", application = Application::class)
class FreshEyesEdgeCasesScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val longSwedishTitle = "Anteckningar från ett källarhål och andra berättelser"
    private val longSwedishAuthor = "Fjodor Michajlovitj Dostojevskij"

    private enum class SwedishScreen {
        Home,
        Library,
        Player,
        Downloads,
    }

    private var screen by mutableStateOf(SwedishScreen.Home)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var libraryState by mutableStateOf(swedishLibraryState())

    private fun longTitleBook() =
        SampleData.summaries
            .first { it.id == SampleData.MIDDLEMARCH_ID }
            .copy(title = longSwedishTitle, author = longSwedishAuthor)

    private fun swedishHomeState(): HomeUiState {
        val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        return HomeUiState(
            loaded = true,
            greetingDay = "Tisdag",
            greetingPart = DayPart.Evening,
            current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
            openBooks =
                listOf(
                    SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID },
                    SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID },
                ),
            hasAnyBooks = true,
            highlight =
                HomeHighlight(
                    annotationId = silence.id,
                    bookId = silence.bookId,
                    bookTitle = "Middlemarch",
                    author = "George Eliot",
                    quote = silence.selectedText.orEmpty(),
                    pen = silence.highlightColour,
                    passage = silence.passageTitle,
                    monthName = "oktober",
                ),
        )
    }

    private fun swedishLibraryState(): LibraryUiState {
        val books =
            listOf(longTitleBook()) +
                SampleData.summaries.filter {
                    it.id != SampleData.MIDDLEMARCH_ID && it.id != SampleData.MIDDLEMARCH_AUDIO_ID
                }
        val collections =
            flattenCollections(SampleData.collections).map { node ->
                val name =
                    when (node.name) {
                        "Classics" -> "Klassiker"
                        "Victorian" -> "Viktorianska"
                        "Philosophy" -> "Filosofi"
                        else -> node.name
                    }
                node.copy(name = name)
            }
        return LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            collections = collections,
            view = LibraryView.Grid,
            sort = LibrarySort.Recent,
            filter = LibraryFilter(),
        )
    }

    private val clip =
        Annotation(
            id = "019b6f3e-7777-7000-8000-000000000097",
            bookId = SampleData.MEDITATIONS_ID,
            kind = AnnotationKind.Passage,
            selectedText = null,
            content = "Remember this on the morning train.",
            highlightColour = null,
            cfiRange = null,
            sourceAnchorKind = "audio_clip",
            sourceAnchorValue = "390",
            contextBefore = null,
            contextAfter = null,
            passageTitle = "Clip at 6:30–7:00",
            passageEnd = "420",
            clipStartSeconds = 390.0,
            clipEndSeconds = 420.0,
            topicIds = listOf(SampleData.TOPIC_MEMORY),
            placedState = PlacedState.Placed,
            createdAtMillis = SampleData.NOVEMBER_3,
            updatedAtMillis = SampleData.NOVEMBER_3,
            deletedAtMillis = null,
        )

    private val playerState =
        AudioPlayerUiState(
            player =
                PlayerUiState(
                    loaded = true,
                    bookId = SampleData.MEDITATIONS_ID,
                    title = "Meditations",
                    author = "Marcus Aurelius",
                    coverVersion = "c-41082fb4",
                    durationSeconds = 3600.0,
                    positionSeconds = 400.0,
                    isPlaying = true,
                    playbackRate = 1.25f,
                    chapters =
                        listOf(
                            AudioChapter("Book one", 0.0, 600.0),
                            AudioChapter("Book two", 600.0, 1200.0),
                            AudioChapter("Book three", 1200.0, 1800.0),
                        ),
                    currentChapterIndex = 0,
                    skipBackwardSeconds = 30,
                    skipForwardSeconds = 30,
                ),
            annotations = listOf(clip),
            topics = SampleData.topics,
            ebookEdition = null,
        )

    private fun downloadedBook(
        id: String,
        title: String,
        state: LocalFileState,
        bytes: Long = 0,
        total: Long? = null,
        needsRefresh: Boolean = false,
    ): DownloadedBook =
        DownloadedBook(
            bookId = id,
            title = title,
            author = "Författare",
            coverVersion = null,
            type = BookType.Ebook,
            format = "epub",
            file =
                LocalFileInfo(
                    bookId = id,
                    state = state,
                    bytes = bytes,
                    totalBytes = total,
                    needsRefresh = needsRefresh,
                ),
        )

    private val downloadsState =
        DownloadsUiState(
            loaded = true,
            active =
                listOf(
                    downloadedBook("a1", "Middlemarch", LocalFileState.Running, bytes = 1_000_000, total = 2_400_000),
                    downloadedBook("a2", "Moby-Dick", LocalFileState.Paused, bytes = 500_000, total = 2_000_000),
                    downloadedBook("a3", "Walden", LocalFileState.WaitingWifi, bytes = 0, total = 1_200_000),
                ),
            downloaded =
                listOf(
                    downloadedBook(
                        "d1",
                        longSwedishTitle,
                        LocalFileState.Done,
                        bytes = 1_200_000,
                        total = 1_200_000,
                    ),
                    downloadedBook("d2", "Frankenstein", LocalFileState.Done, bytes = 980_000, total = 980_000, needsRefresh = true),
                ),
            collections = listOf(DownloadCollectionSummary("c1", "Klassiker", 2)),
            totalBytesUsed = 2_180_000,
            downloadedCount = 2,
            freeBytes = 8_400_000,
            wifiOnly = true,
        )

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    @Config(sdk = [35], qualifiers = "sv-rSE-w360dp-h800dp-mdpi", application = Application::class)
    fun swedishLocaleScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                when (screen) {
                    SwedishScreen.Home -> {
                        HomeScreen(
                            state = swedishHomeState(),
                            onOpenSettings = {},
                            onConnectAgain = {},
                            onRefresh = {},
                            onOpenLibrary = {},
                            onOpenBook = { _, _ -> },
                            onOpenCapture = {},
                            onOpenToRead = {},
                        )
                    }

                    SwedishScreen.Library -> {
                        LibraryScreen(
                            state = libraryState,
                            onQueryChange = {},
                            onToggleView = {},
                            onToggleOptions = {},
                            onSortSelect = {},
                            onTypeToggle = {},
                            onStatusToggle = {},
                            onDownloadedToggle = {},
                            onCollectionToggle = {},
                            onClearFilters = {},
                            onClearSearchAndFilters = {},
                            onSync = {},
                            onRetry = {},
                            onOpenBook = {},
                            onOpenDownloads = {},
                            onOpenToRead = {},
                        )
                    }

                    SwedishScreen.Player -> {
                        AudioPlayerScreen(
                            state = playerState,
                            onBack = {},
                            onRetry = {},
                            onTogglePlay = {},
                            onSeek = {},
                            onSkipBackward = {},
                            onSkipForward = {},
                            onPreviousChapter = {},
                            onNextChapter = {},
                            onChapterSelect = {},
                            onSpeedSelect = {},
                            onSkipBackwardSecondsSelect = {},
                            onSkipForwardSecondsSelect = {},
                            onSleepTimerSelect = {},
                            onSleepAtChapterEnd = {},
                            onSaveClip = {},
                            onPlayClip = {},
                            onEditClip = { _, _, _, _, _ -> },
                            onContinueReading = {},
                        )
                    }

                    SwedishScreen.Downloads -> {
                        DownloadsScreen(
                            state = downloadsState,
                            onBack = {},
                        )
                    }
                }
            }
        }
        composeRule.runOnIdle {
            screen = SwedishScreen.Home
            theme = ThemeMode.Light
        }
        capture("home-sv-light.png")

        composeRule.runOnIdle {
            screen = SwedishScreen.Library
            libraryState = swedishLibraryState().copy(optionsOpen = false)
        }
        capture("library-sv-light.png")

        composeRule.runOnIdle {
            libraryState =
                swedishLibraryState().copy(
                    optionsOpen = true,
                    sort = LibrarySort.Added,
                    filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-filter-sheet").captureRoboImage("screenshots/library-sheet-sv-light.png")
        composeRule.runOnIdle {
            libraryState = swedishLibraryState().copy(optionsOpen = false)
            screen = SwedishScreen.Player
        }
        capture("player-sv-light.png")

        composeRule.runOnIdle { screen = SwedishScreen.Downloads }
        capture("downloads-sv-light.png")
    }

    @Test
    fun trueBlackHomeScreenshot() {
        val base = swedishHomeState()
        val englishState =
            base.copy(
                greetingDay = "Tuesday",
                highlight = base.highlight?.copy(monthName = "October"),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.TrueBlack) {
                HomeScreen(
                    state = englishState,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                    onOpenCapture = {},
                    onOpenToRead = {},
                )
            }
        }
        capture("home-true-black.png")
    }

    @Test
    fun longTitleBookScreenshot() {
        val base = SampleData.middlemarchDetail
        val state =
            BookUiState(
                loaded = true,
                detail =
                    base.copy(
                        book =
                            base.book.copy(
                                title = longSwedishTitle,
                                author = longSwedishAuthor,
                                series = "Världens klassiker",
                                volume = "3",
                            ),
                        editions = emptyList(),
                    ),
                annotations = emptyList(),
                topicNames = SampleData.topics.associate { it.id to it.name },
                topicIdsByName = topicIdsByName(SampleData.topics),
                description = simpleHtmlToText(base.book.description),
                primaryAction = BookPrimaryAction.Download,
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                )
            }
        }
        capture("book-long-title-light.png")
    }
}
