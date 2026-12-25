package page.nostos.app.ui.screens.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.ReadingStatus
import java.util.Locale
import kotlin.math.roundToInt

private const val RESTING_CANDIDATE_LIMIT = 5

internal data class LinkCandidatePage(
    val shown: List<BookSummary>,
    val truncated: Boolean,
)

/** Local library candidates for linking, deduplicated by work and filtered by query. */
internal fun localLinkCandidates(
    libraryBooks: List<BookSummary>,
    current: Book,
    query: String,
): LinkCandidatePage {
    val needle = query.trim().lowercase(Locale.ROOT)
    val filtered =
        libraryBooks
            .filter { candidate ->
                val sameWork = current.workId.isNotBlank() && candidate.workId == current.workId
                val sameBook = candidate.id == current.id
                if (sameWork || sameBook) {
                    false
                } else if (needle.isEmpty()) {
                    true
                } else {
                    candidate.title.lowercase(Locale.ROOT).contains(needle) ||
                        candidate.author
                            .orEmpty()
                            .lowercase(Locale.ROOT)
                            .contains(needle)
                }
            }.distinctBy { it.workId.ifBlank { "book:${it.id}" } }
    if (needle.isNotEmpty()) return LinkCandidatePage(filtered, false)
    return LinkCandidatePage(
        shown = filtered.take(RESTING_CANDIDATE_LIMIT),
        truncated = filtered.size > RESTING_CANDIDATE_LIMIT,
    )
}

@Composable
private fun editionProgressLabel(
    status: ReadingStatus,
    progressPercent: Double,
): String {
    val percent = progressPercent.roundToInt().coerceIn(0, 100)
    return when {
        status == ReadingStatus.Finished -> stringResource(R.string.library_status_finished)
        status == ReadingStatus.Unread && percent <= 0 -> stringResource(R.string.home_progress_not_started)
        else -> stringResource(R.string.book_progress_read, percent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookEditionsSheet(
    state: BookEditionsUi,
    book: Book,
    editions: List<BookSummary>,
    libraryBooks: List<BookSummary>,
    actions: BookPageUiActions,
    onSwitchEdition: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = actions.onCloseEditions) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("book-editions-sheet")
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
        ) {
            Text(
                text = stringResource(R.string.book_menu_editions),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            if (book.title.isNotBlank()) {
                Text(
                    text = book.title,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Text(
                text = stringResource(R.string.book_editions_hint),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            state.actionFailure?.let { failure ->
                Spacer(Modifier.height(NostosSpacing.medium))
                val message =
                    when (failure) {
                        EditionsActionFailure.Offline -> {
                            stringResource(R.string.book_editions_offline)
                        }

                        EditionsActionFailure.Rejected -> {
                            state.rejectionMessage?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.book_editions_rejected)
                        }

                        EditionsActionFailure.Failed -> {
                            stringResource(R.string.book_editions_action_failed)
                        }
                    }
                HelpNotice(title = message, danger = true) {
                    NostosTextAction(
                        text = stringResource(R.string.action_dismiss),
                        onClick = actions.onDismissEditionsFailure,
                    )
                }
            }
            Spacer(Modifier.height(NostosSpacing.large))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_editions_members_heading),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = (editions.size + 1).toString(),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Spacer(Modifier.height(NostosSpacing.small))
            val ratingActionLabel =
                if (book.editionRating > 0) {
                    stringResource(
                        if (book.type == page.nostos.shared.repository.BookType.Audiobook) {
                            R.string.book_edition_clear_narration
                        } else {
                            R.string.book_edition_clear_this
                        },
                    )
                } else {
                    stringResource(
                        if (book.type == page.nostos.shared.repository.BookType.Audiobook) {
                            R.string.book_edition_rate_narration
                        } else {
                            R.string.book_edition_rate_this
                        },
                    )
                }
            MemberRow(
                title = book.title,
                author = book.author,
                format = editionFormatLabel(book.type, book.format),
                progress = editionProgressLabel(book.readingStatus, book.progressPercent),
                current = true,
                busy = state.linking,
                ratingActionLabel = if (editions.isNotEmpty()) ratingActionLabel else null,
                onSwitch = {},
                onUnlink = {},
                onEditionRatingAction = actions.onEditionRatingAction,
            )
            editions.forEach { edition ->
                MemberRow(
                    title = edition.title,
                    author = edition.author,
                    format = editionFormatLabel(edition.type, edition.format),
                    progress = editionProgressLabel(edition.readingStatus, edition.progressPercent),
                    current = false,
                    busy = state.linking,
                    ratingActionLabel = null,
                    onSwitch = { onSwitchEdition(edition.id) },
                    onUnlink = { actions.onRequestUnlinkEdition(edition) },
                    onEditionRatingAction = {},
                )
            }
            val showSuggestions =
                state.suggestionsLoading ||
                    state.suggestionsOffline ||
                    state.suggestionsFailed ||
                    state.suggestions.isNotEmpty()
            if (showSuggestions) {
                Spacer(Modifier.height(NostosSpacing.large))
                Text(
                    text = stringResource(R.string.book_editions_suggestions_heading),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                when {
                    state.suggestionsLoading -> {
                        Text(
                            text = stringResource(R.string.book_editions_suggestions_loading),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }

                    state.suggestionsOffline || state.suggestionsFailed -> {
                        val message =
                            stringResource(
                                if (state.suggestionsOffline) {
                                    R.string.book_editions_offline
                                } else {
                                    R.string.book_editions_suggestions_failed
                                },
                            )
                        HelpNotice(title = message, danger = true) {
                            NostosCompactButton(
                                text = stringResource(R.string.action_try_again),
                                onClick = actions.onRetryEditionSuggestions,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }

                    else -> {
                        state.suggestions.forEach { candidate ->
                            CandidateRow(
                                candidate = candidate,
                                busy = state.linking,
                                onLink = { actions.onRequestLinkEdition(candidate) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(NostosSpacing.large))
            Text(
                text = stringResource(R.string.book_editions_link_another),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            SearchField(
                value = state.query,
                onValueChange = actions.onEditionsQueryChange,
                placeholder = stringResource(R.string.book_editions_search_placeholder),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            val candidates = localLinkCandidates(libraryBooks, book, state.query)
            if (candidates.truncated) {
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.book_editions_most_recent,
                            candidates.shown.size,
                            candidates.shown.size,
                        ),
                    modifier = Modifier.padding(bottom = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            if (state.query.isBlank() && state.suggestionsLoading) {
                Text(
                    text = stringResource(R.string.book_editions_searching),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            } else if (candidates.shown.isEmpty()) {
                Text(
                    text =
                        stringResource(
                            if (state.query.isBlank()) {
                                R.string.book_editions_no_other
                            } else {
                                R.string.book_editions_no_matching
                            },
                        ),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            } else {
                candidates.shown.forEach { candidate ->
                    CandidateRow(
                        candidate = candidate,
                        busy = state.linking,
                        onLink = { actions.onRequestLinkEdition(candidate) },
                    )
                }
            }
        }
    }
    val pendingLink = state.pendingLink
    if (pendingLink != null) {
        val merge = pendingLink.editionCount > 1 || editions.isNotEmpty()
        NostosDialog(
            title = stringResource(R.string.book_editions_link_confirm_title, pendingLink.title),
            body =
                stringResource(
                    if (merge) {
                        R.string.book_editions_link_confirm_merge
                    } else {
                        R.string.book_editions_link_confirm_single
                    },
                ),
            confirmText =
                stringResource(
                    if (state.linking) R.string.book_editions_linking else R.string.book_editions_link_confirm_action,
                ),
            onConfirm = actions.onConfirmLinkEdition,
            onDismiss = actions.onCancelEditionAction,
            busy = state.linking,
        )
    }
    val pendingUnlink = state.pendingUnlink
    if (pendingUnlink != null) {
        NostosDialog(
            title = stringResource(R.string.book_editions_unlink_confirm_title, pendingUnlink.title),
            body = stringResource(R.string.book_editions_unlink_confirm_body),
            confirmText =
                stringResource(
                    if (state.linking) R.string.book_editions_unlinking else R.string.book_editions_unlink,
                ),
            onConfirm = actions.onConfirmUnlinkEdition,
            onDismiss = actions.onCancelEditionAction,
            busy = state.linking,
        )
    }
}

@Composable
private fun MemberRow(
    title: String,
    author: String?,
    format: String,
    progress: String,
    current: Boolean,
    busy: Boolean,
    ratingActionLabel: String?,
    onSwitch: () -> Unit,
    onUnlink: () -> Unit,
    onEditionRatingAction: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = NostosSizes.touchTarget)
                    .then(
                        if (!current) {
                            Modifier.clickable(role = Role.Button, onClick = onSwitch)
                        } else {
                            Modifier
                        },
                    ).padding(vertical = NostosSpacing.xSmall),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            if (!author.isNullOrBlank()) {
                Text(
                    text = author,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Text(
                text = stringResource(R.string.book_meta_join, format, progress),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            if (current) {
                Text(
                    text = stringResource(R.string.book_editions_member_current),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.accent,
                )
                if (ratingActionLabel != null) {
                    NostosTextAction(
                        text = ratingActionLabel,
                        onClick = onEditionRatingAction,
                    )
                }
            }
        }
        if (!current) {
            NostosCompactButton(
                text = stringResource(R.string.book_editions_unlink),
                onClick = onUnlink,
                enabled = !busy,
                style = NostosButtonStyle.Outline,
            )
        }
    }
}

@Composable
private fun CandidateRow(
    candidate: BookSummary,
    busy: Boolean,
    onLink: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            val author = candidate.author
            if (!author.isNullOrBlank()) {
                Text(
                    text = author,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            val format = editionFormatLabel(candidate.type, candidate.format)
            val editionsLabel =
                if (candidate.editionCount > 1) {
                    pluralStringResource(R.plurals.book_editions_count, candidate.editionCount, candidate.editionCount)
                } else {
                    null
                }
            Text(
                text = if (editionsLabel != null) stringResource(R.string.book_meta_join, format, editionsLabel) else format,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        NostosCompactButton(
            text = stringResource(R.string.book_editions_link_confirm_action),
            onClick = onLink,
            enabled = !busy,
            style = NostosButtonStyle.Outline,
        )
    }
}
