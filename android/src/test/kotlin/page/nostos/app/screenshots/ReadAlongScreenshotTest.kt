package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.readalong.ReadAlongFollowState
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.ListenWhileReadingSheet
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.lookup.ActiveLookup
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupState
import page.nostos.shared.protocol.BookSyncStatus
import page.nostos.shared.protocol.BookSyncStatusDto
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ReadAlongScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("screenshots/read-along-$name.png")
    }

    private fun captureLightAndDark(
        name: String,
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        theme = ThemeMode.Light
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                content()
            }
        }
        composeRule.waitForIdle()
        capture(name)
        if (fontScale == 1f) {
            composeRule.runOnIdle { theme = ThemeMode.Dark }
            composeRule.waitForIdle()
            capture("$name-dark")
        }
    }

    private fun epubState(
        editions: List<BookSummary> = emptyList(),
        lookup: LookupState = LookupState(),
    ): EpubReaderUiState =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            bookAuthor = "Herman Melville",
            localPath = "/books/moby.epub",
            startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0),
            preferences = ReaderPreferences(),
            currentHref = "ch1.xhtml",
            percent = 8.0,
            chromeVisible = true,
            audioEditionId = editions.firstOrNull { it.type == BookType.Audiobook }?.id,
            editions = editions,
            lookup = lookup,
            topics = SampleData.topics,
        )

    private fun detachedLookup(): LookupState =
        LookupState(
            active =
                ActiveLookup(
                    status = LookupEntryStatus.Started,
                    media = LookupMedia.Epub,
                    savedPlace = LookupPlace("epubcfi(/6/2!/4/2,/1:0)", 8.0),
                ),
        )

    private fun active(
        playing: Boolean = true,
        detached: Boolean = false,
        syncStatus: BookSyncStatusDto? = null,
        syncPreparing: Boolean = false,
    ): ReadAlongUiState =
        ReadAlongUiState(
            available = true,
            active = true,
            audioBookId = "audio-1",
            playing = playing,
            loading = false,
            currentTime = 120.0,
            duration = 600.0,
            rate = 1.0,
            currentChapter = "Chapter 1",
            followState = if (detached) ReadAlongFollowState.Detached else ReadAlongFollowState.Following,
            syncStatus = syncStatus,
            hasSyncCues = syncStatus?.cueCount?.let { it > 0 } == true,
            syncPreparing = syncPreparing,
            detached = detached,
        )

    private fun readyStatus(): BookSyncStatusDto =
        BookSyncStatusDto(
            status = BookSyncStatus.READY,
            sttAvailable = true,
            completedChunks = 4,
            totalChunks = 4,
            cueCount = 8,
            coverageRatio = 0.96,
            etag = "etag-ready",
        )

    private fun preparingStatus(): BookSyncStatusDto =
        BookSyncStatusDto(
            status = BookSyncStatus.PARTIAL,
            sttAvailable = true,
            completedChunks = 2,
            totalChunks = 4,
            cueCount = 3,
            coverageRatio = 0.5,
            etag = "etag-partial",
        )

    private fun audiobook(
        id: String,
        narrator: String,
        edition: String = "Unabridged",
    ): BookSummary =
        BookSummary(
            id = id,
            workId = "work-1",
            type = BookType.Audiobook,
            title = "Moby-Dick",
            author = "Herman Melville",
            series = null,
            coverVersion = null,
            hasFile = true,
            readingStatus = ReadingStatus.Unread,
            progressPercent = 0.0,
            location = null,
            lastReadAtMillis = null,
            favourite = false,
            rating = 0,
            edition = edition,
            duration = "21:12:00",
            narrator = narrator,
        )

    @Test
    fun readAlongBarFollowing() {
        captureLightAndDark("bar-following") {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(syncStatus = readyStatus()),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun readAlongBarDetached() {
        val paired = listOf(audiobook("audio-1", narrator = "Scott Brick"))
        captureLightAndDark("bar-detached") {
            EpubReaderOverlay(
                state = epubState(editions = paired, lookup = detachedLookup()),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(detached = true, syncStatus = readyStatus()),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun readAlongBarPreparing() {
        captureLightAndDark("bar-preparing") {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(syncStatus = preparingStatus(), syncPreparing = true),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun listenWhileReadingSheetWithPairedAudiobooks() {
        captureLightAndDark("sheet") {
            ListenWhileReadingSheet(
                bookTitle = "Moby-Dick",
                readAloudOffered = true,
                onReadAloud = {},
                onDismiss = {},
                audiobooks =
                    listOf(
                        audiobook("audio-1", narrator = "Scott Brick"),
                        audiobook("audio-2", narrator = "Narrator B", edition = "Abridged"),
                    ),
                readAlongEnabled = true,
                onOpenFullPlayer = {},
            )
        }
    }

    @Test
    fun listenSheetWhileTheFullPlayerFindsThePlace() {
        captureLightAndDark("sheet-finding") {
            ListenWhileReadingSheet(
                bookTitle = "Moby-Dick",
                readAloudOffered = true,
                onReadAloud = {},
                onDismiss = {},
                audiobooks = listOf(audiobook("audio-1", narrator = "Scott Brick")),
                readAlongEnabled = true,
                onOpenFullPlayer = {},
                fullPlayerStatus = "Finding your place…",
            )
        }
    }

    @Test
    fun readAlongBarFollowingAt200PercentText() {
        captureLightAndDark("bar-following-200", fontScale = 2f) {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(syncStatus = readyStatus()),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun readAlongBarDetachedAt200PercentText() {
        val paired = listOf(audiobook("audio-1", narrator = "Scott Brick"))
        captureLightAndDark("bar-detached-200", fontScale = 2f) {
            EpubReaderOverlay(
                state = epubState(editions = paired, lookup = detachedLookup()),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(detached = true, syncStatus = readyStatus()),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun readAlongBarPreparingAt200PercentText() {
        captureLightAndDark("bar-preparing-200", fontScale = 2f) {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAlongState = active(syncStatus = preparingStatus(), syncPreparing = true),
                readAlongEnabled = true,
            )
        }
    }

    @Test
    fun listenWhileReadingSheetAt200PercentText() {
        captureLightAndDark("sheet-200", fontScale = 2f) {
            ListenWhileReadingSheet(
                bookTitle = "Moby-Dick",
                readAloudOffered = true,
                onReadAloud = {},
                onDismiss = {},
                audiobooks = listOf(audiobook("audio-1", narrator = "Scott Brick")),
                readAlongEnabled = true,
                onOpenFullPlayer = {},
            )
        }
    }
}
