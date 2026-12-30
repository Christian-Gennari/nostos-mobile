package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosCoverCloth
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.CoverSource

/**
 * Draws a cover image for the production Coil loader or a test loader. Calls
 * `onUnavailable` when the image cannot be shown.
 */
interface CoverImageProvider {
    @Composable
    fun CoverImage(
        bookId: String,
        coverVersion: String,
        widthPx: Int,
        contentDescription: String?,
        onUnavailable: () -> Unit,
        modifier: Modifier = Modifier,
    )

    /**
     * Draws a cover from a same-origin `/mobile/v1/...` path. The provider
     * ignores other paths and URLs, so third-party images never load.
     */
    @Composable
    fun CoverImageFromPath(
        path: String?,
        cacheKey: String,
        widthPx: Int,
        contentDescription: String?,
        onUnavailable: () -> Unit,
        modifier: Modifier = Modifier,
    ) {}
}

val LocalCoverImageProvider = staticCompositionLocalOf<CoverImageProvider?> { null }

/**
 * Sibling covers for editions that have none, by book id
 * ([page.nostos.shared.repository.LibraryRepository.observeBorrowedCovers]).
 */
val LocalBorrowedCovers = compositionLocalOf<Map<String, CoverSource>> { emptyMap() }

/**
 * A 2:3 book cover: the edition's own image, else a sibling edition's, else a
 * generated one with the title and author on a cloth whose colour follows the
 * title. The generated cover also stands in for an image that cannot load. The
 * box size is fixed by the parent, so nothing jumps when a cover arrives.
 */
@Composable
fun BookCover(
    bookId: String,
    coverVersion: String?,
    title: String,
    author: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    sharedKey: String? = null,
) {
    val provider = LocalCoverImageProvider.current
    // A borrowed cover wins over a version from the caller: the library only
    // lends to a book it knows has no image of its own.
    val source =
        LocalBorrowedCovers.current[bookId]
            ?: coverVersion?.takeIf { it.isNotBlank() }?.let { CoverSource(bookId, it) }
    val sharedModifier = if (sharedKey != null) Modifier.sharedCover(sharedKey) else Modifier
    CoverFrame(
        imageKey = source.takeIf { provider != null },
        title = title,
        author = author,
        modifier = modifier,
        sharedModifier = sharedModifier,
        contentDescription = contentDescription,
    ) { widthPx, onUnavailable ->
        if (source != null) {
            provider?.CoverImage(
                bookId = source.bookId,
                coverVersion = source.coverVersion,
                widthPx = widthPx,
                contentDescription = null,
                onUnavailable = onUnavailable,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * A 2:3 cover for Discover picks and shelf suggestions. The server supplies a
 * same-origin `/mobile/v1/...` cover path; the generated cover shows when the
 * path is empty or rejected, or the image cannot load.
 */
@Composable
fun DiscoverCover(
    path: String?,
    cacheKey: String,
    title: String,
    author: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val provider = LocalCoverImageProvider.current
    CoverFrame(
        imageKey = path?.takeIf { it.isNotBlank() && provider != null },
        title = title,
        author = author,
        modifier = modifier,
        contentDescription = contentDescription,
    ) { widthPx, onUnavailable ->
        provider?.CoverImageFromPath(
            path = path,
            cacheKey = cacheKey,
            widthPx = widthPx,
            contentDescription = null,
            onUnavailable = onUnavailable,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The cover's box; [imageKey] names the image to load, null when there is none. */
@Composable
private fun CoverFrame(
    imageKey: Any?,
    title: String,
    author: String?,
    modifier: Modifier,
    contentDescription: String?,
    sharedModifier: Modifier = Modifier,
    image: @Composable (widthPx: Int, onUnavailable: () -> Unit) -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.coverCorner)
    var unavailable by remember(imageKey) { mutableStateOf(false) }
    val semanticsModifier =
        if (contentDescription != null) {
            Modifier.semantics {
                role = Role.Image
                this.contentDescription = contentDescription
            }
        } else {
            Modifier
        }
    BoxWithConstraints(
        modifier =
            modifier
                .aspectRatio(NostosSizes.COVER_ASPECT)
                .then(sharedModifier)
                .shadow(NostosSizes.coverElevation, shape, clip = false)
                .clip(shape)
                .background(colors.surfaceAlt)
                .then(semanticsModifier),
    ) {
        GeneratedCover(
            title = title,
            author = author,
            maxWidth = maxWidth,
            // Quiet while an image is on its way, so no colour flashes before it.
            quiet = imageKey != null && !unavailable,
            modifier = Modifier.matchParentSize(),
        )
        if (imageKey != null) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx().coerceAtLeast(1) }
            image(widthPx) { unavailable = true }
        }
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .border(NostosSpacing.hairline, colors.coverScrim, shape),
        )
    }
}

/** Every size is a fraction of the width: it is artwork, so it ignores the font scale. */
@Composable
private fun GeneratedCover(
    title: String,
    author: String?,
    maxWidth: Dp,
    quiet: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val ground = if (quiet) colors.surfaceAlt else NostosCoverCloth.cloths[coverClothIndex(title)]
    val ink = if (quiet) colors.lightText else NostosCoverCloth.ink
    val density = LocalDensity.current

    fun size(fraction: Float) = with(density) { (maxWidth * fraction).toSp() }
    Box(
        modifier =
            modifier
                .clearAndSetSemantics {}
                .background(ground),
    ) {
        if (!quiet) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .width(maxWidth * SPINE)
                        .background(NostosCoverCloth.spine),
            )
        }
        if (maxWidth < NostosSizes.coverMonogramMaxWidth) {
            Text(
                text = coverMonogram(title),
                modifier = Modifier.align(Alignment.Center).offset(y = maxWidth * MONOGRAM * CAPITAL_RISE),
                style = NostosType.coverTitle.copy(fontSize = size(MONOGRAM), lineHeight = size(MONOGRAM)),
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            Column(
                modifier =
                    Modifier.padding(
                        start = maxWidth * 0.13f,
                        top = maxWidth * 0.13f,
                        end = maxWidth * 0.08f,
                    ),
            ) {
                val titleFraction = coverTitleFraction(title)
                Text(
                    text = title.trim(),
                    style =
                        NostosType.coverTitle.copy(
                            fontSize = size(titleFraction),
                            lineHeight = size(titleFraction * 1.16f),
                        ),
                    color = ink,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!author.isNullOrBlank() && maxWidth > NostosSizes.coverAuthorMinWidth) {
                    val authorFraction = maxOf(NostosSizes.coverAuthorMinSize / maxWidth, 0.07f)
                    Text(
                        text = author.trim(),
                        modifier = Modifier.padding(top = maxWidth * 0.05f),
                        style =
                            NostosType.coverTitle.copy(
                                fontWeight = FontWeight.Normal,
                                fontSize = size(authorFraction),
                                lineHeight = size(authorFraction * 1.25f),
                            ),
                        color = ink.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val SPINE = 0.05f
private const val MONOGRAM = 0.56f

/** How far, in em, Newsreader's capitals sit above the middle of their line. */
private const val CAPITAL_RISE = 0.1f

/** Content description for a cover that is announced as one image. */
@Composable
fun coverDescription(
    title: String,
    author: String?,
): String =
    if (author.isNullOrBlank()) {
        stringResource(R.string.cover_description_title, title)
    } else {
        stringResource(R.string.cover_description, title, author)
    }
