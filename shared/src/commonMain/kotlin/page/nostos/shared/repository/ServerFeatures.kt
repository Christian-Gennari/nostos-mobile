package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.NostosDatabase

/**
 * Reads the feature names the paired server listed in `/mobile/v1/capabilities`
 * and saved in `server_account.features`, so a screen can offer or hide a write
 * action before it tries to queue one.
 */
class ServerFeatures(
    private val db: NostosDatabase,
) {
    /** The current feature names; empty before the first sync stores them. */
    fun observe(): Flow<Set<String>> = db.serverAccountDao().observe().map { account -> parse(account?.features) }

    /** Whether the paired server lists [feature]. */
    fun observeSupports(feature: String): Flow<Boolean> = observe().map { features -> feature in features }

    /** One snapshot of the stored feature names. */
    suspend fun current(): Set<String> = parse(db.serverAccountDao().get()?.features)

    /** Whether the paired server currently lists [feature]. */
    suspend fun supports(feature: String): Boolean = feature in current()

    companion object {
        /** The paired server answers whose account a device token belongs to. */
        const val ACCOUNT = "account"
        const val BOOK_EDIT = "book_edit"
        const val BOOK_DELETE = "book_delete"
        const val COVER_WRITE = "cover_write"
        const val COLLECTIONS_WRITE = "collections_write"
        const val EDITIONS_WRITE = "editions_write"
        const val TOPICS_WRITE = "topics_write"
        const val TOPIC_KINDS_WRITE = "topic_kinds_write"
        const val READING_LIST_LINK = "reading_list_link"
        const val ASSISTANT_VOICE = "assistant_voice"
        const val ISBN_LOOKUP = "isbn_lookup"
        const val WRITINGS = "writings"

        /** The paired server can speak sentences with its natural voices. */
        const val READ_ALOUD = "read_aloud"

        /** The paired server has the dense read-along sync routes. */
        const val READ_ALONG = "read_along"

        /** The paired server has the Discover reading table routes. */
        const val DISCOVER = "discover"

        /** The paired server can create a book as another edition of one it has. */
        const val ADD_EDITION = "add_edition"

        /** The paired server can turn a photographed page and a few words into a note. */
        const val PAGE_CAPTURE = "page_capture"

        /** Parses the comma-separated sorted feature list stored on the account row. */
        fun parse(features: String?): Set<String> =
            features
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
    }
}
