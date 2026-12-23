package page.nostos.app.ui.reader.pdf

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfReaderActivityIntentTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun createIntentCarriesBookIdAndOptionalPageOrNote() {
        val plain = PdfReaderActivity.createIntent(context, "book-1")
        assertEquals(PdfReaderActivity::class.java.name, plain.component?.className)
        assertEquals("book-1", plain.getStringExtra("page.nostos.app.extra.PDF_BOOK_ID"))
        assertEquals(0, plain.getIntExtra("page.nostos.app.extra.PDF_INITIAL_PAGE", 0))
        assertNull(plain.getStringExtra("page.nostos.app.extra.PDF_INITIAL_NOTE_ID"))

        val targeted =
            PdfReaderActivity.createIntent(
                context = context,
                bookId = "book-2",
                initialPage = 42,
                initialNoteId = "note-7",
            )
        assertEquals("book-2", targeted.getStringExtra("page.nostos.app.extra.PDF_BOOK_ID"))
        assertEquals(42, targeted.getIntExtra("page.nostos.app.extra.PDF_INITIAL_PAGE", 0))
        assertEquals("note-7", targeted.getStringExtra("page.nostos.app.extra.PDF_INITIAL_NOTE_ID"))
    }
}
