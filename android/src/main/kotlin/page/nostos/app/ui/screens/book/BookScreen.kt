package page.nostos.app.ui.screens.book

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.notes.NoteEditorPage
import page.nostos.app.ui.screens.notes.UndoBar
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.mentionedTopicKeys
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.parseAudioSeconds
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BookScreen(
    state: BookUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onRead: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTopic: (String) -> Unit = {},
    onPauseDownload: () -> Unit = {},
    onResumeDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {},
    onDownloadOnMobileData: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onListen: (String) -> Unit = {},
    onHandoff: (String) -> Unit = {},
    onPlayClip: (Annotation) -> Unit = {},
    onRepin: (Annotation) -> Unit = {},
    showBack: Boolean = true,
    actions: BookPageUiActions = BookPageUiActions(),
) {
    val colors = NostosTheme.colors
    val book = state.detail?.book
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            state.noteEditing != null && book != null -> {
                NoteEditorPage(
                    editing = state.noteEditing,
                    onTextChange = actions.onNoteTextChange,
                    onColourChange = actions.onNoteColourChange,
                    onTopicSuggestion = actions.onNoteTopicSuggestion,
                    onAddTopic = actions.onNoteAddTopic,
                    onRemoveTopic = actions.onNoteRemoveTopic,
                    onSave = actions.onSaveNoteEdit,
                    onCancel = actions.onCancelNoteEdit,
                )
            }

            state.edit != null && book != null -> {
                BookEditScreen(
                    edit = state.edit,
                    book = book,
                    collections = state.collections,
                    coverVersion = book.coverVersion,
                    supportsCollectionsWrite = state.supportsCollectionsWrite,
                    actions = actions,
                )
            }

            state.error -> {
                BookStateColumn(state = state, onBack = onBack, showBack = showBack) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.large),
                    ) {
                        HelpTextNotice(
                            help = HelpText(R.string.error_local_title, R.string.error_local_body),
                            danger = true,
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_try_again),
                                onClick = onRetry,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }
            }

            !state.loaded -> {
                BookStateColumn(state = state, onBack = onBack, showBack = showBack) {
                    if (state.loading) {
                        Text(
                            text = stringResource(R.string.book_loading),
                            modifier =
                                Modifier.padding(
                                    horizontal = NostosSpacing.screen,
                                    vertical = NostosSpacing.xLarge,
                                ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.muted,
                        )
                    }
                }
            }

            state.missing || state.detail == null -> {
                BookStateColumn(state = state, onBack = onBack, showBack = showBack) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen),
                    ) {
                        EmptyState(
                            title = stringResource(R.string.book_missing_title),
                            body = stringResource(R.string.book_missing_body),
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_back),
                                onClick = onBack,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }
            }

            else -> {
                BookContent(
                    state = state,
                    detail = state.detail,
                    onBack = onBack,
                    downloadActions =
                        BookDownloadActions(
                            onDownload = onDownload,
                            onPauseDownload = onPauseDownload,
                            onResumeDownload = onResumeDownload,
                            onCancelDownload = onCancelDownload,
                            onRemoveDownload = onRemoveDownload,
                            onDownloadOnMobileData = onDownloadOnMobileData,
                            onOpenDownloads = onOpenDownloads,
                        ),
                    onRead = onRead,
                    onListen = onListen,
                    onHandoff = onHandoff,
                    onPlayClip = onPlayClip,
                    onRepin = onRepin,
                    onOpenBook = onOpenBook,
                    onOpenTopic = onOpenTopic,
                    showBack = showBack,
                    actions = actions,
                )
            }
        }
        if (state.noteUndo != null && state.noteEditing == null) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = adaptiveContentMaxWidth())
                        .fillMaxWidth(),
            ) {
                UndoBar(deleted = state.noteUndo, onUndo = actions.onUndoNoteDelete)
            }
        }
    }
    if (state.pendingReset) {
        ResetProgressDialog(
            otherEditionCount = state.detail?.editions?.size ?: 0,
            onConfirm = actions.onConfirmReset,
            onDismiss = actions.onDismissReset,
        )
    }
    state.finishPrompt?.let { prompt ->
        FinishEditionsDialog(
            prompt = prompt,
            onConfirmAll = actions.onConfirmFinishAll,
            onOnlyThis = actions.onFinishOnly,
            onDismiss = actions.onCancelFinishPrompt,
        )
    }
    if (state.noteEditing == null && state.edit == null) {
        BookConfirmDialogs(state = state, book = book, actions = actions)
        if (state.reviewEditor != null) {
            BookReviewSheet(editor = state.reviewEditor, actions = actions)
        }
        if (state.editions != null && book != null) {
            BookEditionsSheet(
                state = state.editions,
                book = book,
                editions = state.detail.editions,
                libraryBooks = state.libraryBooks,
                actions = actions,
                onSwitchEdition = { editionId ->
                    actions.onCloseEditions()
                    onOpenBook(editionId)
                },
            )
        }
    }
}

private data class BookDownloadActions(
    val onDownload: () -> Unit,
    val onPauseDownload: () -> Unit,
    val onResumeDownload: () -> Unit,
    val onCancelDownload: () -> Unit,
    val onRemoveDownload: () -> Unit,
    val onDownloadOnMobileData: () -> Unit,
    val onOpenDownloads: () -> Unit,
)

@Composable
private fun BookStateColumn(
    state: BookUiState,
    onBack: () -> Unit,
    showBack: Boolean,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .widthIn(max = adaptiveContentMaxWidth())
                .fillMaxWidth()
                .fillMaxSize(),
    ) {
        BookTopBar(
            state = state,
            onBack = onBack,
            showTitle = false,
            showBack = showBack,
            showMenu = false,
            actions = BookPageUiActions(),
        )
        content()
    }
}

@Composable
private fun BookTopBar(
    state: BookUiState,
    onBack: () -> Unit,
    showTitle: Boolean,
    showBack: Boolean,
    showMenu: Boolean,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val book = state.detail?.book
    var menuOpen by rememberSaveable(book?.id) { mutableStateOf(false) }
    val hasMenuItems =
        book != null &&
            (
                state.supportsBookEdit ||
                    state.supportsEditionsWrite ||
                    state.supportsBookDelete ||
                    book.type != BookType.Physical
            )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.topBarHeight)
                    .padding(horizontal = NostosSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                BackButton(onClick = onBack)
            }
            if (showTitle && book != null) {
                Text(
                    text = book.title,
                    modifier =
                        Modifier
                            .padding(start = NostosSpacing.small)
                            .weight(1f)
                            .semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = if (largeText) Int.MAX_VALUE else 1,
                    overflow = if (largeText) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (book != null && state.supportsBookEdit) {
                val favourite = book.favourite
                NostosIconButton(
                    painter =
                        painterResource(
                            if (favourite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
                        ),
                    contentDescription =
                        stringResource(
                            if (favourite) R.string.book_favourite_yes else R.string.book_favourite_add,
                        ),
                    onClick = {
                        haptics.tapSelection()
                        actions.onToggleFavourite()
                    },
                    modifier =
                        Modifier.semantics {
                            selected = favourite
                        },
                    tint = if (favourite) colors.text else colors.muted,
                    stateDescription =
                        stringResource(
                            if (favourite) R.string.settings_selected else R.string.state_not_selected,
                        ),
                )
            }
            if (showMenu && book != null && hasMenuItems) {
                Box {
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_more_vertical),
                        contentDescription = stringResource(R.string.book_more_actions),
                        onClick = { menuOpen = true },
                    )
                    NostosMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        if (state.supportsBookEdit) {
                            NostosMenuItem(
                                text = stringResource(R.string.book_menu_edit_details),
                                onClick = {
                                    menuOpen = false
                                    actions.onOpenEditDetails()
                                },
                            )
                        }
                        if (state.supportsEditionsWrite) {
                            NostosMenuItem(
                                text = stringResource(R.string.book_menu_editions),
                                onClick = {
                                    menuOpen = false
                                    actions.onOpenEditions()
                                },
                            )
                        }
                        if (book.type != BookType.Physical) {
                            val replace = book.hasFile
                            NostosMenuItem(
                                text =
                                    stringResource(
                                        if (replace) R.string.book_menu_replace_file else R.string.book_menu_upload_file,
                                    ),
                                onClick = {
                                    menuOpen = false
                                    if (replace) actions.onRequestReplaceFile() else actions.onPickBookFile()
                                },
                            )
                        }
                        if (state.supportsBookDelete) {
                            NostosMenuItem(
                                text = stringResource(R.string.book_menu_delete),
                                onClick = {
                                    menuOpen = false
                                    actions.onRequestDelete()
                                },
                                danger = true,
                            )
                        }
                    }
                }
            }
        }
        if (showTitle) {
            LineDivider()
        }
    }
}

@Composable
private fun BookContent(
    state: BookUiState,
    detail: BookDetail,
    onBack: () -> Unit,
    downloadActions: BookDownloadActions,
    onRead: () -> Unit,
    onListen: (String) -> Unit,
    onHandoff: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onRepin: (Annotation) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    showBack: Boolean,
    actions: BookPageUiActions,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val coverGoneThreshold =
        with(density) {
            (NostosSizes.bookCoverWidth / NostosSizes.COVER_ASPECT + NostosSpacing.small).roundToPx()
        }
    val coverScrolledAway by
        remember(scrollState, coverGoneThreshold) {
            derivedStateOf { scrollState.value > coverGoneThreshold }
        }
    val highlightIndex =
        if (state.highlightId != null) {
            state.annotations.indexOfFirst { it.id == state.highlightId }
        } else {
            -1
        }
    val highlightRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(state.loaded, state.highlightId, state.annotations.size) {
        if (state.loaded && highlightIndex >= 0) {
            withFrameNanos { }
            highlightRequester.bringIntoView()
        }
    }
    Column(
        modifier =
            Modifier
                .widthIn(max = adaptiveContentMaxWidth())
                .fillMaxWidth()
                .fillMaxSize(),
    ) {
        BookTopBar(
            state = state,
            onBack = onBack,
            showTitle = coverScrolledAway,
            showBack = showBack,
            showMenu = true,
            actions = actions,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xScreen),
        ) {
            if (state.failures.isNotEmpty() || state.localError != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    state.localError?.let { localError ->
                        BookLocalErrorNotice(
                            error = localError,
                            onDismiss = actions.onDismissLocalError,
                        )
                    }
                    state.failures.firstOrNull()?.let { failure ->
                        BookFailureNotice(
                            failure = failure,
                            onDismiss = { actions.onDismissFailure(failure) },
                        )
                    }
                }
            }
            BookHeader(
                state = state,
                detail = detail,
                downloadActions = downloadActions,
                onRead = onRead,
                onListen = onListen,
                onHandoff = onHandoff,
                onOpenBook = onOpenBook,
                actions = actions,
            )
            NotesHeading(count = state.annotations.size)
            NostosActionRow(modifier = Modifier.padding(bottom = NostosSpacing.small)) {
                NostosCompactButton(
                    text = stringResource(R.string.book_add_note),
                    onClick = actions.onAddNote,
                    style = NostosButtonStyle.Outline,
                )
                NostosCompactButton(
                    text = stringResource(R.string.book_add_photo_quote),
                    onClick = actions.onAddPhotoQuote,
                    style = NostosButtonStyle.Outline,
                )
            }
            if (state.annotations.isEmpty()) {
                Text(
                    text = stringResource(R.string.book_no_notes),
                    modifier = Modifier.padding(bottom = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyLarge,
                    color = NostosTheme.colors.muted,
                )
            }
            state.annotations.forEachIndexed { index, annotation ->
                BookAnnotationItem(
                    annotation = annotation,
                    topicNames = annotation.topicIds.mapNotNull { state.topicNames[it] },
                    topicIdsByName = state.topicIdsByName,
                    highlighted = annotation.id == state.highlightId,
                    onOpenTopic = onOpenTopic,
                    onPlayClip = onPlayClip,
                    onRepin = { onRepin(annotation) },
                    onEdit = { actions.onEditNote(annotation.id) },
                    onDelete = { actions.onDeleteNote(annotation.id) },
                    isLast = index == state.annotations.lastIndex,
                    modifier =
                        if (annotation.id == state.highlightId) {
                            Modifier.bringIntoViewRequester(highlightRequester)
                        } else {
                            Modifier
                        },
                )
            }
        }
    }
}

@Composable
private fun BookHeader(
    state: BookUiState,
    detail: BookDetail,
    downloadActions: BookDownloadActions,
    onRead: () -> Unit,
    onListen: (String) -> Unit,
    onHandoff: (String) -> Unit,
    onOpenBook: (String) -> Unit,
    actions: BookPageUiActions,
) {
    val book = detail.book
    Column(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stacked =
                maxWidth < NostosSizes.heroMinRowWidth ||
                    LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
            val cover: @Composable () -> Unit = {
                BookCover(
                    bookId = book.id,
                    coverVersion = book.coverVersion,
                    title = book.title,
                    author = book.author,
                    modifier = Modifier.width(NostosSizes.bookCoverWidth),
                    contentDescription = coverDescription(book.title, book.author),
                    sharedKey = "cover-${book.id}",
                )
            }
            if (stacked) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    cover()
                    BookHeroInfo(
                        book = book,
                        editionCount = detail.editions.size + 1,
                        modifier = Modifier.padding(top = NostosSpacing.large),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    cover()
                    BookHeroInfo(
                        book = book,
                        editionCount = detail.editions.size + 1,
                        modifier =
                            Modifier
                                .padding(start = NostosSpacing.large)
                                .weight(1f),
                    )
                }
            }
        }
        if (state.supportsCoverWrite) {
            NostosActionRow(modifier = Modifier.padding(top = NostosSpacing.small)) {
                NostosTextAction(
                    text =
                        stringResource(
                            if (book.coverVersion != null) R.string.book_cover_change else R.string.book_cover_upload,
                        ),
                    onClick = actions.onChangeCover,
                )
                if (book.coverVersion != null) {
                    NostosTextAction(
                        text = stringResource(R.string.book_cover_remove),
                        onClick = actions.onRequestRemoveCover,
                        danger = true,
                    )
                }
            }
        }
        BookVerdictSection(
            state = state,
            book = book,
            detail = detail,
            actions = actions,
        )
        BookStatusSection(
            state = state,
            book = book,
            actions = actions,
        )
        BookAction(
            state = state,
            detail = detail,
            downloadActions = downloadActions,
            onRead = onRead,
            onListen = onListen,
        )
        BookFileUploadBlock(
            upload = state.fileUpload,
            onRetry = actions.onRetryReplaceFile,
        )
        EditionHandoffAction(detail = detail, onHandoff = onHandoff)
        BookAboutAndDetails(
            state = state,
            detail = detail,
            onOpenBook = onOpenBook,
            actions = actions,
        )
    }
}

@Composable
private fun EditionHandoffAction(
    detail: BookDetail,
    onHandoff: (String) -> Unit,
) {
    val book = detail.book
    val target =
        when (book.type) {
            BookType.Ebook -> {
                detail.editions.firstOrNull { it.type == BookType.Audiobook }
            }

            BookType.Audiobook -> {
                detail.editions.firstOrNull { it.type == BookType.Ebook }
            }

            BookType.Physical -> {
                null
            }
        }
    if (target == null) return
    val label =
        stringResource(
            if (book.type == BookType.Audiobook) {
                R.string.book_action_continue_reading
            } else {
                R.string.book_action_continue_listening
            },
        )
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        NostosButton(
            text = label,
            onClick = { onHandoff(target.id) },
            style = NostosButtonStyle.Outline,
            leadingIcon = painterResource(if (book.type == BookType.Audiobook) R.drawable.ic_book else R.drawable.ic_headphones),
        )
    }
}

@Composable
private fun BookHeroInfo(
    book: Book,
    editionCount: Int,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier) {
        Text(
            text = book.title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            color = colors.text,
        )
        if (!book.subtitle.isNullOrBlank()) {
            Text(
                text = book.subtitle.orEmpty(),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
        if (!book.author.isNullOrBlank()) {
            Text(
                text = book.author.orEmpty(),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
        val meta = bookMeta(book, editionCount)
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}

@Composable
private fun BookAction(
    state: BookUiState,
    detail: BookDetail,
    downloadActions: BookDownloadActions,
    onRead: () -> Unit,
    onListen: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val book = detail.book
    var confirmRemoveOpen by rememberSaveable(book.id) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge)) {
        when (state.primaryAction) {
            BookPrimaryAction.Read -> {
                NostosButton(
                    text = stringResource(R.string.book_action_read),
                    onClick = onRead,
                    leadingIcon =
                        painterResource(
                            if (book.format.equals("pdf", ignoreCase = true)) {
                                R.drawable.ic_file_text
                            } else {
                                R.drawable.ic_book
                            },
                        ),
                )
                if (state.readNotice) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    QuietNotice(text = stringResource(R.string.book_reader_not_ready))
                }
                if (state.downloaded) {
                    NostosTextAction(
                        text = stringResource(R.string.book_download_remove),
                        onClick = { confirmRemoveOpen = true },
                        danger = true,
                    )
                }
            }

            BookPrimaryAction.Listen -> {
                val started = book.readingStatus != ReadingStatus.Unread || book.progressPercent > 0.0
                NostosButton(
                    text =
                        stringResource(
                            if (started) R.string.book_action_continue_listening else R.string.book_action_listen,
                        ),
                    onClick = { onListen(book.id) },
                    leadingIcon = painterResource(R.drawable.ic_headphones),
                )
                val listenLine =
                    when {
                        book.readingStatus == ReadingStatus.Finished -> {
                            stringResource(R.string.library_status_finished)
                        }

                        !started -> {
                            stringResource(R.string.home_progress_not_started)
                        }

                        else -> {
                            stringResource(
                                R.string.book_listen_progress,
                                book.progressPercent.roundToInt().coerceIn(0, 100),
                            )
                        }
                    }
                Text(
                    text = listenLine,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                if (book.hasFile) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    if (state.downloaded) {
                        NostosTextAction(
                            text = stringResource(R.string.book_download_remove),
                            onClick = { confirmRemoveOpen = true },
                            danger = true,
                        )
                    } else {
                        BookDownloadBlock(
                            state = state,
                            downloadActions = downloadActions,
                            idleStyle = NostosButtonStyle.Outline,
                            haptics = haptics,
                        )
                    }
                }
                if (state.readNotice) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    QuietNotice(text = stringResource(R.string.book_reader_not_ready))
                }
            }

            BookPrimaryAction.Download -> {
                BookDownloadBlock(
                    state = state,
                    downloadActions = downloadActions,
                    idleStyle = NostosButtonStyle.Primary,
                    haptics = haptics,
                )
            }

            BookPrimaryAction.None -> {
                QuietNotice(
                    text =
                        stringResource(
                            if (book.hasFile) R.string.book_not_on_this_phone else R.string.book_no_file,
                        ),
                )
            }
        }
        if (state.primaryAction == BookPrimaryAction.Download && state.isDownloadIdle()) {
            Text(
                text = stringResource(R.string.book_download_hint),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        } else if (state.primaryAction == BookPrimaryAction.Read) {
            Text(
                text = readProgressText(book),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
    if (confirmRemoveOpen) {
        NostosDialog(
            title = stringResource(R.string.book_remove_download_title),
            body = stringResource(R.string.book_remove_download_body),
            confirmText = stringResource(R.string.book_download_remove),
            onConfirm = {
                confirmRemoveOpen = false
                downloadActions.onRemoveDownload()
            },
            onDismiss = { confirmRemoveOpen = false },
            danger = true,
        )
    }
}

private fun BookUiState.isDownloadIdle(): Boolean = !downloading && !paused && !waitingForWifi && downloadFailure == null

@Composable
private fun BookDownloadBlock(
    state: BookUiState,
    downloadActions: BookDownloadActions,
    idleStyle: NostosButtonStyle,
    haptics: page.nostos.app.ui.components.NostosHaptics,
) {
    val colors = NostosTheme.colors
    val percent = state.downloadPercent?.coerceIn(0, 100)
    val failure = state.downloadFailure
    when {
        state.downloading -> {
            Text(
                text =
                    if (percent != null) {
                        stringResource(R.string.book_downloading_percent, percent)
                    } else {
                        stringResource(R.string.book_downloading_to_phone)
                    },
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            if (percent != null) {
                NostosProgressBar(progress = percent / 100f)
            } else {
                NostosProgressBar()
            }
            Spacer(Modifier.height(NostosSpacing.small))
            BookDownloadActionsRow {
                NostosCompactButton(
                    text = stringResource(R.string.downloads_action_pause),
                    onClick = {
                        haptics.tapSelection()
                        downloadActions.onPauseDownload()
                    },
                    style = NostosButtonStyle.Outline,
                )
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_cancel),
                    onClick = downloadActions.onCancelDownload,
                )
            }
        }

        state.paused -> {
            Text(
                text =
                    if (percent != null) {
                        stringResource(R.string.book_download_paused, percent)
                    } else {
                        stringResource(R.string.book_download_paused_unknown)
                    },
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            if (percent != null) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosProgressBar(progress = percent / 100f)
            }
            Spacer(Modifier.height(NostosSpacing.small))
            BookDownloadActionsRow {
                NostosCompactButton(
                    text = stringResource(R.string.book_action_resume_download),
                    onClick = {
                        haptics.tapSelection()
                        downloadActions.onResumeDownload()
                    },
                    style = NostosButtonStyle.Outline,
                )
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_cancel),
                    onClick = downloadActions.onCancelDownload,
                )
            }
        }

        state.waitingForWifi -> {
            Text(
                text = stringResource(R.string.book_action_waiting_wifi),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            if (percent != null) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosProgressBar(progress = percent / 100f)
            }
            Text(
                text = stringResource(R.string.book_download_waiting_wifi),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            BookDownloadActionsRow {
                NostosCompactButton(
                    text = stringResource(R.string.downloads_action_download_anyway),
                    onClick = {
                        haptics.tapSelection()
                        downloadActions.onDownloadOnMobileData()
                    },
                    style = NostosButtonStyle.Outline,
                )
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_cancel),
                    onClick = downloadActions.onCancelDownload,
                )
            }
        }

        failure != null -> {
            Text(
                text = stringResource(downloadFailureText(failure)),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            BookDownloadActionsRow {
                NostosCompactButton(
                    text = stringResource(R.string.action_try_again),
                    onClick = {
                        haptics.tapSelection()
                        downloadActions.onResumeDownload()
                    },
                    style = NostosButtonStyle.Outline,
                )
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_cancel),
                    onClick = downloadActions.onCancelDownload,
                )
                if (failure == DownloadFailure.NoSpace) {
                    NostosTextAction(
                        text = stringResource(R.string.downloads_manage_storage),
                        onClick = {
                            haptics.tapSelection()
                            downloadActions.onOpenDownloads()
                        },
                    )
                }
            }
        }

        else -> {
            NostosButton(
                text = stringResource(R.string.book_action_download),
                onClick = {
                    haptics.confirmAction()
                    downloadActions.onDownload()
                },
                style = idleStyle,
                leadingIcon = painterResource(R.drawable.ic_download),
            )
        }
    }
}

@Composable
private fun BookDownloadActionsRow(content: @Composable () -> Unit) {
    NostosActionRow(content = content)
}

@Composable
private fun readProgressText(book: Book): String {
    if (book.readingStatus == ReadingStatus.Finished) {
        return stringResource(R.string.library_status_finished)
    }
    val percent = book.progressPercent.roundToInt().coerceIn(0, 100)
    if (book.readingStatus == ReadingStatus.Unread && book.progressPercent <= 0.0) {
        return stringResource(R.string.home_progress_not_started)
    }
    return stringResource(R.string.book_progress_read, percent)
}

private fun downloadFailureText(failure: DownloadFailure): Int =
    when (failure) {
        DownloadFailure.Interrupted -> R.string.book_download_failed_interrupted
        DownloadFailure.Offline -> R.string.book_download_failed_offline
        DownloadFailure.Server -> R.string.book_download_failed_server
        DownloadFailure.Storage -> R.string.book_download_failed_storage
        DownloadFailure.NoSpace -> R.string.downloads_no_space
        DownloadFailure.Other -> R.string.book_download_failed_other
    }

@Composable
private fun bookMeta(
    book: Book,
    editionCount: Int,
): String {
    val editions =
        if (editionCount > 1) {
            pluralStringResource(R.plurals.book_editions_count, editionCount, editionCount)
        } else {
            ""
        }
    val published = book.published?.takeIf { it.isNotBlank() }.orEmpty()
    return when {
        published.isNotEmpty() && editions.isNotEmpty() -> {
            stringResource(R.string.book_meta_join, published, editions)
        }

        published.isNotEmpty() -> {
            published
        }

        else -> {
            editions
        }
    }
}

@Composable
private fun seriesLine(book: Book): String {
    val series = book.series?.takeIf { it.isNotBlank() }
    val volume = book.volume?.takeIf { it.isNotBlank() }
    return when {
        series != null && volume != null -> stringResource(R.string.book_series_volume, series, volume)
        series != null -> series
        volume != null -> stringResource(R.string.book_volume_only, volume)
        else -> ""
    }
}

@Composable
private fun BookAboutAndDetails(
    state: BookUiState,
    detail: BookDetail,
    onOpenBook: (String) -> Unit,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    val book = detail.book
    Column(modifier = Modifier.fillMaxWidth()) {
        BookReviewSection(
            book = book,
            detail = detail,
            actions = actions,
            canEdit = state.supportsBookEdit,
        )
        if (state.description.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_about_heading))
            var expanded by rememberSaveable(book.id) { mutableStateOf(false) }
            var hasOverflow by remember(book.id, state.description) { mutableStateOf(false) }
            Text(
                text = state.description,
                style = NostosType.readingBody,
                color = colors.text,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) hasOverflow = result.hasVisualOverflow
                },
            )
            if (hasOverflow || expanded) {
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = NostosSizes.touchTarget)
                            .widthIn(min = NostosSizes.touchTarget)
                            .clickable(
                                role = Role.Button,
                                onClick = { expanded = !expanded },
                            ).semantics { role = Role.Button },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(if (expanded) R.string.book_less else R.string.book_more),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                }
            }
        }
        SectionHeading(text = stringResource(R.string.book_details_heading))
        val context = LocalContext.current
        Column(modifier = Modifier.fillMaxWidth()) {
            displayLanguage(book.language)?.let { language ->
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_language),
                    value = language,
                )
            }
            displayFormat(book.format)?.let { format ->
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_format),
                    value = format,
                )
            }
            book.narrator?.takeIf { it.isNotBlank() }?.let { narrator ->
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_narrator),
                    value = narrator,
                )
            }
            book.durationSeconds?.takeIf { it > 0.0 }?.let { duration ->
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_duration),
                    value = AudioPlaybackMath.formatTime(duration),
                )
            }
            val fileBytes = (state.downloadedBytes ?: book.fileSize)?.takeIf { it > 0L }
            if (fileBytes != null) {
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_file_size),
                    value = Formatter.formatShortFileSize(context, fileBytes),
                )
            }
            CompactDetailRow(
                label = stringResource(R.string.book_detail_reading_status),
                value = readingStatusLabel(book.readingStatus),
            )
            val series = seriesLine(book)
            if (series.isNotEmpty()) {
                CompactDetailRow(
                    label = stringResource(R.string.book_detail_series),
                    value = series,
                )
            }
        }
        if (detail.editions.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_other_editions))
            detail.editions.forEachIndexed { index, edition ->
                EditionRow(
                    edition = edition,
                    onClick = { onOpenBook(edition.id) },
                )
                if (index < detail.editions.lastIndex) LineDivider()
            }
        }
        if (detail.collections.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_collections_heading))
            CollectionsList(detail.collections)
        }
    }
}

@Composable
private fun CompactDetailRow(
    label: String,
    value: String,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.small),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f).padding(end = NostosSpacing.large),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            Text(
                text = value,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
                textAlign = TextAlign.End,
            )
        }
        LineDivider()
    }
}

@Composable
private fun displayLanguage(code: String?): String? {
    val raw = code?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val locale = LocalConfiguration.current.locales[0]
    val display = Locale.forLanguageTag(raw).getDisplayLanguage(locale)
    val text = display.ifBlank { raw }
    return text.replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase(locale) else char.toString() }
}

private fun displayFormat(format: String?): String? {
    val raw = format?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return raw.uppercase(Locale.ROOT)
}

@Composable
private fun EditionRow(
    edition: BookSummary,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, edition.title)
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val typeLabel =
        stringResource(
            when (edition.type) {
                BookType.Ebook -> R.string.book_type_ebook
                BookType.Audiobook -> R.string.book_type_audiobook
                BookType.Physical -> R.string.book_type_physical
            },
        )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSizes.listRowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            bookId = edition.id,
            coverVersion = edition.coverVersion,
            title = edition.title,
            author = edition.author,
            modifier = Modifier.width(NostosSizes.rowCoverWidth),
            contentDescription = coverDescription(edition.title, edition.author),
            sharedKey = "cover-${edition.id}",
        )
        Column(
            modifier =
                Modifier
                    .padding(start = NostosSpacing.large)
                    .weight(1f),
        ) {
            Text(
                text = edition.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            if (!edition.author.isNullOrBlank()) {
                Text(
                    text = edition.author.orEmpty(),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (largeText) {
                Text(
                    text = typeLabel,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
        if (!largeText) {
            Text(
                text = typeLabel,
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}

@Composable
private fun CollectionsList(collections: List<Collection>) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        collections.forEach { collection ->
            Text(
                text = collection.name,
                modifier = Modifier.padding(vertical = NostosSpacing.small),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
    }
}

@Composable
private fun NotesHeading(count: Int) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.book_notes_heading),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Text(
            text = count.toString(),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookAnnotationItem(
    annotation: Annotation,
    topicNames: List<String>,
    topicIdsByName: Map<String, String>,
    highlighted: Boolean,
    onOpenTopic: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onRepin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val mentioned = mentionedTopicKeys(annotation.selectedText.orEmpty(), annotation.content)
    val visibleTopicNames = topicNames.filterNot { topicNameKey(it) in mentioned }
    val itemModifier =
        if (highlighted) {
            Modifier
                .fillMaxWidth()
                .padding(bottom = NostosSpacing.medium)
                .clip(RoundedCornerShape(NostosSizes.corner))
                .background(colors.surfaceAlt)
                .padding(NostosSpacing.medium)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(bottom = NostosSpacing.medium)
        }
    Column(modifier = modifier.fillMaxWidth()) {
        Column(modifier = itemModifier) {
            val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
            if (quote != null) {
                QuoteBlock(
                    text = quote,
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(annotation.highlightColour),
                )
            }
            if (annotation.content.isNotBlank()) {
                TopicLinkedText(
                    text = annotation.content,
                    modifier = Modifier.padding(top = if (quote != null) NostosSpacing.small else NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (quote != null) colors.muted else colors.text,
                    onOpenTopic = { name -> topicIdsByName[topicNameKey(name)]?.let(onOpenTopic) },
                )
            }
            val clipStart = annotation.clipStartSeconds
            val clipEnd = annotation.clipEndSeconds
            val audioNoteTime =
                if (clipStart == null && clipEnd == null && AudioAnchorKind.isAudio(annotation.sourceAnchorKind)) {
                    parseAudioSeconds(annotation.sourceAnchorValue) ?: parseAudioSeconds(annotation.cfiRange)
                } else {
                    null
                }
            if (audioNoteTime != null) {
                Text(
                    text =
                        stringResource(
                            R.string.player_note_time,
                            AudioPlaybackMath.formatTime(audioNoteTime),
                        ),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (clipStart != null && clipEnd != null) {
                Row(
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.player_clip_range,
                                AudioPlaybackMath.formatTime(clipStart),
                                AudioPlaybackMath.formatTime(clipEnd),
                            ),
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_play),
                        onClick = { onPlayClip(annotation) },
                    )
                }
            }
            val hasMeta =
                visibleTopicNames.isNotEmpty() ||
                    !annotation.passageTitle.isNullOrBlank() ||
                    annotation.placedState == PlacedState.NotPlaced
            if (hasMeta) {
                FlowRow(
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    visibleTopicNames.forEach { name ->
                        TopicLabel(
                            name = name,
                            onClick = topicIdsByName[topicNameKey(name)]?.let { id -> { onOpenTopic(id) } },
                        )
                    }
                    annotation.passageTitle?.takeIf { it.isNotBlank() }?.let { passage ->
                        Text(
                            text = passage,
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                    if (annotation.placedState == PlacedState.NotPlaced) {
                        Text(
                            text = stringResource(R.string.book_note_not_placed),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                        NostosTextAction(
                            text = stringResource(R.string.reader_repin_action),
                            onClick = onRepin,
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                NostosTextAction(
                    text = stringResource(R.string.notes_edit_action),
                    onClick = onEdit,
                )
                NostosTextAction(
                    text = stringResource(R.string.notes_delete_action),
                    onClick = onDelete,
                    danger = true,
                )
            }
        }
        if (!isLast) {
            LineDivider(modifier = Modifier.padding(bottom = NostosSpacing.medium))
        }
    }
}
