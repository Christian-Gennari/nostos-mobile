package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import page.nostos.app.readalong.ReadAlongFollowState
import page.nostos.app.readalong.ReadAlongNotice
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudStatus
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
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
class ReadAlongUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun audiobookSummary(
        id: String = "audio-1",
        title: String = "Dune",
        duration: String? = "08:12:00",
        narrator: String? = "Scott Brick",
        edition: String? = "Unabridged",
        hasFile: Boolean = true,
    ): BookSummary =
        BookSummary(
            id = id,
            workId = "work-1",
            type = BookType.Audiobook,
            title = title,
            author = "Frank Herbert",
            series = null,
            coverVersion = null,
            hasFile = hasFile,
            readingStatus = ReadingStatus.Unread,
            progressPercent = 0.0,
            location = null,
            lastReadAtMillis = null,
            favourite = false,
            rating = 0,
            edition = edition,
            duration = duration,
            narrator = narrator,
        )

    private fun active(
        playing: Boolean = true,
        loading: Boolean = false,
        loadError: Boolean = false,
        detached: Boolean = false,
        notice: ReadAlongNotice? = null,
        matching: Boolean = false,
        syncPreparing: Boolean = false,
        syncStatus: BookSyncStatusDto? = null,
        synced: Boolean = false,
        followTextEnabled: Boolean = true,
    ): ReadAlongUiState =
        ReadAlongUiState(
            available = true,
            active = true,
            audioBookId = "audio-1",
            playing = playing,
            loading = loading,
            loadError = loadError,
            currentTime = 120.0,
            duration = 600.0,
            rate = 1.0,
            currentChapter = "Chapter 1",
            notice = notice,
            matching = matching,
            followState = if (detached) ReadAlongFollowState.Detached else ReadAlongFollowState.Following,
            syncStatus = syncStatus,
            hasSyncCues = synced || detached || syncStatus?.cueCount?.let { it > 0 } == true,
            syncPreparing = syncPreparing,
            detached = detached,
            followTextEnabled = followTextEnabled,
        )

    private fun renderBar(
        state: () -> ReadAlongUiState,
        actions: ReadAlongActions = ReadAlongActions(),
        editions: List<BookSummary> = emptyList(),
        canSyncText: Boolean = true,
        canMatchPlace: Boolean = true,
        canReadAloud: Boolean = true,
        resting: Boolean = false,
    ) {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ReadAlongBar(
                    state = state(),
                    actions = actions,
                    editions = editions,
                    canSyncText = canSyncText,
                    canMatchPlace = canMatchPlace,
                    canReadAloud = canReadAloud,
                    resting = resting,
                )
            }
        }
    }

    @Test
    fun barIsHiddenUntilTheCompanionIsActive() {
        renderBar({ ReadAlongUiState() })
        composeRule.onAllNodesWithTag("read-along-bar").assertCountEquals(0)
        composeRule.onAllNodesWithTag("read-along-detached").assertCountEquals(0)
    }

    @Test
    fun transportButtonsDriveTheCompanionAndNameTheirActions() {
        var back = 0
        var forward = 0
        var toggle = 0
        var stop = 0
        val state = mutableStateOf(active())
        renderBar(
            { state.value },
            ReadAlongActions(
                onSkipBack = { back++ },
                onSkipForward = { forward++ },
                onTogglePlay = { toggle++ },
                onStop = { stop++ },
            ),
        )

        composeRule.onNodeWithTag("read-along-bar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_back)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_forward)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_pause_audiobook)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_close)).performClick()
        assertEquals(1, back)
        assertEquals(1, forward)
        assertEquals(1, toggle)
        assertEquals(1, stop)

        state.value = active(playing = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_play_audiobook)).performClick()
        assertEquals(2, toggle)
    }

    @Test
    fun speedMenuListsTheCompanionRatesAndChangesTheRate() {
        var chosen: Double? = null
        renderBar(
            { active() },
            ReadAlongActions(onRate = { chosen = it }),
        )
        composeRule.onNodeWithTag("read-along-rate").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.player_speed_option, "1.25")).performClick()
        assertEquals(1.25, chosen ?: 0.0, 0.0001)
        composeRule.onNodeWithTag("playback-speed-faster").performClick()
        assertEquals(1.05, chosen ?: 0.0, 0.0001)
    }

    @Test
    fun optionsMenuOffersFollowToggleReadAloudEditionsAndTheBarHasFullPlayer() {
        var followed: Boolean? = null
        var edition: String? = null
        var full = 0
        var readAloud = 0
        val editions =
            listOf(
                audiobookSummary("audio-1", narrator = "Scott Brick"),
                audiobookSummary("audio-2", narrator = "Narrator B"),
            )
        renderBar(
            { active(synced = true) },
            ReadAlongActions(
                onToggleFollowText = { followed = it },
                onSelectEdition = { edition = it },
                onOpenInPlayer = { full++ },
                onReadAloud = { readAloud++ },
            ),
            editions = editions,
        )

        composeRule.onAllNodesWithTag("read-along-full-player").assertCountEquals(0)

        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onAllNodesWithTag("read-along-sync-text").assertCountEquals(0)
        composeRule.onAllNodesWithTag("read-along-match-page").assertCountEquals(0)
        composeRule.onAllNodesWithTag("read-along-match-audio").assertCountEquals(0)
        composeRule.onNodeWithTag("read-along-open-full").performClick()
        assertEquals(1, full)

        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-follow-text").assertIsDisplayed()
        composeRule.onNodeWithTag("read-along-follow-text").performClick()
        assertEquals(false, followed)

        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-edition-audio-2").performClick()
        assertEquals("audio-2", edition)

        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-read-aloud").performClick()
        assertEquals(1, readAloud)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-mdpi", application = Application::class)
    fun widePhoneKeepsFullPlayerInOptionsMenuToKeepTransportPillSlim() {
        var full = 0
        renderBar(
            { active(synced = true) },
            ReadAlongActions(onOpenInPlayer = { full++ }),
        )

        composeRule.onAllNodesWithTag("read-along-full-player").assertCountEquals(0)
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-open-full").performClick()
        assertEquals(1, full)
    }

    @Test
    fun theFooterListenButtonOpensListenSheetWithAllChoicesAndNoDuplicateTopBarControls() {
        var left: String? = null
        var along: String? = null
        var readAloud = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state =
                        EpubReaderUiState(
                            bookId = "text-1",
                            loading = false,
                            chromeVisible = true,
                            audioEditionId = "audio-1",
                            editions = listOf(audiobookSummary()),
                        ),
                    actions = EpubReaderActions(onSwitchToAudio = { left = it }, onListenAlong = { along = it }),
                    readAloudState = ReadAloudUiState(available = true),
                    readAloudActions = ReadAloudActions(onReadAloud = { readAloud++ }),
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onAllNodesWithTag("reader-listen").assertCountEquals(1)
        composeRule
            .onAllNodes(hasText(strings.getString(R.string.reader_chrome_listen)))
            .assertCountEquals(1)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_topbar_listen))
            .assertDoesNotExist()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_more_actions))
            .assertDoesNotExist()

        composeRule.onNodeWithTag("reader-listen").performClick()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.listen_sheet_close))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("listen-dialog-audiobook").assertIsDisplayed()
        composeRule.onNodeWithTag("listen-dialog-full-player").assertIsDisplayed()
        composeRule.onNodeWithTag("listen-dialog-read-aloud").assertIsDisplayed()

        composeRule.onNodeWithTag("listen-dialog-audiobook").performClick()
        assertEquals("audio-1", along)
        assertEquals(null, left)

        composeRule.onNodeWithTag("reader-listen").performClick()
        composeRule.onNodeWithTag("listen-dialog-full-player").performClick()
        assertEquals("audio-1", left)

        composeRule.onNodeWithTag("reader-listen").performClick()
        composeRule.onNodeWithTag("listen-dialog-read-aloud").performClick()
        assertEquals(1, readAloud)
    }

    @Test
    fun syncActionAppearsOnlyWhenFailedOrStaleAndRetriesTextSync() {
        var prepared = 0
        val state =
            mutableStateOf(
                active(
                    syncStatus =
                        BookSyncStatusDto(
                            status = BookSyncStatus.FAILED,
                            sttAvailable = true,
                            errorMessage = "The audio file could not be read.",
                        ),
                ),
            )
        renderBar(
            { state.value },
            ReadAlongActions(onPrepareSync = { prepared++ }),
        )
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-sync-text").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_retry_sync)).assertIsDisplayed()
        composeRule.onNodeWithText("The audio file could not be read.").assertDoesNotExist()
        composeRule.onNodeWithTag("read-along-sync-text").performClick()
        assertEquals(1, prepared)

        state.value =
            active(
                syncStatus =
                    BookSyncStatusDto(
                        status = BookSyncStatus.READY,
                        sttAvailable = true,
                        stale = true,
                    ),
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_resync_text)).assertIsDisplayed()

        state.value =
            active(
                syncStatus =
                    BookSyncStatusDto(
                        status = BookSyncStatus.NOT_STARTED,
                        sttAvailable = true,
                    ),
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onAllNodesWithTag("read-along-sync-text").assertCountEquals(0)

        state.value =
            active(
                syncStatus =
                    BookSyncStatusDto(
                        status = BookSyncStatus.PARTIAL,
                        sttAvailable = true,
                        completedChunks = 2,
                        totalChunks = 4,
                        cueCount = 1,
                    ),
                syncPreparing = true,
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onAllNodesWithTag("read-along-sync-text").assertCountEquals(0)
    }

    @Test
    fun optionsExplainWhyTextIsNotHighlightedYet() {
        val state =
            mutableStateOf(
                active(
                    syncStatus =
                        BookSyncStatusDto(
                            status = BookSyncStatus.PROCESSING,
                            sttAvailable = true,
                            completedChunks = 2,
                            totalChunks = 4,
                        ),
                ),
            )
        renderBar({ state.value })
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_sync_hint_progress, 2, 4)).assertIsDisplayed()

        state.value =
            active(
                syncStatus =
                    BookSyncStatusDto(
                        status = BookSyncStatus.FAILED,
                        sttAvailable = true,
                        errorCode = "stt_rate_limited",
                        errorMessage = "Voice transcription is temporarily busy. Try again shortly.",
                    ),
            ).copy(syncWaiting = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_sync_hint_waiting)).assertIsDisplayed()
        composeRule.onNodeWithText("temporarily busy", substring = true).assertDoesNotExist()
    }

    @Test
    fun syncRetryIsDisabledWhileBusyOrUnavailable() {
        val state =
            mutableStateOf(
                active(
                    syncStatus =
                        BookSyncStatusDto(
                            status = BookSyncStatus.FAILED,
                            sttAvailable = false,
                        ),
                    syncPreparing = true,
                ),
            )
        renderBar({ state.value })
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onNodeWithTag("read-along-sync-text").assertIsNotEnabled()
    }

    @Test
    fun optionsHideSyncTextWhenTheHostDoesNotAdvertiseReadAlong() {
        renderBar(
            {
                active(
                    syncStatus =
                        BookSyncStatusDto(
                            status = BookSyncStatus.FAILED,
                            sttAvailable = true,
                        ),
                )
            },
            canSyncText = false,
        )
        composeRule.onNodeWithTag("read-along-options").performClick()
        composeRule.onAllNodesWithTag("read-along-sync-text").assertCountEquals(0)
        composeRule.onNodeWithTag("read-along-follow-text").assertIsDisplayed()
    }

    @Test
    fun detachedPillShowsReturnToAudioAndPlayFromHere() {
        var returned = 0
        var played = 0
        renderBar(
            { active(detached = true) },
            ReadAlongActions(
                onReturnToAudio = { returned++ },
                onPlayFromHere = { played++ },
            ),
        )
        composeRule.onNodeWithTag("read-along-detached").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_along_detached_label)).assertExists()
        composeRule.onNodeWithTag("read-along-return-to-audio").performClick()
        composeRule.onNodeWithTag("read-along-play-from-here").performClick()
        assertEquals(1, returned)
        assertEquals(1, played)
    }

    @Test
    fun loadErrorOffersRetryAndCloseAndNoticesDismiss() {
        var retried = 0
        var stopped = 0
        var dismissed = 0
        val state = mutableStateOf(active(loadError = true, notice = null))
        renderBar(
            { state.value },
            ReadAlongActions(
                onRetryLoad = { retried++ },
                onStop = { stopped++ },
                onDismissNotice = { dismissed++ },
            ),
        )
        composeRule.onNodeWithText(strings.getString(R.string.read_along_error_load)).assertIsDisplayed()
        composeRule.onNodeWithTag("read-along-error").assertIsDisplayed()
        composeRule.onNodeWithTag("read-along-retry").performClick()
        assertEquals(1, retried)
        composeRule.onNodeWithTag("read-along-error-close").performClick()
        assertEquals(1, stopped)

        state.value = active(notice = ReadAlongNotice.SyncRefused)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-along-notice").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_notice_sync_start_failed)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_notice_dismiss)).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun syncingProgressPillIsGoneAndOnlyFindingPlaceShowsIt() {
        val state =
            mutableStateOf(
                active(
                    syncStatus =
                        BookSyncStatusDto(
                            status = BookSyncStatus.PARTIAL,
                            sttAvailable = true,
                            completedChunks = 2,
                            totalChunks = 4,
                        ),
                    syncPreparing = true,
                ),
            )
        renderBar({ state.value })
        composeRule.onAllNodesWithTag("read-along-status").assertCountEquals(0)

        state.value = active(matching = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-along-status").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.read_along_matching)).assertIsDisplayed()
    }

    @Test
    fun audioAheadNoticeOffersAQuietJumpAction() {
        var jumped = 0
        val state =
            mutableStateOf(
                active(notice = ReadAlongNotice.AudioAhead(500.0, withHours = false)),
            )
        renderBar(
            { state.value },
            ReadAlongActions(onJumpToAheadAudio = { jumped++ }),
        )
        composeRule.onNodeWithText("Audiobook is at 8:20.").assertIsDisplayed()
        composeRule.onNodeWithTag("read-along-jump-audio").performClick()
        assertEquals(1, jumped)
    }

    @Test
    fun pairedAudiobooksKeepsOnlyOtherAudiobooksWithFiles() {
        val ebook =
            audiobookSummary("ebook-1").copy(
                type = BookType.Ebook,
                edition = null,
                duration = null,
                narrator = null,
            )
        val editions =
            listOf(
                audiobookSummary("audio-1"),
                audiobookSummary("audio-2", hasFile = false),
                ebook,
                audiobookSummary("ebook-1"),
            )
        assertEquals(listOf("audio-1"), pairedAudiobooks("ebook-1", editions).map { it.id })
        assertTrue(pairedAudiobooks("ebook-1", emptyList()).isEmpty())
    }

    @Test
    fun listenSheetShowsPairedAudiobookRowsOnlyWithTheFeatureAndAnEdition() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ListenWhileReadingSheet(
                    bookTitle = "Dune",
                    readAloudOffered = true,
                    onReadAloud = {},
                    onDismiss = {},
                    audiobooks = listOf(audiobookSummary("audio-1")),
                    readAlongEnabled = false,
                )
            }
        }
        composeRule.onAllNodes(hasText(strings.getString(R.string.listen_sheet_paired_audiobook_title))).assertCountEquals(0)
        composeRule.onAllNodesWithTag("listen-dialog-audiobook").assertCountEquals(0)
        composeRule.onNodeWithTag("listen-dialog-read-aloud").assertIsDisplayed()
    }

    @Test
    fun listenSheetHidesPairedRowsWithoutAnAudiobookEdition() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ListenWhileReadingSheet(
                    bookTitle = "Dune",
                    readAloudOffered = true,
                    onReadAloud = {},
                    onDismiss = {},
                    audiobooks = emptyList(),
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onAllNodesWithTag("listen-dialog-audiobook").assertCountEquals(0)
        composeRule.onNodeWithTag("listen-dialog-read-aloud").assertIsDisplayed()
    }

    @Test
    fun listenSheetListsPairedAudiobooksFullPlayerAndReadAloud() {
        var chosen: String? = null
        var fullPlayer: String? = null
        var readAloud = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ListenWhileReadingSheet(
                    bookTitle = "Dune",
                    readAloudOffered = true,
                    onReadAloud = { readAloud++ },
                    onDismiss = {},
                    audiobooks =
                        listOf(
                            audiobookSummary("audio-1", title = "Dune", narrator = "Scott Brick"),
                            audiobookSummary("audio-2", title = "Dune", narrator = "Narrator B", edition = null),
                        ),
                    readAlongEnabled = true,
                    onAudiobook = { chosen = it },
                    onOpenFullPlayer = { fullPlayer = it },
                )
            }
        }
        composeRule.onAllNodesWithTag("listen-dialog-audiobook").assertCountEquals(2)
        composeRule
            .onAllNodes(hasText(strings.getString(R.string.listen_sheet_paired_audiobook_title)))
            .assertCountEquals(2)
        composeRule.onNodeWithText("8 h 12 min · Scott Brick · Unabridged").assertIsDisplayed()
        composeRule
            .onAllNodes(hasText(strings.getString(R.string.listen_sheet_paired_audiobook_marks)))
            .assertCountEquals(2)
        composeRule.onNodeWithTag("listen-dialog-full-player").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_full_player_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_full_player_sub)).assertIsDisplayed()
        composeRule.onNodeWithTag("listen-dialog-read-aloud").assertIsDisplayed()

        composeRule.onAllNodesWithTag("listen-dialog-audiobook")[0].performClick()
        assertEquals("audio-1", chosen)
        composeRule.onNodeWithTag("listen-dialog-full-player").performClick()
        assertEquals("audio-1", fullPlayer)
        composeRule.onNodeWithTag("listen-dialog-read-aloud").performClick()
        assertEquals(1, readAloud)
    }

    @Test
    fun listenSheetUsesThePlainMetaWhenTextSyncIsNotOffered() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ListenWhileReadingSheet(
                    bookTitle = "Dune",
                    readAloudOffered = true,
                    onReadAloud = {},
                    onDismiss = {},
                    audiobooks = listOf(audiobookSummary("audio-1")),
                    readAlongEnabled = true,
                    syncsText = false,
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_paired_audiobook_page)).assertIsDisplayed()
        composeRule
            .onAllNodes(hasText(strings.getString(R.string.listen_sheet_paired_audiobook_marks)))
            .assertCountEquals(0)
    }

    private fun epubState(editions: List<BookSummary> = emptyList()): EpubReaderUiState =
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
            editions = editions,
        )

    @Test
    fun onlyOneOfTheTwoReaderBarsShows() {
        val readAlong = active()
        val readAloud = ReadAloudUiState(available = true, status = ReadAloudStatus.Playing)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = readAloud,
                    readAlongState = readAlong,
                )
            }
        }
        composeRule.onNodeWithTag("read-along-bar").assertIsDisplayed()
        composeRule.onAllNodesWithTag("read-aloud-bar").assertCountEquals(0)
    }

    @Test
    fun theReadAloudBarStaysWhenReadAlongIsNotActive() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = ReadAloudUiState(available = true, status = ReadAloudStatus.Playing),
                )
            }
        }
        composeRule.onNodeWithTag("read-aloud-bar").assertIsDisplayed()
        composeRule.onAllNodesWithTag("read-along-bar").assertCountEquals(0)
    }

    @Test
    fun epubBottomBarListenStopsActiveReadAlongAndHidesTopBarMoreWhenOnlyAudiobookPaired() {
        var stopped = 0
        val readAlongActions = ReadAlongActions(onStop = { stopped++ })
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(editions = listOf(audiobookSummary("audio-1"))),
                    actions = EpubReaderActions(),
                    readAloudState = ReadAloudUiState(available = true),
                    readAlongState = active(),
                    readAlongActions = readAlongActions,
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onAllNodesWithTag("reader-listen").assertCountEquals(1)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_more_actions))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("reader-listen").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun epubBottomBarListenStartsReadAloudDirectlyWhenNoAudiobookIsPaired() {
        var readAloud = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = ReadAloudUiState(available = true),
                    readAloudActions = ReadAloudActions(onReadAloud = { readAloud++ }),
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onAllNodesWithTag("reader-listen").assertCountEquals(1)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_more_actions))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("reader-listen").performClick()
        assertEquals(1, readAloud)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.listen_sheet_close))
            .assertDoesNotExist()
    }

    @Test
    fun epubBottomBarListenStopsActiveReadAloud() {
        var stopped = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = ReadAloudUiState(available = true, status = ReadAloudStatus.Playing),
                    readAloudActions = ReadAloudActions(onStop = { stopped++ }),
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_topbar_stop_listening))
            .performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun readAloudBarSwitchesDirectlyToThePairedAudiobook() {
        var along: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(editions = listOf(audiobookSummary("audio-1"))),
                    actions = EpubReaderActions(onListenAlong = { along = it }),
                    readAloudState = ReadAloudUiState(available = true, status = ReadAloudStatus.Playing),
                    readAlongEnabled = true,
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.read_aloud_switch_audiobook))
            .performClick()
        assertEquals("audio-1", along)
    }

    @Test
    fun detachedReadAlongSuppressesLookupBarOnEpubWhileKeepingDetachedPill() {
        val lookup =
            LookupState(
                active =
                    ActiveLookup(
                        status = LookupEntryStatus.Started,
                        media = LookupMedia.Epub,
                        savedPlace = LookupPlace("epubcfi(/6/2!/4/2,/1:0)", 8.0),
                    ),
            )
        var readAlong by mutableStateOf(active(detached = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(editions = listOf(audiobookSummary("audio-1"))).copy(lookup = lookup),
                    actions = EpubReaderActions(),
                    readAlongState = readAlong,
                    readAlongEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag("read-along-detached").assertIsDisplayed()
        composeRule.onAllNodesWithTag("reader-lookup-bar").assertCountEquals(0)
        assertFalse(
            composeRule
                .onAllNodes(hasText(strings.getString(R.string.reader_lookup_looking_up)))
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )

        readAlong = active(detached = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader-lookup-bar").assertIsDisplayed()
    }
}
