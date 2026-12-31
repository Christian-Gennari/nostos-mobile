package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.capture.CaptureSavedNotice
import page.nostos.app.ui.capture.CaptureScreen
import page.nostos.app.ui.capture.CaptureUiState
import page.nostos.app.ui.screens.toread.ToReadEntry
import page.nostos.app.ui.screens.toread.ToReadLibraryPickerState
import page.nostos.app.ui.screens.toread.ToReadScreen
import page.nostos.app.ui.screens.toread.ToReadUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.OcrLine
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class CaptureToReadScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Preview {
        ToRead,
        ToReadFinished,
        ToReadEmpty,
        ToReadLibraryPicker,
        ToReadEdit,
        CaptureNote,
        CapturePhoto,
        CaptureBook,
    }

    private var preview by mutableStateOf(Preview.ToRead)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private val linkedBook =
        BookSummary(
            id = "019b6f3e-4444-7000-8000-000000000001",
            workId = "019b6f3e-5555-7000-8000-000000000001",
            type = BookType.Physical,
            title = "The Remains of the Day",
            author = "Kazuo Ishiguro",
            series = null,
            coverVersion = null,
            hasFile = false,
            readingStatus = ReadingStatus.Unread,
            progressPercent = 0.0,
            location = null,
            lastReadAtMillis = null,
            favourite = false,
            rating = 0,
        )

    private val toReadState =
        ToReadUiState(
            loaded = true,
            pendingCount = 2,
            nextUp =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "1",
                                title = "The Remains of the Day",
                                author = "Kazuo Ishiguro",
                                notes = "For the quiet ending.",
                                recommendedBy = "Marta",
                                isNextUp = true,
                                nextPosition = 0,
                                bookId = linkedBook.id,
                                pendingSync = true,
                            ),
                        book = linkedBook,
                    ),
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "2",
                                title = "The Master and Margarita",
                                author = "Mikhail Bulgakov",
                                isNextUp = true,
                                nextPosition = 1,
                            ),
                        book = null,
                    ),
                ),
            someday =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "3",
                                title = "Invisible Cities",
                                author = "Italo Calvino",
                                notes = "A book to read slowly.",
                                isbn = "9780143127741",
                            ),
                        book = null,
                    ),
                ),
            books = SampleData.summaries + linkedBook,
        )

    private val toReadFinishedState =
        toReadState.copy(
            nextUp =
                listOf(
                    toReadState.nextUp.first().copy(
                        book = linkedBook.copy(readingStatus = ReadingStatus.Finished, progressPercent = 100.0),
                        isFinished = true,
                    ),
                    toReadState.nextUp[1],
                ),
        )

    private val photoState =
        CaptureUiState(
            mode = CaptureMode.Photo,
            books = SampleData.summaries,
            topics = SampleData.topics,
            photoHasImage = true,
            ocrLines =
                listOf(
                    OcrLine("The world is a book,", listOf("The", "world", "is", "a", "book,")),
                    OcrLine("and those who do not travel", listOf("and", "those", "who", "do", "not", "travel")),
                    OcrLine("read only one page.", listOf("read", "only", "one", "page.")),
                ),
            ocrSelectedWords = setOf(0, 1, 2, 3, 4, 5, 6, 7),
            ocrQuoteText = "The world is a book,\nand those who do not travel",
            photoBookId = linkedBook.id,
            photoPage = "12",
        )

    private val bookState =
        CaptureUiState(
            mode = CaptureMode.Book,
            books = SampleData.summaries,
            pendingBooks =
                listOf(
                    PendingBook(
                        localId = "pending-1",
                        title = "A Field Guide",
                        isbn = "9780143127741",
                        state = PendingBookState.BookQueued,
                    ),
                    PendingBook(
                        localId = "pending-2",
                        title = "Shared EPUB",
                        format = "epub",
                        fileName = "shared.epub",
                        totalBytes = 1_200_000,
                        bytesSent = 624_000,
                        state = PendingBookState.Uploading,
                    ),
                ),
        )

    private fun capture(
        name: String,
        previewValue: Preview,
        themeValue: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            preview = previewValue
            theme = themeValue
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Composable
    private fun ToReadPreview(state: ToReadUiState) {
        ToReadScreen(
            state = state,
            onBack = {},
            onRetry = {},
            onAdd = {},
            onEdit = {},
            onSaveEdit = {},
            onCancelEdit = {},
            onTitleChange = {},
            onAuthorChange = {},
            onNotesChange = {},
            onRecommendedByChange = {},
            onIsbnChange = {},
            onNextUpChange = {},
            onSelectBook = {},
            onToggleNextUp = { _, _ -> },
            onMoveUp = {},
            onMoveDown = {},
            onOpenEntry = {},
            onDelete = {},
            onUndoDelete = {},
        )
    }

    @Composable
    private fun Content() {
        TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
            when (preview) {
                Preview.ToRead -> {
                    ToReadPreview(toReadState)
                }

                Preview.ToReadFinished -> {
                    ToReadPreview(toReadFinishedState)
                }

                Preview.ToReadEmpty -> {
                    ToReadPreview(
                        ToReadUiState(
                            loaded = true,
                            books = SampleData.summaries,
                        ),
                    )
                }

                Preview.ToReadLibraryPicker -> {
                    ToReadPreview(
                        toReadState.copy(
                            libraryPicker = ToReadLibraryPickerState(),
                            books =
                                listOf(linkedBook) +
                                    SampleData.summaries.filterNot { it.id == linkedBook.id },
                        ),
                    )
                }

                Preview.ToReadEdit -> {
                    ToReadPreview(
                        toReadState.copy(
                            editing =
                                page.nostos.app.ui.screens.toread.ToReadEditState(
                                    id = "1",
                                    title = "The Remains of the Day",
                                    author = "Kazuo Ishiguro",
                                    notes = "For the quiet ending.",
                                    recommendedBy = "Marta",
                                    isbn = "9780571258246",
                                    nextUp = true,
                                    bookId = linkedBook.id,
                                    bookTitle = linkedBook.title,
                                ),
                        ),
                    )
                }

                Preview.CaptureNote -> {
                    CaptureScreen(
                        state =
                            CaptureUiState(
                                mode = CaptureMode.Note,
                                books = SampleData.summaries,
                                topics = SampleData.topics,
                                noteBookId = linkedBook.id,
                                noteText = "A quiet sentence about [[Attention",
                                notePage = "12",
                                savedNotice = CaptureSavedNotice.Note,
                            ),
                        onBack = {},
                        onModeSelect = {},
                        onNoteTextChange = {},
                        onNoteBookChange = {},
                        onNotePageChange = {},
                        onSaveNote = {},
                        onPhotoBookChange = {},
                        onPhotoPageChange = {},
                        onPhotoNoteChange = {},
                        onOcrQuoteChange = {},
                        onPhotoBitmap = {},
                        onPhotoFailed = {},
                        onClearPhoto = {},
                        onToggleOcrWord = { _, _ -> },
                        onToggleOcrLine = {},
                        onSavePhotoQuote = {},
                        onBookTitleChange = {},
                        onBookAuthorChange = {},
                        onBookIsbnChange = {},
                        onLookupBook = {},
                        onOpenScanner = {},
                        onCloseScanner = {},
                        onBarcodeScanned = {},
                        onSaveBook = {},
                        onRetryPending = {},
                    )
                }

                Preview.CapturePhoto -> {
                    CaptureScreen(
                        state = photoState,
                        onBack = {},
                        onModeSelect = {},
                        onNoteTextChange = {},
                        onNoteBookChange = {},
                        onNotePageChange = {},
                        onSaveNote = {},
                        onPhotoBookChange = {},
                        onPhotoPageChange = {},
                        onPhotoNoteChange = {},
                        onOcrQuoteChange = {},
                        onPhotoBitmap = {},
                        onPhotoFailed = {},
                        onClearPhoto = {},
                        onToggleOcrWord = { _, _ -> },
                        onToggleOcrLine = {},
                        onSavePhotoQuote = {},
                        onBookTitleChange = {},
                        onBookAuthorChange = {},
                        onBookIsbnChange = {},
                        onLookupBook = {},
                        onOpenScanner = {},
                        onCloseScanner = {},
                        onBarcodeScanned = {},
                        onSaveBook = {},
                        onRetryPending = {},
                    )
                }

                Preview.CaptureBook -> {
                    CaptureScreen(
                        state =
                            bookState.copy(
                                bookTitle = "A Field Guide",
                                bookAuthor = "Elin Writer",
                                bookIsbn = "9780143127741",
                            ),
                        onBack = {},
                        onModeSelect = {},
                        onNoteTextChange = {},
                        onNoteBookChange = {},
                        onNotePageChange = {},
                        onSaveNote = {},
                        onPhotoBookChange = {},
                        onPhotoPageChange = {},
                        onPhotoNoteChange = {},
                        onOcrQuoteChange = {},
                        onPhotoBitmap = {},
                        onPhotoFailed = {},
                        onClearPhoto = {},
                        onToggleOcrWord = { _, _ -> },
                        onToggleOcrLine = {},
                        onSavePhotoQuote = {},
                        onBookTitleChange = {},
                        onBookAuthorChange = {},
                        onBookIsbnChange = {},
                        onLookupBook = {},
                        onOpenScanner = {},
                        onCloseScanner = {},
                        onBarcodeScanned = {},
                        onSaveBook = {},
                        onRetryPending = {},
                    )
                }
            }
        }
    }

    @Test
    fun captureAndToReadScreenshots() {
        composeRule.setContent { Content() }
        capture("toread-light.png", Preview.ToRead, ThemeMode.Light)
        capture("toread-dark.png", Preview.ToRead, ThemeMode.Dark)
        capture("toread-finished-light.png", Preview.ToReadFinished, ThemeMode.Light)
        capture("toread-finished-dark.png", Preview.ToReadFinished, ThemeMode.Dark)
        capture("toread-finished-200-light.png", Preview.ToReadFinished, ThemeMode.Light, scale = 2f)
        capture("toread-empty-light.png", Preview.ToReadEmpty, ThemeMode.Light)
        capture("toread-empty-dark.png", Preview.ToReadEmpty, ThemeMode.Dark)
        capture("toread-library-picker-light.png", Preview.ToReadLibraryPicker, ThemeMode.Light)
        capture("toread-library-picker-dark.png", Preview.ToReadLibraryPicker, ThemeMode.Dark)
        capture("capture-note-light.png", Preview.CaptureNote, ThemeMode.Light)
        capture("capture-note-dark.png", Preview.CaptureNote, ThemeMode.Dark)
        capture("capture-photo-light.png", Preview.CapturePhoto, ThemeMode.Light)
        capture("capture-photo-dark.png", Preview.CapturePhoto, ThemeMode.Dark)
        capture("capture-book-light.png", Preview.CaptureBook, ThemeMode.Light)
    }

    @Test
    fun toReadAddMenuScreenshots() {
        preview = Preview.ToRead
        composeRule.setContent { Content() }
        composeRule.onNodeWithTag("toread-add").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            theme = ThemeMode.Light
            fontScale = 1f
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/toread-add-menu-light.png")
        composeRule.runOnIdle {
            theme = ThemeMode.Dark
            fontScale = 1f
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/toread-add-menu-dark.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", fontScale = 2f, application = Application::class)
    fun toReadAddMenu200Screenshot() {
        preview = Preview.ToRead
        theme = ThemeMode.Light
        fontScale = 2f
        composeRule.setContent { Content() }
        composeRule.onNodeWithTag("toread-add").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/toread-add-menu-200-light.png")
    }
}
