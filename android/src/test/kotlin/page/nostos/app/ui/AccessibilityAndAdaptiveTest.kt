package page.nostos.app.ui

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.data.LibraryView
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
import page.nostos.app.player.PlayerUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.capture.CaptureScreen
import page.nostos.app.ui.capture.CaptureUiState
import page.nostos.app.ui.components.AdaptiveWidthClass
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosNavigationRail
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.isExpandedLayout
import page.nostos.app.ui.components.rememberAdaptiveWidthClass
import page.nostos.app.ui.components.rememberReducedMotion
import page.nostos.app.ui.components.usesNavigationRail
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.downloads.DownloadsScreen
import page.nostos.app.ui.screens.downloads.DownloadsUiState
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.AdaptiveLibraryScreen
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.screens.notes.NoteEditState
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesPlace
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.search.SearchNoteResult
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchUiState
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.screens.toread.ToReadEntry
import page.nostos.app.ui.screens.toread.ToReadScreen
import page.nostos.app.ui.screens.toread.ToReadUiState
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationSearchHit
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ReadingListEntry

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AccessibilityAndAdaptiveTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val strings: Application get() = app

    private fun headingMatcher() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun homeState(): HomeUiState {
        val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        return HomeUiState(
            loaded = true,
            greetingDay = "Tuesday",
            greetingPart = DayPart.Evening,
            current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
            openBooks = listOf(SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }),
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
                    monthName = "October",
                ),
        )
    }

    private fun libraryState(view: LibraryView = LibraryView.List): LibraryUiState {
        val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
        return LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            collections = flattenCollections(SampleData.collections),
            view = view,
            sort = LibrarySort.Recent,
            filter = LibraryFilter(),
        )
    }

    private fun bookState(): BookUiState =
        BookUiState(
            loaded = true,
            detail = SampleData.middlemarchDetail,
            annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
            topicNames = SampleData.topics.associate { it.id to it.name },
            description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
            primaryAction = BookPrimaryAction.Download,
        )

    private fun notesState(): NotesUiState {
        val entries =
            SampleData.annotations.map { annotation ->
                val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
                NoteEntry(
                    annotation = annotation,
                    bookTitle = book?.title,
                    author = book?.author,
                    topics =
                        annotation.topicIds.mapNotNull { id ->
                            SampleData.topics.firstOrNull { it.id == id }?.let { NoteTopic(it.id, it.name) }
                        },
                )
            }
        val groups =
            entries.groupBy { it.annotation.bookId }.map { (bookId, notes) ->
                val book = SampleData.summaries.firstOrNull { it.id == bookId }
                NoteGroup(
                    key = bookId,
                    title = book?.title,
                    subtitle = book?.author,
                    notes = notes,
                )
            }
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            groups = groups,
            totalNotes = entries.size,
        )
    }

    private fun searchState(): SearchUiState {
        val hit =
            AnnotationSearchHit(
                id = SampleData.ANNOTATION_SILENCE,
                bookId = SampleData.MIDDLEMARCH_ID,
                kind = AnnotationKind.Note,
                selectedText = "…we should die of that roar which lies on the other side of silence.",
                content = "The whole book in one sentence.",
                passageTitle = "Chapter 20",
                updatedAtMillis = SampleData.DECEMBER_10,
            )
        return SearchUiState(
            query = "m",
            searched = true,
            books = listOf(SampleData.summaries.first { it.id == SampleData.MOBY_ID }),
            notes = listOf(SearchNoteResult(hit, "Middlemarch")),
            topics = listOf(SampleData.topics.first { it.name == "Memory" }),
        )
    }

    private fun downloadsState(): DownloadsUiState {
        val book =
            DownloadedBook(
                bookId = SampleData.MOBY_ID,
                title = "Moby-Dick",
                author = "Herman Melville",
                coverVersion = null,
                type = BookType.Ebook,
                format = "epub",
                file =
                    LocalFileInfo(
                        bookId = SampleData.MOBY_ID,
                        state = LocalFileState.Running,
                        bytes = 1_000_000,
                        totalBytes = 2_000_000,
                    ),
            )
        val done =
            DownloadedBook(
                bookId = SampleData.MIDDLEMARCH_ID,
                title = "Middlemarch",
                author = "George Eliot",
                coverVersion = null,
                type = BookType.Ebook,
                format = "epub",
                file =
                    LocalFileInfo(
                        bookId = SampleData.MIDDLEMARCH_ID,
                        state = LocalFileState.Done,
                        bytes = 2_000_000,
                        totalBytes = 2_000_000,
                    ),
            )
        return DownloadsUiState(
            loaded = true,
            active = listOf(book),
            downloaded = listOf(done),
            totalBytesUsed = 2_000_000,
            downloadedCount = 1,
            freeBytes = 8_000_000,
        )
    }

    private fun toReadState(): ToReadUiState =
        ToReadUiState(
            loaded = true,
            nextUp =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "1",
                                title = "The Remains of the Day",
                                author = "Kazuo Ishiguro",
                                notes = "For the quiet ending.",
                                isNextUp = true,
                                nextPosition = 0,
                            ),
                        book = null,
                    ),
                ),
            someday =
                listOf(
                    ToReadEntry(
                        entry = ReadingListEntry(id = "2", title = "Invisible Cities", author = "Italo Calvino"),
                        book = null,
                    ),
                ),
            books = SampleData.summaries,
        )

    private fun playerState(): AudioPlayerUiState =
        AudioPlayerUiState(
            player =
                PlayerUiState(
                    loaded = true,
                    bookId = SampleData.MEDITATIONS_ID,
                    title = "Meditations",
                    author = "Marcus Aurelius",
                    coverVersion = null,
                    durationSeconds = 3600.0,
                    positionSeconds = 400.0,
                    isPlaying = true,
                    playbackRate = 1.25f,
                    chapters =
                        listOf(
                            AudioChapter("Book one", 0.0, 600.0),
                            AudioChapter("Book two", 600.0, 1200.0),
                        ),
                    currentChapterIndex = 0,
                    skipBackwardSeconds = 30,
                    skipForwardSeconds = 30,
                ),
        )

    private fun assertTouchTargets(label: String) {
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("$label has no clickable controls", nodes.isNotEmpty())
        for (node in nodes) {
            val desc =
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                    ?: node.id.toString()
            assertTrue(
                "$label control '$desc' width ${node.size.width}dp is below 48dp",
                node.size.width >= 48,
            )
            assertTrue(
                "$label control '$desc' height ${node.size.height}dp is below 48dp",
                node.size.height >= 48,
            )
        }
    }

    @Test
    fun homeAndLibraryExposeHeadingsLabeledIconsMergedRowsAndChipState() {
        var screen by mutableStateOf(0)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (screen == 0) {
                    HomeScreen(
                        state = homeState(),
                        onOpenSettings = {},
                        onConnectAgain = {},
                        onRefresh = {},
                        onOpenLibrary = {},
                        onOpenBook = { _, _ -> },
                    )
                } else {
                    LibraryScreen(
                        state = libraryState(LibraryView.List),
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
                    )
                }
            }
        }
        composeRule.onNodeWithText("Tuesday evening").assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.home_quick_capture))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.home_to_read))
            .assert(buttonMatcher())
        composeRule
            .onNode(hasText("Middlemarch") and hasClickAction())
            .assert(buttonMatcher())

        composeRule.runOnIdle { screen = 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.nav_library)).assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_search_placeholder))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_filters_and_sort))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_add_book))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_more_actions))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithText(strings.getString(R.string.library_filter_all))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, strings.getString(R.string.settings_selected)))
        val row = composeRule.onNode(hasText("Moby-Dick") and hasClickAction()).fetchSemanticsNode()
        val rowTexts =
            row.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .map { it.text }
        assertTrue("merged row must include the title", rowTexts.any { it.contains("Moby-Dick") })
        assertTrue(
            "merged row must include the author",
            rowTexts.any { it.contains("Herman Melville") },
        )
        assertTrue(
            "merged row must include the cover description",
            row.config
                .getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .any { it.contains("Moby-Dick") },
        )
    }

    @Test
    fun notesSearchToReadAndDownloadsRowsAreMergedAndLabelled() {
        var screen by mutableStateOf(0)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                when (screen) {
                    0 -> {
                        NotesPlace(
                            state = notesState(),
                            onQueryChange = {},
                            onGroupingSelect = {},
                            onOpenNote = { _, _ -> },
                            onEditNote = {},
                            onDeleteNote = {},
                            onUndoDelete = {},
                            onEditTextChange = {},
                            onSaveEdit = {},
                            onCancelEdit = {},
                            onClearListFilters = {},
                            onOpenLibrary = {},
                            onRetry = {},
                        )
                    }

                    1 -> {
                        SearchScreen(
                            state = searchState(),
                            onQueryChange = {},
                            onSubmitSearch = {},
                            onRecordSearch = {},
                            onClearRecent = {},
                            onRetry = {},
                            onOpenBook = {},
                            onOpenNote = { _, _ -> },
                            onOpenTopic = {},
                        )
                    }

                    2 -> {
                        ToReadScreen(
                            state = toReadState(),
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

                    else -> {
                        DownloadsScreen(state = downloadsState(), onBack = {})
                    }
                }
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.nav_notes))
            .assert(headingMatcher())
        assertTrue(
            composeRule
                .onAllNodes(hasContentDescription(strings.getString(R.string.notes_more_actions)))
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
        val noteRow = composeRule.onNode(hasText("Call me Ishmael.") and hasClickAction()).fetchSemanticsNode()
        val noteTexts =
            noteRow.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .map { it.text }
        assertTrue(noteTexts.any { it.contains("Call me Ishmael.") })
        assertTrue(noteTexts.any { it.contains("The start.") })

        composeRule.runOnIdle { screen = 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.nav_search)).assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.search_group_books)).assert(headingMatcher())
        val bookRow = composeRule.onNode(hasText("Moby-Dick") and hasClickAction()).fetchSemanticsNode()
        assertTrue(
            bookRow.config
                .getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .any { it.contains("Moby-Dick") },
        )
        val noteHit =
            composeRule
                .onNode(hasText("The whole book in one sentence.") and hasClickAction())
                .fetchSemanticsNode()
        assertTrue(
            noteHit.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .any { it.text.contains("The whole book") },
        )

        composeRule.runOnIdle { screen = 2 }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.toread_add))
            .assert(buttonMatcher())
        val toReadRow =
            composeRule.onNode(hasText("The Remains of the Day") and hasClickAction()).fetchSemanticsNode()
        assertTrue(
            toReadRow.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .any { it.text.contains("For the quiet ending.") },
        )

        composeRule.runOnIdle { screen = 3 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.downloads_title)).assert(headingMatcher())
        val activeRow = composeRule.onNodeWithText("Moby-Dick").fetchSemanticsNode()
        assertTrue(
            "download item must merge its state",
            activeRow.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .any { it.text.contains("Moby-Dick") },
        )
        composeRule.onNodeWithText(strings.getString(R.string.downloads_action_pause)).assert(buttonMatcher())
    }

    @Test
    fun audioPlayerExposesPlayPauseStateAndAllMainScreensMeet48dpTargets() {
        var screen by mutableStateOf(0)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                when (screen) {
                    0 -> {
                        HomeScreen(
                            state = homeState(),
                            onOpenSettings = {},
                            onConnectAgain = {},
                            onRefresh = {},
                            onOpenLibrary = {},
                            onOpenBook = { _, _ -> },
                        )
                    }

                    1 -> {
                        LibraryScreen(
                            state = libraryState(LibraryView.List),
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
                        )
                    }

                    2 -> {
                        BookScreen(
                            state = bookState(),
                            onBack = {},
                            onRetry = {},
                            onDownload = {},
                            onRead = {},
                            onOpenBook = {},
                        )
                    }

                    3 -> {
                        NotesPlace(
                            state = notesState(),
                            onQueryChange = {},
                            onGroupingSelect = {},
                            onOpenNote = { _, _ -> },
                            onEditNote = {},
                            onDeleteNote = {},
                            onUndoDelete = {},
                            onEditTextChange = {},
                            onSaveEdit = {},
                            onCancelEdit = {},
                            onClearListFilters = {},
                            onOpenLibrary = {},
                            onRetry = {},
                        )
                    }

                    4 -> {
                        SearchScreen(
                            state = searchState(),
                            onQueryChange = {},
                            onSubmitSearch = {},
                            onRecordSearch = {},
                            onClearRecent = {},
                            onRetry = {},
                            onOpenBook = {},
                            onOpenNote = { _, _ -> },
                            onOpenTopic = {},
                        )
                    }

                    5 -> {
                        DownloadsScreen(state = downloadsState(), onBack = {})
                    }

                    6 -> {
                        ToReadScreen(
                            state = toReadState(),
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

                    7 -> {
                        SettingsScreen(
                            state = SettingsUiState(theme = ThemeMode.Light),
                            onBack = {},
                            onConnectAgain = {},
                            onSyncNow = {},
                            onThemeSelect = {},
                            onUnpairClicked = {},
                            onCancelUnpair = {},
                            onSyncFirst = {},
                            onUnpairAnyway = {},
                        )
                    }

                    8 -> {
                        CaptureScreen(
                            state = CaptureUiState(mode = CaptureMode.Photo, books = SampleData.summaries, topics = SampleData.topics),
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

                    else -> {
                        AudioPlayerScreen(
                            state = playerState(),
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
                            onPlayClip = {},
                            onEditClip = { _, _, _, _, _ -> },
                            onContinueReading = {},
                        )
                    }
                }
            }
        }
        val names =
            listOf(
                "Home",
                "Library",
                "Book",
                "Notes",
                "Search",
                "Downloads",
                "ToRead",
                "Settings",
                "Capture",
                "AudioPlayer",
            )
        for (index in names.indices) {
            composeRule.runOnIdle { screen = index }
            composeRule.waitForIdle()
            assertTouchTargets(names[index])
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_pause))
            .assert(buttonMatcher())
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    strings.getString(R.string.player_state_playing),
                ),
            )
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_add_note_at, "6:40"))
            .assert(buttonMatcher())
    }

    @Test
    fun reducedMotionLocalDefaultsFalseAndCanBeOverriddenAndReadsSystemScale() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        var defaultLocal: Boolean? = null
        var forced: Boolean? = null
        var systemValue: Boolean? = null
        var phase by mutableIntStateOf(0)
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                if (phase == 0) {
                    val local = LocalReducedMotion.current
                    SideEffect { defaultLocal = local }
                } else {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        val local = LocalReducedMotion.current
                        val system = rememberReducedMotion()
                        SideEffect {
                            forced = local
                            systemValue = system
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertFalse(defaultLocal ?: true)
        composeRule.runOnIdle { phase = 1 }
        composeRule.waitForIdle()
        assertTrue(forced ?: false)
        assertEquals("normal system scale should keep motion", false, systemValue)
    }

    @Test
    fun rememberReducedMotionReadsAnimatorDurationScaleZero() {
        try {
            Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            var reduced: Boolean? = null
            composeRule.setContent {
                NostosTheme(themeMode = ThemeMode.Light) {
                    reduced = rememberReducedMotion()
                }
            }
            composeRule.waitForIdle()
            assertTrue(reduced ?: false)
        } finally {
            Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun capturePhotoButtonsMatchHeightAt200PercentTextAndStayOnScreen() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light, fontScale = 2f) {
                CaptureScreen(
                    state =
                        CaptureUiState(
                            mode = CaptureMode.Photo,
                            books = SampleData.summaries,
                            topics = SampleData.topics,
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
        val take = composeRule.onNodeWithTag("capture-take-photo").fetchSemanticsNode()
        val choose = composeRule.onNodeWithTag("capture-choose-image").fetchSemanticsNode()
        val root = composeRule.onRoot().fetchSemanticsNode()
        assertEquals("buttons must share row height", take.boundsInRoot.height, choose.boundsInRoot.height, 1f)
        assertTrue(take.boundsInRoot.height >= 48f)
        assertTrue(take.boundsInRoot.right <= root.boundsInRoot.right + 1f)
        assertTrue(choose.boundsInRoot.right <= root.boundsInRoot.right + 1f)
        assertTrue(
            "large text buttons must stack or share the same row",
            take.boundsInRoot.top == choose.boundsInRoot.top || choose.boundsInRoot.top >= take.boundsInRoot.bottom,
        )
        composeRule.onNodeWithText(strings.getString(R.string.capture_take_photo)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.capture_choose_image)).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi", application = Application::class)
    fun navigationRailRendersAt840dpWithLabeled48dpItems() {
        var widthClass: AdaptiveWidthClass? = null
        var usesRail: Boolean? = null
        var selected: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                widthClass = rememberAdaptiveWidthClass()
                usesRail = usesNavigationRail()
                Column(modifier = Modifier.fillMaxSize()) {
                    NostosNavigationRail(
                        currentDestination = null,
                        onSelect = { destination -> selected = destination.name },
                        onAskClick = {},
                        onAccountClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(AdaptiveWidthClass.Expanded, widthClass)
        assertTrue(usesRail ?: false)
        composeRule.onNodeWithTag("nostos-navigation-rail").assertExists()
        for (label in topLevelLabels) {
            composeRule.onNodeWithContentDescription(strings.getString(label)).assertIsDisplayed()
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.nav_books))
            .performClick()
        assertEquals("Books", selected)
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        for (node in nodes) {
            assertTrue(node.boundsInRoot.width >= 47.5f)
            assertTrue(node.boundsInRoot.height >= 47.5f)
        }
    }

    private val topLevelLabels =
        listOf(
            R.string.nav_books,
            R.string.nav_notes,
            R.string.nav_studio,
            R.string.nav_account,
        )

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
    fun libraryAndBookTwoPaneAt900dpPreservesSelectedBookAcrossRestoration() {
        val restorationTester = StateRestorationTester(composeRule)
        var expanded: Boolean? = null
        restorationTester.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                expanded = isExpandedLayout()
                AdaptiveLibraryScreen(
                    onOpenBookCompact = {},
                    startPane = { _, onOpenBook ->
                        Column {
                            androidx.compose.material3.Text("Library list")
                            NostosButton(text = "Open Middlemarch", onClick = { onOpenBook(SampleData.MIDDLEMARCH_ID) })
                        }
                    },
                    endPane = { bookId, _, _ ->
                        androidx.compose.material3.Text("Book detail $bookId", modifier = Modifier.testTag("book-pane"))
                    },
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(expanded ?: false)
        composeRule.onNodeWithTag("adaptive-two-pane").assertExists()
        composeRule.onNodeWithTag("two-pane-start").assertExists()
        composeRule.onNodeWithTag("two-pane-end").assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.library_select_book_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Open Middlemarch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Book detail ${SampleData.MIDDLEMARCH_ID}").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Book detail ${SampleData.MIDDLEMARCH_ID}").assertIsDisplayed()
    }

    private fun noteQuote(id: String): String =
        SampleData.annotations
            .first { it.id == id }
            .selectedText
            .orEmpty()

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
    fun notesTwoPaneShowsDetailAndEditorAndPreservesSelectionAcrossRestoration() {
        val restorationTester = StateRestorationTester(composeRule)
        var state by mutableStateOf(notesState())
        val creatureQuote = noteQuote(SampleData.ANNOTATION_CREATURE)
        restorationTester.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NotesPlace(
                    state = state,
                    onQueryChange = {},
                    onGroupingSelect = {},
                    onOpenNote = { _, _ -> },
                    onEditNote = { id ->
                        val entry = state.groups.flatMap { it.notes }.firstOrNull { it.annotation.id == id }
                        state =
                            state.copy(
                                editing =
                                    NoteEditState(
                                        id = id,
                                        quote = entry?.annotation?.selectedText,
                                        text = entry?.annotation?.content.orEmpty(),
                                        bookTitle = entry?.bookTitle,
                                    ),
                            )
                    },
                    onDeleteNote = {},
                    onUndoDelete = {},
                    onEditTextChange = { state = state.copy(editing = state.editing?.copy(text = it)) },
                    onSaveEdit = { state = state.copy(editing = null) },
                    onCancelEdit = { state = state.copy(editing = null) },
                    onClearListFilters = {},
                    onOpenLibrary = {},
                    onRetry = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive-two-pane").assertExists()
        composeRule.onNodeWithTag("note-detail-pane").assertExists()
        assertEquals(
            1,
            composeRule.onAllNodesWithText(creatureQuote, substring = true).fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText(creatureQuote, substring = true).performClick()
        composeRule.waitForIdle()
        assertEquals(
            "selected note must show in both list and detail pane",
            2,
            composeRule.onAllNodesWithText(creatureQuote, substring = true).fetchSemanticsNodes().size,
        )

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        // Selection must survive configuration restoration and stay in the detail pane.
        composeRule.onNodeWithTag("note-detail-pane").assertExists()
        assertEquals(
            2,
            composeRule.onAllNodesWithText(creatureQuote, substring = true).fetchSemanticsNodes().size,
        )

        composeRule.runOnIdle {
            val entry = state.groups.flatMap { it.notes }.first { it.annotation.id == SampleData.ANNOTATION_CREATURE }
            state =
                state.copy(
                    editing =
                        NoteEditState(
                            id = entry.annotation.id,
                            quote = entry.annotation.selectedText,
                            text = entry.annotation.content,
                            bookTitle = entry.bookTitle,
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).assertIsDisplayed()
        composeRule.onNodeWithTag("two-pane-start").assertExists()
    }

    @Test
    fun backButtonMatchesTopBarIconButtonGeometryAndSymmetry() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen),
                ) {
                    BackButton(onClick = {})
                    Spacer(Modifier.weight(1f))
                    NostosTopBarIconButton(
                        painter = painterResource(R.drawable.ic_heart),
                        contentDescription = strings.getString(R.string.book_favourite_add),
                        onClick = {},
                    )
                }
            }
        }
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backNode =
            composeRule
                .onNodeWithContentDescription(strings.getString(R.string.action_back))
                .assert(buttonMatcher())
                .fetchSemanticsNode()
        val heartNode =
            composeRule
                .onNodeWithContentDescription(strings.getString(R.string.book_favourite_add))
                .assert(buttonMatcher())
                .fetchSemanticsNode()
        val backBounds = backNode.boundsInRoot
        val heartBounds = heartNode.boundsInRoot
        assertEquals("BackButton must be square like NostosTopBarIconButton", backBounds.height, backBounds.width, 0.5f)
        assertEquals("BackButton width must match NostosTopBarIconButton", heartBounds.width, backBounds.width, 0.5f)
        assertEquals("BackButton height must match NostosTopBarIconButton", heartBounds.height, backBounds.height, 0.5f)
        assertEquals(
            "BackButton left edge inset must mirror trailing NostosTopBarIconButton right edge inset",
            rootBounds.right - heartBounds.right,
            backBounds.left - rootBounds.left,
            0.5f,
        )
    }
}
