package page.nostos.app.ui.screens.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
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

/** What tells editions apart in the notes: their format, then edition, narrator or a number. */
@Composable
internal fun noteEditionLabels(detail: BookDetail): Map<String, String> {
    val book = detail.book
    val editions =
        listOf(LabelFacts(book.id, book.type, book.format, book.edition, book.narrator)) +
            detail.editions.map { LabelFacts(it.id, it.type, it.format, it.edition, it.narrator) }
    val formats = editions.map { editionFormatLabel(it.type, it.format) }
    val details =
        editions.map { facts ->
            listOf(facts.edition, facts.narrator).firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }
        }
    val named = formats.zip(details)
    val copies = mutableMapOf<String, Int>()
    return editions.indices.associate { index ->
        val (format, extra) = named[index]
        editions[index].id to
            when {
                formats.count { it == format } == 1 -> {
                    format
                }

                extra != null && named.count { it == named[index] } == 1 -> {
                    stringResource(R.string.book_edition_label_detail, format, extra)
                }

                else -> {
                    val copy = (copies[format] ?: 0) + 1
                    copies[format] = copy
                    stringResource(R.string.book_edition_label_copy, format, copy)
                }
            }
    }
}

private data class LabelFacts(
    val id: String,
    val type: BookType,
    val format: String?,
    val edition: String?,
    val narrator: String?,
)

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

/** The stars for the book and, when it has other editions, for the one that is open. */
@Composable
private fun BookVerdictRatings(
    book: Book,
    hasOtherEditions: Boolean,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    BookStarRating(
        rating = book.rating,
        onRate = actions.onRate,
        contentDescription = stringResource(R.string.book_detail_rating),
        modifier = Modifier.offset(x = -NostosSizes.starInset),
    )
    if (hasOtherEditions) {
        val label =
            stringResource(
                if (book.type == BookType.Audiobook) {
                    R.string.book_edition_rating_narration
                } else {
                    R.string.book_edition_rating_this
                },
            )
        Text(
            text = label,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
        BookStarRating(
            rating = book.editionRating,
            onRate = actions.onRateEdition,
            contentDescription = stringResource(R.string.book_edition_rating_label, label),
            modifier = Modifier.offset(x = -NostosSizes.starInset),
        )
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
                    NostosTopBarIconButton(
                        painter = painterResource(R.drawable.ic_pencil_simple),
                        contentDescription = stringResource(R.string.book_review_edit),
                        onClick = actions.onOpenReview,
                        tint = colors.muted,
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
    book: Book,
    hasOtherEditions: Boolean,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_verdict_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                if (editor.hadReview) {
                    NostosTextAction(
                        text = stringResource(R.string.book_review_clear),
                        onClick = actions.onClearReview,
                        modifier = Modifier.offset(x = NostosSpacing.medium),
                    )
                }
            }
            BookVerdictRatings(book = book, hasOtherEditions = hasOtherEditions, actions = actions)
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosMultilineField(
                value = editor.draft,
                onValueChange = actions.onReviewDraftChange,
                label = stringResource(R.string.book_my_review),
                placeholder = stringResource(R.string.book_review_placeholder),
                modifier = Modifier.testTag("book-review-field"),
            )
            Spacer(Modifier.height(NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = actions.onSaveReview,
            )
        }
    }
}
