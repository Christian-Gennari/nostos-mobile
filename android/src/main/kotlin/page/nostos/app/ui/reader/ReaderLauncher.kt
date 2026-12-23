package page.nostos.app.ui.reader

import android.content.Context
import android.content.Intent
import page.nostos.app.ui.reader.epub.EpubReaderActivity
import java.util.Locale

/** Launches the EPUB reader from a screen; unsupported formats stay on their page. */
object ReaderLauncher {
    const val EXTRA_BOOK_ID = "page.nostos.app.reader.BOOK_ID"
    const val EXTRA_ANNOTATION_ID = "page.nostos.app.reader.ANNOTATION_ID"

    /** Formats the production EPUB reader can open today. PDF arrives in #16. */
    fun isSupportedEpub(format: String?): Boolean {
        val normalized = format?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.isEmpty()) return true
        return normalized == "epub" || normalized == "kepub"
    }

    /** Opens [bookId] in the reader, optionally at [annotationId]'s anchor. */
    fun open(
        context: Context,
        bookId: String,
        annotationId: String? = null,
    ): Boolean {
        val intent =
            Intent(context, EpubReaderActivity::class.java)
                .putExtra(EXTRA_BOOK_ID, bookId)
                .putExtra(EXTRA_ANNOTATION_ID, annotationId)
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
