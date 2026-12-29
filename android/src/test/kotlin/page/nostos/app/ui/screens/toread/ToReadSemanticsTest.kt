package page.nostos.app.ui.screens.toread

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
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
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingListSuggestedBook
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ToReadSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun suggestedState(): ToReadUiState {
        val suggested =
            ReadingListSuggestedBook(
                id = SampleData.summaries.first().id,
                title = "Middlemarch",
                author = "George Eliot",
                coverVersion = SampleData.summaries.first().coverVersion,
            )
        return ToReadUiState(
            loaded = true,
            someday =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "wish",
                                title = "Wanted Classic",
                                author = "A Writer",
                                notes = "A friend mentioned it.",
                                suggestedBooks = listOf(suggested),
                            ),
                        book = null,
                    ),
                ),
            books = SampleData.summaries,
        )
    }

    @Test
    fun suggestionsShowCoverTitleAuthorAndLinkAndDismissActions() {
        var linked: Pair<String, String>? = null
        var dismissed: Pair<String, String>? = null
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                ToReadScreen(
                    state = suggestedState(),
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
                    onLinkSuggested = { entryId, bookId -> linked = entryId to bookId },
                    onDismissSuggestion = { entryId, bookId -> dismissed = entryId to bookId },
                )
            }
        }
        composeRule
            .onNodeWithText("Middlemarch · George Eliot", substring = true)
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_suggestion_link))
            .assert(buttonMatcher())
            .performClick()
        composeRule
            .onNodeWithContentDescription(
                strings.getString(R.string.toread_suggestion_dismiss_title, "Middlemarch"),
            ).assert(buttonMatcher())
            .performClick()
        assertEquals("wish" to SampleData.summaries.first().id, linked)
        assertEquals("wish" to SampleData.summaries.first().id, dismissed)
        val clickable = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue(clickable.isNotEmpty())
    }

    private fun linkedState(
        linkWritesSupported: Boolean = true,
        failures: List<LibraryWriteFailure> = emptyList(),
        editing: ToReadEditState? = null,
    ): ToReadUiState =
        ToReadUiState(
            loaded = true,
            someday =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "linked",
                                title = "Linked Wish",
                                bookId = SampleData.MIDDLEMARCH_ID,
                            ),
                        book = SampleData.summaries.first(),
                    ),
                ),
            books = SampleData.summaries,
            editing = editing,
            failures = failures,
            linkWritesSupported = linkWritesSupported,
        )

    private fun setPlainScreen(
        state: () -> ToReadUiState,
        onAdd: () -> Unit = {},
        onOpenEntry: (ToReadEntry) -> Unit = {},
        onCheckOff: (String) -> Unit = {},
        onUndoDelete: () -> Unit = {},
        onUnlink: (String) -> Unit = {},
        onDismissFailure: (String) -> Unit = {},
        onOpenAcquire: (String) -> Unit = {},
        onCloseAcquire: () -> Unit = {},
        onAcquireBook: (String) -> Unit = {},
        onAddBookForAcquire: (ToReadAcquireState) -> Unit = {},
        onOpenScanner: () -> Unit = {},
        onOpenLibraryPicker: () -> Unit = {},
        onCloseLibraryPicker: () -> Unit = {},
        onPickLibraryBook: (BookSummary) -> Unit = {},
    ) {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                ToReadScreen(
                    state = state(),
                    onBack = {},
                    onRetry = {},
                    onAdd = onAdd,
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
                    onOpenEntry = onOpenEntry,
                    onDelete = {},
                    onCheckOff = onCheckOff,
                    onUndoDelete = onUndoDelete,
                    onUnlink = onUnlink,
                    onDismissFailure = onDismissFailure,
                    onOpenAcquire = onOpenAcquire,
                    onCloseAcquire = onCloseAcquire,
                    onAcquireBook = onAcquireBook,
                    onAddBookForAcquire = onAddBookForAcquire,
                    onOpenScanner = onOpenScanner,
                    onOpenLibraryPicker = onOpenLibraryPicker,
                    onCloseLibraryPicker = onCloseLibraryPicker,
                    onPickLibraryBook = onPickLibraryBook,
                )
            }
        }
    }

    private fun unownedState(
        linkWritesSupported: Boolean = true,
        acquire: ToReadAcquireState? = null,
    ): ToReadUiState =
        ToReadUiState(
            loaded = true,
            someday =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "wish",
                                title = "Wanted Classic",
                                author = "A Writer",
                                isbn = "9780143127741",
                            ),
                        book = null,
                    ),
                ),
            books = SampleData.summaries,
            acquire = acquire,
            linkWritesSupported = linkWritesSupported,
        )

    @Test
    fun entryMenuOffersUnlinkOnlyWhenLinkedAndSupported() {
        var state by mutableStateOf(linkedState())
        var unlinked: String? = null
        setPlainScreen(state = { state }, onUnlink = { unlinked = it })
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.toread_row_actions, "Linked Wish"))
            .performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_unlink))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("linked", unlinked)

        composeRule.runOnIdle { state = linkedState(linkWritesSupported = false) }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.toread_row_actions, "Linked Wish"))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.toread_unlink)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.toread_edit)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.toread_delete)).assertIsDisplayed()
    }

    @Test
    fun editSheetShowsUnlinkForLinkedEntryAndHidesItWithoutFeature() {
        var editing by mutableStateOf(
            ToReadEditState(
                id = "linked",
                title = "Linked Wish",
                bookId = SampleData.MIDDLEMARCH_ID,
                bookTitle = "Middlemarch",
            ),
        )
        var unlinked: String? = null
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                ToReadScreen(
                    state = linkedState(editing = editing),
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
                    onUnlink = { unlinked = it },
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_unlink))
            .assert(buttonMatcher())
            .performClick()
        composeRule.waitForIdle()
        assertEquals("linked", unlinked)

        composeRule.runOnIdle {
            editing = editing.copy(bookId = null, bookTitle = null)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.toread_unlink)).assertDoesNotExist()
    }

    @Test
    fun gotThisBookActionOpensOnlyWhenLinkWritesAreSupported() {
        var state by mutableStateOf(unownedState())
        var opened: String? = null
        setPlainScreen(state = { state }, onOpenAcquire = { opened = it })
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.toread_row_actions, "Wanted Classic"))
            .performClick()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_acquire_action))
            .performClick()
        assertEquals("wish", opened)

        composeRule.runOnIdle { state = unownedState(linkWritesSupported = false) }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.toread_row_actions, "Wanted Classic"))
            .performClick()
        composeRule.onNodeWithText(strings.getString(R.string.toread_acquire_action)).assertDoesNotExist()
    }

    @Test
    fun acquireSheetShowsLibraryChoicesAndAddBookAction() {
        val acquire =
            ToReadAcquireState(
                entryId = "wish",
                title = "Wanted Classic",
                author = "A Writer",
                isbn = "9780143127741",
                hasReason = true,
                choices =
                    listOf(
                        ToReadAcquireChoice(
                            id = SampleData.MIDDLEMARCH_ID,
                            title = "Middlemarch",
                            author = "George Eliot",
                        ),
                        ToReadAcquireChoice(
                            id = SampleData.MOBY_ID,
                            title = "Moby-Dick",
                            author = "Herman Melville",
                        ),
                    ),
            )
        var closed = 0
        var chosen: String? = null
        var added: ToReadAcquireState? = null
        setPlainScreen(
            state = { unownedState(acquire = acquire) },
            onCloseAcquire = { closed += 1 },
            onAcquireBook = { chosen = it },
            onAddBookForAcquire = { added = it },
        )
        composeRule
            .onAllNodesWithText(strings.getString(R.string.toread_acquire_title))
            .onFirst()
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_acquire_reason_note))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_acquire_from_library))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Middlemarch").assertIsDisplayed()
        composeRule.onNodeWithText("George Eliot").assertIsDisplayed()
        composeRule.onNodeWithText("Middlemarch").performClick()
        assertEquals(SampleData.MIDDLEMARCH_ID, chosen)
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_acquire_add_book))
            .assert(buttonMatcher())
            .performClick()
        assertEquals("wish", added?.entryId)
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun isbnFieldShowsQuietFailureScanControlAndNotesHint() {
        var scanned = 0
        val editing =
            ToReadEditState(
                title = "",
                lookupMessage = ToReadIsbnMessage.NotFound,
                isbn = "9780143127741",
            )
        setPlainScreen(
            state = { linkedState(editing = editing) },
            onOpenScanner = { scanned += 1 },
        )
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_lookup_not_found))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_notes_becomes_note))
            .assertIsDisplayed()
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.capture_scan_open))
            .onFirst()
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, scanned)
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_invalid_isbn))
            .assertDoesNotExist()
    }

    @Test
    fun refusedChangeShowsServerMessageWithDismiss() {
        val failure =
            LibraryWriteFailure(
                kind = LibraryWriteKind.ReadingList,
                entityId = "linked",
                status = 409,
                message = "Could not unlink.",
                failedAtMillis = 1L,
            )
        var dismissed: String? = null
        setPlainScreen(state = { linkedState(failures = listOf(failure)) }, onDismissFailure = { dismissed = it })
        composeRule.onNodeWithText("Could not unlink.").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_failure_dismiss))
            .assert(buttonMatcher())
            .performClick()
        assertEquals("linked", dismissed)
    }

    @Test
    fun fromYourLibraryShowsPickerMarksListedBookAndPicksAvailableBook() {
        var state by
            mutableStateOf(
                ToReadUiState(
                    loaded = true,
                    someday =
                        listOf(
                            ToReadEntry(
                                entry =
                                    ReadingListEntry(
                                        id = "linked",
                                        title = "Linked Wish",
                                        bookId = SampleData.MIDDLEMARCH_ID,
                                    ),
                                book = SampleData.summaries.first(),
                            ),
                        ),
                    books = SampleData.summaries,
                ),
            )
        var openCalls = 0
        var closeCalls = 0
        var picked: BookSummary? = null
        setPlainScreen(
            state = { state },
            onOpenLibraryPicker = {
                openCalls += 1
                state = state.copy(libraryPicker = ToReadLibraryPickerState())
            },
            onCloseLibraryPicker = {
                closeCalls += 1
                state = state.copy(libraryPicker = null)
            },
            onPickLibraryBook = { picked = it },
        )
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("toread-add-from-library").assertDoesNotExist()
        composeRule.onNodeWithTag("toread-add").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_edit_add_title))
            .assertIsDisplayed()
        composeRule
            .onNodeWithTag("toread-add-manually")
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .assert(hasText(strings.getString(R.string.toread_add_manually)))
            .assert(hasText(strings.getString(R.string.toread_add_manually_sub)))
        composeRule
            .onNodeWithTag("toread-add-from-library")
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .assert(hasText(strings.getString(R.string.toread_acquire_from_library)))
            .assert(hasText(strings.getString(R.string.toread_add_from_library_sub)))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        assertEquals(1, openCalls)
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_acquire_from_library))
            .assertIsDisplayed()
        val onList = strings.getString(R.string.toread_library_on_list)
        composeRule
            .onNode(hasText("Middlemarch") and hasText(onList))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(onList).assertIsDisplayed()
        composeRule.onNodeWithText("Moby-Dick").assertIsDisplayed().performClick()
        assertEquals(SampleData.MOBY_ID, picked?.id)
        val cancel = strings.getString(R.string.action_cancel)
        composeRule
            .onNodeWithTag("toread-library-picker-list")
            .performScrollToNode(hasText(cancel))
        composeRule
            .onNodeWithText(cancel)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, closeCalls)
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_library_on_list))
            .assertDoesNotExist()
    }

    @Test
    fun addMenuOffersManualEntry() {
        var added = 0
        setPlainScreen(
            state = { ToReadUiState(loaded = true, books = SampleData.summaries) },
            onAdd = { added += 1 },
        )
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("toread-add").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.toread_edit_add_title))
            .assertIsDisplayed()
        composeRule
            .onNodeWithTag("toread-add-manually")
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .assert(hasText(strings.getString(R.string.toread_add_manually)))
            .assert(hasText(strings.getString(R.string.toread_add_manually_sub)))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        assertEquals(1, added)
    }

    @Test
    fun emptyStateOffersAddMenuWithManualAndLibraryOptions() {
        var added = 0
        var opened = 0
        setPlainScreen(
            state = { ToReadUiState(loaded = true, books = SampleData.summaries) },
            onAdd = { added += 1 },
            onOpenLibraryPicker = { opened += 1 },
        )
        composeRule
            .onNodeWithTag("toread-empty-add")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertIsDisplayed()
        composeRule
            .onNodeWithTag("toread-add-manually")
            .assertIsDisplayed()
            .assert(hasText(strings.getString(R.string.toread_add_manually)))
            .assert(hasText(strings.getString(R.string.toread_add_manually_sub)))
        composeRule
            .onNodeWithTag("toread-add-from-library")
            .assertIsDisplayed()
            .assert(hasText(strings.getString(R.string.toread_acquire_from_library)))
            .assert(hasText(strings.getString(R.string.toread_add_from_library_sub)))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        assertEquals(1, opened)
        composeRule.onNodeWithTag("toread-empty-add").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("toread-add-manually").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toread-add-sheet").assertDoesNotExist()
        assertEquals(1, added)
    }

    @Test
    fun suggestionsAreHiddenForLinkedEntriesAndDismissedBooks() {
        val suggested =
            ReadingListSuggestedBook(
                id = SampleData.summaries.first().id,
                title = "Middlemarch",
                author = "George Eliot",
            )
        val state =
            ToReadUiState(
                loaded = true,
                someday =
                    listOf(
                        ToReadEntry(
                            entry =
                                ReadingListEntry(
                                    id = "linked",
                                    title = "Linked Wish",
                                    bookId = SampleData.MIDDLEMARCH_ID,
                                    suggestedBooks = listOf(suggested),
                                ),
                            book =
                                SampleData.summaries.first().copy(
                                    id = SampleData.MIDDLEMARCH_ID,
                                    type = BookType.Ebook,
                                    readingStatus = ReadingStatus.Reading,
                                ),
                        ),
                        ToReadEntry(
                            entry =
                                ReadingListEntry(
                                    id = "dismissed",
                                    title = "Dismissed Wish",
                                    suggestedBooks = listOf(suggested),
                                    dismissedSuggestionBookIds = setOf(suggested.id),
                                ),
                            book = null,
                        ),
                    ),
                books = SampleData.summaries,
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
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
        }
        composeRule.onNodeWithText(strings.getString(R.string.toread_suggestion_link)).assertDoesNotExist()
    }

    @Test
    fun finishedEntriesShowFinishedStatusAndCheckOffAndUndoBar() {
        val finishedBook = SampleData.summaries[0].copy(readingStatus = ReadingStatus.Finished)
        val readingBook = SampleData.summaries[1].copy(readingStatus = ReadingStatus.Reading)
        val unreadBook = SampleData.summaries[2].copy(readingStatus = ReadingStatus.Unread)
        val finishedEntry =
            ToReadEntry(
                entry =
                    ReadingListEntry(
                        id = "finished-1",
                        title = "Finished Classic",
                        author = "George Eliot",
                        bookId = finishedBook.id,
                        isNextUp = true,
                        nextPosition = 0,
                    ),
                book = finishedBook,
                isFinished = true,
            )
        val readingEntry =
            ToReadEntry(
                entry =
                    ReadingListEntry(
                        id = "reading-1",
                        title = "In Progress Novel",
                        author = "Herman Melville",
                        bookId = readingBook.id,
                        isNextUp = true,
                        nextPosition = 1,
                    ),
                book = readingBook,
                isFinished = false,
            )
        val unreadEntry =
            ToReadEntry(
                entry =
                    ReadingListEntry(
                        id = "unread-1",
                        title = "Unread Book",
                        bookId = unreadBook.id,
                    ),
                book = unreadBook,
                isFinished = false,
            )
        val unownedEntry =
            ToReadEntry(
                entry =
                    ReadingListEntry(
                        id = "unowned-1",
                        title = "Unowned Wishlist Book",
                    ),
                book = null,
                isFinished = false,
            )
        var state by mutableStateOf(
            ToReadUiState(
                loaded = true,
                nextUp = listOf(finishedEntry, readingEntry),
                someday = listOf(unreadEntry, unownedEntry),
                books = listOf(finishedBook, readingBook, unreadBook),
            ),
        )
        val opened = mutableListOf<String>()
        val checkedOff = mutableListOf<String>()
        var undoCalls = 0
        setPlainScreen(
            state = { state },
            onOpenEntry = { opened += it.entry.id },
            onCheckOff = { id ->
                checkedOff += id
                state =
                    state.copy(
                        nextUp = state.nextUp.filterNot { it.entry.id == id },
                        someday = state.someday.filterNot { it.entry.id == id },
                        undo = ToReadUndo(id = id, checkedOff = true),
                    )
            },
            onUndoDelete = {
                undoCalls += 1
                state = state.copy(nextUp = listOf(finishedEntry, readingEntry), undo = null)
            },
        )

        // Only the finished entry shows Finished and Check off.
        assertEquals(
            1,
            composeRule.onAllNodesWithText(strings.getString(R.string.toread_finished)).fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            composeRule.onAllNodesWithText(strings.getString(R.string.toread_check_off)).fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag("toread-check-off-finished-1").assertIsDisplayed().assert(buttonMatcher())
        composeRule.onNodeWithTag("toread-check-off-reading-1").assertDoesNotExist()
        composeRule.onNodeWithTag("toread-check-off-unread-1").assertDoesNotExist()
        composeRule.onNodeWithTag("toread-check-off-unowned-1").assertDoesNotExist()

        // Tapping Check off removes the entry, does not open the book, and shows the Checked off undo bar.
        composeRule
            .onNodeWithContentDescription(
                strings.getString(R.string.toread_check_off_action, "Finished Classic"),
            ).assert(buttonMatcher())
            .performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("finished-1"), checkedOff)
        assertTrue(opened.isEmpty())
        composeRule.onNodeWithText("Finished Classic").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.toread_checked_off)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.toread_undo)).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, undoCalls)
        composeRule.onNodeWithText("Finished Classic").assertIsDisplayed()
    }
}
