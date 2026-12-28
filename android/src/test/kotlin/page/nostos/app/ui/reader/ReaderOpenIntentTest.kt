package page.nostos.app.ui.reader

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import page.nostos.app.AppLaunchTarget
import page.nostos.app.AppShortcuts
import page.nostos.app.parseAppLaunchTarget
import page.nostos.app.ui.reader.epub.EpubReaderActivity
import page.nostos.app.ui.reader.pdf.PdfReaderActivity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReaderOpenIntentTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun noteLaunchesUseLookupAndBareLaunchesUseContinue() {
        ReaderLauncher.open(context, "book-1", annotationId = "note-1", format = "epub")
        val noteIntent = shadowOf(context).nextStartedActivity
        assertEquals(EpubReaderActivity::class.java.name, noteIntent.component?.className)
        assertEquals(
            ReaderOpenIntent.LOOKUP.wire,
            noteIntent.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )

        ReaderLauncher.open(context, "book-1", format = "epub")
        val bareIntent = shadowOf(context).nextStartedActivity
        assertEquals(
            ReaderOpenIntent.CONTINUE.wire,
            bareIntent.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
        ReaderLauncher.open(
            context,
            "book-2",
            format = "epub",
            openIntent = ReaderOpenIntent.LOOKUP,
        )
        val switchEbook = shadowOf(context).nextStartedActivity
        assertEquals(
            ReaderOpenIntent.LOOKUP.wire,
            switchEbook.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
        ReaderLauncher.open(context, "book-1", format = "pdf")
        val barePdf = shadowOf(context).nextStartedActivity
        assertEquals(
            ReaderOpenIntent.CONTINUE.wire,
            barePdf.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )

        ReaderLauncher.open(
            context,
            "book-1",
            annotationId = "note-1",
            format = "pdf",
            openIntent = ReaderOpenIntent.CONTINUE,
        )
        val switchPdf = shadowOf(context).nextStartedActivity
        assertEquals(PdfReaderActivity::class.java.name, switchPdf.component?.className)
        assertEquals(
            ReaderOpenIntent.CONTINUE.wire,
            switchPdf.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
    }

    @Test
    fun pdfCreateIntentDefaultsByNoteAndCarriesExplicitLookupIntent() {
        val plain = PdfReaderActivity.createIntent(context, "book-1")
        assertEquals(
            ReaderOpenIntent.CONTINUE.wire,
            plain.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
        val note =
            PdfReaderActivity.createIntent(
                context = context,
                bookId = "book-1",
                initialNoteId = "note-1",
            )
        assertEquals(
            ReaderOpenIntent.LOOKUP.wire,
            note.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
        assertEquals(ReaderOpenIntent.LOOKUP, ReaderLauncher.readOpenIntent(note))
        val switched =
            PdfReaderActivity.createIntent(
                context = context,
                bookId = "book-1",
                openIntent = ReaderOpenIntent.LOOKUP,
            )
        assertEquals(
            ReaderOpenIntent.LOOKUP.wire,
            switched.getStringExtra(ReaderLauncher.EXTRA_OPEN_INTENT),
        )
    }

    @Test
    fun continueBookIntentKeepsEditionSwitchLookupMode() {
        val intent =
            AppShortcuts.continueBookIntent(
                context = context,
                bookId = "book-1",
                format = "epub",
                downloaded = true,
                openIntent = ReaderOpenIntent.LOOKUP,
            )
        val parsed = parseAppLaunchTarget(intent)
        assertEquals(
            AppLaunchTarget.ContinueBook("book-1", "epub", true, ReaderOpenIntent.LOOKUP),
            parsed,
        )
        val plain =
            parseAppLaunchTarget(
                AppShortcuts.continueBookIntent(context, "book-1", "epub", downloaded = true),
            )
        assertEquals(
            AppLaunchTarget.ContinueBook("book-1", "epub", true, ReaderOpenIntent.CONTINUE),
            plain,
        )
    }
}
