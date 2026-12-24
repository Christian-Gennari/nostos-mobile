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
)

internal data class BookAddedAtRow(
    val id: String,
    val addedAtMillis: Long,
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
