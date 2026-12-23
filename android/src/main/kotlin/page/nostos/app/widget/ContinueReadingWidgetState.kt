package page.nostos.app.widget

import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.HomeDesk
import kotlin.math.roundToInt

/** Light, immutable data the widget shows for the book in progress. */
data class ContinueWidgetBook(
    val bookId: String,
    val title: String,
    val author: String?,
    val progressPercent: Int,
    val format: String?,
    val downloaded: Boolean,
)

/** What the home-screen widget draws now. */
sealed interface ContinueWidgetState {
    data object Empty : ContinueWidgetState

    data class Reading(
        val book: ContinueWidgetBook,
    ) : ContinueWidgetState
}

/** Rounds a reading percentage into the 0..100 range the widget shows. */
fun widgetProgressPercent(percent: Double): Int = percent.roundToInt().coerceIn(0, 100)

/** Maps a library byte progress into immutable widget state. */
fun continueWidgetBookFrom(book: BookSummary): ContinueWidgetBook =
    ContinueWidgetBook(
        bookId = book.id,
        title = book.title,
        author = book.author?.trim()?.takeIf { it.isNotEmpty() },
        progressPercent = widgetProgressPercent(book.progressPercent),
        format = book.format,
        downloaded = book.downloaded,
    )

/** Maps the home desk's current book to widget state; no current book is the clean empty state. */
fun continueWidgetStateFrom(desk: HomeDesk?): ContinueWidgetState {
    val current = desk?.current ?: return ContinueWidgetState.Empty
    return ContinueWidgetState.Reading(continueWidgetBookFrom(current))
}
