package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import page.nostos.app.readaloud.ReadAloudNotice
import page.nostos.app.readaloud.ReadAloudStatus
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.readaloud.ReadAloudVoiceInfo
import page.nostos.app.readaloud.ReadAloudVoiceNote
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.reader.pdf.PdfReaderScreen
import page.nostos.app.ui.reader.pdf.PdfReaderUiState
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ReadAloudUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private val heart = ReadAloudVoiceInfo("af_heart", "Heart", "en-US")
    private val emma = ReadAloudVoiceInfo("bf_emma", "Emma", "en-GB")

    private fun playing(rate: Double = 1.0): ReadAloudUiState =
        ReadAloudUiState(
            available = true,
            status = ReadAloudStatus.Playing,
            rate = rate,
            activeVoiceId = ReadAloudUiState.DEVICE_VOICE,
        )

    private fun renderBar(
        state: () -> ReadAloudUiState,
        actions: ReadAloudActions = ReadAloudActions(),
        resting: Boolean = false,
    ) {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ReadAloudBar(
                    state = state(),
                    actions = actions,
                    resting = resting,
                )
            }
        }
    }

    @Test
    fun barIsHiddenUntilReadingIsActiveOrANoticeIsShown() {
        renderBar({ ReadAloudUiState() })
        composeRule.onAllNodesWithTag("read-aloud-bar").assertCountEquals(0)
        composeRule.onAllNodesWithTag("read-aloud-notice").assertCountEquals(0)
    }

    @Test
    fun transportButtonsDriveTheControllerAndNameTheirActions() {
        var paused = 0
        var resumed = 0
        var previous = 0
        var next = 0
        var stopped = 0
        val state = mutableStateOf(playing())
        renderBar(
            { state.value },
            ReadAloudActions(
                onPause = { paused++ },
                onResume = { resumed++ },
                onPrevious = { previous++ },
                onNext = { next++ },
                onStop = { stopped++ },
            ),
        )

        composeRule.onNodeWithTag("read-aloud-bar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_previous)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_next)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_pause)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_stop)).performClick()
        assertEquals(1, previous)
        assertEquals(1, next)
        assertEquals(1, paused)
        assertEquals(0, resumed)
        assertEquals(1, stopped)

        state.value = playing().copy(status = ReadAloudStatus.Paused)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_resume)).performClick()
        assertEquals(1, resumed)
    }

    @Test
    fun speedMenuListsTheOfferedRatesAndChangesTheRate() {
        var chosen: Double? = null
        renderBar({ playing(rate = 1.0) }, ReadAloudActions(onRate = { chosen = it }))
        val expectedLabel = strings.getString(R.string.read_aloud_speed_label, "1×")
        composeRule.onNodeWithTag("read-aloud-rate").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(expectedLabel).performClick()

        listOf("0.75×", "1×", "1.25×", "1.5×").forEach { label ->
            assertTrue(
                "missing speed $label",
                composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        composeRule.onNodeWithText("1.25×").performClick()
        assertEquals(1.25, chosen!!, 0.0001)
    }

    @Test
    fun voiceMenuShowsNaturalVoicesTheAllowanceNoteAndTheDeviceVoice() {
        var choice: String? = null
        val state =
            playing().copy(
                activeVoiceId = "server",
                voices = listOf(heart, emma),
                managed = true,
                selectedVoice = "bf_emma",
            )
        renderBar({ state }, ReadAloudActions(onVoice = { choice = it }))

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.read_aloud_voice_button, "Emma"))
            .performClick()
        composeRule.onNodeWithText(strings.getString(R.string.read_aloud_natural_voices)).assertIsDisplayed()
        composeRule.onNodeWithText("Heart · American").assertIsDisplayed()
        composeRule.onNodeWithText("Emma · British").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.read_aloud_allowance_note)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.read_aloud_device_voice)).assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.read_aloud_device_voice_hint))
            .assertIsDisplayed()

        composeRule.onNodeWithText(strings.getString(R.string.read_aloud_device_voice)).performClick()
        assertEquals("device", choice)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.read_aloud_voice_button, "Emma"))
            .performClick()
        composeRule.onNodeWithText("Emma · British").performClick()
        assertEquals("bf_emma", choice)
    }

    @Test
    fun voiceMenuExplainsWhyNoNaturalVoiceIsOffered() {
        val state =
            playing().copy(
                voices = listOf(heart),
                selectedVoice = ReadAloudUiState.DEVICE_VOICE,
                voiceNote = ReadAloudVoiceNote.ChooseNaturalVoiceLanguage,
            )
        renderBar({ state })
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.read_aloud_voice_button, "Device"))
            .performClick()
        composeRule
            .onNodeWithText(strings.getString(R.string.read_aloud_note_choose_language))
            .assertIsDisplayed()
    }

    @Config(qualifiers = "w600dp-h900dp-mdpi")
    @Test
    fun wideBarNamesTheVoiceBesideTheTransport() {
        val state =
            playing().copy(
                activeVoiceId = "server",
                voices = listOf(heart, emma),
                selectedVoice = "bf_emma",
            )
        renderBar({ state })
        composeRule.onNodeWithText("Emma").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.read_aloud_voice_button, "Emma"))
            .assertIsDisplayed()
    }

    @Test
    fun noticeLineShowsWhyReadingStoppedOrChangedVoiceAndCanBeDismissed() {
        var dismissed = 0
        val state =
            ReadAloudUiState(
                status = ReadAloudStatus.Playing,
                notice = ReadAloudNotice.UsingDeviceVoice("ai_usage_limit_reached"),
            )
        renderBar({ state }, ReadAloudActions(onDismissNotice = { dismissed++ }))

        composeRule.onNodeWithTag("read-aloud-notice").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.read_aloud_notice_fallback_allowance))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.read_aloud_notice_dismiss)).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun restingPutsTheTransportAwayButKeepsANotice() {
        val state =
            ReadAloudUiState(
                status = ReadAloudStatus.Playing,
                notice = ReadAloudNotice.NothingToRead,
            )
        renderBar({ state }, resting = true)
        composeRule.onAllNodesWithTag("read-aloud-bar").assertCountEquals(0)
        composeRule
            .onNodeWithText(strings.getString(R.string.read_aloud_notice_nothing))
            .assertIsDisplayed()
    }

    @Test
    fun noticeAndVoiceNoteMappingsUseTheWebsWording() {
        assertEquals(R.string.read_aloud_notice_nothing, readAloudNoticeRes(ReadAloudNotice.NothingToRead))
        assertEquals(R.string.read_aloud_notice_unavailable, readAloudNoticeRes(ReadAloudNotice.Unavailable))
        assertEquals(
            R.string.read_aloud_notice_fallback_allowance,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice("ai_usage_limit_reached")),
        )
        assertEquals(
            R.string.read_aloud_notice_fallback_plan,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice("ai_access_denied")),
        )
        assertEquals(
            R.string.read_aloud_notice_fallback_plan,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice("read_aloud_access_denied")),
        )
        assertEquals(
            R.string.read_aloud_notice_fallback_language,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice("read_aloud_unsupported_language")),
        )
        assertEquals(
            R.string.read_aloud_notice_fallback_unavailable,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice("read_aloud_disabled")),
        )
        assertEquals(
            R.string.read_aloud_notice_fallback_unavailable,
            readAloudNoticeRes(ReadAloudNotice.UsingDeviceVoice(null)),
        )

        assertEquals(R.string.read_aloud_note_plan, readAloudVoiceNoteRes(ReadAloudVoiceNote.PlanExcludesNaturalVoices))
        assertEquals(R.string.read_aloud_note_language, readAloudVoiceNoteRes(ReadAloudVoiceNote.NoNaturalVoiceForLanguage))
        assertEquals(R.string.read_aloud_note_unavailable, readAloudVoiceNoteRes(ReadAloudVoiceNote.NaturalVoiceUnavailable))
        assertEquals(R.string.read_aloud_note_no_server, readAloudVoiceNoteRes(ReadAloudVoiceNote.NoSpeechServer))
        assertEquals(
            R.string.read_aloud_note_choose_language,
            readAloudVoiceNoteRes(ReadAloudVoiceNote.ChooseNaturalVoiceLanguage),
        )

        assertEquals("1", formatReadAloudRateNumber(1.0))
        assertEquals("0.75", formatReadAloudRateNumber(0.75))
        assertEquals("1.25", formatReadAloudRateNumber(1.25))
        assertEquals("1.5", formatReadAloudRateNumber(1.5))
    }

    @Test
    fun listenWhileReadingSheetOffersOnlyTheReadAloudRow() {
        var readAloud = 0
        var dismissed = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                ListenWhileReadingSheet(
                    bookTitle = "Moby-Dick",
                    readAloudOffered = true,
                    onReadAloud = { readAloud++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Moby-Dick").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_read_aloud_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_read_aloud_meta)).assertIsDisplayed()
        composeRule.onAllNodes(hasText("Paired audiobook")).assertCountEquals(0)
        composeRule.onNodeWithTag("listen-dialog-read-aloud").performClick()
        assertEquals(1, readAloud)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.listen_sheet_close))
            .performClick()
        assertEquals(1, dismissed)
    }

    private fun epubState(): EpubReaderUiState =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            bookAuthor = "Herman Melville",
            localPath = "/books/moby.epub",
            startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0),
            preferences = ReaderPreferences(),
            percent = 8.0,
            chromeVisible = true,
            topics = SampleData.topics,
        )

    @Test
    fun epubReaderMenuOffersListenWhileReadingAndOpensTheSheet() {
        var started = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = ReadAloudUiState(available = true),
                    readAloudActions = ReadAloudActions(onReadAloud = { started++ }),
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_listen_section)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_listen)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.listen_sheet_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("listen-dialog-read-aloud").performClick()
        assertEquals(1, started)
        composeRule.onAllNodesWithTag("listen-dialog-read-aloud").assertCountEquals(0)
    }

    @Test
    fun epubReaderMenuStopsReadingAloudWhileItIsActive() {
        var stopped = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                    readAloudState = playing(),
                    readAloudActions = ReadAloudActions(onStop = { stopped++ }),
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_stop_read_aloud)).performClick()
        assertEquals(1, stopped)
        composeRule.onNodeWithTag("read-aloud-bar").assertIsDisplayed()
    }

    @Test
    fun pdfReaderMenuOffersListenWhileReadingAndShowsTheBarWhenActive() {
        var started = 0
        val state = mutableStateOf(ReadAloudUiState(available = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                PdfReaderScreen(
                    state =
                        PdfReaderUiState(
                            bookId = "book-1",
                            title = "Report 911",
                            pdfPath = "/tmp/report.pdf",
                            contentReady = true,
                            webReady = true,
                            numPages = 10,
                            initialPage = 3,
                            currentPage = 3,
                        ),
                    webViewSupported = true,
                    readAloudState = state.value,
                    readAloudActions = ReadAloudActions(onReadAloud = { started++ }),
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.pdf_more_actions)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_listen_section)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_listen)).performClick()
        composeRule.onNodeWithTag("listen-dialog-read-aloud").performClick()
        assertEquals(1, started)

        state.value = playing()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("read-aloud-bar").assertIsDisplayed()
    }
}
