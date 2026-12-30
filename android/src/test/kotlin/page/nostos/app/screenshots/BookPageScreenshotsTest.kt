package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookEditDraft
import page.nostos.app.ui.screens.book.BookEditTab
import page.nostos.app.ui.screens.book.BookEditUi
import page.nostos.app.ui.screens.book.BookEditionsUi
import page.nostos.app.ui.screens.book.BookPageUiActions
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.book.allBookFeatures
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BookPageScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)

    private fun state(
        detail: BookDetail = SampleData.middlemarchDetail,
        primaryAction: BookPrimaryAction = BookPrimaryAction.Download,
    ): BookUiState =
        BookUiState(
            loaded = true,
            detail = detail,
            annotations = SampleData.annotations.filter { it.bookId == detail.book.id },
            topicNames = SampleData.topics.associate { it.id to it.name },
            topicIdsByName = topicIdsByName(SampleData.topics),
            description = simpleHtmlToText(detail.book.description),
            primaryAction = primaryAction,
            features = allBookFeatures(),
            collections = SampleData.collections,
            libraryBooks = SampleData.summaries,
        )

    private fun captureRoot(
        name: String,
        mode: ThemeMode,
    ) {
        composeRule.runOnIdle { theme = mode }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    private fun setScreen(
        initial: BookUiState,
        actions: BookPageUiActions = BookPageUiActions(),
    ) {
        var screenState by mutableStateOf(initial)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                BookScreen(
                    state = screenState,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
    }

    @Test
    fun statusMenuScreenshots() {
        val state = state()
        setScreen(state)
        composeRule.onNodeWithTag("book-status-control").performClick()
        composeRule.waitForIdle()
        for ((name, mode) in listOf("book-status-menu-light.png" to ThemeMode.Light, "book-status-menu-dark.png" to ThemeMode.Dark)) {
            composeRule.runOnIdle { theme = mode }
            composeRule.waitForIdle()
            composeRule
                .onNode(
                    hasText("Finished") and
                        androidx.compose.ui.test
                            .hasClickAction(),
                ).captureRoboImage("screenshots/$name")
        }
    }

    @Test
    fun notesOfEveryEditionScreenshots() {
        val own = state().annotations
        val audio =
            own.first().copy(
                id = "audio-note",
                bookId = SampleData.MIDDLEMARCH_AUDIO_ID,
                selectedText = null,
                content = "The narrator slows down here. Listen again before the essay.",
                passageTitle = "Chapter 42",
                topicIds = emptyList(),
            )
        val all = state().copy(annotations = own + audio)
        var screenState by mutableStateOf(all)
        var fontScale by mutableStateOf(1f)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                BookScreen(
                    state = screenState,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions =
                        BookPageUiActions(
                            onShowNotesFrom = { screenState = screenState.copy(chosenNoteEditionId = it) },
                        ),
                )
            }
        }

        fun scrollToNotes() {
            composeRule.onNodeWithText("The narrator slows down here", substring = true).performScrollTo()
            composeRule.waitForIdle()
        }
        scrollToNotes()
        captureRoot("book-notes-editions-light.png", ThemeMode.Light)
        captureRoot("book-notes-editions-dark.png", ThemeMode.Dark)

        composeRule.onNodeWithTag("book-notes-edition-filter").performClick()
        for ((name, mode) in listOf("light" to ThemeMode.Light, "dark" to ThemeMode.Dark)) {
            composeRule.runOnIdle { theme = mode }
            composeRule.waitForIdle()
            composeRule.onNode(isPopup()).captureRoboImage("screenshots/book-notes-editions-menu-$name.png")
        }
        composeRule.onNodeWithTag("book-notes-edition-${SampleData.MIDDLEMARCH_AUDIO_ID}").performClick()
        scrollToNotes()
        captureRoot("book-notes-edition-filtered-light.png", ThemeMode.Light)
        captureRoot("book-notes-edition-filtered-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            fontScale = 2f
            screenState = all
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("book-notes-edition-filter").performScrollTo()
        captureRoot("book-notes-editions-200-light.png", ThemeMode.Light)
    }

    @Test
    fun finishedBookWithDateScreenshots() {
        setScreen(state(detail = SampleData.meditationsDetail, primaryAction = BookPrimaryAction.Listen))
        captureRoot("book-finished-date-light.png", ThemeMode.Light)
        captureRoot("book-finished-date-dark.png", ThemeMode.Dark)
    }

    @Test
    fun paperBookScreenshots() {
        val physical =
            SampleData.detailFor(SampleData.DALLOWAY_ID)!!.let { detail ->
                detail.copy(
                    book =
                        detail.book.copy(
                            type = BookType.Physical,
                            pageCount = 300,
                            location = "{\"page\":42}",
                            readingStatus = ReadingStatus.Reading,
                            progressPercent = 14.0,
                        ),
                )
            }
        setScreen(state(detail = physical, primaryAction = BookPrimaryAction.None))
        captureRoot("book-paper-page-light.png", ThemeMode.Light)
        captureRoot("book-paper-page-dark.png", ThemeMode.Dark)
    }

    @Test
    fun ratingAndReviewScreenshots() {
        val withReview =
            SampleData.middlemarchDetail.let { detail ->
                detail.copy(
                    book =
                        detail.book.copy(
                            personalReview =
                                "A patient, generous novel about ordinary lives and the quiet " +
                                    "consequences of our choices. Middlemarch rewards slow reading.",
                            editionRating = 4,
                        ),
                )
            }
        val screenState = state(detail = withReview, primaryAction = BookPrimaryAction.None)
        setScreen(screenState)
        composeRule.onNodeWithText("A patient, generous novel", substring = true).performScrollTo()
        composeRule.waitForIdle()
        captureRoot("book-rating-review-light.png", ThemeMode.Light)
        captureRoot("book-rating-review-dark.png", ThemeMode.Dark)
    }

    @Test
    fun editSheetScreenshots() {
        val detail = SampleData.middlemarchDetail
        val baseline = BookEditDraft.fromBook(detail.book, detail.collections.map { it.id })
        val screenState =
            state(detail = detail, primaryAction = BookPrimaryAction.None).copy(
                edit =
                    BookEditUi(
                        draft =
                            baseline.copy(
                                title = "Middlemarch",
                                series = "The World's Classics",
                                publisher = "William Blackwood",
                            ),
                        baseline = baseline,
                        editionCount = 2,
                        activeTab = BookEditTab.Edition,
                    ),
            )
        setScreen(screenState)
        captureRoot("book-edit-sheet-light.png", ThemeMode.Light)
        captureRoot("book-edit-sheet-dark.png", ThemeMode.Dark)
    }

    @Test
    fun editionsSheetScreenshots() {
        val candidate = SampleData.summaries.first { it.id == SampleData.DALLOWAY_ID }
        val screenState =
            state(primaryAction = BookPrimaryAction.None).copy(
                editions =
                    BookEditionsUi(
                        suggestions = listOf(candidate),
                        query = "",
                    ),
            )
        setScreen(screenState)
        composeRule.waitForIdle()
        for ((name, mode) in listOf("book-editions-sheet-light.png" to ThemeMode.Light, "book-editions-sheet-dark.png" to ThemeMode.Dark)) {
            composeRule.runOnIdle { theme = mode }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("book-editions-sheet").captureRoboImage("screenshots/$name")
        }
    }

    @Test
    fun deleteDialogScreenshots() {
        setScreen(state(primaryAction = BookPrimaryAction.None).copy(deleteConfirm = true))
        composeRule.waitForIdle()
        for ((name, mode) in listOf("book-delete-dialog-light.png" to ThemeMode.Light, "book-delete-dialog-dark.png" to ThemeMode.Dark)) {
            composeRule.runOnIdle { theme = mode }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Delete “Middlemarch”?").captureRoboImage("screenshots/$name")
        }
    }

    @Test
    fun failureNoticeScreenshots() {
        val failure =
            LibraryWriteFailure(
                kind = LibraryWriteKind.BookEdit,
                entityId = SampleData.MIDDLEMARCH_ID,
                status = 400,
                message = "The title is not valid.",
                failedAtMillis = 1L,
            )
        setScreen(
            state(primaryAction = BookPrimaryAction.None).copy(
                failures = listOf(failure),
            ),
        )
        captureRoot("book-failure-notice-light.png", ThemeMode.Light)
        captureRoot("book-failure-notice-dark.png", ThemeMode.Dark)
    }

    /** What an audiobook looks like on the page of the book it was added to, and on its own page. */
    @Test
    fun addEditionScreenshots() {
        val base = state(primaryAction = BookPrimaryAction.Read)
        val open = base.copy(addEditionOpen = true)
        val upload =
            PendingBook(
                localId = "local",
                title = "Middlemarch",
                fileName = "middlemarch.m4b",
                totalBytes = 100,
                bytesSent = 42,
                state = PendingBookState.Uploading,
            )
        val alone = base.copy(detail = base.detail!!.copy(editions = emptyList()))
        val audioDetail =
            SampleData.detailFor(SampleData.MIDDLEMARCH_AUDIO_ID)!!.let { detail ->
                detail.copy(book = detail.book.copy(hasFile = false, tracks = emptyList()))
            }
        val ownPage = state(detail = audioDetail, primaryAction = BookPrimaryAction.None)
        var screenState by mutableStateOf(alone)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                BookScreen(
                    state = screenState,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                )
            }
        }
        for ((name, mode) in listOf("light" to ThemeMode.Light, "dark" to ThemeMode.Dark)) {
            composeRule.runOnIdle { screenState = alone }
            composeRule.onNodeWithTag("book-add-edition").performScrollTo()
            captureRoot("book-add-edition-single-$name.png", mode)
            composeRule.runOnIdle {
                screenState = base.copy(editionUploads = mapOf(SampleData.MIDDLEMARCH_AUDIO_ID to upload))
            }
            composeRule.onNodeWithTag("book-add-edition").performScrollTo()
            captureRoot("book-add-edition-uploading-$name.png", mode)
            composeRule.runOnIdle { screenState = open }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("add-edition-sheet").captureRoboImage("screenshots/book-add-edition-sheet-$name.png")
            composeRule.runOnIdle { screenState = ownPage.copy(fileUpload = upload) }
            captureRoot("book-first-upload-$name.png", mode)
        }
    }

    @Test
    fun finishingUploadLightScreenshot() = captureFinishingUpload("light", ThemeMode.Light)

    @Test
    fun finishingUploadDarkScreenshot() = captureFinishingUpload("dark", ThemeMode.Dark)

    private fun captureFinishingUpload(
        name: String,
        mode: ThemeMode,
    ) {
        val detail = SampleData.detailFor(SampleData.MIDDLEMARCH_AUDIO_ID)!!
        val upload =
            PendingBook(
                localId = "local",
                title = "Middlemarch",
                fileName = "middlemarch.m4b",
                totalBytes = 100,
                bytesSent = 100,
                state = PendingBookState.Uploading,
            )
        theme = mode
        // The bar without a percentage never comes to rest, so the clock is moved by hand.
        composeRule.mainClock.autoAdvance = false
        setScreen(
            state(
                detail = detail.copy(book = detail.book.copy(hasFile = false, tracks = emptyList())),
                primaryAction = BookPrimaryAction.None,
            ).copy(fileUpload = upload),
        )
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithText("Finishing on the server…").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("screenshots/book-first-upload-finishing-$name.png")
    }
}
