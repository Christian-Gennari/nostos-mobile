package page.nostos.shared.store

import androidx.room.Embedded
import androidx.room.Relation

/** The light book columns a grid or desk needs; never note bodies. */
internal data class BookSummaryRow(
    val id: String,
    val workId: String,
    val type: String,
    val title: String,
    val author: String?,
    val series: String?,
    val coverVersion: String?,
    val format: String?,
    val hasFile: Boolean,
    val downloaded: Boolean,
    val readingStatus: String,
    val progressPercent: Double,
    val location: String?,
    val lastReadAtMillis: Long?,
    val favourite: Boolean,
    val rating: Int,
    val addedAtMillis: Long,
    val finishedAtMillis: Long? = null,
    val pageCount: Int? = null,
    val personalReview: String? = null,
    val editionRating: Int = 0,
    val editionReview: String? = null,
    val publisher: String? = null,
    val placeOfPublication: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val edition: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val categories: String? = null,
    val firstPublished: String? = null,
    val editionDescription: String? = null,
    val editionSubtitle: String? = null,
    val duration: String? = null,
    val narrator: String? = null,
)

internal data class LibraryCountsRow(
    val allCount: Int,
    val notStarted: Int,
    val reading: Int,
    val favourites: Int,
    val finished: Int,
    val unsorted: Int,
    val audiobooks: Int,
    val ebooks: Int,
    val pdfs: Int,
    val physical: Int,
)

internal data class CollectionWorkCountRow(
    val collectionId: String,
    val workCount: Int,
)

internal data class BookAddedAtRow(
    val id: String,
    val addedAtMillis: Long,
)

internal data class EditionCoverRow(
    val id: String,
    val workId: String,
    val type: String,
    val coverVersion: String?,
)

internal data class BookFinishedRow(
    val id: String,
    val workId: String,
    val readingStatus: String,
    val progressPercent: Double,
    val location: String?,
    val lastReadAtMillis: Long?,
    val finishedAtMillis: Long?,
)

internal data class AnnotationWithTopics(
    @Embedded val annotation: AnnotationEntity,
    @Relation(parentColumn = "id", entityColumn = "annotationId")
    val topicLinks: List<AnnotationTopicEntity>,
)

internal data class BookSearchRow(
    val id: String,
    val workId: String,
    val type: String,
    val title: String,
    val author: String?,
    val subtitle: String? = null,
    val series: String?,
    val description: String? = null,
    val coverVersion: String?,
    val format: String?,
    val hasFile: Boolean,
    val downloaded: Boolean,
    val readingStatus: String,
    val progressPercent: Double,
    val location: String?,
    val lastReadAtMillis: Long?,
    val favourite: Boolean,
    val rating: Int,
)

internal data class LocalFileWithBookRow(
    val bookId: String,
    val title: String?,
    val author: String?,
    val coverVersion: String?,
    val type: String?,
    val format: String?,
    val state: String,
    val bytes: Long,
    val totalBytes: Long?,
    val version: String?,
    val etag: String?,
    val localPath: String?,
    val partialPath: String?,
    val failureReason: String?,
    val updatedAtMillis: Long,
    val needsRefresh: Boolean,
)

internal data class BookCollectionLinkRow(
    val collectionId: String,
    val bookId: String,
)
