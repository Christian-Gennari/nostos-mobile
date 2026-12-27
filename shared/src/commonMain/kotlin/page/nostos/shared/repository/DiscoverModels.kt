package page.nostos.shared.repository

import page.nostos.shared.protocol.DiscoverCollectionOptionDto
import page.nostos.shared.protocol.DiscoverPickDto
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverResponseDto
import page.nostos.shared.protocol.DiscoverShelfPickDto

/** The reading moods the Discover table can be opened with. */
enum class DiscoverMood(
    val wire: String,
) {
    All("all"),
    Short("short"),
    Atmospheric("atmospheric"),
    Essays("essays"),
    Audio("audio"),
    ;

    companion object {
        fun fromWire(value: String?): DiscoverMood = entries.firstOrNull { it.wire == value?.trim()?.lowercase() } ?: All
    }
}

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

/** One editorial pick on the Discover table. */
data class DiscoverPick(
    val key: String,
    val title: String,
    val author: String,
    val isbn: String? = null,
    val publishedDate: String? = null,
    val lengthLabel: String? = null,
    val formatLabel: String = "",
    val mediaKind: String = "",
    val sourceLabel: String = "",
    val why: String = "",
    val signal: String = "",
    val recommendedBy: String = "",
    val isInstantDownload: Boolean = false,
    val providerId: String? = null,
    val externalId: String? = null,
    val coverUrl: String? = null,
    val readingListEntryId: String? = null,
    val readingListTier: String? = null,
    val ownedBookId: String? = null,
)

/** One book already waiting on a shelf or in To read. */
data class DiscoverShelfPick(
    val kind: String,
    val title: String,
    val author: String? = null,
    val why: String = "",
    val originLabel: String = "",
    val readingListEntryId: String? = null,
    val bookId: String? = null,
    val coverUrl: String? = null,
    val coverVersion: String? = null,
    val format: String? = null,
)

/** One collection the reader can exclude from Discover picks. */
data class DiscoverCollectionOption(
    val id: String,
    val name: String,
    val bookCount: Int = 0,
)

/** One cached Discover answer for a mood. */
data class DiscoverSnapshot(
    val mood: DiscoverMood,
    val seed: Int,
    val preferences: DiscoverPreferences,
    val libraryBookCount: Int,
    val usingLibrarySignals: Boolean,
    val spotlight: DiscoverPick?,
    val table: List<DiscoverPick>,
    val waitingOnShelves: List<DiscoverShelfPick>,
    val collections: List<DiscoverCollectionOption>,
    val fetchedAtMillis: Long,
)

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

internal fun DiscoverPickDto.toModel(): DiscoverPick =
    DiscoverPick(
        key = key,
        title = title,
        author = author,
        isbn = isbn,
        publishedDate = publishedDate,
        lengthLabel = lengthLabel,
        formatLabel = formatLabel,
        mediaKind = mediaKind,
        sourceLabel = sourceLabel,
        why = why,
        signal = signal,
        recommendedBy = recommendedBy,
        isInstantDownload = isInstantDownload,
        providerId = providerId,
        externalId = externalId,
        coverUrl = coverUrl,
        readingListEntryId = readingListEntryId,
        readingListTier = readingListTier,
        ownedBookId = ownedBookId,
    )

internal fun DiscoverShelfPickDto.toModel(): DiscoverShelfPick =
    DiscoverShelfPick(
        kind = kind,
        title = title,
        author = author,
        why = why,
        originLabel = originLabel,
        readingListEntryId = readingListEntryId,
        bookId = bookId,
        coverUrl = coverUrl,
        coverVersion = coverVersion,
        format = format,
    )

internal fun DiscoverCollectionOptionDto.toModel(): DiscoverCollectionOption =
    DiscoverCollectionOption(
        id = id,
        name = name,
        bookCount = bookCount,
    )

internal fun DiscoverResponseDto.toModel(
    mood: String,
    seed: Int,
    fetchedAtMillis: Long,
): DiscoverSnapshot =
    DiscoverSnapshot(
        mood = DiscoverMood.fromWire(mood),
        seed = seed,
        preferences = preferences.toModel(),
        libraryBookCount = libraryBookCount,
        usingLibrarySignals = usingLibrarySignals,
        spotlight = spotlight?.toModel(),
        table = table.map { it.toModel() },
        waitingOnShelves = waitingOnShelves.map { it.toModel() },
        collections = collections.map { it.toModel() },
        fetchedAtMillis = fetchedAtMillis,
    )
