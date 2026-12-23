package page.nostos.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Book metadata returned by the optional Open Library ISBN lookup. */
data class IsbnMetadata(
    val title: String? = null,
    val subtitle: String? = null,
    val author: String? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val pageCount: Int? = null,
)

/** Looks up ISBN metadata on Open Library; used only when the phone is online. */
interface IsbnLookup {
    suspend fun lookup(isbn: String): IsbnMetadata?
}

/** Open Library `/api/books` JSON lookup with a short timeout and quiet fallback. */
class OpenLibraryIsbnLookup(
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        },
) : IsbnLookup {
    override suspend fun lookup(isbn: String): IsbnMetadata? {
        val encoded = URLEncoder.encode("ISBN:$isbn", Charsets.UTF_8.name())
        val url = URL("https://openlibrary.org/api/books?bibkeys=$encoded&format=json&jscmd=data")
        var connection: HttpURLConnection? = null
        return runCatching {
            connection =
                (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MILLIS
                    readTimeout = TIMEOUT_MILLIS
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Nostos/android")
                }
            val code = connection?.responseCode ?: return null
            if (code !in 200..299) return null
            val body = connection?.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: return null
            val root = json.parseToJsonElement(body) as? JsonObject ?: return null
            val entry = root.values.firstOrNull() as? JsonObject ?: return null
            IsbnMetadata(
                title = entry.string("title"),
                subtitle = entry.string("subtitle"),
                author = (entry["authors"] as? JsonArray)?.firstOrNull()?.let { it as? JsonObject }?.string("name"),
                publisher = (entry["publishers"] as? JsonArray)?.firstOrNull()?.let { it as? JsonObject }?.string("name"),
                publishedDate = entry.string("publish_date"),
                pageCount = (entry["number_of_pages"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull(),
            )
        }.getOrNull().also {
            runCatching { connection?.disconnect() }
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        private const val TIMEOUT_MILLIS = 6_000
    }
}
