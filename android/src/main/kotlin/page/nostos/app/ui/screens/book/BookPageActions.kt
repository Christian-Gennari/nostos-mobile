package page.nostos.app.ui.screens.book

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import page.nostos.app.data.IsbnMetadata
import page.nostos.app.data.StagedBookFile
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.EditionSuggestionsResult
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.ReadingStatus

/**
 * The writes and reads behind the book page actions. The ViewModel takes this
 * holder so tests can supply fakes for every action without a database.
 */
class BookPageActions(
    val editBook: suspend (String, BookPatch) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Invalid("Book editing is not available")
    },
    val setFinishedAt: suspend (String, Long?) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Invalid("Book editing is not available")
    },
    val setCover: suspend (String, String) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Invalid("Cover changes are not available")
    },
    val removeCover: suspend (String) -> LibraryWriteResult = { _ ->
        LibraryWriteResult.Invalid("Cover changes are not available")
    },
    val deleteBook: suspend (String) -> LibraryWriteResult = { _ ->
        LibraryWriteResult.Invalid("Book deletion is not available")
    },
    val setReadingStatus: suspend (List<String>, ReadingStatus) -> Unit = { _, _ -> },
    val setPaperPage: suspend (String, Int) -> Unit = { _, _ -> },
    val createCollection: suspend (String, String?) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Invalid("Collections are not available")
    },
    val suggestEditions: suspend (String) -> EditionSuggestionsResult = { _ ->
        EditionSuggestionsResult.Failed(NostosError.Offline())
    },
    val linkEditions: suspend (String, String) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Failed(NostosError.Offline())
    },
    val unlinkEdition: suspend (String) -> LibraryWriteResult = { _ ->
        LibraryWriteResult.Failed(NostosError.Offline())
    },
    val clearFailure: suspend (LibraryWriteKind, String) -> Unit = { _, _ -> },
    val startReplaceFile: suspend (String, StagedBookFile) -> Boolean = { _, _ -> false },
    val retryReplaceFile: (String) -> Unit = {},
    val observeFileUpload: (String) -> Flow<PendingBook?> = { flowOf(null) },
    val observeServerBookId: (String) -> Flow<String?> = { flowOf(null) },
    val observeUploads: () -> Flow<Map<String, PendingBook>> = { flowOf(emptyMap()) },
    /** Adds the file at an address as another edition of the book; false when it cannot be read. */
    val addFileEdition: suspend (Book, String) -> Boolean = { _, _ -> false },
    val lookupIsbn: suspend (String) -> IsbnMetadata? = { null },
)
