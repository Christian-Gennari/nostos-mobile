package page.nostos.shared.store

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CaptureAnchorTest {
    @Test
    fun oldPageAnchorStillReadsAndSyncsAsPhysicalPage(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000041"
            server.addBook(FakeBook(id = bookId, title = "Paper Book", type = "physical"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            val annotationId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "A quote",
                        content = "A note",
                        sourceAnchorKind = "page",
                        sourceAnchorValue = "12",
                    ),
                )
            val local = device.annotations.get(annotationId)!!
            assertEquals("page", local.sourceAnchorKind)
            assertEquals(PlacedState.Placed, local.placedState)

            assertIs<SyncResult.Success>(device.engine.syncNow())
            val serverNote = server.notesSnapshot().single { it.id == annotationId }
            assertEquals("physical_page", serverNote.sourceAnchorKind)
            assertEquals("12", serverNote.sourceAnchorValue)
            val afterSync = device.annotations.get(annotationId)!!
            assertEquals("physical_page", afterSync.sourceAnchorKind)
            assertEquals(PlacedState.Placed, afterSync.placedState)
            device.close()
        }
}
