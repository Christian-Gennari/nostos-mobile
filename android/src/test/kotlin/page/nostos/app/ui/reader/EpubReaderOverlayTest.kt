package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.PassageDraftState
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.RepinUiState
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubTocEntry
import page.nostos.app.ui.reader.epub.PlacementState
import page.nostos.app.ui.reader.epub.ReaderAnnotationEditor
import page.nostos.app.ui.reader.epub.ReaderImageInspect
import page.nostos.app.ui.reader.epub.ReaderNoteDraft
import page.nostos.app.ui.reader.epub.ReaderSearchResult
import page.nostos.app.ui.reader.epub.ReaderSearchState
import page.nostos.app.ui.reader.epub.ReaderSelection
import page.nostos.app.ui.reader.epub.ReaderSheet
import page.nostos.app.ui.reader.epub.TopicSuggestion
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.lookup.ActiveLookup
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupState
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class EpubReaderOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private val sampleLocator =
        Locator(
            href = Url("ch1.xhtml")!!,
            mediaType = MediaType.XHTML,
            title = "Loomings",
        )

    private fun selection() =
        ReaderSelection(
            cfi = "epubcfi(/6/2!/4/2,/1:0,/1:14)",
            text = "Call me Ishmael.",
            before = "Chapter 1. Loomings. ",
            after = " Some years ago",
            rect = PixelBounds(left = 40f, top = 300f, right = 320f, bottom = 340f),
            chapterHref = "ch1.xhtml",
            chapterTitle = "Loomings",
            passageTitle = "Chapter 1",
        )

    private fun baseState() =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            bookAuthor = "Herman Melville",
            localPath = "/books/moby.epub",
            startPosition = epubStartPositionReady,
            preferences = ReaderPreferences(),
            toc =
                listOf(
                    EpubTocEntry("t1", "Loomings", "ch1.xhtml", 0, sampleLocator),
                    EpubTocEntry("t2", "The Carpet-Bag", "ch2.xhtml", 0, null),
                ),
            currentHref = "ch1.xhtml",
            percent = 8.0,
        )

    private val epubStartPositionReady =
        page.nostos.app.ui.reader.epub.EpubStartPosition
            .Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0)

    private fun headingMatcher() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun assertClickablesHaveRole() {
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role) and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
            ).assertCountEquals(0)
    }

    private fun render(
        state: EpubReaderUiState,
        actions: EpubReaderActions = EpubReaderActions(),
        theme: ThemeMode = ThemeMode.Light,
    ) {
        composeRule.setContent {
            TestScreenshotSurface(theme) {
                EpubReaderOverlay(state = state, actions = actions)
            }
        }
    }

    @Test
    fun chromeShowsBookTitleActionsProgressAndQuietRemoteOffer() {
        var openedSheet: ReaderSheet? = null
        var jumps = 0
        var dismissals = 0
        val state =
            baseState().copy(
                chromeVisible = true,
                remotePercent = 42.0,
            )
        render(
            state,
            EpubReaderActions(
                onOpenSheet = { openedSheet = it },
                onRemoteJump = { jumps += 1 },
                onRemoteDismiss = { dismissals += 1 },
            ),
        )
        composeRule.onNodeWithText("Moby-Dick").assert(headingMatcher())
        val searchDescription = strings.getString(R.string.reader_search)
        composeRule
            .onNodeWithContentDescription(searchDescription)
            .assert(buttonMatcher())
        composeRule
            .onAllNodes(hasContentDescription(searchDescription))
            .assertCountEquals(1)
        composeRule
            .onAllNodes(hasContentDescription(strings.getString(R.string.reader_notes)))
            .assertCountEquals(0)
        val notesLabel = strings.getString(R.string.reader_chrome_notes)
        composeRule.onAllNodes(hasText(notesLabel)).assertCountEquals(1)
        composeRule
            .onAllNodes(hasText(strings.getString(R.string.reader_chrome_search)))
            .assertCountEquals(0)
        composeRule.onAllNodes(hasText(strings.getString(R.string.reader_chrome_listen))).assertCountEquals(0)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_progress_description))
            .assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.reader_percent, 8)).assertExists()
        composeRule.onNodeWithText("Loomings").assertExists()
        composeRule
            .onNodeWithText(notesLabel)
            .assert(buttonMatcher())
            .performClick()
        assertEquals(ReaderSheet.Notes, openedSheet)
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_chrome_contents))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(ReaderSheet.Toc, openedSheet)
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_chrome_text))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(ReaderSheet.Text, openedSheet)

        composeRule
            .onNodeWithText(strings.getString(R.string.reader_remote_ahead, 42))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_remote_jump))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, jumps)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_remote_dismiss))
            .performClick()
        assertEquals(1, dismissals)
        assertClickablesHaveRole()
    }

    @Test
    fun remoteOfferBannerIsHiddenWhileLookupIsActive() {
        var jumps = 0
        val lookup =
            LookupState(
                active =
                    ActiveLookup(
                        status = LookupEntryStatus.Started,
                        media = LookupMedia.Epub,
                        savedPlace = LookupPlace("epubcfi(/6/2!/4/2,/1:0)", 8.0),
                    ),
            )
        render(
            baseState().copy(remotePercent = 42.0, lookup = lookup),
            EpubReaderActions(onRemoteJump = { jumps += 1 }),
        )
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_remote_ahead, 42))
            .assertDoesNotExist()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_remote_jump))
            .assertDoesNotExist()
        assertEquals(0, jumps)
    }

    @Test
    fun footerShowsListenOnlyWhenAnAudiobookSiblingEditionExists() {
        var switchedTo: String? = null
        render(
            baseState().copy(chromeVisible = true, audioEditionId = "audio-edition-1"),
            EpubReaderActions(onSwitchToAudio = { switchedTo = it }),
        )
        val listenLabel = strings.getString(R.string.reader_chrome_listen)
        composeRule
            .onNodeWithText(listenLabel)
            .assert(buttonMatcher())
            .performClick()
        assertEquals("audio-edition-1", switchedTo)
        composeRule.onAllNodes(hasText(listenLabel)).assertCountEquals(1)
        assertClickablesHaveRole()
    }

    @Test
    fun selectionPopupHighlightsWithOnePenTapAndOffersTheOtherActions() {
        var pen: HighlightPen? = null
        var passage = 0
        var note = 0
        var copy = 0
        val state =
            baseState().copy(
                selection = selection(),
                selectionPen = HighlightPen.Sage,
            )
        render(
            state,
            EpubReaderActions(
                onSaveHighlight = { pen = it },
                onSavePassage = { passage += 1 },
                onAddNote = { note += 1 },
                onCopySelection = { copy += 1 },
            ),
        )
        val penNames =
            listOf(
                R.string.reader_pen_amber to HighlightPen.Amber,
                R.string.reader_pen_sage to HighlightPen.Sage,
                R.string.reader_pen_sky to HighlightPen.Sky,
                R.string.reader_pen_rose to HighlightPen.Rose,
            )
        for ((label, value) in penNames) {
            val description =
                strings.getString(
                    R.string.reader_pen_description,
                    strings.getString(label),
                )
            composeRule.onNodeWithContentDescription(description).assert(buttonMatcher()).performClick()
            assertEquals(value, pen)
        }

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.notes_copy))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, copy)
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_action_add_note)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_action_save_passage)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_choice_words_title)).performClick()
        assertEquals(1, note)
        assertEquals(1, passage)
        assertClickablesHaveRole()
    }

    @Test
    fun selectionPopupStepsAsideWhileTheWordsMoveAndSaysWhenASaveFailed() {
        var state by mutableStateOf(baseState().copy(selection = selection(), selectionMoving = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(state = state, actions = EpubReaderActions())
            }
        }
        val note = strings.getString(R.string.reader_action_add_note)
        composeRule.onNodeWithContentDescription(note).assertDoesNotExist()
        state = state.copy(selectionMoving = false, selectionSaveFailed = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(note).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_selection_save_failed)).assertIsDisplayed()
    }

    @Test
    fun noteDraftSheetShowsQuoteFieldSuggestionsAndPersistsOrCancels() {
        var typed = ""
        var picked: TopicSuggestion? = null
        var saves = 0
        var cancels = 0
        val draft =
            ReaderNoteDraft(
                selection = selection(),
                content = "A thought [[at",
                pen = HighlightPen.Amber,
                suggestions = listOf(TopicSuggestion(SampleData.TOPIC_ATTENTION, "Attention")),
            )
        val state = baseState().copy(selection = selection(), noteDraft = draft)
        render(
            state,
            EpubReaderActions(
                onNoteContentChange = { typed = it },
                onNoteTopicSuggestion = { picked = it },
                onSaveNote = { saves += 1 },
                onCancelNote = { cancels += 1 },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_note_new_title)).assert(headingMatcher())
        composeRule.onNodeWithText("Call me Ishmael.").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_label)).assertExists()
        composeRule.onNodeWithText("Attention").performClick()
        assertEquals("Attention", picked?.name)
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).assert(buttonMatcher()).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_close)).assert(buttonMatcher()).performClick()
        assertEquals(1, saves)
        assertEquals(1, cancels)
        assertFalse(typed.isNotEmpty())
        assertClickablesHaveRole()
        assertTrue(
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }

    @Test
    fun annotationEditorRecoloursSavesAndDeletesWithAccessiblePens() {
        var recolour: Pair<String, HighlightPen>? = null
        var saves = 0
        var deletes = 0
        var dismiss = 0
        val state =
            baseState().copy(
                annotationEditor =
                    ReaderAnnotationEditor(
                        id = SampleData.ANNOTATION_ISHMAEL,
                        kind = AnnotationKind.Note,
                        quote = "Call me Ishmael.",
                        content = "The start.",
                        pen = HighlightPen.Rose,
                        suggestions = listOf(TopicSuggestion(SampleData.TOPIC_MEMORY, "Memory")),
                    ),
            )
        render(
            state,
            EpubReaderActions(
                onEditorRecolor = { id, pen -> recolour = id to pen },
                onEditorSave = { saves += 1 },
                onEditorDelete = { deletes += 1 },
                onEditorDismiss = { dismiss += 1 },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_edit_highlight)).assert(headingMatcher())
        composeRule.onNodeWithText("Call me Ishmael.").assertIsDisplayed()
        composeRule.onNodeWithText("Memory").performClick()
        val sky =
            strings.getString(
                R.string.reader_pen_description,
                strings.getString(R.string.reader_pen_sky),
            )
        composeRule
            .onNodeWithContentDescription(sky)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performClick()
        assertEquals(SampleData.ANNOTATION_ISHMAEL to HighlightPen.Sky, recolour)
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_delete)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_close)).performClick()
        assertEquals(1, saves)
        assertEquals(1, deletes)
        assertEquals(1, dismiss)
        assertClickablesHaveRole()
    }

    @Test
    fun tocHighlightsCurrentChapterAndNavigatesOnTap() {
        var clicked: EpubTocEntry? = null
        var closed = 0
        val state = baseState().copy(sheet = ReaderSheet.Toc)
        render(
            state,
            EpubReaderActions(
                onTocClick = { clicked = it },
                onCloseSheet = { closed += 1 },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_toc_title)).assert(headingMatcher())
        composeRule
            .onNode(hasText("Loomings") and hasClickAction())
            .assertIsSelected()
            .performClick()
        assertEquals("Loomings", clicked?.title)
        composeRule
            .onNode(hasText("The Carpet-Bag") and hasClickAction())
            .performClick()
        assertEquals("The Carpet-Bag", clicked?.title)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_close))
            .performClick()
        assertEquals(1, closed)
        assertClickablesHaveRole()
    }

    @Test
    fun tocEmptyStateIsExplained() {
        render(baseState().copy(sheet = ReaderSheet.Toc, toc = emptyList()))
        composeRule.onNodeWithText(strings.getString(R.string.reader_toc_empty)).assertIsDisplayed()
    }

    @Test
    fun searchSheetShowsSnippetStatesAndOpensAResult() {
        var submitted = 0
        var opened: ReaderSearchResult? = null
        var state by
            mutableStateOf(
                baseState().copy(
                    sheet = ReaderSheet.Search,
                    search =
                        ReaderSearchState(
                            query = "whale",
                            searched = true,
                            results = listOf(ReaderSearchResult("Loomings", "…the whale…", sampleLocator)),
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = state,
                    actions =
                        EpubReaderActions(
                            onSearchSubmit = { submitted += 1 },
                            onSearchResultClick = { opened = it },
                        ),
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_search_title)).assert(headingMatcher())
        composeRule.onNodeWithText("whale").assertExists()
        composeRule.onNodeWithText("Loomings").assertExists()
        composeRule.onNodeWithText("…the whale…").performClick()
        assertEquals(sampleLocator, opened?.locator)
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_chrome_search))
            .performClick()
        assertEquals(1, submitted)

        composeRule.runOnIdle {
            state =
                state.copy(
                    search = ReaderSearchState(query = "whale", searching = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.search_loading)).assertIsDisplayed()

        composeRule.runOnIdle {
            state =
                state.copy(
                    search = ReaderSearchState(query = "zzz", searched = true, results = emptyList()),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.reader_search_empty)).assertIsDisplayed()

        composeRule.runOnIdle {
            state =
                state.copy(
                    search = ReaderSearchState(query = "bad", searched = true, failed = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.reader_search_failed)).assertIsDisplayed()
        assertClickablesHaveRole()
    }

    @Test
    fun notesSheetKeepsUnplacedHighlightsVisibleAndMarked() {
        var openedId: String? = null
        val placed = SampleData.annotations.first { it.id == SampleData.ANNOTATION_ISHMAEL }
        val unplaced =
            placed.copy(
                id = "unplaced-note",
                selectedText = "We should die of that roar.",
                content = "Kept in the list.",
                placedState = PlacedState.NotPlaced,
            )
        val state =
            baseState().copy(
                sheet = ReaderSheet.Notes,
                annotations = listOf(placed, unplaced),
                placements =
                    mapOf(
                        placed.id to PlacementState.Placed,
                        unplaced.id to PlacementState.Unplaced,
                    ),
            )
        render(
            state,
            EpubReaderActions(onAnnotationClick = { openedId = it }),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_notes_title)).assert(headingMatcher())
        composeRule.onNodeWithText("Call me Ishmael.").assertExists()
        composeRule.onNodeWithText("We should die of that roar.").assertExists()
        composeRule.onNodeWithText("Kept in the list.").assertExists()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_not_placed_description))
            .assertIsDisplayed()
        composeRule
            .onNode(hasText("Call me Ishmael.") and hasClickAction())
            .assert(buttonMatcher())
            .performClick()
        assertEquals(placed.id, openedId)
        assertClickablesHaveRole()
    }

    @Test
    fun notesSheetEmptyStateIsExplained() {
        render(baseState().copy(sheet = ReaderSheet.Notes, annotations = emptyList()))
        composeRule.onNodeWithText(strings.getString(R.string.reader_notes_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_notes_empty_body)).assertIsDisplayed()
    }

    @Test
    fun textSheetChangesThemeLayoutTypefaceSpacingAndVolumeKeys() {
        var theme: ReaderTheme? = null
        var pageMode: ReaderPageMode? = null
        var typeface: ReaderTypeface? = null
        var fontSteps = 0
        var lineSteps = 0
        var marginSteps = 0
        var volumeKeys: Boolean? = null
        val state = baseState().copy(sheet = ReaderSheet.Text)
        render(
            state,
            EpubReaderActions(
                onThemeSelect = { theme = it },
                onPageModeSelect = { pageMode = it },
                onTypefaceSelect = { typeface = it },
                onFontSizeStep = { fontSteps += it },
                onLineHeightStep = { lineSteps += it },
                onMarginsStep = { marginSteps += it },
                onVolumeKeysChange = { volumeKeys = it },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_text_title)).assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_theme_dark))
            .performClick()
        assertEquals(ReaderTheme.Dark, theme)
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_page_mode_scrolling))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performClick()
        assertEquals(ReaderPageMode.Scrolling, pageMode)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_theme_sepia))
            .performClick()
        assertEquals(ReaderTheme.Sepia, theme)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_theme_mist))
            .performClick()
        assertEquals(ReaderTheme.Mist, theme)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_theme_study))
            .performClick()
        assertEquals(ReaderTheme.Study, theme)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_theme_dark))
            .performClick()
        assertEquals(ReaderTheme.Dark, theme)
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_typeface_libron))
            .assert(buttonMatcher())
            .assertIsSelected()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_typeface_sans))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(ReaderTypeface.Sans, typeface)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_font_larger))
            .performScrollTo()
            .performClick()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_line_height_smaller))
            .performScrollTo()
            .performClick()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_margins_larger))
            .performScrollTo()
            .performClick()
        assertEquals(1, fontSteps)
        assertEquals(-1, lineSteps)
        assertEquals(1, marginSteps)
        val volume = composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_volume_keys_title))
        volume.performScrollTo()
        volume.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        volume.assertIsOff()
        volume.performClick()
        assertEquals(true, volumeKeys)
        assertClickablesHaveRole()
    }

    @Test
    fun footnoteAndImageOverlaysShowContentAndClose() {
        var footnoteClosed = 0
        var imageClosed = 0
        var state by
            mutableStateOf(
                baseState().copy(footnoteText = "A note from the end of the chapter."),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = state,
                    actions =
                        EpubReaderActions(
                            onFootnoteDismiss = { footnoteClosed += 1 },
                            onImageDismiss = { imageClosed += 1 },
                        ),
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_footnote_title)).assert(headingMatcher())
        composeRule.onNodeWithText("A note from the end of the chapter.").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_footnote_close))
            .performClick()
        assertEquals(1, footnoteClosed)

        composeRule.runOnIdle {
            state =
                state.copy(
                    footnoteText = null,
                    imageInspect = ReaderImageInspect(title = "Map", caption = "The Pequod"),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Map").assertIsDisplayed()
        composeRule.onNodeWithText("The Pequod").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_image_close))
            .performClick()
        assertEquals(1, imageClosed)
        assertClickablesHaveRole()
    }

    @Test
    fun loadingErrorAndDarkThemeStatesExplainWhatHappened() {
        var backs = 0
        var state by
            mutableStateOf(baseState().copy(loading = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                EpubReaderOverlay(
                    state = state,
                    actions = EpubReaderActions(onBack = { backs += 1 }),
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_loading)).assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.copy(loading = false, error = true)
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_open_failed_title))
            .assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.reader_open_failed_body)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.action_back))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, backs)

        composeRule.runOnIdle {
            state =
                baseState().copy(
                    preferences = baseState().preferences.copy(theme = ReaderTheme.Dark),
                    chromeVisible = true,
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Moby-Dick").assertIsDisplayed()
        assertClickablesHaveRole()
    }

    @Test
    fun openPassageMarkShowsPillWithGoToMarkAndCancel() {
        var goTo = 0
        var cancel = 0
        val mark =
            PassageMark(
                format = PassageMark.FORMAT_EPUB,
                start = "epubcfi(/6/2!/4/2/1:0)",
                end = "epubcfi(/6/2!/4/2/1:14)",
                excerpt = "Call me Ishmael.",
                label = "Loomings",
            )
        render(
            baseState().copy(passageMark = mark),
            EpubReaderActions(
                onPassageGoToMark = { goTo += 1 },
                onPassageCancel = { cancel += 1 },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_started)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_go_to_mark)).performClick()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_passage_cancel))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, goTo)
        assertEquals(1, cancel)
        assertClickablesHaveRole()
    }

    @Test
    fun staleNoteShowsRepinActionsAndCurrentPlaceInPdfStyle() {
        var repinId: String? = null
        var cancel = 0
        var save = 0
        var cancelSelection = 0
        val stale =
            SampleData.annotations.first().copy(
                id = "stale-1",
                kind = AnnotationKind.Passage,
                selectedText = "Old words",
                content = "Keep this note",
                placedState = PlacedState.NotPlaced,
            )
        var state by
            mutableStateOf(
                baseState().copy(
                    sheet = ReaderSheet.Notes,
                    annotations = listOf(stale),
                    placements = mapOf(stale.id to PlacementState.Unplaced),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = state,
                    actions =
                        EpubReaderActions(
                            onRepinNote = { repinId = it },
                            onRepinCancel = { cancel += 1 },
                            onSaveRepin = { save += 1 },
                            onDismissSelection = { cancelSelection += 1 },
                        ),
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_action)).performClick()
        assertEquals("stale-1", repinId)

        composeRule.runOnIdle {
            state =
                state.copy(
                    sheet = ReaderSheet.None,
                    repin = RepinUiState(annotationId = "stale-1", isPassage = true),
                    selection = null,
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_passage)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_hint_epub)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_repin_cancel))
            .performClick()
        assertEquals(1, cancel)

        composeRule.runOnIdle {
            state =
                state.copy(
                    selection = selection(),
                    repin = RepinUiState(annotationId = "stale-1", isPassage = true, failed = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_here)).performClick()
        assertEquals(1, save)
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertEquals(1, cancelSelection)
        assertClickablesHaveRole()
    }

    @Test
    fun selectionBarMarksOrCompletesAPassageAndDraftSheetSaves() {
        var mark = 0
        var title = ""
        var note = ""
        var topic = ""
        var save = 0
        var dismiss = 0
        val openMark =
            PassageMark(
                format = PassageMark.FORMAT_EPUB,
                start = "epubcfi(/6/2!/4/2/1:0)",
                end = "epubcfi(/6/2!/4/2/1:14)",
                excerpt = "Call me Ishmael.",
                label = "Loomings",
            )
        var state by
            mutableStateOf(
                baseState().copy(
                    selection = selection(),
                    passageMark = openMark,
                    topics = SampleData.topics,
                    passageDraft =
                        PassageDraftState(
                            format = PassageMark.FORMAT_EPUB,
                            anchorKind = "epub_cfi",
                            start = "epubcfi(/6/2!/4/2/1:0)",
                            end = "epubcfi(/6/2!/4/2/2:20)",
                            title = "Loomings",
                            opening = "Call me Ishmael.",
                            closing = "Some years ago",
                            selectedText = "Call me Ishmael. … Some years ago",
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = state,
                    actions =
                        EpubReaderActions(
                            onMarkPassage = { mark += 1 },
                            onPassageTitleChange = {
                                title = it
                                state = state.copy(passageDraft = state.passageDraft?.copy(title = it))
                            },
                            onPassageNoteChange = { note = it },
                            onPassageToggleTopic = { topic = it },
                            onPassageSave = {
                                state = state.copy(passageDraft = null)
                                save += 1
                            },
                            onPassageDismiss = {
                                state = state.copy(passageDraft = null)
                                dismiss += 1
                            },
                        ),
                )
            }
        }
        composeRule
            .onNode(hasText(strings.getString(R.string.reader_passage_sheet_title)).and(headingMatcher()))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Loomings").performTextReplacement("My passage")
        assertEquals("My passage", title)
        composeRule.onAllNodes(hasSetTextAction())[1].performTextReplacement("Why keep it")
        assertEquals("Why keep it", note)
        composeRule.onNodeWithText("Memory").performScrollTo().performClick()
        assertEquals(SampleData.TOPIC_MEMORY, topic)
        composeRule
            .onNode(hasText(strings.getString(R.string.reader_passage_save)).and(hasClickAction()))
            .performScrollTo()
            .performClick()
        assertEquals(1, save)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_action_complete_passage)).performClick()
        assertEquals(1, mark)

        state =
            baseState().copy(
                selection = selection(),
                passageMark = null,
                passageDraft = null,
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_action_save_passage)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_choice_longer_title)).performClick()
        assertEquals(2, mark)
    }
}
