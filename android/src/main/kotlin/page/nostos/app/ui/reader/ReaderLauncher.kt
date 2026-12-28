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
    const val EXTRA_LOOKUP_LOCATOR = "page.nostos.app.reader.LOOKUP_LOCATOR"
    const val EXTRA_LOOKUP_PERCENT = "page.nostos.app.reader.LOOKUP_PERCENT"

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

    /** A transient lookup target passed across an edition switch without saving it. */
    fun readLookupLocator(intent: Intent?): String? = intent?.getStringExtra(EXTRA_LOOKUP_LOCATOR)?.takeIf { it.isNotBlank() }

    /** A transient lookup percent target passed across an edition switch without saving it. */
    fun readLookupPercent(intent: Intent?): Double? =
        if (intent?.hasExtra(EXTRA_LOOKUP_PERCENT) == true) {
            intent.getDoubleExtra(EXTRA_LOOKUP_PERCENT, 0.0)
        } else {
            null
        }

    /** Opens [bookId] in the reader matching [format], optionally at [annotationId]'s anchor. */
    fun open(
        context: Context,
        bookId: String,
        annotationId: String? = null,
        format: String? = null,
        openIntent: ReaderOpenIntent = if (annotationId != null) ReaderOpenIntent.LOOKUP else ReaderOpenIntent.CONTINUE,
        lookupLocator: String? = null,
        lookupPercent: Double? = null,
    ): Boolean {
        val intent =
            if (isSupportedPdf(format)) {
                PdfReaderActivity.createIntent(
                    context = context,
                    bookId = bookId,
                    initialNoteId = annotationId,
                    openIntent = openIntent,
                    lookupLocator = lookupLocator,
                    lookupPercent = lookupPercent,
                )
            } else {
                Intent(context, EpubReaderActivity::class.java)
                    .putExtra(EXTRA_BOOK_ID, bookId)
                    .putExtra(EXTRA_ANNOTATION_ID, annotationId)
                    .putExtra(EXTRA_OPEN_INTENT, openIntent.wire)
                    .apply {
                        lookupLocator?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_LOOKUP_LOCATOR, it) }
                        lookupPercent?.let { putExtra(EXTRA_LOOKUP_PERCENT, it) }
                    }
            }
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
