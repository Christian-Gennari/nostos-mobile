package page.nostos.app.ui.capture

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.data.BookFileMetadata
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.ReadyBookFile
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.StagedSharedFile
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData

@OptIn(ExperimentalCoroutinesApi::class)
class AddFileBookViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val notes =
        SampleData.summaries.first().copy(id = "notes-ebook", title = "Notes from Underground", author = "Fyodor Dostoevsky")

    private inner class Fixture(
        fileName: String = "Fyodor Dostoevsky - Notes from Underground.m4b",
        kind: SharedFileKind = SharedFileKind.M4b,
        private val canAddEdition: Boolean = true,
        private val readable: Boolean = true,
    ) {
        val file =
            ReadyBookFile(
                staged = StagedSharedFile("/staged", fileName, kind, 10, "sha"),
                details = BookMetadataReader.suggestedDetails(BookFileMetadata(), fileName),
            )
        val books = MutableStateFlow(listOf(notes))
        val added = mutableListOf<FileBookDraft>()
        var discarded = 0
        var addFails = false
        val copied = CompletableDeferred<Unit>()

        fun create() =
            AddFileBookViewModel(
                prepare = {
                    copied.await()
                    file.takeIf { readable }
                },
                observeBooks = { books },
                observeCanAddEdition = { flowOf(canAddEdition) },
                add = { _, draft ->
                    if (addFails) error("disk full")
                    added += draft
                    "local-1"
                },
                discard = { discarded += 1 },
            )
    }

    @Test
    fun anAudiobookOfABookInTheLibraryIsAddedOnceAsItsEdition(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            assertTrue(viewModel.state.value.preparing)
            fixture.copied.complete(Unit)
            runCurrent()

            val ready = viewModel.state.value
            assertEquals("Notes from Underground", ready.title)
            assertEquals("Fyodor Dostoevsky", ready.author)
            assertEquals("notes-ebook", ready.existing?.id)
            assertFalse(ready.asksForIsbn)

            viewModel.save()
            viewModel.save()
            runCurrent()
            assertEquals(
                listOf(FileBookDraft("Notes from Underground", "Fyodor Dostoevsky", null, "notes-ebook")),
                fixture.added,
            )
            assertEquals("local-1", viewModel.state.value.addedBookId)
        }

    @Test
    fun theLibrarySettlesAFileNamedTitleFirst(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(fileName = "Notes from Underground - Fyodor Dostoevsky.mp3", kind = SharedFileKind.Mp3)
            fixture.copied.complete(Unit)
            val viewModel = fixture.create()
            runCurrent()
            assertEquals("Notes from Underground", viewModel.state.value.title)
            assertEquals("Fyodor Dostoevsky", viewModel.state.value.author)
        }

    @Test
    fun aBookOfItsOwnIsAPersonsChoiceOrTheResultOfAnotherTitle(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.copied.complete(Unit)
            val viewModel = fixture.create()
            runCurrent()
            viewModel.updateTitle("The Double")
            assertNull(viewModel.state.value.existing)
            viewModel.updateTitle("notes from underground")
            assertEquals(
                "notes-ebook",
                viewModel.state.value.existing
                    ?.id,
            )
            viewModel.setAsEdition(false)
            viewModel.save()
            runCurrent()
            assertNull(fixture.added.single().editionOf)
        }

    @Test
    fun anOlderServerIsNotOfferedAnEdition(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(canAddEdition = false)
            fixture.copied.complete(Unit)
            val viewModel = fixture.create()
            runCurrent()
            assertNull(viewModel.state.value.existing)
        }

    @Test
    fun anEbookNeedsATitleAndAValidIsbn(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(fileName = "scan.epub", kind = SharedFileKind.Epub)
            fixture.copied.complete(Unit)
            val viewModel = fixture.create()
            runCurrent()
            viewModel.updateTitle(" ")
            viewModel.updateIsbn("123")
            viewModel.save()
            assertTrue(viewModel.state.value.titleMissing)
            assertTrue(viewModel.state.value.isbnInvalid)
            assertTrue(fixture.added.isEmpty())
        }

    @Test
    fun aFailedSaveKeepsTheFormAndCanBeRepeated(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.copied.complete(Unit)
            fixture.addFails = true
            val viewModel = fixture.create()
            runCurrent()
            viewModel.save()
            runCurrent()
            assertTrue(viewModel.state.value.saveFailed)
            fixture.addFails = false
            viewModel.save()
            runCurrent()
            assertEquals("local-1", viewModel.state.value.addedBookId)
        }

    @Test
    fun aFileThatCannotBeReadSaysSo(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(readable = false)
            fixture.copied.complete(Unit)
            val viewModel = fixture.create()
            runCurrent()
            assertTrue(viewModel.state.value.unreadable)
            assertFalse(viewModel.state.value.preparing)
        }

    @Test
    fun detailsComeFromTagsBeforeTheFileName() {
        fun details(
            title: String?,
            author: String?,
            name: String,
        ) = BookMetadataReader.suggestedDetails(BookFileMetadata(title, author), name)

        assertEquals(BookFileMetadata("Emma", "Jane Austen"), details("Emma", "Jane Austen", "x.m4b"))
        assertEquals(BookFileMetadata("Emma", "Jane Austen"), details("Jane Austen - Emma", "Jane Austen", "x.m4b"))
        assertEquals(BookFileMetadata("Dune - Part One", null), details("Dune - Part One", null, "x.m4b"))
        assertEquals(BookFileMetadata("Emma", "Jane Austen"), details(null, null, "Jane Austen - Emma.mp3"))
        assertEquals(BookFileMetadata("Emma", null), details(null, null, "01 - Emma.mp3"))
        assertEquals(BookFileMetadata("Emma", null), details(null, null, "Emma.mp3"))
    }
}
