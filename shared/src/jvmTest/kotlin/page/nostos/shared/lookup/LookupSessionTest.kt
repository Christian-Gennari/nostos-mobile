package page.nostos.shared.lookup

import page.nostos.shared.repository.ReadingStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LookupSessionTest {
    private val saved = LookupPlace(locator = "epubcfi(/6/10!/4/4,/1:0)", percent = 30.0)
    private val other = LookupPlace(locator = "epubcfi(/6/12!/4/4,/1:0)", percent = 55.0)

    @Test
    fun normalOpenDoesNotEnterLookupButLookupIntentDoes() {
        val session = LookupSession()
        val normal =
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Epub,
                    intent = LookupIntent.Continue,
                    savedPlace = saved,
                ),
            )
        assertNull(normal.active)
        assertTrue(session.canSaveProgress())

        val fromNote =
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Epub,
                    intent = LookupIntent.Lookup,
                    savedPlace = saved,
                ),
            )
        val active = assertNotNull(fromNote.active)
        assertEquals(LookupEntryStatus.Started, active.status)
        assertEquals(saved, active.savedPlace)
        assertFalse(session.canSaveProgress())
    }

    @Test
    fun openingAFinishedEditionOrWorkEntersFinishedLookup() {
        val session = LookupSession()
        val editionFinished =
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Epub,
                    intent = LookupIntent.Continue,
                    savedPlace = saved,
                    editionFinished = true,
                ),
            )
        assertEquals(LookupEntryStatus.Finished, editionFinished.active?.status)

        val workFinished =
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Audiobook,
                    intent = LookupIntent.Continue,
                    savedPlace = LookupPlace("audio:120", 10.0, 120.0),
                    workFinished = true,
                ),
            )
        assertEquals(LookupEntryStatus.Finished, workFinished.active?.status)
        assertFalse(session.canSaveProgress())
    }

    @Test
    fun unstartedDirectOpenJumpsAreNormalReadingButNoteOpenIsNotStartedLookup() {
        val direct = LookupSession()
        direct.open(
            LookupOpenRequest(
                media = LookupMedia.Epub,
                intent = LookupIntent.Continue,
                savedPlace = null,
            ),
        )
        direct.onJump(LookupJump.Toc, LookupMedia.Epub, savedPlace = null)
        assertNull(direct.state.active)
        assertTrue(direct.canSaveProgress())

        val fromNote = LookupSession()
        fromNote.open(
            LookupOpenRequest(
                media = LookupMedia.Pdf,
                intent = LookupIntent.Lookup,
                savedPlace = null,
            ),
        )
        val active = assertNotNull(fromNote.state.active)
        assertEquals(LookupEntryStatus.NotStarted, active.status)
        assertNull(active.savedPlace)
        assertFalse(fromNote.canSaveProgress())
    }

    @Test
    fun inReaderJumpsOnAStartedBookPreserveTheOriginalSavedPlaceAcrossRepeatedJumps() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, savedPlace = saved))
        session.onJump(LookupJump.Toc, LookupMedia.Epub, savedPlace = saved)
        val first = assertNotNull(session.state.active)
        assertEquals(LookupEntryStatus.Started, first.status)
        assertEquals(saved, first.savedPlace)

        session.onJumpLanded(other)
        session.onJump(
            LookupJump.Search,
            LookupMedia.Epub,
            savedPlace = LookupPlace("epubcfi(/6/24!/4/2,/1:0)", 90.0),
        )
        val second = assertNotNull(session.state.active)
        assertEquals(saved, second.savedPlace, "repeated jumps keep the original saved place")
        assertFalse(session.canSaveProgress())
    }

    @Test
    fun audiobookScrubAndChapterJumpsStayNormalButAnAudioNoteEntersLookup() {
        val session = LookupSession()
        val place = LookupPlace("audio:120", 10.0, 120.0)
        session.open(
            LookupOpenRequest(
                media = LookupMedia.Audiobook,
                intent = LookupIntent.Continue,
                savedPlace = place,
            ),
        )
        session.onJump(LookupJump.PageJump, LookupMedia.Audiobook, savedPlace = place)
        session.onJump(LookupJump.Toc, LookupMedia.Audiobook, savedPlace = place)
        assertNull(session.state.active)

        session.onJump(LookupJump.Note, LookupMedia.Audiobook, savedPlace = place)
        val active = assertNotNull(session.state.active)
        assertEquals(LookupMedia.Audiobook, active.media)
        assertEquals(place, active.savedPlace)
    }

    @Test
    fun switchingFromAnEbookLookupKeepsLookupMode() {
        val session = LookupSession()
        val audioPlace = LookupPlace("audio:300", 20.0, 300.0)
        val state =
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Audiobook,
                    intent = LookupIntent.Continue,
                    savedPlace = audioPlace,
                    fromLookupEdition = true,
                ),
            )
        assertEquals(LookupEntryStatus.Started, state.active?.status)
        assertFalse(session.canSaveProgress())
    }

    @Test
    fun goBackRestoresTheSavedPlaceAndWritesNoProgress() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        val effect = session.goBack()
        val closed = assertIs<LookupEffect.Closed>(effect)
        assertEquals(saved, closed.restore)
        assertFalse(closed.recordResumeOffer)
        assertNull(session.state.active)
        assertTrue(session.canSaveProgress())
    }

    @Test
    fun readFromHereCommitsAndUndoRestoresThePreviousPlace() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        session.onJumpLanded(other)
        val effect = session.readFromHere(other)
        val commit = assertIs<LookupEffect.CommitPlace>(effect)
        assertEquals(other, commit.place)
        assertFalse(commit.reopen)
        assertNull(session.state.active)
        assertTrue(session.canSaveProgress())
        assertEquals(saved, session.state.moveUndo?.previousPlace)

        val undo = assertIs<LookupEffect.RestorePlace>(session.undoMove())
        assertEquals(saved, undo.place)
        assertNull(session.state.moveUndo)
    }

    @Test
    fun undoRestoresPriorReadingStatusFinishedDateAndReopenFlag() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        session.onJumpLanded(other)
        session.readFromHere(
            currentPlace = other,
            previousReadingStatus = ReadingStatus.Reading,
            previousFinishedAtMillis = 1_234L,
            previousReopenPending = true,
        )
        val undo = assertNotNull(session.state.moveUndo)
        assertEquals(ReadingStatus.Reading, undo.readingStatus)
        assertEquals(1_234L, undo.finishedAtMillis)
        assertTrue(undo.reopenPending)

        val restored = assertIs<LookupEffect.RestorePlace>(session.undoMove())
        assertEquals(saved, restored.place)
        assertEquals(ReadingStatus.Reading, restored.readingStatus)
        assertEquals(1_234L, restored.finishedAtMillis)
        assertTrue(restored.reopenPending)
    }

    @Test
    fun undoOnANotStartedBookRestoresNoPlaceAndNotStartedStatus() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = null))
        assertEquals(LookupEntryStatus.NotStarted, session.state.active?.status)
        session.readFromHere(
            currentPlace = other,
            previousReadingStatus = ReadingStatus.Unread,
            previousFinishedAtMillis = null,
            previousReopenPending = false,
        )
        val restored = assertIs<LookupEffect.RestorePlace>(session.undoMove())
        assertNull(restored.place)
        assertEquals(ReadingStatus.Unread, restored.readingStatus)
        assertNull(restored.finishedAtMillis)
        assertFalse(restored.reopenPending)
    }

    @Test
    fun autoReturnEndsLookupOnlyOnASinglePageTurnLandingOnTheSavedPlace() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        session.onJump(LookupJump.Toc, LookupMedia.Epub, savedPlace = saved)
        session.onJumpLanded(saved)
        assertNotNull(session.state.active, "a jump landing on the saved place never auto-exits")

        session.onPageTurn(LookupPageTurn.Previous, other)
        assertNotNull(session.state.active)
        session.onPageTurn(LookupPageTurn.Next, saved)
        assertNull(session.state.active)
        assertTrue(session.canSaveProgress())
        assertNull(session.state.moveUndo)
    }

    @Test
    fun fiveTurnsOneWayEmphasizeReadFromHereAndClosingRecordsAOnceOnlyOffer() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        repeat(4) { index ->
            session.onPageTurn(
                LookupPageTurn.Next,
                LookupPlace("epubcfi(/6/${4 + index}!/4/2,/1:0)", 40.0 + index),
            )
            assertFalse(session.state.emphasizesReadFromHere)
        }
        // A turn in the other direction resets the streak.
        session.onPageTurn(LookupPageTurn.Previous, LookupPlace("epubcfi(/6/10!/4/2,/1:0)", 39.0))
        assertFalse(session.state.emphasizesReadFromHere)
        repeat(5) { index ->
            session.onPageTurn(
                LookupPageTurn.Next,
                LookupPlace("epubcfi(/6/${12 + index}!/4/2,/1:0)", 41.0 + index),
            )
        }
        assertTrue(session.state.emphasizesReadFromHere)

        assertTrue(session.closeWithoutActing(), "closing after sustained reading records the resume offer")
        assertNull(session.state.active)

        // Next open shows the once-only local offer at the saved place.
        session.open(LookupOpenRequest(media = LookupMedia.Epub, savedPlace = saved))
        session.showResumeOffer(available = true)
        assertTrue(session.state.resumeOfferVisible)
        assertTrue(session.dismissResumeOffer())
        assertFalse(session.state.resumeOfferVisible)
        session.showResumeOffer(available = false)
        assertFalse(session.state.resumeOfferVisible)
    }

    @Test
    fun goBackAfterSustainedReadingRecordsTheResumeOffer() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, intent = LookupIntent.Lookup, savedPlace = saved))
        repeat(5) { index ->
            session.onPageTurn(
                LookupPageTurn.Next,
                LookupPlace("epubcfi(/6/${12 + index}!/4/2,/1:0)", 50.0 + index),
            )
        }
        val effect = assertIs<LookupEffect.Closed>(session.goBack())
        assertTrue(effect.recordResumeOffer)
        assertEquals(saved, effect.restore)
    }

    @Test
    fun twoMinutesOfActiveAudiobookPlaybackEmphasizeAndPausedTimeDoesNotCount() {
        val place = LookupPlace("audio:120", 10.0, 120.0)
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Audiobook, intent = LookupIntent.Lookup, savedPlace = place))
        session.onPlaybackAdvanced(60_000)
        assertFalse(session.state.emphasizesReadFromHere)
        session.onPlaybackAdvanced(0)
        assertFalse(session.state.emphasizesReadFromHere)
        session.onPlaybackAdvanced(59_999)
        assertFalse(session.state.emphasizesReadFromHere)
        session.onPlaybackAdvanced(1)
        assertTrue(session.state.emphasizesReadFromHere)
        assertTrue(session.closeWithoutActing())
    }

    @Test
    fun readAgainRequiresExplicitConfirmationAndReopensFinishedBook() {
        val session = LookupSession()
        val place = LookupPlace("epubcfi(/6/2!/4/2,/1:0)", 0.0)
        session.open(
            LookupOpenRequest(
                media = LookupMedia.Epub,
                savedPlace = saved,
                editionFinished = true,
            ),
        )
        assertIs<LookupEffect.None>(session.confirmReadAgain(place), "confirmation is required")

        session.requestReadAgain()
        assertTrue(session.state.readAgainConfirmPending)
        session.cancelReadAgain()
        assertFalse(session.state.readAgainConfirmPending)
        assertIs<LookupEffect.None>(session.confirmReadAgain(place))

        session.requestReadAgain()
        val effect = assertIs<LookupEffect.CommitPlace>(session.confirmReadAgain(place))
        assertEquals(place, effect.place)
        assertTrue(effect.reopen)
        assertNull(session.state.active)
        assertTrue(session.canSaveProgress())
    }

    @Test
    fun readAlongDetachedEntersLookupAndReturnToAudioOrPlayFromHereEndsIt() {
        val session = LookupSession()
        session.open(LookupOpenRequest(media = LookupMedia.Epub, savedPlace = saved))
        session.onReadAlongDetached(saved)
        assertEquals(LookupEntryStatus.Started, session.state.active?.status)
        assertTrue(session.state.active?.fromReadAlongDetached == true)
        assertFalse(session.canSaveProgress())
        session.returnToAudio()
        assertNull(session.state.active)
        assertTrue(session.canSaveProgress())

        session.onReadAlongDetached(saved)
        val commit = assertIs<LookupEffect.CommitPlace>(session.readFromHere(other))
        assertEquals(other, commit.place)
        assertNull(session.state.active)
    }
}
