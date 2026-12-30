package page.nostos.app.ui.screens.book

import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures

/** Every book-page write feature; the default of a hand-built test state. */
fun allBookFeatures(): Set<String> =
    setOf(
        ServerFeatures.BOOK_EDIT,
        ServerFeatures.BOOK_DELETE,
        ServerFeatures.COVER_WRITE,
        ServerFeatures.COLLECTIONS_WRITE,
        ServerFeatures.EDITIONS_WRITE,
        ServerFeatures.ADD_EDITION,
    )

/** One edition with notes, and how many it has. */
data class NoteEdition(
    val id: String,
    val count: Int,
)

/** The editions [annotations] come from, the open one first; empty for fewer than two. */
internal fun noteEditionsOf(
    detail: BookDetail?,
    annotations: List<Annotation>,
): List<NoteEdition> {
    if (detail == null) return emptyList()
    val counts = annotations.groupingBy { it.bookId }.eachCount()
    val ids = (listOf(detail.book.id) + detail.editions.map { it.id }).distinct()
    return ids
        .mapNotNull { id -> counts[id]?.let { count -> NoteEdition(id, count) } }
        .takeIf { it.size > 1 }
        .orEmpty()
}

/** The "Finish the other editions too?" question and the ids it would finish. */
data class FinishEditionsPrompt(
    val bookId: String,
    val targetIds: List<String>,
    val otherEditions: List<BookSummary>,
    /** True when reaching the last page of a paper book offered the question. */
    val fromPaperPage: Boolean = false,
)

/** One open review editor with the draft text it edits. */
data class ReviewEditorState(
    val draft: String,
    val hadReview: Boolean,
)

/** Why an edition change could not be applied. */
enum class EditionsActionFailure {
    Offline,
    Rejected,
    Failed,
}

/** The Editions sheet state while it is open. */
data class BookEditionsUi(
    val suggestions: List<BookSummary> = emptyList(),
    val suggestionsLoading: Boolean = false,
    val suggestionsOffline: Boolean = false,
    val suggestionsFailed: Boolean = false,
    val query: String = "",
    val linking: Boolean = false,
    val pendingLink: BookSummary? = null,
    val pendingUnlink: BookSummary? = null,
    val actionFailure: EditionsActionFailure? = null,
    val rejectionMessage: String? = null,
)

/** A local failure the book page shows until dismissed. */
enum class BookLocalError {
    CoverReadFailed,
    CoverSaveFailed,
    FileFailed,
    EditionFileFailed,
    DeleteFailed,
}

/** Callbacks from the book page surfaces to the ViewModel; every one defaults off. */
class BookPageUiActions(
    val onRequestReadingStatus: (ReadingStatus) -> Unit = {},
    val onDismissReset: () -> Unit = {},
    val onConfirmReset: () -> Unit = {},
    val onConfirmFinishAll: () -> Unit = {},
    val onFinishOnly: () -> Unit = {},
    val onCancelFinishPrompt: () -> Unit = {},
    val onSetFinishedDate: (Int, Int, Int) -> Unit = { _, _, _ -> },
    val onStepPaperPage: (Int) -> Unit = {},
    val onCommitPaperPage: (String) -> Unit = {},
    val onOpenEditDetails: () -> Unit = {},
    val onRate: (Int) -> Unit = {},
    val onRateEdition: (Int) -> Unit = {},
    val onToggleFavourite: () -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onReviewDraftChange: (String) -> Unit = {},
    val onDismissReview: () -> Unit = {},
    val onSaveReview: () -> Unit = {},
    val onClearReview: () -> Unit = {},
    val onRemoveEditionReview: (String) -> Unit = {},
    val onEditDraftChange: (BookEditDraft) -> Unit = {},
    val onSelectEditTab: (BookEditTab) -> Unit = {},
    val onRevealEditField: (String) -> Unit = {},
    val onRequestCloseEdit: () -> Unit = {},
    val onCancelDiscardEdit: () -> Unit = {},
    val onConfirmDiscardEdit: () -> Unit = {},
    val onSaveEdit: () -> Unit = {},
    val onToggleEditCollection: (String) -> Unit = {},
    val onNewCollectionNameChange: (String) -> Unit = {},
    val onCreateEditCollection: () -> Unit = {},
    val onFillIsbn: () -> Unit = {},
    val onOpenEditions: () -> Unit = {},
    val onCloseEditions: () -> Unit = {},
    val onEditionsQueryChange: (String) -> Unit = {},
    val onRetryEditionSuggestions: () -> Unit = {},
    val onRequestLinkEdition: (BookSummary) -> Unit = {},
    val onRequestUnlinkEdition: (BookSummary) -> Unit = {},
    val onCancelEditionAction: () -> Unit = {},
    val onConfirmLinkEdition: () -> Unit = {},
    val onConfirmUnlinkEdition: () -> Unit = {},
    val onDismissEditionsFailure: () -> Unit = {},
    val onOpenAddEdition: () -> Unit = {},
    val onCloseAddEdition: () -> Unit = {},
    val onPickEditionFile: () -> Unit = {},
    val onAddPaperEdition: () -> Unit = {},
    val onScanEdition: () -> Unit = {},
    val onLinkLibraryEdition: () -> Unit = {},
    val onRequestDelete: () -> Unit = {},
    val onDismissDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onRequestRemoveCover: () -> Unit = {},
    val onDismissRemoveCover: () -> Unit = {},
    val onConfirmRemoveCover: () -> Unit = {},
    val onChangeCover: () -> Unit = {},
    val onRequestReplaceFile: () -> Unit = {},
    val onDismissReplaceFile: () -> Unit = {},
    val onPickBookFile: () -> Unit = {},
    val onRetryReplaceFile: () -> Unit = {},
    val onDismissLocalError: () -> Unit = {},
    val onDismissFailure: (LibraryWriteFailure) -> Unit = {},
    val onShowNotesFrom: (String?) -> Unit = {},
    val onEditNote: (String) -> Unit = {},
    val onNoteTextChange: (String) -> Unit = {},
    val onNoteColourChange: (String) -> Unit = {},
    val onNoteTopicSuggestion: (String) -> Unit = {},
    val onNoteAddTopic: (String) -> Unit = {},
    val onNoteRemoveTopic: (String) -> Unit = {},
    val onSaveNoteEdit: () -> Unit = {},
    val onCancelNoteEdit: () -> Unit = {},
    val onDeleteNote: (String) -> Unit = {},
    val onUndoNoteDelete: () -> Unit = {},
    val onAddNote: () -> Unit = {},
    val onAddPhotoQuote: () -> Unit = {},
)
