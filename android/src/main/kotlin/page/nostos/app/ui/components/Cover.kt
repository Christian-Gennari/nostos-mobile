package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** Draws a cover image for the production Coil loader or a test loader. */
interface CoverImageProvider {
    @Composable
    fun CoverImage(
        bookId: String,
        coverVersion: String,
        widthPx: Int,
        contentDescription: String?,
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
        modifier: Modifier = Modifier,
    ) {}
}

val LocalCoverImageProvider = staticCompositionLocalOf<CoverImageProvider?> { null }

/**
 * A 2:3 book cover. While loading, offline without a cached copy, or when the
 * book has no cover, it shows a quiet typographic placeholder with the title
 * and author. The box size is fixed by the parent, so nothing jumps when a
 * cover arrives. The placeholder stays underneath the image.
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
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.coverCorner)
    val provider = LocalCoverImageProvider.current
    val sharedModifier = if (sharedKey != null) Modifier.sharedCover(sharedKey) else Modifier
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
        CoverPlaceholder(
            title = title,
            author = author,
            compact = maxWidth < NostosSizes.coverCompactWidth,
            modifier =
                Modifier
                    .matchParentSize()
                    .border(NostosSpacing.hairline, colors.border, shape),
        )
        if (coverVersion != null && provider != null && coverVersion.isNotBlank()) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx().coerceAtLeast(1) }
            provider.CoverImage(
                bookId = bookId,
                coverVersion = coverVersion,
                widthPx = widthPx,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .border(NostosSpacing.hairline, colors.coverScrim, shape),
            )
        }
    }
}

/**
 * A 2:3 cover for Discover picks and shelf suggestions. The server supplies a
 * same-origin `/mobile/v1/...` cover path; the typographic placeholder stays
 * underneath while the image loads, offline without a cache, or when the path
 * is empty or rejected.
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
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.coverCorner)
    val provider = LocalCoverImageProvider.current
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
                .shadow(NostosSizes.coverElevation, shape, clip = false)
                .clip(shape)
                .background(colors.surfaceAlt)
                .then(semanticsModifier),
    ) {
        CoverPlaceholder(
            title = title,
            author = author,
            compact = maxWidth < NostosSizes.coverCompactWidth,
            modifier =
                Modifier
                    .matchParentSize()
                    .border(NostosSpacing.hairline, colors.border, shape),
        )
        if (!path.isNullOrBlank() && provider != null) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx().coerceAtLeast(1) }
            provider.CoverImageFromPath(
                path = path,
                cacheKey = cacheKey,
                widthPx = widthPx,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .border(NostosSpacing.hairline, colors.coverScrim, shape),
            )
        }
    }
}

@Composable
private fun CoverPlaceholder(
    title: String,
    author: String?,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .clearAndSetSemantics {}
                .padding(NostosSizes.coverPlaceholderPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (compact) {
            Text(
                text = title.trim().firstOrNull()?.uppercase() ?: "?",
                style = NostosType.coverMonogram,
                color = colors.muted,
                textAlign = TextAlign.Center,
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = NostosSizes.coverMonogramMinFontSize,
                        maxFontSize = NostosSizes.coverMonogramMaxFontSize,
                        stepSize = NostosSizes.coverFontStep,
                    ),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    style = NostosType.coverTitle,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    autoSize =
                        TextAutoSize.StepBased(
                            minFontSize = NostosSizes.coverTitleMinFontSize,
                            maxFontSize = NostosSizes.coverTitleMaxFontSize,
                            stepSize = NostosSizes.coverFontStep,
                        ),
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.coverAuthor,
                        color = colors.lightText,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        autoSize =
                            TextAutoSize.StepBased(
                                minFontSize = NostosSizes.coverAuthorMinFontSize,
                                maxFontSize = NostosSizes.coverAuthorMaxFontSize,
                                stepSize = NostosSizes.coverFontStep,
                            ),
                    )
                }
            }
        }
    }
}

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
