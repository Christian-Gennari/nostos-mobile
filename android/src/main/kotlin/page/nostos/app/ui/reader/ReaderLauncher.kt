package page.nostos.app.ui.reader

import android.content.Context
import android.content.Intent
import page.nostos.app.ui.reader.epub.EpubReaderActivity
import page.nostos.app.ui.reader.pdf.PdfReaderActivity
import java.util.Locale

/** Launches the EPUB or PDF reader from a screen; unsupported formats stay on their page. */
object ReaderLauncher {
    const val EXTRA_BOOK_ID = "page.nostos.app.reader.BOOK_ID"
    const val EXTRA_ANNOTATION_ID = "page.nostos.app.reader.ANNOTATION_ID"
    const val EXTRA_OPEN_INTENT = "page.nostos.app.reader.OPEN_INTENT"

    /** Formats the production EPUB reader can open. */
    fun isSupportedEpub(format: String?): Boolean {
        val normalized = format?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.isEmpty()) return true
        return normalized == "epub" || normalized == "kepub"
    }

    /** Formats the production PDF reader can open. */
    fun isSupportedPdf(format: String?): Boolean {
        val normalized = format?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return normalized == "pdf"
    }

    /** Any readable book format supported by the built-in readers. */
    fun isSupportedFormat(format: String?): Boolean = isSupportedEpub(format) || isSupportedPdf(format)

    /** Reads the typed open intent from a reader or launch intent. */
    fun readOpenIntent(intent: Intent?): ReaderOpenIntent = ReaderOpenIntent.fromWire(intent?.getStringExtra(EXTRA_OPEN_INTENT))

    /** Opens [bookId] in the reader matching [format], optionally at [annotationId]'s anchor. */
    fun open(
        context: Context,
        bookId: String,
        annotationId: String? = null,
        format: String? = null,
        openIntent: ReaderOpenIntent = if (annotationId != null) ReaderOpenIntent.LOOKUP else ReaderOpenIntent.CONTINUE,
    ): Boolean {
        val intent =
            if (isSupportedPdf(format)) {
                PdfReaderActivity.createIntent(
                    context = context,
                    bookId = bookId,
                    initialNoteId = annotationId,
                    openIntent = openIntent,
                )
            } else {
                Intent(context, EpubReaderActivity::class.java)
                    .putExtra(EXTRA_BOOK_ID, bookId)
                    .putExtra(EXTRA_ANNOTATION_ID, annotationId)
                    .putExtra(EXTRA_OPEN_INTENT, openIntent.wire)
            }
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
