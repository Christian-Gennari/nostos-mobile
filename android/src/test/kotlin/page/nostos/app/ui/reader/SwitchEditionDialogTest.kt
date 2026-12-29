package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.reader.pdf.PdfReaderActions
import page.nostos.app.ui.reader.pdf.PdfReaderScreen
import page.nostos.app.ui.reader.pdf.PdfReaderUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SwitchEditionDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun edition(
        id: String,
        type: BookType = BookType.Ebook,
        format: String? = "epub",
        edition: String? = null,
        progress: Double = 0.0,
        hasFile: Boolean = true,
    ): BookSummary =
        BookSummary(
            id = id,
            workId = "work-1",
            type = type,
            title = "Middlemarch",
            author = "George Eliot",
            series = null,
            coverVersion = null,
            hasFile = hasFile,
            readingStatus = ReadingStatus.Unread,
            progressPercent = progress,
            location = null,
            lastReadAtMillis = null,
            favourite = false,
            rating = 0,
            format = format,
            edition = edition,
        )

    private val audioEdition =
        edition(
            id = "audio-1",
            type = BookType.Audiobook,
            format = "audiobook",
            edition = "Audible",
            progress = 31.0,
        )
    private val pdfEdition = edition(id = "pdf-1", format = "pdf", progress = 0.0)
    private val epubEdition = edition(id = "epub-1", format = "epub", progress = 42.0)

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 2_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun dialogListsOtherEditionsWithTheWebsWordsAndClosesWhenOneOpens() {
        var visible by mutableStateOf(true)
        var dismissed = 0
        var chosen: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (visible) {
                    SwitchEditionDialog(
                        bookTitle = "Middlemarch",
                        editions = listOf(audioEdition, pdfEdition),
                        sourceBookId = "current",
                        onChoose = { targetId ->
                            chosen = targetId
                            SwitchEditionOutcome.Opened
                        },
                        onOpenWhereLeft = {},
                        onDismiss = {
                            dismissed++
                            visible = false
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Middlemarch").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_type_audiobook)).assertIsDisplayed()
        composeRule.onNodeWithText("Audible").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_opens_where_left, 31)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_type_pdf)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_opens_at_beginning)).assertIsDisplayed()

        composeRule.onNodeWithTag("switch-edition-pdf").performClick()
        composeRule.waitForIdle()
        assertEquals("pdf-1", chosen)
        assertEquals(1, dismissed)
        composeRule.onAllNodesWithTag("switch-edition-dialog").fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }
    }

    @Test
    fun busyRowSaysFindingYourPlaceThenADeclineOpensWhereLeft() {
        var visible by mutableStateOf(true)
        var openedWhereLeft: String? = null
        val gate = CompletableDeferred<SwitchEditionOutcome>()
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (visible) {
                    SwitchEditionDialog(
                        bookTitle = "Middlemarch",
                        editions = listOf(audioEdition, pdfEdition),
                        sourceBookId = "current",
                        onChoose = { gate.await() },
                        onOpenWhereLeft = { targetId ->
                            openedWhereLeft = targetId
                            visible = false
                        },
                        onDismiss = { visible = false },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("switch-edition-audiobook").performClick()
        waitForText(strings.getString(R.string.switch_edition_finding_place))
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_finding_place)).assertIsDisplayed()

        gate.complete(SwitchEditionOutcome.PlaceNotFound)
        waitForText(strings.getString(R.string.switch_edition_declined_exact))
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_declined_exact)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left)).performClick()
        composeRule.waitForIdle()
        assertEquals("audio-1", openedWhereLeft)
    }

    @Test
    fun rateLimitedAndOpenFailedErrorsShowTheirOwnWordsAndOpenWhereLeft() {
        var visible by mutableStateOf(true)
        var openedWhereLeft: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (visible) {
                    SwitchEditionDialog(
                        bookTitle = "Middlemarch",
                        editions = listOf(pdfEdition),
                        sourceBookId = "current",
                        onChoose = { SwitchEditionOutcome.RateLimited },
                        onOpenWhereLeft = { targetId ->
                            openedWhereLeft = targetId
                            visible = false
                        },
                        onDismiss = { visible = false },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("switch-edition-pdf").performClick()
        waitForText(strings.getString(R.string.switch_edition_error_rate))
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_error_rate)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left)).performClick()
        composeRule.waitForIdle()
        assertEquals("pdf-1", openedWhereLeft)
    }

    @Test
    fun unavailableSameSentenceLandingShowsTheWebsNote() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                SwitchEditionDialog(
                    bookTitle = "Middlemarch",
                    editions = listOf(pdfEdition),
                    sourceBookId = "current",
                    onChoose = { SwitchEditionOutcome.Unavailable },
                    onOpenWhereLeft = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("switch-edition-pdf").performClick()
        waitForText(strings.getString(R.string.switch_edition_unavailable))
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_unavailable)).assertIsDisplayed()
    }

    @Test
    fun sameSentenceRowsSayWhatTheyPromiseAndOfferWhereLeftBelow() {
        var openedWhereLeft: String? = null
        var visible by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (visible) {
                    SwitchEditionDialog(
                        bookTitle = "Middlemarch",
                        editions = listOf(audioEdition, pdfEdition),
                        sourceBookId = "current",
                        onChoose = { SwitchEditionOutcome.Unavailable },
                        onOpenWhereLeft = { targetId ->
                            openedWhereLeft = targetId
                            visible = false
                        },
                        onDismiss = { visible = false },
                        sameSentence = { true },
                    )
                }
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_starts_where_page_begins)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left_alt, 31)).assertIsDisplayed()
        composeRule
            .onNodeWithTag("switch-edition-audiobook-where-left")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("audio-1", openedWhereLeft)
    }

    @Test
    fun epubReaderMenuOpensContinueInAnotherNonAudioEditionAndItsOutcomes() {
        var chosen: String? = null
        var openedWhereLeft: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state =
                        EpubReaderUiState(
                            bookId = SampleData.MOBY_ID,
                            loading = false,
                            error = false,
                            bookTitle = "Moby-Dick",
                            localPath = "/books/moby.epub",
                            startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0),
                            preferences = ReaderPreferences(),
                            percent = 8.0,
                            chromeVisible = true,
                            editions = listOf(audioEdition, pdfEdition),
                            topics = SampleData.topics,
                        ),
                    actions =
                        EpubReaderActions(
                            onChooseEdition = { targetId ->
                                chosen = targetId
                                SwitchEditionOutcome.PlaceNotFound
                            },
                            onOpenEditionWhereLeft = { targetId -> openedWhereLeft = targetId },
                        ),
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_switch_section)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_title)).performClick()
        composeRule.onAllNodesWithTag("switch-edition-audiobook").assertCountEquals(0)
        composeRule.onNodeWithTag("switch-edition-pdf").performClick()
        waitForText(strings.getString(R.string.switch_edition_declined_exact))
        assertEquals("pdf-1", chosen)
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left)).performClick()
        composeRule.waitForIdle()
        assertEquals("pdf-1", openedWhereLeft)
        composeRule.onAllNodesWithTag("switch-edition-dialog").fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }
    }

    @Test
    fun pdfReaderMenuOffersContinueInAnotherNonAudioEdition() {
        var chosen: String? = null
        var openedWhereLeft: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                PdfReaderScreen(
                    state =
                        PdfReaderUiState(
                            bookId = "current",
                            title = "Report 911",
                            pdfPath = "/tmp/report.pdf",
                            contentReady = true,
                            webReady = true,
                            numPages = 10,
                            initialPage = 3,
                            currentPage = 3,
                            editions = listOf(audioEdition, epubEdition),
                        ),
                    webViewSupported = true,
                    actions =
                        PdfReaderActions(
                            chooseEdition = { targetId ->
                                chosen = targetId
                                SwitchEditionOutcome.PlaceNotFound
                            },
                            openEditionWhereLeft = { targetId -> openedWhereLeft = targetId },
                        ),
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_title)).performClick()
        composeRule.onAllNodesWithTag("switch-edition-audiobook").assertCountEquals(0)
        composeRule.onNodeWithTag("switch-edition-epub").performClick()
        waitForText(strings.getString(R.string.switch_edition_declined_exact))
        assertEquals("epub-1", chosen)
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left)).performClick()
        composeRule.waitForIdle()
        assertEquals("epub-1", openedWhereLeft)
    }
}
