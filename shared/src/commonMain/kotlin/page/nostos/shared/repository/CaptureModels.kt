package page.nostos.shared.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import page.nostos.shared.protocol.NostosJson

/** One close library match the server offers for an unowned To read entry. */
@Serializable
data class ReadingListSuggestedBook(
    val id: String,
    val title: String,
    val author: String? = null,
    val coverUrl: String? = null,
    val coverVersion: String? = null,
)

internal fun encodeSuggestedBooks(books: List<ReadingListSuggestedBook>): String? =
    books.takeIf { it.isNotEmpty() }?.let {
        NostosJson.encodeToString(ListSerializer(ReadingListSuggestedBook.serializer()), it)
    }

internal fun decodeSuggestedBooks(json: String?): List<ReadingListSuggestedBook> {
    val text = json?.takeIf { it.isNotBlank() } ?: return emptyList()
    return runCatching {
        NostosJson.decodeFromString(ListSerializer(ReadingListSuggestedBook.serializer()), text)
    }.getOrDefault(emptyList())
}

/** One live To read list entry as the screens read it. */
data class ReadingListEntry(
    val id: String,
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val recommendedBy: String? = null,
    val publishedDate: String? = null,
    val isNextUp: Boolean = false,
    val nextPosition: Int? = null,
    val createdAtMillis: Long = 0,
    /** The linked library book the server or this phone knows, if any. */
    val bookId: String? = null,
    val linkedBookId: String? = null,
    val coverUrl: String? = null,
    val coverVersion: String? = null,
    val pendingSync: Boolean = false,
    val serverId: String? = null,
    /** Other library books the server offers as close matches for this wish. */
    val suggestedBooks: List<ReadingListSuggestedBook> = emptyList(),
    /** Suggestion book ids this phone has dismissed locally. */
    val dismissedSuggestionBookIds: Set<String> = emptySet(),
) {
    val hasLinkedBook: Boolean get() = !bookId.isNullOrBlank()

    /** Suggestions with locally dismissed ones hidden. */
    val visibleSuggestedBooks: List<ReadingListSuggestedBook>
        get() = suggestedBooks.filter { it.id !in dismissedSuggestionBookIds }
}

/** An add or edit of one To read list entry. */
data class ReadingListDraft(
    val id: String? = null,
    val title: String = "",
    val author: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val recommendedBy: String? = null,
    val publishedDate: String? = null,
    val bookId: String? = null,
    val isNextUp: Boolean = false,
)

/** A book created on this phone that waits for the server. */
data class PendingBook(
    val localId: String,
    val serverBookId: String? = null,
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    val type: BookType = BookType.Physical,
    val format: String? = null,
    val fileName: String? = null,
    val totalBytes: Long = 0,
    val bytesSent: Long = 0,
    val state: PendingBookState = PendingBookState.BookQueued,
    val error: String? = null,
    val createdAtMillis: Long = 0,
    /** True when this upload replaces an existing book's file. */
    val replaceExisting: Boolean = false,
) {
    val hasFile: Boolean get() = !fileName.isNullOrBlank()
    val progressPercent: Int
        get() =
            if (totalBytes <= 0L) {
                0
            } else {
                ((bytesSent * 100L) / totalBytes).toInt().coerceIn(0, 100)
            }
    val isActive: Boolean get() = state != PendingBookState.Done

    /** Every byte is sent and the server is checking and storing the file. */
    val isFinishing: Boolean
        get() = state == PendingBookState.Uploading && totalBytes > 0L && bytesSent >= totalBytes
}

enum class PendingBookState {
    BookQueued,
    UploadQueued,
    Uploading,
    Done,
    Failed,
    ;

    companion object {
        fun fromWire(value: String?): PendingBookState =
            when (value) {
                "UPLOAD_QUEUED" -> UploadQueued
                "UPLOADING" -> Uploading
                "DONE" -> Done
                "FAILED" -> Failed
                else -> BookQueued
            }

        fun toWire(state: PendingBookState): String =
            when (state) {
                BookQueued -> "BOOK_QUEUED"
                UploadQueued -> "UPLOAD_QUEUED"
                Uploading -> "UPLOADING"
                Done -> "DONE"
                Failed -> "FAILED"
            }
    }
}

/** Capture sources sent to the server with the annotation. */
object CaptureSources {
    const val QUICK_NOTE: String = "mobile_quick_note"
    const val PHOTO_QUOTE: String = "mobile_photo_quote"
}

/** The title of the local notebook book used when a quick note has no book. */
const val QUICK_NOTES_BOOK_TITLE: String = "Quick notes"

/** One OCR line, split into words the person can select. */
data class OcrLine(
    val text: String,
    val words: List<String>,
)

/** The text lines and optional confidence of one OCR run. */
data class OcrResult(
    val lines: List<String>,
    val meanConfidence: Int = 0,
)

/** Splits OCR text into lines and words, dropping empty lines. */
fun ocrLinesFromText(text: String): List<OcrLine> =
    text
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { line -> OcrLine(text = line, words = line.split(Regex("\\s+")).filter { it.isNotEmpty() }) }

/** Builds the quote text from selected words, keeping each line of [lines] that has a selection. */
fun selectedQuoteText(
    lines: List<OcrLine>,
    selectedWords: Set<Int>,
): String {
    val output = mutableListOf<String>()
    var index = 0
    for (line in lines) {
        val words = mutableListOf<String>()
        for (word in line.words) {
            if (index in selectedWords) words += word
            index += 1
        }
        if (words.isNotEmpty()) output += words.joinToString(" ")
    }
    return output.joinToString("\n")
}
