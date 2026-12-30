package page.nostos.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import page.nostos.app.data.LOCAL_COVER_PREFIX
import page.nostos.app.data.coverCacheKey
import page.nostos.app.data.coverRequestWidth
import page.nostos.app.data.coverUrl
import page.nostos.app.data.coverUrlFromPath
import page.nostos.app.data.fallbackCoverWidths
import page.nostos.app.data.localCoverFile
import java.io.File

/** The crossfade used when a cover arrives, skipped for reduced motion. */
private const val COVER_FADE_MILLIS = 120

/** How much disk space covers may keep; files are reused offline. */
private const val COVER_DISK_CACHE_BYTES = 64L * 1024L * 1024L

/** Builds the app's one Coil loader on the app's own OkHttp client. */
fun buildCoverImageLoader(
    context: Context,
    okHttpClient: OkHttpClient,
): ImageLoader =
    ImageLoader
        .Builder(context.applicationContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
        }.diskCache {
            DiskCache
                .Builder()
                .directory(File(context.applicationContext.cacheDir, "covers").absolutePath.toPath())
                .maxSizeBytes(COVER_DISK_CACHE_BYTES)
                .build()
        }.memoryCache {
            MemoryCache.Builder().maxSizePercent(context.applicationContext, 0.15).build()
        }.build()

/**
 * Loads covers from `/mobile/v1/books/{id}/cover?width=` through the
 * authenticated OkHttp client. Cache keys include the cover version, so a
 * changed cover is fetched again and an unchanged one works offline.
 */
class CoilCoverImageProvider(
    private val context: Context,
    private val imageLoader: ImageLoader,
    private val originProvider: () -> String?,
) : CoverImageProvider {
    @Composable
    override fun CoverImage(
        bookId: String,
        coverVersion: String,
        widthPx: Int,
        contentDescription: String?,
        onUnavailable: () -> Unit,
        modifier: Modifier,
    ) {
        val fadeMillis = if (LocalReducedMotion.current) 0 else COVER_FADE_MILLIS
        val requestWidth = coverRequestWidth(widthPx)
        val key = coverCacheKey(bookId, coverVersion, requestWidth)
        // While a chosen cover waits to upload, show the private local copy
        // instead of the server's old cover.
        if (coverVersion.startsWith(LOCAL_COVER_PREFIX)) {
            val file = localCoverFile(context, bookId)
            val localRequest =
                remember(bookId, coverVersion, file.exists(), fadeMillis, key) {
                    ImageRequest
                        .Builder(context)
                        .data(file)
                        .memoryCacheKey(key)
                        .crossfade(fadeMillis)
                        .build()
                }
            if (file.exists()) {
                Box(modifier = modifier) {
                    AsyncImage(
                        model = localRequest,
                        onError = { onUnavailable() },
                        contentDescription = contentDescription,
                        imageLoader = imageLoader,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                return
            }
        }
        val origin = originProvider()
        if (origin == null) {
            LaunchedEffect(Unit) { onUnavailable() }
            return
        }
        val request =
            remember(bookId, coverVersion, requestWidth, origin, fadeMillis, key) {
                ImageRequest
                    .Builder(context)
                    .data(coverUrl(origin, bookId, requestWidth))
                    .diskCacheKey(key)
                    .memoryCacheKey(key)
                    .crossfade(fadeMillis)
                    .build()
            }
        Box(modifier = modifier) {
            // Other fixed sizes of the same cover version show at once from the
            // cache while the right size loads, and stay if that load fails.
            fallbackCoverWidths(requestWidth).forEach { fallbackWidth ->
                val fallbackKey = coverCacheKey(bookId, coverVersion, fallbackWidth)
                val fallbackRequest =
                    remember(bookId, coverVersion, fallbackWidth, fallbackKey) {
                        ImageRequest
                            .Builder(context)
                            // A plain key is not a loadable network URL: only the
                            // cache can answer this request.
                            .data(fallbackKey)
                            .diskCacheKey(fallbackKey)
                            .memoryCacheKey(fallbackKey)
                            .build()
                    }
                AsyncImage(
                    model = fallbackRequest,
                    contentDescription = null,
                    imageLoader = imageLoader,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            AsyncImage(
                model = request,
                onError = { onUnavailable() },
                contentDescription = contentDescription,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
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
        val origin = originProvider()
        if (origin == null) {
            LaunchedEffect(Unit) { onUnavailable() }
            return
        }
        val requestWidth = coverRequestWidth(widthPx)
        val url =
            remember(path, origin, requestWidth) {
                coverUrlFromPath(origin, path, requestWidth)
            }
        if (url == null) {
            LaunchedEffect(Unit) { onUnavailable() }
            return
        }
        val fadeMillis = if (LocalReducedMotion.current) 0 else COVER_FADE_MILLIS
        val key = "$cacheKey|$requestWidth"
        val request =
            remember(url, key, fadeMillis) {
                ImageRequest
                    .Builder(context)
                    .data(url)
                    .diskCacheKey(key)
                    .memoryCacheKey(key)
                    .crossfade(fadeMillis)
                    .build()
            }
        Box(modifier = modifier) {
            AsyncImage(
                model = request,
                onError = { onUnavailable() },
                contentDescription = contentDescription,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
