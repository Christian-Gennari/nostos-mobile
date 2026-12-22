package page.nostos.app.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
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
import page.nostos.app.data.coverCacheKey
import page.nostos.app.data.coverUrl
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
        modifier: Modifier,
    ) {
        val origin = originProvider() ?: return
        val fadeMillis = if (LocalReducedMotion.current) 0 else COVER_FADE_MILLIS
        val key = coverCacheKey(bookId, coverVersion, widthPx)
        val request =
            remember(bookId, coverVersion, widthPx, origin, fadeMillis, key) {
                ImageRequest
                    .Builder(context)
                    .data(coverUrl(origin, bookId, widthPx))
                    .diskCacheKey(key)
                    .memoryCacheKey(key)
                    .crossfade(fadeMillis)
                    .build()
            }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            imageLoader = imageLoader,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    }
}
