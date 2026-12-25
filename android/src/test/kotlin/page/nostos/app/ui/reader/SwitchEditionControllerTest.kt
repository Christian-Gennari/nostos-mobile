package page.nostos.app.ui.reader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus

private fun summary(
    id: String,
    type: BookType = BookType.Ebook,
    format: String? = "epub",
    hasFile: Boolean = true,
    edition: String? = null,
    progress: Double = 0.0,
) = BookSummary(
    id = id,
    workId = "work-1",
    type = type,
    title = "Middlemarch",
    author = "George Eliot",
    series = null,
    coverVersion = null,
    hasFile = hasFile,
    readingStatus = ReadingStatus.Unread,
    progressPercent = progress,
    location = null,
    lastReadAtMillis = null,
    favourite = false,
    rating = 0,
    format = format,
    edition = edition,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SwitchEditionControllerTest {
    @Test
    fun listsOtherEditionsWithFilesAndTheirPromises() {
        val editions =
            listOf(
                summary("current", progress = 50.0),
                summary("audio", type = BookType.Audiobook, format = "audiobook", edition = "Audible", progress = 31.4),
                summary("pdf", format = "pdf", progress = 0.0),
                summary("no-file", hasFile = false),
                summary("other-epub", format = "epub", progress = 100.0),
            )
        val targets = switchEditionTargets("current", editions)

        assertEquals(listOf("audio", "pdf", "other-epub"), targets.map { it.id })
        assertEquals(SwitchEditionKind.Audiobook, targets[0].kind)
        assertEquals("Audible", targets[0].subtitle)
        assertEquals(31, targets[0].progressPercent)
        assertEquals(SwitchEditionKind.Pdf, targets[1].kind)
        assertNull(targets[1].progressPercent)
        assertEquals(SwitchEditionKind.Epub, targets[2].kind)

        assertEquals(SwitchRowMeta.OpensWhereLeft(31), switchRowMeta(targets[0], busy = false))
        assertEquals(SwitchRowMeta.OpensAtBeginning, switchRowMeta(targets[1], busy = false))
        assertEquals(SwitchRowMeta.FindingPlace, switchRowMeta(targets[0], busy = true))

        val sameSentence = switchEditionTargets("current", editions) { true }
        assertEquals(SwitchRowMeta.StartsWherePageBegins, switchRowMeta(sameSentence[0], busy = false))
        assertEquals(SwitchRowMeta.OpensAtPageHearing, switchRowMeta(sameSentence[1], busy = false))
        assertEquals(SwitchRowMeta.OpensAtSentenceHearing, switchRowMeta(sameSentence[2], busy = false))
    }

    @Test
    fun showsTheBusyRowTurnsSlowAfterTenSecondsAndKeepsTheOutcomeAgainstTheRow() =
        runTest {
            val controller = SwitchEditionController(backgroundScope)
            val gate = CompletableDeferred<SwitchEditionOutcome>()

            controller.choose("audio") { gate.await() }
            runCurrent()
            assertEquals("audio", controller.state.value.busyTargetId)
            assertFalse(controller.state.value.slow)

            advanceTimeBy(SwitchEditionController.SLOW_AFTER_MILLIS - 1)
            runCurrent()
            assertFalse(controller.state.value.slow)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(controller.state.value.slow)

            gate.complete(SwitchEditionOutcome.PlaceNotFound)
            runCurrent()
            assertNull(controller.state.value.busyTargetId)
            assertFalse(controller.state.value.slow)
            val declined = controller.state.value.declined!!
            assertEquals("audio", declined.targetId)
            assertEquals(SwitchEditionMessage.ExactPlace, declined.message)
            assertNull(declined.approximateSeconds)
        }

    @Test
    fun mapsEveryOutcomeToTheWebsStates() =
        runTest {
            val controller = SwitchEditionController(backgroundScope)

            controller.choose("a") { SwitchEditionOutcome.Opened }
            runCurrent()
            assertTrue(controller.state.value.opened)
            controller.reset()

            controller.choose("a") { SwitchEditionOutcome.WrongPlaceFound(120.0) }
            runCurrent()
            assertEquals(
                SwitchDeclinedState("a", SwitchEditionMessage.Sentence, 120.0),
                controller.state.value.declined,
            )

            controller.choose("a") { SwitchEditionOutcome.Unavailable }
            runCurrent()
            assertTrue(controller.state.value.unavailable)

            controller.choose("a") { SwitchEditionOutcome.RateLimited }
            runCurrent()
            assertEquals(SwitchErrorState("a", SwitchEditionErrorKind.RateLimited), controller.state.value.error)

            controller.choose("a") { SwitchEditionOutcome.Failed }
            runCurrent()
            assertEquals(SwitchErrorState("a", SwitchEditionErrorKind.Generic), controller.state.value.error)

            controller.choose("a") { SwitchEditionOutcome.OpenFailed }
            runCurrent()
            assertEquals(SwitchErrorState("a", SwitchEditionErrorKind.OpenFailed), controller.state.value.error)

            controller.choose("a") { throw IllegalStateException("boom") }
            runCurrent()
            assertEquals(SwitchErrorState("a", SwitchEditionErrorKind.Generic), controller.state.value.error)
        }

    @Test
    fun stopWaitingCancelsTheSearchAndOpensWhereLeft() =
        runTest {
            val controller = SwitchEditionController(backgroundScope)
            val gate = CompletableDeferred<SwitchEditionOutcome>()
            controller.choose("audio") { gate.await() }
            runCurrent()
            advanceTimeBy(SwitchEditionController.SLOW_AFTER_MILLIS)
            runCurrent()
            assertTrue(controller.state.value.slow)

            var opened: String? = null
            controller.stopWaitingAndOpen("audio") { opened = it }
            runCurrent()

            assertEquals("audio", opened)
            assertNull(controller.state.value.busyTargetId)
            assertTrue(controller.state.value.opened)
            assertEquals(SwitchEditionOutcome.Opened, SwitchEditionOutcome.Opened)
        }

    @Test
    fun openingWhereLeftOrApproximatelyOpensAndCloses() =
        runTest {
            val controller = SwitchEditionController(backgroundScope)
            var opened: String? = null
            controller.openWhereLeft("pdf") { opened = it }
            assertTrue(controller.state.value.opened)
            assertEquals("pdf", opened)
            controller.reset()

            controller.choose("a") { SwitchEditionOutcome.WrongPlaceFound(90.0) }
            runCurrent()
            var approximate: Pair<String, Double>? = null
            controller.openApproximate { id, seconds -> approximate = id to seconds }
            assertEquals("a" to 90.0, approximate)
            assertTrue(controller.state.value.opened)
        }

    @Test
    fun ignoresASecondChoiceWhileOneIsBusy() =
        runTest {
            val controller = SwitchEditionController(backgroundScope)
            val gate = CompletableDeferred<SwitchEditionOutcome>()
            var calls = 0
            controller.choose("a") {
                calls++
                gate.await()
            }
            runCurrent()
            controller.choose("b") {
                calls++
                SwitchEditionOutcome.Opened
            }
            runCurrent()
            assertEquals("a", controller.state.value.busyTargetId)
            gate.complete(SwitchEditionOutcome.Opened)
            runCurrent()
            assertEquals(1, calls)
            assertTrue(controller.state.value.opened)
        }
}
