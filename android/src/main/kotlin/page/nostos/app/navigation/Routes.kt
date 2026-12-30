package page.nostos.app.navigation

import kotlinx.serialization.Serializable

@Serializable
data object ConnectRoute

@Serializable
data class PairingRoute(
    val originUrl: String,
    val replaceLocalData: Boolean = false,
    val httpOnly: Boolean = false,
)

@Serializable
data object SyncProgressRoute

@Serializable
data object HomeRoute

@Serializable
data object LibraryRoute

@Serializable
data class NotesRoute(
    val topicId: String? = null,
)

@Serializable
data object SearchRoute

@Serializable
data object SettingsRoute

@Serializable
data object DownloadsRoute

@Serializable
data object DocumentsRoute

@Serializable
data class DocumentRoute(
    val writingId: String,
)

@Serializable
data object ToReadRoute

@Serializable
data object DiscoverRoute

/** A suggested book is not in the library: its title and author are its address. */
@Serializable
data class DiscoverBookRoute(
    val title: String,
    val author: String,
)

@Serializable
data class CaptureRoute(
    val initialText: String? = null,
    val bookTitle: String? = null,
    val bookAuthor: String? = null,
    val bookIsbn: String? = null,
    val bookPublishedDate: String? = null,
    val acquireEntryId: String? = null,
    val initialBookId: String? = null,
    val initialPage: String? = null,
    val initialMode: String? = null,
    val openScanner: Boolean = false,
    /** Set when the new book is another edition of this one. */
    val editionOfBookId: String? = null,
)

/** Adds the book file at [uri], after a look at its title and author. */
@Serializable
data class AddFileBookRoute(
    val uri: String,
)

@Serializable
data class BookRoute(
    val bookId: String,
    val highlightId: String? = null,
)

@Serializable
data class PlayerRoute(
    val bookId: String? = null,
    val startSeconds: Double? = null,
    val openIntent: String? = null,
)
