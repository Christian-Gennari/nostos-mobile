package page.nostos.app.ui.assistant

import page.nostos.shared.protocol.AssistantContextWire

/**
 * Immutable snapshot of what the person is looking at when Ask Nostos opens.
 * It mirrors the fields the server accepts in `AssistantContextDto`.
 */
data class AskNostosContext(
    val surface: String = "home",
    val route: String = "/home",
    val bookId: String? = null,
    val bookTitle: String? = null,
    val bookFormat: String? = null,
    val readerType: String? = null,
    val epubCfi: String? = null,
    val pdfPage: Int? = null,
    val audioTimestamp: Double? = null,
    val audioChapter: String? = null,
    val selectedText: String? = null,
    val brainReviewNoteId: String? = null,
    val topic: String? = null,
    val collectionId: String? = null,
) {
    fun toWire(): AssistantContextWire =
        AssistantContextWire(
            surface = surface,
            route = route,
            bookId = bookId,
            bookTitle = bookTitle,
            bookFormat = bookFormat,
            readerType = readerType,
            epubCfi = epubCfi,
            pdfPage = pdfPage,
            audioTimestamp = audioTimestamp,
            audioChapter = audioChapter,
            selectedText = selectedText,
            brainReviewNoteId = brainReviewNoteId,
            topic = topic,
            collectionId = collectionId,
        )
}
