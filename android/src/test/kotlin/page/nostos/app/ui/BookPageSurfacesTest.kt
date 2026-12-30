package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
import page.nostos.app.ui.screens.book.BookEditDraft
import page.nostos.app.ui.screens.book.BookEditTab
import page.nostos.app.ui.screens.book.BookEditUi
import page.nostos.app.ui.screens.book.BookEditionsUi
import page.nostos.app.ui.screens.book.BookPageUiActions
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.book.EditLookupNotice
import page.nostos.app.ui.screens.book.FinishEditionsPrompt
import page.nostos.app.ui.screens.book.ReviewEditorState
import page.nostos.app.ui.screens.book.allBookFeatures
import page.nostos.app.ui.screens.notes.DeletedNote
import page.nostos.app.ui.screens.notes.NoteEditState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BookPageSurfacesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun state(
        detail: page.nostos.shared.repository.BookDetail = SampleData.middlemarchDetail,
        annotations: List<page.nostos.shared.repository.Annotation> =
            SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
    ): BookUiState =
        BookUiState(
            loaded = true,
            detail = detail,
            annotations = annotations,
            topicNames = SampleData.topics.associate { it.id to it.name },
            topicIdsByName = topicIdsByName(SampleData.topics),
            description = simpleHtmlToText(detail.book.description),
            primaryAction = BookPrimaryAction.Download,
            features = allBookFeatures(),
            collections = SampleData.collections,
        )

    @Test
    fun statusControlMenuResetConfirmAndFinishPrompt() {
        val requested = mutableListOf<ReadingStatus>()
        var resetConfirm = 0
        var resetDismiss = 0
        var finishAll = 0
        var finishOnly = 0
        var finishCancel = 0
        var state by mutableStateOf(state())
        val actions =
            BookPageUiActions(
                onRequestReadingStatus = { requested += it },
                onConfirmReset = { resetConfirm += 1 },
                onDismissReset = { resetDismiss += 1 },
                onConfirmFinishAll = { finishAll += 1 },
                onFinishOnly = { finishOnly += 1 },
                onCancelFinishPrompt = { finishCancel += 1 },
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithTag("book-status-control").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.home_progress_not_started)).performClick()
        assertEquals(listOf(ReadingStatus.Unread), requested)
        composeRule.onNodeWithTag("book-status-control").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_status_finished)).performClick()
        assertEquals(listOf(ReadingStatus.Unread, ReadingStatus.Finished), requested)

        composeRule.runOnIdle { state = state.copy(pendingReset = true) }
        composeRule.onNodeWithText(strings.getString(R.string.book_reset_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_reset_confirm)).performClick()
        assertEquals(1, resetConfirm)
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertEquals(1, resetDismiss)

        val audio = SampleData.middlemarchDetail.editions.first()
        composeRule.runOnIdle {
            state =
                state.copy(
                    pendingReset = false,
                    finishPrompt =
                        FinishEditionsPrompt(
                            bookId = SampleData.MIDDLEMARCH_ID,
                            targetIds = listOf(SampleData.MIDDLEMARCH_ID, audio.id),
                            otherEditions = listOf(audio),
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_finish_prompt_title)).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                strings.resources.getQuantityString(
                    R.plurals.book_finish_prompt_body,
                    1,
                    strings.getString(R.string.book_type_audiobook),
                ),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_finish_prompt_only)).performClick()
        assertEquals(1, finishOnly)
        composeRule.onNodeWithText(strings.getString(R.string.book_finish_prompt_confirm)).performClick()
        assertEquals(1, finishAll)
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertEquals(1, finishCancel)
    }

    @Test
    fun finishedDateShowsPickerAndPaperBookShowsStepperPercentAndHint() {
        val zone = ZoneId.systemDefault()
        val finishedAt = SampleData.meditationsBook.finishedAtMillis!!
        val expectedDate =
            DateTimeFormatter
                .ofPattern("d MMM yyyy", Locale.ENGLISH)
                .format(Instant.ofEpochMilli(finishedAt).atZone(zone).toLocalDate())
        var picked: Triple<Int, Int, Int>? = null
        val calls = mutableListOf<String>()
        var state by mutableStateOf(state(detail = SampleData.meditationsDetail))
        val actions =
            BookPageUiActions(
                onSetFinishedDate = { y, m, d -> picked = Triple(y, m, d) },
                onStepPaperPage = { calls += "step:$it" },
                onCommitPaperPage = { calls += "commit:$it" },
                onOpenEditDetails = { calls += "details" },
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule
            .onNodeWithTag("book-status-control")
            .assertTextContains("${strings.getString(R.string.library_status_finished)} · $expectedDate")
            .performClick()
        composeRule.onNodeWithTag("book-finished-date").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_finished_on)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_ok)).performClick()
        val pickedValue = picked
        assertNotNull(pickedValue)
        val localDate = Instant.ofEpochMilli(finishedAt).atZone(zone).toLocalDate()
        assertEquals(localDate.year, pickedValue?.first)
        assertEquals(localDate.monthValue, pickedValue?.second)
        assertEquals(localDate.dayOfMonth, pickedValue?.third)

        val physical =
            SampleData.detailFor(SampleData.DALLOWAY_ID)!!.let { detail ->
                detail.copy(
                    book =
                        detail.book.copy(
                            type = page.nostos.shared.repository.BookType.Physical,
                            pageCount = 300,
                            location = "{\"page\":10}",
                            readingStatus = ReadingStatus.Reading,
                            progressPercent = 3.0,
                        ),
                )
            }
        composeRule.runOnIdle { state = state(detail = physical) }
        composeRule.onNodeWithText(strings.getString(R.string.book_page_of, 300)).performScrollTo().assertExists()
        composeRule
            .onNodeWithTag("book-status-control")
            .assertTextContains("${strings.getString(R.string.library_status_reading)} · 3%")
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_page_next)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_page_previous)).performClick()
        assertTrue(calls.contains("step:1"))
        assertTrue(calls.contains("step:-1"))
        val pageField = composeRule.onNodeWithContentDescription(strings.getString(R.string.book_page_stepper_label))
        pageField.performTextClearance()
        pageField.performTextInput("42")
        pageField.performImeAction()
        assertTrue(calls.contains("commit:42"))

        val noCount =
            physical.copy(
                book = physical.book.copy(pageCount = null, location = "{\"page\":5}"),
            )
        composeRule.runOnIdle { state = state(detail = noCount) }
        composeRule.onNodeWithText(strings.getString(R.string.book_page_hint)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_edit_details)).performClick()
        assertTrue(calls.contains("details"))
    }

    @Test
    fun ratingFavouriteReviewEditionExceptionAndStarTargets() {
        val calls = mutableListOf<String>()
        val actions =
            BookPageUiActions(
                onRate = { calls += "rate:$it" },
                onRateEdition = { calls += "editionRate:$it" },
                onToggleFavourite = { calls += "favourite" },
                onOpenReview = { calls += "openReview" },
                onReviewDraftChange = { calls += "draft:$it" },
                onSaveReview = { calls += "saveReview" },
                onClearReview = { calls += "clearReview" },
                onDismissReview = { calls += "dismissReview" },
                onRemoveEditionReview = { calls += "removeEdition:$it" },
            )
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithTag("book-rating-control").performClick()
        assertTrue(calls.contains("openReview"))
        composeRule.runOnIdle { state = state.copy(reviewEditor = ReviewEditorState(draft = "Initial", hadReview = true)) }
        composeRule.waitForIdle()
        val ratingNode = composeRule.onNodeWithContentDescription(strings.getString(R.string.book_detail_rating))
        ratingNode.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        ratingNode.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                strings.getString(R.string.book_rating_value, 4),
            ),
        )
        composeRule.onAllNodesWithContentDescription(strings.getString(R.string.book_rating_star, 4)).onFirst().performClick()
        composeRule.onAllNodesWithContentDescription(strings.getString(R.string.book_rating_star, 2)).onFirst().performClick()
        assertEquals(listOf("rate:4", "rate:2"), calls.filter { it.startsWith("rate:") })
        val density = composeRule.density.density
        val starBounds =
            composeRule
                .onAllNodesWithContentDescription(strings.getString(R.string.book_rating_star, 1))
                .onFirst()
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue(starBounds.width / density >= 48f - 0.5f)
        assertTrue(starBounds.height / density >= 48f - 0.5f)

        val favourite = composeRule.onNodeWithContentDescription(strings.getString(R.string.book_favourite_yes))
        favourite.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                strings.getString(R.string.settings_selected),
            ),
        )
        favourite.performClick()
        assertTrue(calls.contains("favourite"))
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_my_review))
            .performTextReplacement("Changed review")
        assertTrue(calls.contains("draft:Changed review"))
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_review_clear)).performClick()
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.book_rating_star, 5))
            .onLast()
            .performClick()
        assertTrue(calls.contains("saveReview"))
        assertTrue(calls.contains("clearReview"))

        val withReview =
            SampleData.middlemarchDetail.let { detail ->
                detail.copy(
                    book =
                        detail.book.copy(
                            personalReview = "A personal review",
                            editionRating = 3,
                            editionReview = "This edition differs",
                        ),
                )
            }
        composeRule.runOnIdle { state = state(detail = withReview).copy(reviewEditor = null) }
        composeRule.onNodeWithText("A personal review").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("This edition differs").performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                strings.getString(R.string.book_review_remove_edition, "EPUB"),
            ).performScrollTo()
            .performClick()
        assertTrue(calls.contains("editionRate:5"))
        assertTrue(calls.contains("removeEdition:${SampleData.MIDDLEMARCH_ID}"))
        assertTrue(calls.contains("openReview"))
    }

    @Test
    fun editSheetValidatesDiffsDiscardsAndEditsCollections() {
        val calls = mutableListOf<String>()
        var lastDraft: BookEditDraft? = null
        val actions =
            BookPageUiActions(
                onEditDraftChange = { draft ->
                    lastDraft = draft
                    calls += "draft"
                },
                onSelectEditTab = { calls += "tab:$it" },
                onRevealEditField = { calls += "reveal:$it" },
                onRequestCloseEdit = { calls += "close" },
                onCancelDiscardEdit = { calls += "keep" },
                onConfirmDiscardEdit = { calls += "discard" },
                onSaveEdit = { calls += "save" },
                onToggleEditCollection = { calls += "collection:$it" },
                onNewCollectionNameChange = { calls += "newName:$it" },
                onCreateEditCollection = { calls += "create" },
                onFillIsbn = { calls += "fill" },
                onChangeCover = { calls += "cover" },
            )
        val detail = SampleData.middlemarchDetail
        val baseline = BookEditDraft.fromBook(detail.book, detail.collections.map { it.id })
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule.runOnIdle {
            state =
                state.copy(
                    edit =
                        BookEditUi(
                            draft = baseline,
                            baseline = baseline,
                            editionCount = 2,
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_tab_edition)).performClick()
        assertTrue(calls.contains("tab:Edition"))
        composeRule.runOnIdle {
            state = state.copy(edit = state.edit?.copy(activeTab = BookEditTab.Edition))
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_edit_add_detail_label, "Translator"))
            .performScrollTo()
            .performClick()
        assertTrue(calls.contains("reveal:translator"))
        composeRule.runOnIdle {
            state = state.copy(edit = state.edit?.copy(activeTab = BookEditTab.Book))
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_edit_author))
            .performScrollTo()
            .performTextReplacement("New Author")
        assertEquals("New Author", lastDraft?.author)
        composeRule.runOnIdle {
            state =
                state.copy(
                    edit =
                        state.edit?.copy(
                            activeTab = BookEditTab.Book,
                            draft = baseline.copy(title = ""),
                        ),
                )
        }
        composeRule.onNodeWithTag("book-edit-save").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(strings.getString(R.string.capture_book_title_required)).assertExists()

        composeRule.runOnIdle {
            state =
                state.copy(
                    edit =
                        state.edit?.copy(
                            draft = baseline,
                            newCollectionName = "My Shelf",
                            activeTab = BookEditTab.Edition,
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_change_cover)).performScrollTo().performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_fill_isbn)).performScrollTo().performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_save)).performScrollTo().performClick()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_edit_new_collection))
            .performScrollTo()
            .performTextReplacement("Other shelf")
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_create_collection)).performScrollTo().performClick()
        if (!calls.contains("cover")) composeRule.onNodeWithTag("book-cover-choose").performClick()
        assertTrue(calls.contains("cover"))
        assertTrue(calls.contains("fill"))
        assertTrue(calls.contains("save"))
        assertTrue(calls.contains("create"))
        assertTrue(calls.contains("newName:Other shelf"))

        composeRule.onNodeWithText("Victorian").performScrollTo().performClick()
        assertTrue(calls.toString(), calls.contains("collection:${SampleData.COLLECTION_VICTORIAN}"))

        composeRule.runOnIdle {
            state = state.copy(edit = state.edit?.copy(discardConfirm = true))
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_discard_confirm)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_discard_keep)).performClick()
        assertTrue(calls.contains("discard"))
        assertTrue(calls.contains("keep"))
    }

    @Test
    fun editionsSheetMembersSuggestionsOfflineConfirmationsAndSwitch() {
        val calls = mutableListOf<String>()
        val audio =
            SampleData.middlemarchDetail.editions
                .first()
                .copy(title = "Middlemarch Audio")
        val detail = SampleData.middlemarchDetail.copy(editions = listOf(audio))
        val candidate = SampleData.summaries.first { it.id == SampleData.DALLOWAY_ID }
        val actions =
            BookPageUiActions(
                onCloseEditions = { calls += "close" },
                onEditionsQueryChange = { calls += "query:$it" },
                onRetryEditionSuggestions = { calls += "retry" },
                onRequestLinkEdition = { calls += "link:${it.id}" },
                onRequestUnlinkEdition = { calls += "unlink:${it.id}" },
                onCancelEditionAction = { calls += "cancel" },
                onConfirmLinkEdition = { calls += "confirmLink" },
                onConfirmUnlinkEdition = { calls += "confirmUnlink" },
                onDismissEditionsFailure = { calls += "dismissFailure" },
                onOpenEditDetails = { calls += "editDetails" },
                onRequestDelete = { calls += "delete" },
                onOpenReview = { calls += "review" },
            )
        var state by mutableStateOf(state(detail = detail))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = { calls += "open:$it" },
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_edit_details)).assertDoesNotExist()
        composeRule.runOnIdle {
            state =
                state.copy(
                    editions =
                        BookEditionsUi(
                            suggestions = listOf(candidate),
                            query = "",
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_editions_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_editions_members_heading)).assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.book_editions_member_current)).assertExists()
        composeRule.onAllNodesWithText(strings.getString(R.string.book_type_audiobook)).onLast().performClick()
        assertTrue(calls.contains("open:${audio.id}"))
        assertTrue(calls.contains("close"))
        composeRule.onAllNodesWithText(strings.getString(R.string.book_editions_link_confirm_action)).onFirst().performClick()
        assertTrue(calls.contains("link:${candidate.id}"))
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_editions_search_placeholder))
            .performTextInput("dalloway")
        assertTrue(calls.any { it.startsWith("query:") && it.endsWith("y") })
        composeRule.onAllNodesWithText(strings.getString(R.string.book_editions_unlink)).onFirst().performClick()
        assertTrue(calls.contains("unlink:${audio.id}"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    editions =
                        state.editions?.copy(
                            suggestions = emptyList(),
                            suggestionsOffline = true,
                            actionFailure = page.nostos.app.ui.screens.book.EditionsActionFailure.Offline,
                        ),
                )
        }
        composeRule.onAllNodesWithText(strings.getString(R.string.book_editions_offline)).onFirst().assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.action_dismiss)).performClick()
        assertTrue(calls.contains("dismissFailure"))
        composeRule.onNodeWithText(strings.getString(R.string.action_try_again)).performClick()
        assertTrue(calls.contains("retry"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    editions =
                        BookEditionsUi(
                            pendingLink = candidate,
                        ),
                )
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.book_editions_link_confirm_title, candidate.title))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.book_editions_link_confirm_merge))
            .assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_editions_link_confirm_action)).performClick()
        assertTrue(calls.contains("confirmLink"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    editions =
                        BookEditionsUi(
                            pendingUnlink = audio,
                        ),
                )
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.book_editions_unlink_confirm_title, audio.title))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(strings.getString(R.string.book_editions_unlink)).onLast().performClick()
        assertTrue(calls.contains("confirmUnlink"))
    }

    @Test
    fun overflowMenuDialogsCoverAndFileUploadStates() {
        val calls = mutableListOf<String>()
        val actions =
            BookPageUiActions(
                onOpenEditDetails = { calls += "editDetails" },
                onOpenEditions = { calls += "editions" },
                onRequestReplaceFile = { calls += "requestReplace" },
                onDismissReplaceFile = { calls += "dismissReplace" },
                onPickBookFile = { calls += "pickFile" },
                onRequestDelete = { calls += "requestDelete" },
                onDismissDelete = { calls += "dismissDelete" },
                onConfirmDelete = { calls += "confirmDelete" },
                onRequestRemoveCover = { calls += "requestRemoveCover" },
                onDismissRemoveCover = { calls += "dismissRemoveCover" },
                onConfirmRemoveCover = { calls += "confirmRemoveCover" },
                onChangeCover = { calls += "changeCover" },
                onRetryReplaceFile = { calls += "retryReplace" },
                onDismissLocalError = { calls += "dismissError" },
                onDismissFailure = { calls += "dismissFailure" },
            )
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        // Without editing, the cover keeps its own entries in the menu.
        val features = state.features
        composeRule.runOnIdle { state = state.copy(features = features - ServerFeatures.BOOK_EDIT) }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_cover_change)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_cover_remove)).performClick()
        composeRule.runOnIdle { state = state.copy(features = features) }
        assertTrue(calls.contains("changeCover"))
        assertTrue(calls.contains("requestRemoveCover"))

        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_edit_details)).performClick()
        assertTrue(calls.contains("editDetails"))
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_editions)).performClick()
        assertTrue(calls.contains("editions"))
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_replace_file)).performClick()
        assertTrue(calls.contains("requestReplace"))
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_delete)).performClick()
        assertTrue(calls.contains("requestDelete"))

        composeRule.runOnIdle { state = state.copy(deleteConfirm = true) }
        composeRule.onNodeWithText(strings.getString(R.string.book_delete_title, "Middlemarch")).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_delete_body)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_delete_confirm)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertTrue(calls.contains("confirmDelete"))
        assertTrue(calls.contains("dismissDelete"))

        composeRule.runOnIdle { state = state.copy(deleteConfirm = false, coverRemoveConfirm = true) }
        composeRule.onNodeWithText(strings.getString(R.string.book_cover_remove_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(strings.getString(R.string.book_cover_remove)).onLast().performClick()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertTrue(calls.contains("confirmRemoveCover"))
        assertTrue(calls.contains("dismissRemoveCover"))

        composeRule.runOnIdle { state = state.copy(coverRemoveConfirm = false, replaceFileConfirm = true) }
        composeRule.onNodeWithText(strings.getString(R.string.book_file_replace_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_file_replace_confirm)).performClick()
        assertTrue(calls.contains("dismissReplace"))
        assertTrue(calls.contains("pickFile"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    replaceFileConfirm = false,
                    fileUpload =
                        PendingBook(
                            localId = SampleData.MIDDLEMARCH_ID,
                            serverBookId = SampleData.MIDDLEMARCH_ID,
                            title = "Middlemarch",
                            totalBytes = 100,
                            bytesSent = 50,
                            state = PendingBookState.Uploading,
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.capture_pending_uploading, 50)).performScrollTo().assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.copy(fileUpload = state.fileUpload?.copy(state = PendingBookState.Failed))
        }
        composeRule.onNodeWithText(strings.getString(R.string.capture_pending_failed)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.capture_pending_retry)).performClick()
        assertTrue(calls.contains("retryReplace"))

        val failure =
            LibraryWriteFailure(
                kind = LibraryWriteKind.BookEdit,
                entityId = SampleData.MIDDLEMARCH_ID,
                status = 400,
                message = "Title is invalid",
                failedAtMillis = 1L,
            )
        composeRule.runOnIdle { state = state.copy(fileUpload = null, failures = listOf(failure)) }
        composeRule.onNodeWithText(strings.getString(R.string.book_write_failed_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Title is invalid").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_dismiss)).performClick()
        assertTrue(calls.contains("dismissFailure"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    failures = emptyList(),
                    localError = page.nostos.app.ui.screens.book.BookLocalError.CoverReadFailed,
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_cover_read_failed)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_dismiss)).performClick()
        assertTrue(calls.contains("dismissError"))
    }

    @Test
    fun featureGatingHidesUnsupportedControlsButStatusAlwaysShows() {
        var state by mutableStateOf(state().copy(features = emptySet()))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
        composeRule.onNodeWithTag("book-status-control").assertIsDisplayed()
        composeRule.onNodeWithTag("book-rating-control").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_favourite_yes)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.book_cover_change)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_edit_details)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_editions)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_delete)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.book_menu_replace_file)).assertExists()
        composeRule.runOnIdle { state = state.copy(features = allBookFeatures()) }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).assertExists()
    }

    @Test
    fun notesNameTheirEditionAndFilterByIt() {
        val chosen = mutableListOf<String?>()
        val own = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID }
        val audio = own.first().copy(id = "audio-note", bookId = SampleData.MIDDLEMARCH_AUDIO_ID, passageTitle = "Part 3")
        var state by mutableStateOf(state(annotations = own + audio))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions =
                        BookPageUiActions(
                            onShowNotesFrom = {
                                chosen += it
                                state = state.copy(chosenNoteEditionId = it)
                            },
                        ),
                )
            }
        }
        composeRule.onNodeWithText("Audiobook · Part 3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("EPUB · Finale").assertExists()

        composeRule.onNodeWithTag("book-notes-edition-filter").performScrollTo().performClick()
        composeRule.onNodeWithTag("book-notes-edition-${SampleData.MIDDLEMARCH_AUDIO_ID}").performClick()
        composeRule.onNodeWithText("Audiobook · Part 3").assertExists()
        composeRule.onNodeWithText("EPUB · Finale").assertDoesNotExist()

        composeRule.onNodeWithTag("book-notes-edition-filter").performScrollTo().performClick()
        composeRule.onNodeWithTag("book-notes-edition-all").performClick()
        composeRule.onNodeWithText("EPUB · Finale").assertExists()
        assertEquals(listOf(SampleData.MIDDLEMARCH_AUDIO_ID, null), chosen)

        // Notes from one edition only leave nothing to filter by.
        composeRule.runOnIdle { state = state(annotations = own) }
        composeRule.onNodeWithTag("book-notes-edition-filter").assertDoesNotExist()
    }

    @Test
    fun notesAddEditDeleteUndoAndReusedEditor() {
        val calls = mutableListOf<String>()
        val actions =
            BookPageUiActions(
                onAddNote = { calls += "addNote" },
                onAddPhotoQuote = { calls += "photoQuote" },
                onEditNote = { calls += "edit:$it" },
                onDeleteNote = { calls += "delete:$it" },
                onUndoNoteDelete = { calls += "undo" },
                onNoteTextChange = { calls += "text:$it" },
                onSaveNoteEdit = { calls += "saveNote" },
                onCancelNoteEdit = { calls += "cancelNote" },
                onNoteRemoveTopic = { calls += "removeTopic:$it" },
            )
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule.onNodeWithTag("book-add-note-menu").performScrollTo().performClick()
        composeRule.onNodeWithTag("book-write-note").performClick()
        composeRule.onNodeWithTag("book-add-note-menu").performClick()
        composeRule.onNodeWithTag("book-photo-quote").performClick()
        assertTrue(calls.contains("addNote"))
        assertTrue(calls.contains("photoQuote"))

        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.notes_more_actions))
            .onFirst()
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_action)).performClick()
        assertTrue(calls.any { it.startsWith("edit:") })
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.notes_more_actions))
            .onFirst()
            .performClick()
        composeRule.onNodeWithText(strings.getString(R.string.notes_delete_action)).performClick()
        assertTrue(calls.any { it.startsWith("delete:") })

        val annotation = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        composeRule.runOnIdle {
            state =
                state.copy(
                    noteUndo = DeletedNote(annotation.id),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.notes_deleted)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_undo)).performClick()
        assertTrue(calls.contains("undo"))

        composeRule.runOnIdle {
            state =
                state.copy(
                    noteUndo = null,
                    noteEditing =
                        NoteEditState(
                            id = annotation.id,
                            quote = annotation.selectedText,
                            text = annotation.content,
                            bookTitle = "Middlemarch",
                            topics =
                                listOf(
                                    page.nostos.app.ui.screens.notes.NoteTopic(
                                        SampleData.TOPIC_ATTENTION,
                                        "Attention",
                                    ),
                                ),
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertTrue(calls.contains("saveNote"))
        assertTrue(calls.contains("cancelNote"))
        composeRule.onNodeWithContentDescription(strings.getString(R.string.notes_topic_remove, "Attention")).performClick()
        assertTrue(calls.contains("removeTopic:${SampleData.TOPIC_ATTENTION}"))
    }

    @Test
    fun allBookControlsHaveRolesAndLookupNoticeShows() {
        val actions = BookPageUiActions()
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = actions,
                )
            }
        }
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role) and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
            ).assertCountEquals(0)
        val detail = SampleData.middlemarchDetail
        val baseline = BookEditDraft.fromBook(detail.book, detail.collections.map { it.id })
        composeRule.runOnIdle {
            state =
                state.copy(
                    edit =
                        BookEditUi(
                            draft = baseline,
                            baseline = baseline,
                            editionCount = 1,
                            lookupNotice = EditLookupNotice.Filled,
                        ),
                )
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_lookup_filled)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_save)).assertExists()
        composeRule.runOnIdle {
            state = state.copy(edit = state.edit?.copy(lookupNotice = EditLookupNotice.Failed))
        }
        composeRule.onNodeWithText(strings.getString(R.string.book_edit_lookup_failed)).assertIsDisplayed()
    }

    @Test
    fun bookPageAt200PercentTextDoesNotClipAndSheetDraftSurvivesStateChange() {
        var state by mutableStateOf(state())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light, fontScale = 2f) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                    actions = BookPageUiActions(),
                )
            }
        }
        composeRule.onNodeWithTag("book-status-control").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("book-rating-control").performScrollTo().assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(reviewEditor = ReviewEditorState("Draft survives", true)) }
        val reviewField = composeRule.onNodeWithContentDescription(strings.getString(R.string.book_my_review))
        reviewField.assertIsDisplayed()
        reviewField.assert(hasText("Draft survives"))
    }
}
