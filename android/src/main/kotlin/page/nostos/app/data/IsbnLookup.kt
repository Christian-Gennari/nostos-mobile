package page.nostos.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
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

/**
 * Uses the paired server's ISBN lookup when it advertises `isbn_lookup` and
 * the phone is online. Without the feature or offline, keeps the current
 * Open Library lookup.
 */
class ServerFirstIsbnLookup(
    private val fallback: IsbnLookup,
    private val isOnline: () -> Boolean,
    private val supportsServerLookup: suspend () -> Boolean,
    private val apiProvider: () -> NostosApi?,
) : IsbnLookup {
    override suspend fun lookup(isbn: String): IsbnMetadata? {
        if (isOnline()) {
            val api = apiProvider()
            val supported = runCatching { supportsServerLookup() }.getOrDefault(false)
            if (api != null && supported) {
                val response =
                    try {
                        api.lookupIsbn(isbn)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: NostosError.ServerError) {
                        if (error.status == 404 || error.status == 400) return null
                        throw error
                    }
                val title = response.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                return IsbnMetadata(
                    title = title,
                    subtitle = response.subtitle?.trim()?.takeIf { it.isNotEmpty() },
                    author = response.author?.trim()?.takeIf { it.isNotEmpty() },
                    publisher = response.publisher?.trim()?.takeIf { it.isNotEmpty() },
                    publishedDate = response.publishedDate?.trim()?.takeIf { it.isNotEmpty() },
                    pageCount = response.pageCount,
                )
            }
        }
        return fallback.lookup(isbn)
    }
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
