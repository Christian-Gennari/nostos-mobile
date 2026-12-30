package page.nostos.shared.repository

import page.nostos.shared.protocol.DiscoverBookDto
import page.nostos.shared.protocol.DiscoverCollectionOptionDto
import page.nostos.shared.protocol.DiscoverCopyDto
import page.nostos.shared.protocol.DiscoverPickDto
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverResponseDto
import page.nostos.shared.protocol.DiscoverSectionDto

/** The tuning preferences that shape Discover picks. */
data class DiscoverPreferences(
    val useLibrary: Boolean = true,
    val useNotes: Boolean = true,
    val includeShelves: Boolean = true,
    val instantOnly: Boolean = false,
    val includeAudio: Boolean = true,
    val excludedCollectionIds: List<String> = emptyList(),
    val dismissedCount: Int = 0,
) {
    companion object {
        val Default = DiscoverPreferences()
    }
}

/** A local edit of the tuning preferences; null fields stay unchanged. */
data class DiscoverPreferencesPatch(
    val useLibrary: Boolean? = null,
    val useNotes: Boolean? = null,
    val includeShelves: Boolean? = null,
    val instantOnly: Boolean? = null,
    val includeAudio: Boolean? = null,
    val excludedCollectionIds: List<String>? = null,
)

/** A book the reader does not have, and why it is suggested. */
data class DiscoverPick(
    val key: String,
    val title: String,
    val author: String,
    val isbn: String? = null,
    val publishedDate: String? = null,
    val lengthLabel: String? = null,
    /** The reason, as a sentence that names the reader's own books or notes. */
    val why: String = "",
    val recommendedBy: String = "",
    val coverUrl: String? = null,
    val readingListEntryId: String? = null,
    val readingListTier: String? = null,
    val ownedBookId: String? = null,
    val description: String? = null,
    /** On the lead book only: a sentence about it from one of the reader's books. */
    val quote: String? = null,
    val quoteFrom: String? = null,
)

/** Picks that share one reason. */
data class DiscoverSection(
    val id: String,
    /** Blank for a server that only sends one flat list. */
    val title: String,
    val picks: List<DiscoverPick>,
)

/** A sentence about the book, in the reader's note or in one of their books. */
data class DiscoverMention(
    val bookId: String,
    val bookTitle: String,
    val text: String,
    val location: String? = null,
    /** The note it stands in, when the reader wrote or marked it. */
    val noteId: String? = null,
    val isHighlight: Boolean = false,
)

/** One suggested book, with everything the reader's library says about it. */
data class DiscoverBook(
    val pick: DiscoverPick,
    val description: String? = null,
    val descriptionSource: String? = null,
    val sourceUrl: String? = null,
    val notes: List<DiscoverMention> = emptyList(),
    val passages: List<DiscoverMention> = emptyList(),
    /** Books that only name it in a footnote or a bibliography. */
    val citedIn: List<DiscoverMention> = emptyList(),
    val sameAuthor: List<DiscoverOwnedBook> = emptyList(),
)

/** What came of asking the server for a suggested book's page. */
enum class DiscoverBookFetch {
    Saved,

    /** The phone could not reach the server, or the server failed. */
    NoAnswer,

    /** The server is from before suggested books had a page. */
    NotOnServer,
}

data class DiscoverOwnedBook(
    val bookId: String,
    val title: String,
)

/** A free edition the server can import. */
data class DiscoverCopy(
    val providerId: String,
    val providerName: String,
    val externalId: String,
    val title: String,
    val isAudiobook: Boolean,
    val detail: String? = null,
)

/** One collection the reader can exclude from Discover picks. */
data class DiscoverCollectionOption(
    val id: String,
    val name: String,
    val bookCount: Int = 0,
)

/** The cached Discover answer. */
data class DiscoverSnapshot(
    val seed: Int,
    val preferences: DiscoverPreferences,
    val spotlight: DiscoverPick?,
    val sections: List<DiscoverSection>,
    val collections: List<DiscoverCollectionOption>,
    val fetchedAtMillis: Long,
    val booksRead: Int = 0,
    val booksTotal: Int = 0,
    val detailsPending: Boolean = false,
) {
    /** The strongest books are only known once every book has been read. */
    val stillReading: Boolean get() = booksRead < booksTotal
}

internal fun DiscoverPreferencesDto.toModel(): DiscoverPreferences =
    DiscoverPreferences(
        useLibrary = useLibrary,
        useNotes = useNotes,
        includeShelves = includeShelves,
        instantOnly = instantOnly,
        includeAudio = includeAudio,
        excludedCollectionIds = excludedCollectionIds,
        dismissedCount = dismissedCount,
    )

/**
 * A server from before the sections kept its reason in `signal` and a short
 * description in `why`.
 */
internal fun DiscoverPickDto.toModel(legacy: Boolean = false): DiscoverPick =
    DiscoverPick(
        key = key,
        title = title,
        author = author,
        isbn = isbn,
        publishedDate = publishedDate,
        lengthLabel = lengthLabel,
        why = if (legacy) signal else why,
        recommendedBy = recommendedBy,
        coverUrl = coverUrl,
        readingListEntryId = readingListEntryId,
        readingListTier = readingListTier,
        ownedBookId = ownedBookId,
        description = if (legacy) why.takeIf { it.isNotBlank() } else description,
        quote = quote,
        quoteFrom = quoteFrom,
    )

internal fun DiscoverSectionDto.toModel(): DiscoverSection = DiscoverSection(id = id, title = title, picks = picks.map { it.toModel() })

internal fun DiscoverCollectionOptionDto.toModel(): DiscoverCollectionOption =
    DiscoverCollectionOption(
        id = id,
        name = name,
        bookCount = bookCount,
    )

internal fun DiscoverCopyDto.toModel(): DiscoverCopy =
    DiscoverCopy(
        providerId = providerId,
        providerName = providerName,
        externalId = externalId,
        title = title,
        isAudiobook = mediaKind.equals("audiobook", ignoreCase = true),
        detail = detail,
    )

internal fun DiscoverBookDto.toModel(): DiscoverBook {
    val named =
        passages.map { passage ->
            passage.isReference to
                DiscoverMention(
                    bookId = passage.bookId,
                    bookTitle = passage.bookTitle,
                    text = passage.text,
                    location = passage.location,
                )
        }
    return DiscoverBook(
        pick = book.toModel(),
        description = description?.takeIf { it.isNotBlank() },
        descriptionSource = descriptionSource,
        sourceUrl = descriptionUrl ?: catalogUrl,
        notes =
            notes.map { note ->
                DiscoverMention(
                    bookId = note.bookId,
                    bookTitle = note.bookTitle,
                    text = note.text,
                    noteId = note.noteId,
                    isHighlight = note.kind == "highlight",
                )
            },
        passages = named.filterNot { it.first }.map { it.second },
        citedIn = named.filter { it.first }.map { it.second },
        sameAuthor = sameAuthor.map { DiscoverOwnedBook(bookId = it.bookId, title = it.title) },
    )
}

internal fun DiscoverResponseDto.toModel(
    seed: Int,
    fetchedAtMillis: Long,
): DiscoverSnapshot {
    val legacy = progress == null
    return DiscoverSnapshot(
        seed = seed,
        preferences = preferences.toModel(),
        spotlight = spotlight?.toModel(legacy),
        sections =
            when {
                !legacy -> sections.map { it.toModel() }
                table.isEmpty() -> emptyList()
                else -> listOf(DiscoverSection(id = "table", title = "", picks = table.map { it.toModel(legacy = true) }))
            },
        collections = collections.map { it.toModel() },
        fetchedAtMillis = fetchedAtMillis,
        booksRead = progress?.booksRead ?: 0,
        booksTotal = progress?.booksTotal ?: 0,
        detailsPending = progress?.detailsPending ?: false,
    )
}
