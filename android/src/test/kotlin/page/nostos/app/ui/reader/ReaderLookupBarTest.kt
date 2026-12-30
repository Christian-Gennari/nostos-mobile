package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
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
import page.nostos.app.readalong.ReadAlongNotice
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.lookup.ActiveLookup
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupState
import page.nostos.shared.lookup.PlaceMovedUndo

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h780dp-mdpi", application = Application::class)
class ReaderLookupBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun render(
        lookup: LookupState,
        actions: ReaderLookupActions = ReaderLookupActions(),
        theme: ThemeMode = ThemeMode.Light,
    ) {
        composeRule.setContent {
            TestScreenshotSurface(theme) {
                ReaderLookupBar(lookup = lookup, actions = actions)
                ReaderReadAgainDialog(
                    visible = lookup.readAgainConfirmPending,
                    onConfirm = actions.onConfirmReadAgain,
                    onDismiss = actions.onCancelReadAgain,
                )
            }
        }
    }

    @Test
    fun onlyALookupThatGuardsAPlaceStaysWithoutTheControls() {
        fun state(status: LookupEntryStatus) =
            LookupState(
                active =
                    ActiveLookup(
                        status = status,
                        media = LookupMedia.Epub,
                        savedPlace = LookupPlace("epubcfi(/6/2)", 12.0),
                    ),
            )
        assertTrue(state(LookupEntryStatus.Started).showsBar(controlsVisible = false))
        assertFalse(state(LookupEntryStatus.Finished).showsBar(controlsVisible = false))
        assertTrue(state(LookupEntryStatus.Finished).showsBar(controlsVisible = true))
        assertFalse(LookupState().showsBar(controlsVisible = true))
    }

    @Test
    fun startedLookupShowsGoBackAndReadFromHereAndChromeHiddenDoesNotHideIt() {
        var back = 0
        var read = 0
        render(
            LookupState(
                active =
                    ActiveLookup(
                        status = LookupEntryStatus.Started,
                        media = LookupMedia.Epub,
                        savedPlace = LookupPlace("epubcfi(/6/2)", 12.0),
                    ),
            ),
            ReaderLookupActions(onGoBack = { back++ }, onReadFromHere = { read++ }),
        )
        composeRule.onNodeWithTag("reader-lookup-bar").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_go_back)).assertIsDisplayed()
        composeRule.onNodeWithTag("reader-lookup-go-back").performClick()
        composeRule.onNodeWithTag("reader-lookup-read-from-here").performClick()
        assertEquals(1, back)
        assertEquals(1, read)
    }

    @Test
    fun finishedLookupShowsReadAgainAndDialogRequiresExplicitConfirm() {
        var requested = 0
        var confirmed = 0
        var cancelled = 0
        var state by
            mutableStateOf(
                LookupState(
                    active =
                        ActiveLookup(
                            status = LookupEntryStatus.Finished,
                            media = LookupMedia.Epub,
                            savedPlace = LookupPlace("epubcfi(/6/2)", 100.0),
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                ReaderLookupBar(
                    lookup = state,
                    actions =
                        ReaderLookupActions(
                            onRequestReadAgain = {
                                requested++
                                state = state.copy(readAgainConfirmPending = true)
                            },
                            onConfirmReadAgain = {
                                confirmed++
                                state = state.copy(readAgainConfirmPending = false)
                            },
                            onCancelReadAgain = {
                                cancelled++
                                state = state.copy(readAgainConfirmPending = false)
                            },
                        ),
                )
                ReaderReadAgainDialog(
                    visible = state.readAgainConfirmPending,
                    onConfirm = {
                        confirmed++
                        state = state.copy(readAgainConfirmPending = false)
                    },
                    onDismiss = {
                        cancelled++
                        state = state.copy(readAgainConfirmPending = false)
                    },
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_finished)).assertIsDisplayed()
        composeRule.onNodeWithTag("reader-lookup-read-again").performClick()
        composeRule.waitForIdle()
        assertEquals(1, requested)
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_read_again_title)).assertIsDisplayed()
        assertEquals(0, confirmed)
        assertEquals(0, cancelled)
    }

    @Test
    fun notStartedAndMovedUndoAndResumeOfferRenderTheirOwnChoices() {
        var read = 0
        var undo = 0
        var continueOffer = 0
        var dismissOffer = 0
        composeRule.setContent {
            TestScreenshotSurface {
                androidx.compose.foundation.layout.Column {
                    ReaderLookupBar(
                        lookup =
                            LookupState(
                                active =
                                    ActiveLookup(
                                        status = LookupEntryStatus.NotStarted,
                                        media = LookupMedia.Pdf,
                                        savedPlace = null,
                                    ),
                            ),
                        actions = ReaderLookupActions(onReadFromHere = { read++ }),
                    )
                    ReaderLookupBar(
                        lookup = LookupState(moveUndo = PlaceMovedUndo(LookupPlace("{\"pageNumber\":4}", 40.0))),
                        actions = ReaderLookupActions(onUndo = { undo++ }),
                    )
                    ReaderLookupBar(
                        lookup = LookupState(resumeOfferVisible = true),
                        actions =
                            ReaderLookupActions(
                                onContinueResumeOffer = { continueOffer++ },
                                onDismissResumeOffer = { dismissOffer++ },
                            ),
                    )
                }
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_not_started)).assertIsDisplayed()
        composeRule.onNodeWithTag("reader-lookup-read-from-here").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_place_moved)).assertIsDisplayed()
        composeRule.onNodeWithTag("reader-lookup-undo").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_lookup_resume_offer)).assertIsDisplayed()
        composeRule.onNodeWithTag("reader-lookup-continue").performClick()
        composeRule.onNodeWithTag("reader-lookup-dismiss").performClick()
        composeRule.waitForIdle()
        assertEquals(1, read)
        assertEquals(1, undo)
        assertEquals(1, continueOffer)
        assertEquals(1, dismissOffer)
    }

    @Test
    fun placeMovedGoesAwayByItselfAfterAFewSeconds() {
        var dismissed = 0
        var state by mutableStateOf(LookupState(moveUndo = PlaceMovedUndo(LookupPlace("epubcfi(/6/2)", 12.0))))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TestScreenshotSurface {
                ReaderLookupBar(
                    lookup = state,
                    actions =
                        ReaderLookupActions(
                            onDismissUndo = {
                                dismissed++
                                state = state.copy(moveUndo = null)
                            },
                        ),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(ReaderSizes.LOOKUP_UNDO_MS - 500L)
        composeRule.onNodeWithTag("reader-lookup-moved").assertIsDisplayed()
        assertEquals(0, dismissed)

        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.onNodeWithTag("reader-lookup-moved").assertDoesNotExist()
        assertEquals(1, dismissed)
    }

    @Test
    fun anOldMoveRunsOutBehindANewLookup() {
        val active =
            ActiveLookup(
                status = LookupEntryStatus.Started,
                media = LookupMedia.Epub,
                savedPlace = LookupPlace("epubcfi(/6/4)", 20.0),
            )
        var state by mutableStateOf(LookupState(moveUndo = PlaceMovedUndo(LookupPlace("epubcfi(/6/2)", 12.0))))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TestScreenshotSurface {
                ReaderLookupBar(
                    lookup = state,
                    actions = ReaderLookupActions(onDismissUndo = { state = state.copy(moveUndo = null) }),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        state = state.copy(active = active)
        composeRule.mainClock.advanceTimeBy(ReaderSizes.LOOKUP_UNDO_MS)
        composeRule.onNodeWithTag("reader-lookup-bar").assertIsDisplayed()

        state = state.copy(active = null)
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.onNodeWithTag("reader-lookup-moved").assertDoesNotExist()
    }

    @Test
    fun theBarWaitsWhileTheAudioBarShowsACardOfItsOwn() {
        val listening = ReadAlongUiState(active = true)
        assertFalse(listening.needsRoom())
        assertTrue(listening.copy(detached = true).needsRoom())
        assertTrue(listening.copy(loadError = true).needsRoom())
        assertTrue(listening.copy(notice = ReadAlongNotice.TextPreparing).needsRoom())
        assertFalse(ReadAlongUiState(notice = ReadAlongNotice.TextPreparing).needsRoom())
    }
}
