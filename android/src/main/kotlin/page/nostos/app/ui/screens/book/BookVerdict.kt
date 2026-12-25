package page.nostos.app.ui.screens.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookType
import kotlin.math.roundToInt

@Composable
internal fun editionFormatLabel(
    type: BookType,
    format: String?,
): String =
    when (type) {
        BookType.Audiobook -> {
            stringResource(R.string.book_type_audiobook)
        }

        BookType.Physical -> {
            stringResource(R.string.book_type_physical)
        }

        BookType.Ebook -> {
            format?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                ?: stringResource(R.string.book_type_ebook)
        }
    }

@Composable
internal fun BookStarRating(
    rating: Int,
    onRate: (Int) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val safeRating = rating.coerceIn(0, 5)
    val state =
        if (safeRating == 0) {
            stringResource(R.string.book_rating_none)
        } else {
            stringResource(R.string.book_rating_value, safeRating)
        }
    Row(
        modifier =
            modifier.semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(safeRating.toFloat(), 0f..5f, steps = 4)
                stateDescription = state
                setProgress { target ->
                    onRate(target.roundToInt().coerceIn(0, 5))
                    true
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(5) { index ->
            val starNumber = index + 1
            val label = stringResource(R.string.book_rating_star, starNumber)
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.starTouchTarget)
                        .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = label,
                            onClick = { onRate(starNumber) },
                        ).semantics { this.contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter =
                        painterResource(
                            if (index < safeRating) R.drawable.ic_star_filled else R.drawable.ic_star,
                        ),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconMedium),
                    tint = if (index < safeRating) colors.text else colors.lightText,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookVerdictSection(
    state: BookUiState,
    book: Book,
    detail: BookDetail,
    actions: BookPageUiActions,
    modifier: Modifier = Modifier,
) {
    if (!state.supportsBookEdit) return
    val colors = NostosTheme.colors
    val ratingLabel = stringResource(R.string.book_detail_rating)
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.medium)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (book.rating > 0) {
                Text(
                    text = ratingLabel,
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            BookStarRating(
                rating = book.rating,
                onRate = actions.onRate,
                contentDescription = ratingLabel,
            )
            if (book.rating > 0) {
                Text(
                    text = stringResource(R.string.book_rating_value, book.rating.coerceIn(0, 5)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
            }
            if (book.personalReview.isNullOrBlank() && state.reviewEditor == null) {
                NostosTextAction(
                    text = stringResource(R.string.book_write_review),
                    onClick = actions.onOpenReview,
                )
            }
        }
        if (detail.editions.isNotEmpty() && (book.editionRating > 0 || state.editionRatingRevealed)) {
            val label =
                stringResource(
                    if (book.type == BookType.Audiobook) {
                        R.string.book_edition_rating_narration
                    } else {
                        R.string.book_edition_rating_this
                    },
                )
            val groupDescription = stringResource(R.string.book_edition_rating_label, label)
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = NostosSpacing.xSmall)
                        .semantics(mergeDescendants = false) {
                            contentDescription = groupDescription
                        },
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                BookStarRating(
                    rating = book.editionRating,
                    onRate = actions.onRateEdition,
                    contentDescription = groupDescription,
                )
            }
        }
    }
}

internal data class EditionReviewEntry(
    val editionId: String,
    val formatLabel: String,
    val text: String,
)

@Composable
internal fun BookReviewSection(
    book: Book,
    detail: BookDetail,
    actions: BookPageUiActions,
    canEdit: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val review = book.personalReview?.trim().orEmpty()
    // Build the review list with resolved labels in the composable scope.
    val editionEntries =
        buildList {
            val own = book.editionReview?.trim().orEmpty()
            if (own.isNotEmpty()) {
                add(
                    EditionReviewEntry(
                        book.id,
                        editionFormatLabel(book.type, book.format),
                        own,
                    ),
                )
            }
            detail.editions.forEach { edition ->
                if (edition.id != book.id) {
                    val text = edition.editionReview?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        add(
                            EditionReviewEntry(
                                edition.id,
                                editionFormatLabel(edition.type, edition.format),
                                text,
                            ),
                        )
                    }
                }
            }
        }
    if (review.isEmpty() && editionEntries.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        if (review.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_my_review),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                if (canEdit) {
                    NostosTextAction(
                        text = stringResource(R.string.book_review_edit),
                        onClick = actions.onOpenReview,
                    )
                }
            }
            Text(
                text = review,
                modifier = Modifier.padding(bottom = NostosSpacing.small),
                style = NostosType.readingBody,
                color = colors.text,
            )
        }
        editionEntries.forEach { entry ->
            val removeLabel = stringResource(R.string.book_review_remove_edition, entry.formatLabel)
            Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.formatLabel,
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    if (canEdit) {
                        NostosTextAction(
                            text = stringResource(R.string.book_review_remove),
                            onClick = { actions.onRemoveEditionReview(entry.editionId) },
                            modifier = Modifier.semantics { contentDescription = removeLabel },
                        )
                    }
                }
                Text(
                    text = entry.text,
                    style = NostosType.readingBody,
                    color = colors.text,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookReviewSheet(
    editor: ReviewEditorState,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = actions.onDismissReview) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
        ) {
            Text(
                text = stringResource(R.string.book_my_review),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosMultilineField(
                value = editor.draft,
                onValueChange = actions.onReviewDraftChange,
                label = stringResource(R.string.book_my_review),
                modifier = Modifier.testTag("book-review-field"),
            )
            if (editor.hadReview) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.book_review_clear),
                    onClick = actions.onClearReview,
                    style = NostosButtonStyle.Danger,
                )
            }
            Spacer(Modifier.height(NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = actions.onSaveReview,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = actions.onDismissReview,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}
