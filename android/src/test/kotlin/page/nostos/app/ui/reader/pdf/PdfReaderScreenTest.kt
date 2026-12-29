package page.nostos.app.ui.reader.pdf

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudStatus
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.ReadAlongActions
import page.nostos.app.ui.reader.ReadAloudActions
import page.nostos.app.ui.reader.RepinUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class PdfReaderScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val bookId = "019b6f3e-4444-7000-8000-000000000099"

    private fun string(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun readyState(
        currentPage: Int = 3,
        numPages: Int = 10,
        highlights: List<PdfHighlight> = emptyList(),
    ): PdfReaderUiState =
        PdfReaderUiState(
            bookId = bookId,
            title = "Report 911",
            author = "Author",
            pdfPath = "/tmp/$bookId.pdf",
            contentReady = true,
            webReady = true,
            numPages = numPages,
            initialPage = currentPage,
            currentPage = currentPage,
            highlights = highlights,
        )

    private fun setScreen(
        state: PdfReaderUiState,
        supported: Boolean = true,
        major: Int? = 124,
        actions: PdfReaderActions = PdfReaderActions(),
        webContent: @androidx.compose.runtime.Composable (Modifier) -> Unit = {},
    ) {
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = supported,
                    webViewMajor = major,
                    actions = actions,
                    modifier = Modifier.fillMaxSize(),
                    webContent = webContent,
                )
            }
        }
    }

    private fun highlight(
        id: String,
        page: Int,
        selectedText: String?,
        content: String,
        rects: String,
        kind: AnnotationKind = if (selectedText == null) AnnotationKind.Note else AnnotationKind.Passage,
    ): PdfHighlight =
        PdfHighlightCodec.fromAnnotation(
            Annotation(
                id = id,
                bookId = bookId,
                kind = kind,
                selectedText = selectedText,
                content = content,
                highlightColour = "amber",
                cfiRange = """{"pageNumber":$page,"rects":[$rects]}""",
                sourceAnchorKind = "pdf_page",
                sourceAnchorValue = page.toString(),
                contextBefore = null,
                contextAfter = null,
                passageTitle = null,
                passageEnd = null,
                topicIds = emptyList(),
                placedState = PlacedState.Placed,
                createdAtMillis = 1000L,
                updatedAtMillis = 2000L,
                deletedAtMillis = null,
            ),
        )

    @Test
    fun unsupportedWebViewShowsClearLocalizedMessage() {
        var backs = 0
        setScreen(
            state = PdfReaderUiState(bookId = bookId, title = "Report 911"),
            supported = false,
            major = 79,
            actions = PdfReaderActions(back = { backs += 1 }),
        )
        composeRule.onNodeWithText(string(R.string.pdf_webview_unsupported_title)).assertIsDisplayed()
        composeRule
            .onNodeWithText(string(R.string.pdf_webview_unsupported_body, PdfWebViewVersion.MIN_MAJOR))
            .assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_webview_unsupported_current, 79)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun unavailablePdfShowsMessageAndBackWorks() {
        var backs = 0
        setScreen(
            state = PdfReaderUiState(bookId = bookId, unavailable = true),
            actions = PdfReaderActions(back = { backs += 1 }),
        )
        composeRule.onNodeWithText(string(R.string.pdf_unavailable_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_unavailable_body)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun chromeShowsTitlePageActionsMenuAndZoomControls() {
        var back = 0
        var contents = 0
        var notes = 0
        var ask = 0
        var viewSettings = 0
        var goToPage = 0
        var pageNote = 0
        val actions =
            PdfReaderActions(
                back = { back += 1 },
                openContents = { contents += 1 },
                openNotes = { notes += 1 },
                askNostos = { ask += 1 },
                openViewSettings = { viewSettings += 1 },
                openGoToPage = { goToPage += 1 },
                openPageNoteEditor = { pageNote += 1 },
            )
        setScreen(
            state = readyState(),
            actions = actions,
            webContent = { modifier ->
                Box(
                    modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Local PDF canvas" },
                )
            },
        )
        composeRule.onNodeWithText("Report 911").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_page_of, 3, 10)).assertIsDisplayed().performClick()
        assertEquals(1, goToPage)
        composeRule.onNodeWithContentDescription("Local PDF canvas").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(string(R.string.pdf_contents_action)).performClick()
        assertEquals(1, contents)
        composeRule.onNodeWithContentDescription(string(R.string.pdf_notes_action)).performClick()
        assertEquals(1, notes)
        composeRule.onNodeWithText(string(R.string.reader_chrome_ask)).performClick()
        assertEquals(1, ask)
        composeRule.onNodeWithContentDescription(string(R.string.pdf_view_settings_action)).performClick()
        assertEquals(1, viewSettings)

        composeRule.onNodeWithContentDescription(string(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_action)).assertIsDisplayed().performClick()
        assertEquals(2, goToPage)

        composeRule.onNodeWithContentDescription(string(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(string(R.string.pdf_page_note_action)).performClick()
        assertEquals(1, pageNote)

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        assertEquals(1, back)
    }

    @Test
    fun goToPageDialogValidatesInputAndConfirms() {
        var state by
            mutableStateOf(
                readyState(currentPage = 3).copy(
                    showGoToPage = true,
                    goToPageInput = "3",
                ),
            )
        val actions =
            PdfReaderActions(
                closeGoToPage = { state = state.copy(showGoToPage = false) },
                updateGoToPageInput = { state = state.copy(goToPageInput = it, goToPageError = false) },
                confirmGoToPage = {
                    val page = state.goToPageInput.trim().toIntOrNull()
                    state =
                        if (page == null || page < 1 || page > state.numPages) {
                            state.copy(goToPageError = true)
                        } else {
                            state.copy(showGoToPage = false, goToPageInput = page.toString())
                        }
                },
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = true,
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_title)).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("12")
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_go)).performClick()
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_error, 10)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_title)).assertIsDisplayed()

        composeRule.onNode(hasSetTextAction()).performTextReplacement("5")
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_go)).performClick()
        composeRule.onNodeWithText(string(R.string.pdf_go_to_page_title)).assertDoesNotExist()
        assertEquals("5", state.goToPageInput)
    }

    @Test
    fun notesSheetListsStoredQuoteTextAndPageNotesAndJumps() {
        val quote =
            highlight(
                id = "h1",
                page = 4,
                selectedText = "Remembered words",
                content = "A note about [[Attention]]",
                rects = """{"left":0.1,"top":0.2,"width":0.3,"height":0.4}""",
            )
        val pageNote =
            highlight(
                id = "p1",
                page = 1,
                selectedText = null,
                content = "Page note text",
                rects = "",
            )
        var opened: String? = null
        var edited: String? = null
        setScreen(
            state = readyState(highlights = listOf(pageNote, quote)).copy(showNotes = true),
            actions =
                PdfReaderActions(
                    closeNotes = {},
                    openNoteFromNotes = { opened = it },
                    editNoteFromNotes = { edited = it },
                ),
        )
        composeRule.onNodeWithText(string(R.string.pdf_notes_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Remembered words").assertIsDisplayed()
        composeRule.onNodeWithText("Page note text").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_page, 4)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_page, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_note_not_located)).assertIsDisplayed()

        composeRule.onNodeWithText("Remembered words").performClick()
        assertEquals("h1", opened)

        composeRule.onAllNodesWithText(string(R.string.notes_edit_action)).onFirst().performClick()
        assertEquals("p1", edited)
    }

    @Test
    fun contentsSheetListsOutlineAndJumpsToPage() {
        val outline =
            listOf(
                PdfOutlineEntry("Chapter 1", 2, 0),
                PdfOutlineEntry("Section 1.1", 4, 1),
            )
        var jumpTo: Int? = null
        setScreen(
            state = readyState().copy(showContents = true, outline = outline),
            actions = PdfReaderActions(goToPage = { jumpTo = it }),
        )
        composeRule
            .onAllNodesWithText(string(R.string.pdf_contents_title))
            .onLast()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Chapter 1").assertIsDisplayed()
        composeRule.onNodeWithText("Section 1.1").assertIsDisplayed().performClick()
        assertEquals(4, jumpTo)
    }

    @Test
    fun selectionBarShowsPensActionsAndCopiesText() {
        var pen: String? = null
        var addNote = 0
        var savePassage = 0
        var cancel = 0
        var ask = 0
        val state =
            readyState().copy(
                selection =
                    PdfSelection(
                        pageNumber = 3,
                        rects = listOf(PdfRect(0.1, 0.2, 0.3, 0.4)),
                        selectedText = "Selected words",
                        preferTop = false,
                    ),
            )
        setScreen(
            state = state,
            actions =
                PdfReaderActions(
                    selectSelectionPen = { pen = it },
                    addNoteToSelection = { addNote += 1 },
                    saveSelectionPassage = { savePassage += 1 },
                    cancelSelection = { cancel += 1 },
                    askNostos = { ask += 1 },
                ),
        )
        composeRule.onNodeWithContentDescription(string(R.string.pdf_pen_amber)).assertIsDisplayed().performClick()
        assertEquals("amber", pen)
        composeRule.onNodeWithContentDescription(string(R.string.pdf_pen_sage)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_pen_sky)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_pen_rose)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.reader_action_add_note)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.reader_action_save_passage)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.action_cancel)).performClick()
        composeRule.onNodeWithText(string(R.string.reader_action_ask)).performClick()
        assertEquals(1, addNote)
        assertEquals(1, savePassage)
        assertEquals(1, cancel)
        assertEquals(1, ask)

        composeRule.onNodeWithContentDescription(string(R.string.pdf_copy)).performClick()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(
            "Selected words",
            clipboard.primaryClip
                ?.getItemAt(0)
                ?.text
                ?.toString(),
        )
    }

    @Test
    fun editorSheetShowsQuoteTopicSuggestionsPensAndSaves() {
        var colour: String? = null
        var topic: String? = null
        var saved = 0
        var dismissed = 0
        val state =
            readyState().copy(
                selection =
                    PdfSelection(
                        pageNumber = 3,
                        rects = listOf(PdfRect(0.1, 0.2, 0.3, 0.4)),
                        selectedText = "Selected words",
                    ),
                editor =
                    PdfEditorState(
                        mode = PdfEditorMode.NewHighlight,
                        pageNumber = 3,
                        quote = "Selected words",
                        text = "A note [[att",
                        cursor = 12,
                        colour = "sage",
                        suggestions = listOf("Attention"),
                        showPens = true,
                    ),
            )
        setScreen(
            state = state,
            actions =
                PdfReaderActions(
                    selectEditorColour = { colour = it },
                    editorInsertTopic = { topic = it },
                    saveEditor = { saved += 1 },
                    dismissEditor = { dismissed += 1 },
                ),
        )
        composeRule.onNodeWithText(string(R.string.pdf_add_note_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Selected words").assertIsDisplayed()
        composeRule.onNodeWithText("A note [[att").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_topic_suggestions)).assertIsDisplayed()
        composeRule.onNodeWithText("Attention").assertIsDisplayed().performClick()
        assertEquals("Attention", topic)
        composeRule.onNodeWithContentDescription(string(R.string.pdf_pen_rose)).performClick()
        assertEquals("rose", colour)
        composeRule.onNodeWithText(string(R.string.notes_delete_action)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.action_save)).assertIsEnabled().performClick()
        assertEquals(1, saved)
        composeRule.onNodeWithContentDescription(string(R.string.reader_close)).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun viewSettingsSheetRotatesZoomsSwitchesModeAndPicksPageColours() {
        var left = 0
        var right = 0
        var reset = 0
        var close = 0
        var zoomIn = 0
        var zoomOut = 0
        var darkToggles = 0
        var selectedZoom: PdfZoom? = null
        var selectedMode: PdfScrollMode? = null
        var inverted: Boolean? = null
        val actions =
            PdfReaderActions(
                closeViewSettings = { close += 1 },
                toggleDarkReading = { darkToggles += 1 },
                rotateLeft = { left += 1 },
                rotateRight = { right += 1 },
                resetRotation = { reset += 1 },
                selectZoom = { selectedZoom = it },
                selectScrollMode = { selectedMode = it },
                setPageInverted = { inverted = it },
                zoomIn = { zoomIn += 1 },
                zoomOut = { zoomOut += 1 },
            )
        setScreen(
            state =
                readyState().copy(
                    showViewSettings = true,
                    darkReading = true,
                    zoom = PdfZoom.Percent(125),
                    rotation = 90,
                    pageInverted = true,
                ),
            actions = actions,
        )
        composeRule.onNodeWithText(string(R.string.pdf_view_settings_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_theme_light)).performClick()
        assertEquals(1, darkToggles)
        composeRule.onNodeWithText(string(R.string.pdf_zoom_percent, 125)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_settings_rotation_degrees, 90)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_rotate_left_description)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_rotate_right_description)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_rotate_reset_description)).performClick()
        assertEquals(1, left)
        assertEquals(1, right)
        assertEquals(1, reset)
        composeRule
            .onAllNodesWithContentDescription(string(R.string.pdf_zoom_in))
            .onLast()
            .performClick()
        composeRule
            .onAllNodesWithContentDescription(string(R.string.pdf_zoom_out))
            .onLast()
            .performClick()
        assertEquals(1, zoomIn)
        assertEquals(1, zoomOut)
        composeRule.onNodeWithText(string(R.string.pdf_zoom_actual_size)).performClick()
        assertEquals(PdfZoom.Percent(100), selectedZoom)
        composeRule.onNodeWithText(string(R.string.pdf_zoom_whole_page)).performClick()
        assertEquals(PdfZoom.WholePage, selectedZoom)
        composeRule.onNodeWithText(string(R.string.pdf_scroll_mode_page)).performClick()
        assertEquals(PdfScrollMode.Page, selectedMode)
        composeRule.onNodeWithText(string(R.string.pdf_page_colour_printed)).performClick()
        assertEquals(false, inverted)
        composeRule.onNodeWithText(string(R.string.pdf_page_colour_inverted)).performClick()
        assertEquals(true, inverted)
        composeRule.onNodeWithContentDescription(string(R.string.reader_close)).performClick()
        assertEquals(1, close)
    }

    @Test
    fun staleNoteShowsRepinPillAndRepinHereOrCurrentPage() {
        val stale =
            Annotation(
                id = "stale-pdf",
                bookId = "019b6f3e-4444-7000-8000-000000000099",
                kind = AnnotationKind.Passage,
                selectedText = "Stale words",
                content = "Keep this note",
                highlightColour = "amber",
                cfiRange = null,
                sourceAnchorKind = "unknown",
                sourceAnchorValue = null,
                contextBefore = null,
                contextAfter = null,
                passageTitle = null,
                passageEnd = null,
                topicIds = listOf(SampleData.TOPIC_ATTENTION),
                placedState = PlacedState.NotPlaced,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
                deletedAtMillis = null,
            )
        val highlight = PdfHighlightCodec.fromAnnotation(stale)
        var repinId: String? = null
        var cancel = 0
        var save = 0
        var usePage = 0
        var cancelSelection = 0
        var state by
            mutableStateOf(
                readyState(highlights = listOf(highlight)).copy(showNotes = true),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = true,
                    actions =
                        PdfReaderActions(
                            repinNote = { repinId = it },
                            repinCancel = { cancel += 1 },
                            saveRepin = { save += 1 },
                            useCurrentPlaceRepin = { usePage += 1 },
                            cancelSelection = { cancelSelection += 1 },
                        ),
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.reader_not_placed_description)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_repin_action)).performClick()
        assertEquals("stale-pdf", repinId)

        composeRule.runOnIdle {
            state =
                state.copy(
                    showNotes = false,
                    repin = RepinUiState(annotationId = "stale-pdf", isPassage = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.reader_repin_passage)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_repin_hint_pdf)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_repin_use_page)).performClick()
        assertEquals(1, usePage)
        composeRule
            .onNodeWithContentDescription(string(R.string.reader_repin_cancel))
            .performClick()
        assertEquals(1, cancel)

        composeRule.runOnIdle {
            state =
                state.copy(
                    selection =
                        PdfSelection(
                            pageNumber = 4,
                            rects = listOf(PdfRect(0.1, 0.2, 0.3, 0.4)),
                            selectedText = "Fresh words",
                            preferTop = true,
                        ),
                    repin = RepinUiState(annotationId = "stale-pdf", isPassage = true, failed = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.reader_repin_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_repin_here)).performClick()
        assertEquals(1, save)
        composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()
        assertEquals(1, cancelSelection)
    }

    @Test
    fun passagePillAndMarkHereActionsWork() {
        var goTo = 0
        var cancel = 0
        var markHere = 0
        var markSelection = 0
        val mark = PassageMark(PassageMark.FORMAT_PDF, "3", "3")
        var state by
            mutableStateOf(
                readyState(currentPage = 3).copy(
                    passageMark = mark,
                    selection =
                        PdfSelection(
                            pageNumber = 3,
                            rects = listOf(PdfRect(0.1, 0.2, 0.3, 0.4)),
                            selectedText = "Selected words",
                            preferTop = true,
                        ),
                ),
            )
        val actions =
            PdfReaderActions(
                markPassage = { markSelection += 1 },
                markPassageHere = { markHere += 1 },
                goToPassageMark = { goTo += 1 },
                cancelPassageMark = { cancel += 1 },
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = true,
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithContentDescription(string(R.string.reader_action_complete_passage)).performClick()
        assertEquals(1, markSelection)

        composeRule.runOnIdle {
            state = state.copy(selection = null)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.reader_passage_started)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_passage_go_to_mark)).performClick()
        composeRule
            .onNodeWithContentDescription(string(R.string.reader_passage_cancel))
            .performClick()
        assertEquals(1, goTo)
        assertEquals(1, cancel)

        composeRule.onNodeWithContentDescription(string(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(string(R.string.reader_passage_here_complete)).performClick()
        assertEquals(1, markHere)

        composeRule.runOnIdle {
            state = state.copy(passageMark = null)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(string(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(string(R.string.reader_passage_here_mark)).performClick()
        assertEquals(2, markHere)
    }

    @Test
    fun remoteBannerAndCrossPageNoticeOfferQuietActions() {
        var jump = 0
        var dismissRemote = 0
        var dismissNotice = 0
        var state by
            mutableStateOf(
                readyState().copy(
                    remoteOffer = PdfRemoteOffer(pageNumber = 88, yPercent = 0.1, percent = 25.0),
                    notice = PdfReaderNotice.CrossPageSelection,
                ),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = true,
                    actions =
                        PdfReaderActions(
                            jumpRemote = {
                                jump += 1
                                state = state.copy(remoteOffer = null)
                            },
                            dismissRemote = {
                                dismissRemote += 1
                                state = state.copy(remoteOffer = null)
                            },
                            dismissNotice = {
                                dismissNotice += 1
                                state = state.copy(notice = null)
                            },
                        ),
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.pdf_remote_banner, 88)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_cross_page_notice)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pdf_remote_jump, 88)).performClick()
        assertEquals(1, jump)
        composeRule.onNodeWithText(string(R.string.pdf_remote_banner, 88)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pdf_remote_dismiss)).performClick()
        assertEquals(1, dismissNotice)
        composeRule.onNodeWithText(string(R.string.pdf_cross_page_notice)).assertDoesNotExist()
    }

    @Test
    fun remoteOfferBannerIsHiddenWhileLookupIsActive() {
        var jumps = 0
        val lookup =
            page.nostos.shared.lookup.LookupState(
                active =
                    page.nostos.shared.lookup.ActiveLookup(
                        status = page.nostos.shared.lookup.LookupEntryStatus.Started,
                        media = page.nostos.shared.lookup.LookupMedia.Pdf,
                        savedPlace =
                            page.nostos.shared.lookup.LookupPlace(
                                PdfHighlightCodec.positionRangeJson(1, 0.0),
                                10.0,
                            ),
                    ),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state =
                        readyState().copy(
                            remoteOffer = PdfRemoteOffer(pageNumber = 88, yPercent = 0.1, percent = 25.0),
                            lookup = lookup,
                        ),
                    webViewSupported = true,
                    actions = PdfReaderActions(jumpRemote = { jumps += 1 }),
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.pdf_remote_banner, 88)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pdf_remote_jump, 88)).assertDoesNotExist()
        assertEquals(0, jumps)
    }

    @Test
    fun topBarHeadphonesStartsListeningDirectlyOrStopsWhenActive() {
        var readAloud = 0
        var stopped = 0
        val state = mutableStateOf(ReadAloudUiState(available = true))
        var readAlong = ReadAlongUiState()
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = readyState(),
                    webViewSupported = true,
                    readAloudState = state.value,
                    readAloudActions = ReadAloudActions(onReadAloud = { readAloud++ }, onStop = { stopped++ }),
                    readAlongState = readAlong,
                    readAlongActions = ReadAlongActions(onStop = { stopped++ }),
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(string(R.string.reader_topbar_listen))
            .performClick()
        assertEquals(1, readAloud)

        state.value = ReadAloudUiState(available = true, status = ReadAloudStatus.Playing)
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(string(R.string.reader_topbar_stop_listening))
            .performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun topBarHeadphonesOpensListenChooserWhenPairedAudiobookExistsAndSuppressesLookupBarWhenDetached() {
        val audiobook =
            page.nostos.shared.repository.BookSummary(
                id = "audio-1",
                workId = "work-1",
                type = page.nostos.shared.repository.BookType.Audiobook,
                title = "Report 911",
                author = null,
                series = null,
                coverVersion = null,
                hasFile = true,
                readingStatus = page.nostos.shared.repository.ReadingStatus.Unread,
                progressPercent = 0.0,
                location = null,
                lastReadAtMillis = null,
                favourite = false,
                rating = 0,
                format = "audiobook",
                narrator = "Narrator A",
            )
        val lookup =
            page.nostos.shared.lookup.LookupState(
                active =
                    page.nostos.shared.lookup.ActiveLookup(
                        status = page.nostos.shared.lookup.LookupEntryStatus.Started,
                        media = page.nostos.shared.lookup.LookupMedia.Pdf,
                        savedPlace =
                            page.nostos.shared.lookup.LookupPlace(
                                PdfHighlightCodec.positionRangeJson(1, 0.0),
                                10.0,
                            ),
                    ),
            )
        var along: String? = null
        var switched: String? = null
        var readAlongState by mutableStateOf(ReadAlongUiState())
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PdfReaderScreen(
                    state = readyState().copy(editions = listOf(audiobook), lookup = lookup),
                    webViewSupported = true,
                    actions =
                        PdfReaderActions(
                            listenAlong = { along = it },
                            switchToAudio = { switched = it },
                        ),
                    readAloudState = ReadAloudUiState(available = true),
                    readAlongState = readAlongState,
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onNodeWithContentDescription(string(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(string(R.string.switch_edition_title)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.reader_topbar_listen)).performClick()
        composeRule.onNodeWithText(string(R.string.listen_sheet_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.listen_sheet_full_player_title)).performClick()
        assertEquals("audio-1", switched)

        composeRule.onNodeWithContentDescription(string(R.string.reader_topbar_listen)).performClick()
        composeRule.onNodeWithText(string(R.string.listen_sheet_paired_audiobook_title)).performClick()
        assertEquals("audio-1", along)

        composeRule.onNodeWithText(string(R.string.reader_lookup_looking_up)).assertIsDisplayed()
        readAlongState =
            ReadAlongUiState(
                available = true,
                active = true,
                audioBookId = "audio-1",
                detached = true,
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.read_along_return_to_audio)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.reader_lookup_looking_up)).assertDoesNotExist()
    }
}
