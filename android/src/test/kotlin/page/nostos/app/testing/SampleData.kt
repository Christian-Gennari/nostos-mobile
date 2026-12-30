package page.nostos.app.testing

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import page.nostos.app.ui.components.CoverImageProvider
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.HomeDesk
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.Topic
import java.time.Instant

/** Public-domain sample data for tests and screenshots. */
object SampleData {
    const val MOBY_ID = "019b6f3e-4444-7000-8000-000000000001"
    const val MIDDLEMARCH_ID = "019b6f3e-4444-7000-8000-000000000002"
    const val MEDITATIONS_ID = "019b6f3e-4444-7000-8000-000000000003"
    const val WALDEN_ID = "019b6f3e-4444-7000-8000-000000000004"
    const val FRANKENSTEIN_ID = "019b6f3e-4444-7000-8000-000000000005"
    const val PRIDE_ID = "019b6f3e-4444-7000-8000-000000000006"
    const val DALLOWAY_ID = "019b6f3e-4444-7000-8000-000000000007"
    const val ODYSSEY_ID = "019b6f3e-4444-7000-8000-000000000008"
    const val HEART_ID = "019b6f3e-4444-7000-8000-000000000009"
    const val MIDDLEMARCH_AUDIO_ID = "019b6f3e-4444-7000-8000-000000000010"

    const val MIDDLEMARCH_WORK = "019b6f3e-5555-7000-8000-000000000002"
    const val MOBY_WORK = "019b6f3e-5555-7000-8000-000000000001"

    const val ANNOTATION_SILENCE = "019b6f3e-7777-7000-8000-000000000001"
    const val ANNOTATION_UNHISTORIC = "019b6f3e-7777-7000-8000-000000000002"
    const val ANNOTATION_MIND = "019b6f3e-7777-7000-8000-000000000003"
    const val ANNOTATION_ISHMAEL = "019b6f3e-7777-7000-8000-000000000004"
    const val ANNOTATION_CREATURE = "019b6f3e-7777-7000-8000-000000000005"

    const val TOPIC_ATTENTION = "019b6f3e-8888-7000-8000-000000000001"
    const val TOPIC_MORAL_LUCK = "019b6f3e-8888-7000-8000-000000000002"
    const val TOPIC_MEMORY = "019b6f3e-8888-7000-8000-000000000003"
    const val TOPIC_FREEDOM = "019b6f3e-8888-7000-8000-000000000004"

    const val COLLECTION_PHILOSOPHY = "019b6f3e-9999-7000-8000-000000000001"
    const val COLLECTION_STOICISM = "019b6f3e-9999-7000-8000-000000000002"
    const val COLLECTION_CLASSICS = "019b6f3e-9999-7000-8000-000000000003"
    const val COLLECTION_VICTORIAN = "019b6f3e-9999-7000-8000-000000000004"

    const val NOW_MILLIS = 1_796_000_000_000L

    /** Fixed December evening for deterministic desk headings and monthly highlight. */
    val FIXED_NOW: Long = Instant.parse("2026-12-22T18:30:00Z").toEpochMilli()

    val OCTOBER_12: Long = Instant.parse("2026-10-12T10:00:00Z").toEpochMilli()
    val OCTOBER_14: Long = Instant.parse("2026-10-14T10:00:00Z").toEpochMilli()
    val NOVEMBER_3: Long = Instant.parse("2026-11-03T10:00:00Z").toEpochMilli()
    val NOVEMBER_20: Long = Instant.parse("2026-11-20T10:00:00Z").toEpochMilli()
    val DECEMBER_10: Long = Instant.parse("2026-12-10T10:00:00Z").toEpochMilli()

    private val coverAssets =
        mapOf(
            MOBY_ID to "e7a021ba",
            MIDDLEMARCH_ID to "e9588f92",
            MEDITATIONS_ID to "41082fb4",
            WALDEN_ID to "b4eda29b",
            FRANKENSTEIN_ID to "2c180488",
            PRIDE_ID to "0a229ae8",
            DALLOWAY_ID to "405951d2",
            ODYSSEY_ID to "d238febc",
            HEART_ID to "1af9953d",
            MIDDLEMARCH_AUDIO_ID to "e9588f92",
        )

    fun coverAsset(bookId: String): String? = coverAssets[bookId]

    val collections =
        listOf(
            Collection(COLLECTION_CLASSICS, "Classics", null),
            Collection(COLLECTION_VICTORIAN, "Victorian", COLLECTION_CLASSICS),
            Collection(COLLECTION_PHILOSOPHY, "Philosophy", null),
            Collection(COLLECTION_STOICISM, "Stoicism", COLLECTION_PHILOSOPHY),
        )

    val topics =
        listOf(
            Topic(TOPIC_ATTENTION, "Attention", "ATTENTION", "Paying attention to what matters.", null, null),
            Topic(TOPIC_MORAL_LUCK, "Moral luck", "MORAL LUCK", "What we control and what we do not.", null, null),
            Topic(TOPIC_MEMORY, "Memory", "MEMORY", "What stays with us.", null, null),
            Topic(TOPIC_FREEDOM, "Freedom", "FREEDOM", null, null, null),
        )

    val summaries: List<BookSummary> =
        listOf(
            BookSummary(
                id = MIDDLEMARCH_ID,
                workId = MIDDLEMARCH_WORK,
                type = BookType.Ebook,
                title = "Middlemarch",
                author = "George Eliot",
                series = "The World's Classics",
                coverVersion = "c-e9588f92",
                hasFile = true,
                downloaded = true,
                readingStatus = ReadingStatus.Reading,
                progressPercent = 31.0,
                location = "epubcfi(/6/10!/4/4,/1:0)",
                lastReadAtMillis = FIXED_NOW - 3600_000,
                favourite = true,
                rating = 4,
            ),
            BookSummary(
                id = MOBY_ID,
                workId = MOBY_WORK,
                type = BookType.Ebook,
                title = "Moby-Dick",
                author = "Herman Melville",
                series = null,
                coverVersion = "c-e7a021ba",
                hasFile = true,
                downloaded = true,
                readingStatus = ReadingStatus.Reading,
                progressPercent = 8.0,
                location = "epubcfi(/6/2!/4/2,/1:0)",
                lastReadAtMillis = FIXED_NOW - 7200_000,
                favourite = false,
                rating = 5,
            ),
            BookSummary(
                id = MEDITATIONS_ID,
                workId = "019b6f3e-5555-7000-8000-000000000003",
                type = BookType.Audiobook,
                title = "Meditations",
                author = "Marcus Aurelius",
                series = null,
                coverVersion = "c-41082fb4",
                hasFile = true,
                downloaded = true,
                readingStatus = ReadingStatus.Reading,
                progressPercent = 31.0,
                location = "audio:1234.5",
                lastReadAtMillis = FIXED_NOW - 86_400_000,
                favourite = true,
                rating = 5,
            ),
            BookSummary(
                id = WALDEN_ID,
                workId = "019b6f3e-5555-7000-8000-000000000004",
                type = BookType.Ebook,
                title = "Walden",
                author = "Henry David Thoreau",
                series = null,
                coverVersion = "c-b4eda29b",
                hasFile = true,
                readingStatus = ReadingStatus.Unread,
                progressPercent = 0.0,
                location = null,
                lastReadAtMillis = null,
                favourite = false,
                rating = 0,
            ),
            BookSummary(
                id = FRANKENSTEIN_ID,
                workId = "019b6f3e-5555-7000-8000-000000000005",
                type = BookType.Ebook,
                title = "Frankenstein",
                author = "Mary Shelley",
                series = null,
                coverVersion = "c-2c180488",
                hasFile = true,
                readingStatus = ReadingStatus.Finished,
                progressPercent = 100.0,
                location = "epubcfi(/6/2!/4/2,/1:0)",
                lastReadAtMillis = FIXED_NOW - 200_000_000,
                favourite = false,
                rating = 4,
            ),
            BookSummary(
                id = PRIDE_ID,
                workId = "019b6f3e-5555-7000-8000-000000000006",
                type = BookType.Ebook,
                title = "Pride and Prejudice",
                author = "Jane Austen",
                series = null,
                coverVersion = "c-0a229ae8",
                hasFile = true,
                readingStatus = ReadingStatus.Finished,
                progressPercent = 100.0,
                location = "epubcfi(/6/2!/4/2,/1:0)",
                lastReadAtMillis = FIXED_NOW - 250_000_000,
                favourite = true,
                rating = 5,
            ),
            BookSummary(
                id = DALLOWAY_ID,
                workId = "019b6f3e-5555-7000-8000-000000000007",
                type = BookType.Physical,
                title = "Mrs. Dalloway",
                author = "Virginia Woolf",
                series = null,
                coverVersion = "c-405951d2",
                hasFile = false,
                readingStatus = ReadingStatus.Unread,
                progressPercent = 0.0,
                location = null,
                lastReadAtMillis = null,
                favourite = false,
                rating = 0,
            ),
            BookSummary(
                id = ODYSSEY_ID,
                workId = "019b6f3e-5555-7000-8000-000000000008",
                type = BookType.Audiobook,
                title = "The Odyssey",
                author = "Homer",
                series = null,
                coverVersion = "c-d238febc",
                hasFile = true,
                downloaded = true,
                readingStatus = ReadingStatus.Reading,
                progressPercent = 55.0,
                location = "audio:42.0",
                lastReadAtMillis = FIXED_NOW - 300_000_000,
                favourite = false,
                rating = 4,
            ),
            BookSummary(
                id = HEART_ID,
                workId = "019b6f3e-5555-7000-8000-000000000009",
                type = BookType.Ebook,
                title = "Heart of Darkness",
                author = "Joseph Conrad",
                series = null,
                coverVersion = "c-1af9953d",
                hasFile = true,
                readingStatus = ReadingStatus.Finished,
                progressPercent = 100.0,
                location = "epubcfi(/6/2!/4/2,/1:0)",
                lastReadAtMillis = FIXED_NOW - 400_000_000,
                favourite = false,
                rating = 0,
            ),
            BookSummary(
                id = MIDDLEMARCH_AUDIO_ID,
                workId = MIDDLEMARCH_WORK,
                type = BookType.Audiobook,
                title = "Middlemarch",
                author = "George Eliot",
                series = "The World's Classics",
                coverVersion = "c-e9588f92",
                hasFile = true,
                readingStatus = ReadingStatus.Unread,
                progressPercent = 0.0,
                location = null,
                lastReadAtMillis = null,
                favourite = true,
                rating = 4,
            ),
        )

    val desk =
        HomeDesk(
            current = summaries.first { it.id == MOBY_ID && it.type == BookType.Ebook },
            open = summaries.filter { it.id == MIDDLEMARCH_ID || it.id == MEDITATIONS_ID },
        )

    val annotations: List<Annotation> =
        listOf(
            Annotation(
                id = ANNOTATION_ISHMAEL,
                bookId = MOBY_ID,
                kind = AnnotationKind.Passage,
                selectedText = "Call me Ishmael.",
                content = "The start.",
                highlightColour = "rose",
                cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:14)",
                sourceAnchorKind = "epub_cfi",
                sourceAnchorValue = null,
                contextBefore = "Chapter 1. Loomings. ",
                contextAfter = " Some years ago",
                passageTitle = "Chapter 1",
                passageEnd = null,
                topicIds = listOf(TOPIC_ATTENTION),
                placedState = PlacedState.Placed,
                createdAtMillis = NOVEMBER_20,
                updatedAtMillis = NOVEMBER_20,
                deletedAtMillis = null,
            ),
            Annotation(
                id = ANNOTATION_UNHISTORIC,
                bookId = MIDDLEMARCH_ID,
                kind = AnnotationKind.Passage,
                selectedText = "The growing good of the world is partly dependent on unhistoric acts…",
                content = "",
                highlightColour = "amber",
                cfiRange = "epubcfi(/6/22!/4/2,/1:0,/1:70)",
                sourceAnchorKind = "epub_cfi",
                sourceAnchorValue = null,
                contextBefore = "But the effect of her being on those around her was incalculably diffusive:",
                contextAfter = " and that things are not so ill",
                passageTitle = "Finale",
                passageEnd = null,
                topicIds = listOf(TOPIC_MORAL_LUCK),
                placedState = PlacedState.Placed,
                createdAtMillis = OCTOBER_14,
                updatedAtMillis = OCTOBER_14,
                deletedAtMillis = null,
            ),
            Annotation(
                id = ANNOTATION_SILENCE,
                bookId = MIDDLEMARCH_ID,
                kind = AnnotationKind.Note,
                selectedText = "…we should die of that roar which lies on the other side of silence.",
                content = "The whole book in one sentence. Use for the essay on attention.",
                highlightColour = "sage",
                cfiRange = "epubcfi(/6/14!/4/2,/1:0,/1:68)",
                sourceAnchorKind = "epub_cfi",
                sourceAnchorValue = null,
                contextBefore =
                    "If we had a keen vision and feeling of all ordinary human life, it would be like hearing the grass grow " +
                        "and the squirrel's heart beat, and ",
                contextAfter = " As it is, the quickest of us walk about well wadded with stupidity.",
                passageTitle = "Chapter 20",
                passageEnd = null,
                topicIds = listOf(TOPIC_ATTENTION),
                placedState = PlacedState.Placed,
                createdAtMillis = OCTOBER_12,
                updatedAtMillis = DECEMBER_10,
                deletedAtMillis = null,
            ),
            Annotation(
                id = ANNOTATION_MIND,
                bookId = MEDITATIONS_ID,
                kind = AnnotationKind.Note,
                selectedText = "You have power over your mind - not outside events. Realize this, and you will find strength.",
                content = "Remember this on the morning train.",
                highlightColour = "blue",
                cfiRange = null,
                sourceAnchorKind = "audio_position",
                sourceAnchorValue = "audio:420.0",
                contextBefore = null,
                contextAfter = null,
                passageTitle = "Book four",
                passageEnd = null,
                topicIds = listOf(TOPIC_MEMORY),
                placedState = PlacedState.Placed,
                createdAtMillis = NOVEMBER_3,
                updatedAtMillis = NOVEMBER_3,
                deletedAtMillis = null,
            ),
            Annotation(
                id = ANNOTATION_CREATURE,
                bookId = FRANKENSTEIN_ID,
                kind = AnnotationKind.Note,
                selectedText = "I ought to be thy Adam, but I am rather the fallen angel.",
                content = "Who is the creature here? Keep for the attention essay.",
                highlightColour = "amber",
                cfiRange = "epubcfi(/6/18!/4/2,/1:0,/1:58)",
                sourceAnchorKind = "epub_cfi",
                sourceAnchorValue = null,
                contextBefore = null,
                contextAfter = null,
                passageTitle = "Chapter 10",
                passageEnd = null,
                topicIds = listOf(TOPIC_ATTENTION, TOPIC_MEMORY),
                placedState = PlacedState.NotPlaced,
                createdAtMillis = DECEMBER_10,
                updatedAtMillis = DECEMBER_10,
                deletedAtMillis = null,
            ),
        )

    val middlemarchBook =
        Book(
            id = MIDDLEMARCH_ID,
            workId = MIDDLEMARCH_WORK,
            type = BookType.Ebook,
            title = "Middlemarch",
            author = "George Eliot",
            subtitle = "A Study of Provincial Life",
            series = "The World's Classics",
            volume = "3",
            language = "en",
            published = "1871",
            description =
                "<p><i>Middlemarch</i> follows the lives of the residents of a provincial English town.</p>" +
                    "<p>George Eliot weaves together ambition, marriage and reform.&#8212; A study of &quot;ordinary&quot; life.</p>" +
                    "<script>alert('not text')</script>",
            format = "epub",
            hasFile = true,
            coverVersion = "c-e9588f92",
            rating = 4,
            favourite = true,
            readingStatus = ReadingStatus.Reading,
            progressPercent = 31.0,
            location = "epubcfi(/6/10!/4/4,/1:0)",
            lastReadAtMillis = FIXED_NOW - 3600_000,
            finishedAtMillis = null,
            duration = null,
            narrator = null,
        )

    val middlemarchDetail =
        BookDetail(
            book = middlemarchBook,
            editions = listOf(summaries.first { it.id == MIDDLEMARCH_AUDIO_ID }),
            collections = listOf(collections.first { it.id == COLLECTION_CLASSICS }),
            localFile = null,
        )

    val mobyBook =
        Book(
            id = MOBY_ID,
            workId = MOBY_WORK,
            type = BookType.Ebook,
            title = "Moby-Dick",
            author = "Herman Melville",
            subtitle = "or, The Whale",
            series = null,
            volume = null,
            language = "en",
            published = "1851",
            description = "<p>Ishmael sails on the whaling ship <b>Pequod</b> under Captain Ahab.</p>",
            format = "epub",
            hasFile = true,
            coverVersion = "c-e7a021ba",
            rating = 5,
            favourite = false,
            readingStatus = ReadingStatus.Reading,
            progressPercent = 8.0,
            location = "epubcfi(/6/2!/4/2,/1:0)",
            lastReadAtMillis = FIXED_NOW - 7200_000,
            finishedAtMillis = null,
            duration = null,
            narrator = null,
        )

    val mobyDetail =
        BookDetail(
            book = mobyBook,
            editions = emptyList(),
            collections =
                listOf(
                    collections.first { it.id == COLLECTION_CLASSICS },
                    collections.first { it.id == COLLECTION_VICTORIAN },
                ),
            localFile =
                LocalFileInfo(
                    bookId = MOBY_ID,
                    state = LocalFileState.Done,
                    bytes = 2_432_000,
                    totalBytes = 2_432_000,
                    localPath = "/books/$MOBY_ID.epub",
                    updatedAtMillis = FIXED_NOW - 100_000,
                ),
        )

    val meditationsBook =
        Book(
            id = MEDITATIONS_ID,
            workId = "019b6f3e-5555-7000-8000-000000000003",
            type = BookType.Audiobook,
            title = "Meditations",
            author = "Marcus Aurelius",
            subtitle = null,
            series = null,
            volume = null,
            language = "en",
            published = "180",
            description = "<p>Notes written for himself by the Roman emperor.</p>",
            format = "m4b",
            hasFile = true,
            coverVersion = "c-41082fb4",
            rating = 5,
            favourite = true,
            readingStatus = ReadingStatus.Finished,
            progressPercent = 100.0,
            location = "audio:1234.5",
            lastReadAtMillis = FIXED_NOW - 86_400_000,
            finishedAtMillis = FIXED_NOW - 86_400_000,
            duration = "05:32:10",
            narrator = "A. Reader",
        )

    val meditationsDetail =
        BookDetail(
            book = meditationsBook,
            editions = emptyList(),
            collections = listOf(collections.first { it.id == COLLECTION_PHILOSOPHY }),
            localFile = null,
        )

    fun bookFor(bookId: String): Book? =
        when (bookId) {
            MIDDLEMARCH_ID -> {
                middlemarchBook
            }

            MOBY_ID -> {
                mobyBook
            }

            MEDITATIONS_ID -> {
                meditationsBook
            }

            else -> {
                summaries.firstOrNull { it.id == bookId }?.let { summary ->
                    Book(
                        id = summary.id,
                        workId = summary.workId,
                        type = summary.type,
                        title = summary.title,
                        author = summary.author,
                        subtitle = null,
                        series = summary.series,
                        volume = null,
                        language = "en",
                        published = null,
                        description = null,
                        format = if (summary.type == BookType.Audiobook) "m4b" else "epub",
                        hasFile = summary.hasFile,
                        coverVersion = summary.coverVersion,
                        rating = summary.rating,
                        favourite = summary.favourite,
                        readingStatus = summary.readingStatus,
                        progressPercent = summary.progressPercent,
                        location = summary.location,
                        lastReadAtMillis = summary.lastReadAtMillis,
                        finishedAtMillis = null,
                        duration = null,
                        narrator = null,
                    )
                }
            }
        }

    fun detailFor(bookId: String): BookDetail? =
        when (bookId) {
            MIDDLEMARCH_ID -> middlemarchDetail
            MOBY_ID -> mobyDetail
            MEDITATIONS_ID -> meditationsDetail
            else -> bookFor(bookId)?.let { book -> BookDetail(book, emptyList(), emptyList(), null) }
        }
}

/** Draws the approved design's public-domain cover art in tests. */
class TestCoverImageProvider : CoverImageProvider {
    @Composable
    override fun CoverImage(
        bookId: String,
        coverVersion: String,
        widthPx: Int,
        contentDescription: String?,
        onUnavailable: () -> Unit,
        modifier: Modifier,
    ) {
        val bitmap = remember(bookId, coverVersion) { loadBitmap(bookId) }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = ContentScale.Crop,
            )
        } else {
            LaunchedEffect(bookId) { onUnavailable() }
        }
    }

    @Composable
    override fun CoverImageFromPath(
        path: String?,
        cacheKey: String,
        widthPx: Int,
        contentDescription: String?,
        onUnavailable: () -> Unit,
        modifier: Modifier,
    ) {
        val bookId = remember(path, cacheKey) { bookIdFromCoverPath(path) }
        val bitmap = remember(bookId) { bookId?.let(::loadBitmap) }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = ContentScale.Crop,
            )
        } else {
            LaunchedEffect(bookId) { onUnavailable() }
        }
    }

    private fun loadBitmap(bookId: String): ImageBitmap? {
        val asset = SampleData.coverAsset(bookId) ?: return null
        val stream = javaClass.classLoader?.getResourceAsStream("covers/$asset.jpg") ?: return null
        return stream.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }

    private fun bookIdFromCoverPath(path: String?): String? {
        val value = path?.trim().orEmpty()
        if (!value.startsWith("/mobile/v1/")) return null
        val match = Regex("/mobile/v1/books/([^/?]+)/cover").find(value) ?: return null
        val raw = match.groupValues[1]
        return runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }
}

/** In-memory daily highlight store for ViewModel tests. */
class InMemoryDailyHighlightStore : page.nostos.app.data.DailyHighlightStore {
    var day: String? = null
    var id: String? = null
    val remembered = mutableListOf<Pair<String, String>>()

    override fun chosenId(dayKey: String): String? = if (day == dayKey) id else null

    override fun remember(
        dayKey: String,
        id: String,
    ) {
        day = dayKey
        this.id = id
        remembered += dayKey to id
    }
}

/** In-memory recent search store for ViewModel tests. */
class InMemoryRecentSearchStore(
    initial: List<String> = emptyList(),
) : page.nostos.app.data.RecentSearchStore {
    private val items = initial.toMutableList()

    override fun load(): List<String> = items.toList()

    override fun add(query: String): List<String> {
        val updated =
            page.nostos.app.data
                .addRecentSearch(items, query)
        items.clear()
        items += updated
        return items.toList()
    }

    override fun clear() {
        items.clear()
    }
}

/** In-memory library choices store for ViewModel tests. */
class InMemoryLibraryChoicesStore(
    initial: page.nostos.app.data.LibraryChoices =
        page.nostos.app.data
            .LibraryChoices(),
) : page.nostos.app.data.LibraryChoicesStore {
    var choices = initial
        private set
    var saves = 0
        private set

    override fun load(): page.nostos.app.data.LibraryChoices = choices

    override fun save(choices: page.nostos.app.data.LibraryChoices) {
        this.choices = choices
        saves += 1
    }
}
