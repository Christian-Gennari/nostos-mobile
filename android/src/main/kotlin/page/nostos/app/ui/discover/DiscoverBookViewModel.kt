package page.nostos.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.DiscoverBook
import page.nostos.shared.repository.DiscoverBookFetch
import page.nostos.shared.repository.DiscoverCopy
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverSnapshot
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry

/** Where the search for a free edition stands. */
sealed interface DiscoverCopies {
    data object Idle : DiscoverCopies

    data object Searching : DiscoverCopies

    data class Found(
        val copies: List<DiscoverCopy>,
    ) : DiscoverCopies

    data object NoneFree : DiscoverCopies

    /** The server took the import; the book comes with a later sync. */
    data object OnItsWay : DiscoverCopies

    data object Failed : DiscoverCopies
}

data class DiscoverBookUiState(
    val title: String = "",
    val author: String = "",
    /** What the list already knew, then the full answer. */
    val ui: DiscoverPickUi,
    val book: DiscoverBook? = null,
    val loading: Boolean = false,
    /** True when the page could not be fetched and was never opened before. */
    val unavailable: Boolean = false,
    /** True when the server is too old to have a page, or free copies, for a suggested book. */
    val notOnServer: Boolean = false,
    val copies: DiscoverCopies = DiscoverCopies.Idle,
    val saveFailed: Boolean = false,
)

/** One suggested book. It is not in the library, so its title and author are its address. */
class DiscoverBookViewModel(
    private val title: String,
    private val author: String,
    observeBook: (String, String) -> Flow<DiscoverBook?>,
    observeSnapshot: () -> Flow<DiscoverSnapshot?>,
    observeReadingList: () -> Flow<List<ReadingListEntry>>,
    observeBooks: () -> Flow<List<BookSummary>>,
    private val refreshBook: suspend (String, String) -> DiscoverBookFetch,
    private val findCopies: suspend (String, String) -> List<DiscoverCopy>?,
    private val importCopy: suspend (DiscoverCopy) -> Boolean,
    private val saveReadingListEntry: suspend (ReadingListDraft) -> String?,
    private val dismissPick: suspend (String) -> Unit,
    private val onPendingChange: () -> Unit = {},
) : ViewModel() {
    private data class Flags(
        val loading: Boolean = true,
        val fetch: DiscoverBookFetch? = null,
        val copies: DiscoverCopies = DiscoverCopies.Idle,
        val saveFailed: Boolean = false,
    )

    private val flags = MutableStateFlow(Flags())
    private var saving = false

    private val unknown = DiscoverPick(key = "", title = title, author = author)

    val state: StateFlow<DiscoverBookUiState> =
        combine(
            observeBook(title, author),
            observeSnapshot(),
            observeReadingList(),
            observeBooks(),
            flags,
        ) { book, snapshot, readingList, books, flags ->
            val listed = snapshot?.let(::listedPick)
            // The list's reason is the one that brought the reader here.
            val pick =
                book?.pick?.let { if (listed != null) it.copy(why = listed.why) else it }
                    ?: listed
                    ?: unknown
            DiscoverBookUiState(
                title = title,
                author = pick.author.ifBlank { author },
                ui = toPickUi(pick, readingList, books.associateBy { it.id }),
                book = book,
                loading = flags.loading && book == null,
                unavailable = flags.fetch == DiscoverBookFetch.NoAnswer && book == null,
                notOnServer = flags.fetch == DiscoverBookFetch.NotOnServer,
                copies = flags.copies,
                saveFailed = flags.saveFailed,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                DiscoverBookUiState(
                    title = title,
                    author = author,
                    ui = DiscoverPickUi(unknown),
                    loading = true,
                ),
        )

    init {
        refresh()
    }

    fun refresh() {
        flags.value = flags.value.copy(loading = true, fetch = null)
        viewModelScope.launch {
            val fetch = attempt { refreshBook(title, author) } ?: DiscoverBookFetch.NoAnswer
            flags.value = flags.value.copy(loading = false, fetch = fetch)
        }
    }

    /** Adds the book to To read with the reason it was suggested. */
    fun save() {
        if (saving || state.value.ui.inToRead) return
        saving = true
        val pick = state.value.ui.pick
        viewModelScope.launch {
            val id =
                attempt {
                    saveReadingListEntry(
                        ReadingListDraft(
                            title = title,
                            author = state.value.author.takeIf { it.isNotBlank() },
                            isbn = pick.isbn?.takeIf { it.isNotBlank() },
                            notes = pick.why.takeIf { it.isNotBlank() },
                            recommendedBy = pick.recommendedBy.takeIf { it.isNotBlank() },
                            publishedDate = pick.publishedDate?.takeIf { it.isNotBlank() },
                        ),
                    )
                }
            flags.value = flags.value.copy(saveFailed = id == null)
            if (id != null) onPendingChange()
            saving = false
        }
    }

    /** Asks the server's free catalogues for exactly this book. */
    fun findCopy() {
        if (flags.value.copies == DiscoverCopies.Searching) return
        setCopies(DiscoverCopies.Searching)
        viewModelScope.launch {
            val copies = attempt { findCopies(title, author) }
            setCopies(
                when {
                    copies == null -> DiscoverCopies.Failed
                    copies.isEmpty() -> DiscoverCopies.NoneFree
                    else -> DiscoverCopies.Found(copies)
                },
            )
        }
    }

    fun closeCopies() = setCopies(DiscoverCopies.Idle)

    fun getCopy(copy: DiscoverCopy) {
        setCopies(DiscoverCopies.Searching)
        viewModelScope.launch {
            val queued = attempt { importCopy(copy) } ?: false
            setCopies(if (queued) DiscoverCopies.OnItsWay else DiscoverCopies.Failed)
        }
    }

    /** The book is not suggested again; [then] leaves the page. */
    fun notForMe(then: () -> Unit) {
        val key = state.value.ui.pick.key
        if (key.isBlank()) return
        viewModelScope.launch {
            val written = attempt { dismissPick(key) } != null
            flags.value = flags.value.copy(saveFailed = !written)
            if (written) {
                onPendingChange()
                then()
            }
        }
    }

    private fun setCopies(copies: DiscoverCopies) {
        flags.value = flags.value.copy(copies = copies)
    }

    private fun listedPick(snapshot: DiscoverSnapshot): DiscoverPick? =
        (listOfNotNull(snapshot.spotlight) + snapshot.sections.flatMap { it.picks })
            .firstOrNull { it.title == title && it.author == author }

    private suspend fun <T> attempt(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
}
