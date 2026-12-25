package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Book metadata returned by `GET /mobile/v1/books/lookup/{isbn}`: the web
 * app's lookup metadata in snake_case. Unknown fields are ignored.
 */
@Serializable
data class IsbnLookupResponse(
    val title: String? = null,
    val subtitle: String? = null,
    val author: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val duration: String? = null,
    val publisher: String? = null,
    @SerialName("place_of_publication")
    val placeOfPublication: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    val edition: String? = null,
    @SerialName("page_count")
    val pageCount: Int? = null,
    val language: String? = null,
    val categories: String? = null,
    val series: String? = null,
    @SerialName("volume_number")
    val volumeNumber: String? = null,
    @SerialName("first_published")
    val firstPublished: String? = null,
)
