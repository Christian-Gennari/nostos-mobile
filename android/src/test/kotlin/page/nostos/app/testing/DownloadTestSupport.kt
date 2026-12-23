package page.nostos.app.testing

import android.app.Application
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.work.testing.WorkManagerTestInitHelper
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import page.nostos.app.AppContainer
import page.nostos.app.data.AndroidPairingKeyManager
import page.nostos.app.data.AndroidSessionStore
import page.nostos.app.data.AndroidTokenStore
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.DiskSpaceChecker
import page.nostos.app.data.DownloadNetworkChecker
import page.nostos.app.data.DownloadPreferences
import page.nostos.app.data.DownloadWorkScheduler
import page.nostos.app.data.ThemeStore
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.util.LocalClock
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

data class FakeDownloadBook(
    val id: String,
    var title: String,
    var author: String? = null,
    var format: String = "epub",
    var bytes: ByteArray? = null,
    var version: String = "f1",
    val collectionIds: MutableList<String> = mutableListOf(),
    var sendFingerprint: Boolean = true,
    var type: String = "ebook",
    var mediaType: String? = null,
    var durationSeconds: Double? = null,
    var trackBytes: List<ByteArray> = emptyList(),
)

data class FakeFileRequest(
    val bookId: String,
    val range: String?,
    val ifRange: String?,
    val authorization: String?,
)

class FakeDownloadServer {
    val books = linkedMapOf<String, FakeDownloadBook>()
    val collections = linkedMapOf<String, Pair<String, String?>>()
    val fileRequests: MutableList<FakeFileRequest> = Collections.synchronizedList(mutableListOf())
    var fileGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    var fileResponder: (suspend MockRequestHandleScope.(HttpRequestData, FakeDownloadBook) -> HttpResponseData)? = null

    @Volatile
    private var revisionCounter = 1

    @Volatile
    var revision: String = "rev-1"
        private set

    private fun touch() {
        revisionCounter += 1
        revision = "rev-$revisionCounter"
    }

    fun addBook(book: FakeDownloadBook): FakeDownloadBook {
        books[book.id] = book
        touch()
        return book
    }

    fun addCollection(
        id: String,
        name: String,
        parentId: String? = null,
    ) {
        collections[id] = name to parentId
        touch()
    }

    fun setFile(
        bookId: String,
        bytes: ByteArray,
        version: String = "f${revisionCounter + 1}",
    ) {
        val book = books.getValue(bookId)
        book.bytes = bytes
        book.version = version
        touch()
    }

    fun setTracks(
        bookId: String,
        tracks: List<ByteArray>,
    ) {
        val book = books.getValue(bookId)
        book.trackBytes = tracks
        book.type = "audiobook"
        book.mediaType = "audiobook"
        book.durationSeconds = tracks.size * 10.0
        touch()
    }

    fun createEngine(): HttpClientEngine =
        MockEngine { request ->
            val path = request.url.encodedPath
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                path == "/mobile/v1/capabilities" -> {
                    respond(
                        """{"protocol":"1","server_version":"1.4.2","features":[""" +
                            """"pairing","topics","annotations","progress","files","library","collections"]}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                path == "/mobile/v1/account" -> {
                    respond("""{"account":"account-1"}""", HttpStatusCode.OK, json)
                }

                path == "/mobile/v1/topics/sync" -> {
                    respond(
                        """{"topic_kinds":[],"topics":[],"remapped_ids":{},""" +
                            """"cursor":"2026-12-22T12:00:00Z","kinds_cursor":"2026-12-22T12:00:00Z"}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                path == "/mobile/v1/annotations/sync" -> {
                    respond("""{"annotations":[],"cursor":"2026-12-22T12:00:00Z"}""", HttpStatusCode.OK, json)
                }

                path == "/mobile/v1/progress/sync" -> {
                    respond("""{"entries":[],"cursor":"2026-12-22T12:00:00Z"}""", HttpStatusCode.OK, json)
                }

                path == "/mobile/v1/library/revision" -> {
                    respond("""{"revision":"$revision"}""", HttpStatusCode.OK, json)
                }

                path == "/mobile/v1/library" -> {
                    respond(
                        libraryJson(),
                        HttpStatusCode.OK,
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json"),
                            HttpHeaders.ETag to listOf("\"library-$revision\""),
                            "X-Nostos-Revision" to listOf(revision),
                        ),
                    )
                }

                path == "/mobile/v1/collections" -> {
                    respond(
                        collectionsJson(),
                        HttpStatusCode.OK,
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json"),
                            HttpHeaders.ETag to listOf("\"collections-$revision\""),
                            "X-Nostos-Revision" to listOf(revision),
                        ),
                    )
                }

                path.startsWith("/mobile/v1/books/") && path.contains("/tracks/") -> {
                    val rest = path.removePrefix("/mobile/v1/books/")
                    val bookId = rest.substringBefore("/tracks/")
                    val index =
                        rest.substringAfter("/tracks/").toIntOrNull() ?: return@MockEngine respond("", HttpStatusCode.NotFound, headersOf())
                    val book = books[bookId] ?: return@MockEngine respond("", HttpStatusCode.NotFound, headersOf())
                    val bytes = book.trackBytes.getOrNull(index - 1) ?: return@MockEngine respond("", HttpStatusCode.NotFound, headersOf())
                    val slice = bytes.copyOfRange(0, bytes.size)
                    respond(
                        slice,
                        HttpStatusCode.OK,
                        Headers.build {
                            append(HttpHeaders.ContentType, "audio/mpeg")
                            append(HttpHeaders.ETag, "\"track-$bookId-$index\"")
                            append(HttpHeaders.AcceptRanges, "bytes")
                            append(HttpHeaders.ContentLength, slice.size.toString())
                        },
                    )
                }

                path.startsWith("/mobile/v1/books/") && path.endsWith("/file") -> {
                    val bookId = path.removePrefix("/mobile/v1/books/").removeSuffix("/file")
                    val book = books[bookId] ?: return@MockEngine respond("", HttpStatusCode.NotFound, headersOf())
                    val range = request.headers["Range"]
                    val ifRange = request.headers["If-Range"]
                    fileRequests += FakeFileRequest(bookId, range, ifRange, request.headers["Authorization"])
                    fileGate?.await()
                    val custom = fileResponder
                    if (custom != null) {
                        custom.invoke(this, request, book)
                    } else {
                        serveFile(book, range, ifRange)
                    }
                }

                else -> {
                    respond("", HttpStatusCode.NotFound, headersOf())
                }
            }
        }

    private suspend fun MockRequestHandleScope.serveFile(
        book: FakeDownloadBook,
        range: String?,
        ifRange: String?,
    ): HttpResponseData {
        val bytes = book.bytes ?: return respond("", HttpStatusCode.NotFound, headersOf())
        val etag = "\"${book.version}\""
        val baseHeaders =
            mapOf(
                HttpHeaders.ContentType to "application/octet-stream",
                HttpHeaders.ETag to etag,
                HttpHeaders.AcceptRanges to "bytes",
                HttpHeaders.CacheControl to "no-store",
            )
        val honorRange = ifRange == null || ifRange == etag
        if (range != null && honorRange) {
            val spec = range.removePrefix("bytes=").trim()
            val start = spec.substringBefore('-').trim().toLongOrNull()
            if (start == null || start < 0 || start >= bytes.size) {
                return respond(
                    ByteArray(0),
                    HttpStatusCode.RequestedRangeNotSatisfiable,
                    Headers.build { append(HttpHeaders.ContentRange, "bytes */${bytes.size}") },
                )
            }
            val slice = bytes.copyOfRange(start.toInt(), bytes.size)
            val headers =
                Headers.build {
                    baseHeaders.forEach { (name, value) -> append(name, value) }
                    append(HttpHeaders.ContentRange, "bytes $start-${bytes.size - 1}/${bytes.size}")
                    append(HttpHeaders.ContentLength, slice.size.toString())
                }
            return respond(slice, HttpStatusCode.PartialContent, headers)
        }
        val headers =
            Headers.build {
                baseHeaders.forEach { (name, value) -> append(name, value) }
                append(HttpHeaders.ContentLength, bytes.size.toString())
            }
        return respond(bytes, HttpStatusCode.OK, headers)
    }

    private fun libraryJson(): String {
        val array = JSONArray()
        for (book in books.values) {
            val item = JSONObject()
            item.put("id", book.id)
            item.put("work_id", book.id)
            item.put("type", book.type)
            item.put("title", book.title)
            if (book.author != null) item.put("author", book.author)
            item.put("format", book.format)
            item.put("has_file", book.bytes != null || book.trackBytes.isNotEmpty())
            item.put("collection_ids", JSONArray(book.collectionIds))
            if (book.mediaType != null) item.put("media_type", book.mediaType)
            if (book.durationSeconds != null) item.put("duration_seconds", book.durationSeconds)
            if (book.trackBytes.isNotEmpty()) {
                val tracks = JSONArray()
                book.trackBytes.forEachIndexed { index, bytes ->
                    val track = JSONObject()
                    track.put("index", index + 1)
                    track.put("title", "Track ${index + 1}")
                    track.put("duration_seconds", 10.0)
                    track.put("start_offset_seconds", index * 10.0)
                    track.put("size_bytes", bytes.size)
                    track.put("mime_type", "audio/mpeg")
                    track.put("etag", "\"track-${book.id}-${index + 1}\"")
                    tracks.put(track)
                }
                item.put("tracks", tracks)
            }
            if (book.bytes != null && book.sendFingerprint) {
                val bytes = book.bytes!!
                item.put("file_etag", "\"${book.version}\"")
                item.put("file_size", bytes.size)
                item.put("file_hash", sha256Hex(bytes))
                item.put("file_updated_at", book.version)
            }
            array.put(item)
        }
        val root = JSONObject()
        root.put("revision", revision)
        root.put("books", array)
        return root.toString()
    }

    private fun collectionsJson(): String {
        val array = JSONArray()
        for ((id, pair) in collections) {
            val item = JSONObject()
            item.put("id", id)
            item.put("name", pair.first)
            if (pair.second != null) item.put("parent_id", pair.second)
            array.put(item)
        }
        val root = JSONObject()
        root.put("revision", revision)
        root.put("collections", array)
        return root.toString()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

class FakeDownloadNetworkChecker(
    var metered: Boolean = false,
) : DownloadNetworkChecker {
    override fun isMetered(): Boolean = metered
}

class FakeDiskSpaceChecker(
    var available: Long = Long.MAX_VALUE / 4,
    var sequence: ArrayDeque<Long>? = null,
) : DiskSpaceChecker {
    val calls = AtomicInteger(0)

    override fun availableBytes(directory: File): Long {
        calls.incrementAndGet()
        val next = sequence?.removeFirstOrNull()
        return next ?: available
    }
}

class InMemoryDownloadPreferences(
    initial: Boolean = true,
) : DownloadPreferences {
    private val mutable = MutableStateFlow(initial)
    override val wifiOnly: StateFlow<Boolean> = mutable
    val changes = mutableListOf<Boolean>()

    override fun setWifiOnly(enabled: Boolean) {
        changes += enabled
        mutable.value = enabled
    }
}

class RecordingDownloadScheduler : DownloadWorkScheduler {
    val enqueued = mutableListOf<Pair<String, Boolean>>()
    val cancelled = mutableListOf<String>()
    var cancelAllCount = 0

    override fun enqueue(
        bookId: String,
        wifiOnly: Boolean,
    ) {
        enqueued += bookId to wifiOnly
    }

    override fun cancel(bookId: String) {
        cancelled += bookId
    }

    override fun cancelAll() {
        cancelAllCount += 1
    }
}

class DownloadTestKit(
    val container: AppContainer,
    val server: FakeDownloadServer,
    val network: FakeDownloadNetworkChecker,
    val disk: FakeDiskSpaceChecker,
    val scheduler: RecordingDownloadScheduler,
    val prefs: InMemoryDownloadPreferences,
    val scope: CoroutineScope,
    val dbName: String,
) {
    fun cancel() {
        scope.cancel()
    }
}

private val kitCounter = AtomicInteger(0)
private const val FIXED_TIME = 1_790_000_000_000L

fun resetDownloadTestEnvironment(context: Application) {
    context
        .getSharedPreferences("nostos_session", Application.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    context
        .getSharedPreferences("nostos_preferences", Application.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    File(context.noBackupFilesDir, "device_token.bin").delete()
    File(context.filesDir, AppContainer.BOOK_FILES_DIR).deleteRecursively()
    WorkManagerTestInitHelper.initializeTestWorkManager(context)
}

fun createDownloadKit(
    context: Application,
    server: FakeDownloadServer = FakeDownloadServer(),
    network: FakeDownloadNetworkChecker = FakeDownloadNetworkChecker(),
    disk: FakeDiskSpaceChecker = FakeDiskSpaceChecker(),
    prefs: InMemoryDownloadPreferences = InMemoryDownloadPreferences(),
    paired: Boolean = true,
): DownloadTestKit {
    val dbName = "download-test-${kitCounter.incrementAndGet()}.db"
    val keys = TestTokenKeyProvider()
    val sessionStore = AndroidSessionStore(context)
    val tokenStore = AndroidTokenStore(context, keys)
    runBlocking {
        if (paired) {
            sessionStore.save(
                Session(
                    origin = "https://nostos.test",
                    deviceName = "Pixel 10",
                    accountState = AccountState.SignedIn,
                    accountId = "account-1",
                ),
            )
            tokenStore.save("tok-1")
        }
    }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val scheduler = RecordingDownloadScheduler()
    val container =
        AppContainer(
            context = context,
            scope = scope,
            sessionStore = sessionStore,
            tokenStore = tokenStore,
            themeStore = ThemeStore(context),
            pairingKeyManager = AndroidPairingKeyManager(context),
            deviceNameProvider = DeviceNameProvider { "Pixel 10" },
            engineFactory = { server.createEngine() },
            clock = LocalClock { FIXED_TIME },
            databaseName = dbName,
            openDatabase = { testContext, name ->
                page.nostos.shared.store
                    .openNostosDatabase(testContext, name, AndroidSQLiteDriver())
            },
            captureDatabaseName = "$dbName-capture",
            openCaptureDatabase = { testContext, name ->
                page.nostos.shared.store
                    .openCaptureDatabase(testContext, name, AndroidSQLiteDriver())
            },
            downloadPreferences = prefs,
            diskSpaceChecker = disk,
            downloadNetworkChecker = network,
            downloadSchedulerFactory = { scheduler },
        )
    return DownloadTestKit(container, server, network, disk, scheduler, prefs, scope, dbName)
}
