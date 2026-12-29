package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import java.util.Locale

@Composable
fun ToReadScreen(
    state: ToReadUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onTitleChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onRecommendedByChange: (String) -> Unit,
    onIsbnChange: (String) -> Unit,
    onNextUpChange: (Boolean) -> Unit,
    onSelectBook: (BookSummary?) -> Unit,
    onToggleNextUp: (String, Boolean) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onOpenEntry: (ToReadEntry) -> Unit,
    onDelete: (String) -> Unit,
    onUndoDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckOff: (String) -> Unit = {},
    onLinkSuggested: (String, String) -> Unit = { _, _ -> },
    onDismissSuggestion: (String, String) -> Unit = { _, _ -> },
    onUnlink: (String) -> Unit = {},
    onDismissFailure: (String) -> Unit = {},
    onOpenAcquire: (String) -> Unit = {},
    onCloseAcquire: () -> Unit = {},
    onAcquireBook: (String) -> Unit = {},
    onAddBookForAcquire: (ToReadAcquireState) -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onCloseScanner: () -> Unit = {},
    onBarcodeScanned: (String) -> Unit = {},
    onOpenLibraryPicker: () -> Unit = {},
    onCloseLibraryPicker: () -> Unit = {},
    onPickLibraryBook: (BookSummary) -> Unit = {},
    discoverSupported: Boolean = false,
    onOpenDiscover: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    var addChooserOpen by rememberSaveable { mutableStateOf(false) }
    val listedBookIds =
        remember(state.nextUp, state.someday) {
            (state.nextUp + state.someday).map { it.entry }.listedBookIds()
        }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding =
                    PaddingValues(
                        start = NostosSpacing.screen,
                        end = NostosSpacing.screen,
                        top = NostosSpacing.xSmall,
                        bottom = NostosSpacing.xScreen,
                    ),
            ) {
                item(key = "toread-header") {
                    ToReadHeader(
                        onBack = onBack,
                        onOpenAddChooser = { addChooserOpen = true },
                        discoverSupported = discoverSupported,
                        onOpenDiscover = onOpenDiscover,
                    )
                }
                if (state.failures.isNotEmpty()) {
                    items(
                        items = state.failures,
                        key = { failure -> "failure-${failure.entityId}" },
                    ) { failure ->
                        ToReadFailureNotice(
                            failure = failure,
                            onDismiss = { onDismissFailure(failure.entityId) },
                            modifier = Modifier.padding(top = NostosSpacing.small),
                        )
                    }
                }
                when {
                    state.error -> {
                        item(key = "toread-error") {
                            HelpTextNotice(
                                help = HelpText(R.string.error_local_title, R.string.error_local_body),
                                modifier = Modifier.padding(top = NostosSpacing.large),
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

                    !state.loaded -> {
                        if (state.loading) {
                            item(key = "toread-loading") {
                                Text(
                                    text = stringResource(R.string.toread_loading),
                                    modifier = Modifier.padding(top = NostosSpacing.xLarge),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.muted,
                                )
                            }
                        }
                    }

                    state.totalCount == 0 -> {
                        item(key = "toread-empty") {
                            EmptyState(
                                title = stringResource(R.string.toread_empty_title),
                                body = stringResource(R.string.toread_empty_body),
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.toread_add),
                                    onClick = { addChooserOpen = true },
                                    modifier = Modifier.testTag("toread-empty-add"),
                                )
                            }
                        }
                    }

                    else -> {
                        if (state.nextUp.isNotEmpty()) {
                            item(key = "toread-next-heading") {
                                ToReadSectionHeading(
                                    title = stringResource(R.string.toread_section_next_up),
                                    count = state.nextUp.size,
                                )
                            }
                            itemsIndexed(
                                items = state.nextUp,
                                key = { _, entry -> "next-${entry.entry.id}" },
                            ) { index, entry ->
                                ToReadRow(
                                    entry = entry,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < state.nextUp.lastIndex,
                                    canUnlink = state.linkWritesSupported,
                                    canAcquire = state.linkWritesSupported,
                                    onOpen = { onOpenEntry(entry) },
                                    onEdit = { onEdit(entry.entry.id) },
                                    onLinkSuggested = { bookId -> onLinkSuggested(entry.entry.id, bookId) },
                                    onDismissSuggestion = { bookId -> onDismissSuggestion(entry.entry.id, bookId) },
                                    onUnlink = { onUnlink(entry.entry.id) },
                                    onAcquire = { onOpenAcquire(entry.entry.id) },
                                    onToggleNextUp = { next -> onToggleNextUp(entry.entry.id, next) },
                                    onMoveUp = { onMoveUp(entry.entry.id) },
                                    onMoveDown = { onMoveDown(entry.entry.id) },
                                    onDelete = { onDelete(entry.entry.id) },
                                    onCheckOff = { onCheckOff(entry.entry.id) },
                                )
                            }
                        }
                        if (state.someday.isNotEmpty()) {
                            item(key = "toread-later-heading") {
                                ToReadSectionHeading(
                                    title = stringResource(R.string.toread_section_later),
                                    count = state.someday.size,
                                )
                            }
                            items(
                                items = state.someday,
                                key = { entry -> "later-${entry.entry.id}" },
                            ) { entry ->
                                ToReadRow(
                                    entry = entry,
                                    canMoveUp = false,
                                    canMoveDown = false,
                                    canUnlink = state.linkWritesSupported,
                                    canAcquire = state.linkWritesSupported,
                                    onOpen = { onOpenEntry(entry) },
                                    onEdit = { onEdit(entry.entry.id) },
                                    onLinkSuggested = { bookId -> onLinkSuggested(entry.entry.id, bookId) },
                                    onDismissSuggestion = { bookId -> onDismissSuggestion(entry.entry.id, bookId) },
                                    onUnlink = { onUnlink(entry.entry.id) },
                                    onAcquire = { onOpenAcquire(entry.entry.id) },
                                    onToggleNextUp = { next -> onToggleNextUp(entry.entry.id, next) },
                                    onMoveUp = {},
                                    onMoveDown = {},
                                    onDelete = { onDelete(entry.entry.id) },
                                    onCheckOff = { onCheckOff(entry.entry.id) },
                                )
                            }
                        }
                    }
                }
            }
            state.undo?.let { deleted ->
                ToReadUndoBar(deleted = deleted, onUndo = onUndoDelete)
            }
        }
    }
    if (addChooserOpen) {
        ToReadAddSheet(
            onDismiss = { addChooserOpen = false },
            onAdd = {
                addChooserOpen = false
                onAdd()
            },
            onOpenLibraryPicker = {
                addChooserOpen = false
                onOpenLibraryPicker()
            },
        )
    }
    state.editing?.let { editing ->
        ToReadEditSheet(
            editing = editing,
            books = state.books,
            canUnlink = state.linkWritesSupported,
            onSave = onSaveEdit,
            onCancel = onCancelEdit,
            onTitleChange = onTitleChange,
            onAuthorChange = onAuthorChange,
            onNotesChange = onNotesChange,
            onRecommendedByChange = onRecommendedByChange,
            onIsbnChange = onIsbnChange,
            onNextUpChange = onNextUpChange,
            onSelectBook = onSelectBook,
            onUnlink = { editing.id?.let(onUnlink) },
            onOpenScanner = onOpenScanner,
            onCloseScanner = onCloseScanner,
            onBarcodeScanned = onBarcodeScanned,
        )
    }
    state.acquire?.let { acquire ->
        ToReadAcquireSheet(
            acquire = acquire,
            onClose = onCloseAcquire,
            onChooseBook = onAcquireBook,
            onAddBook = onAddBookForAcquire,
        )
    }
    state.libraryPicker?.let { picker ->
        ToReadLibraryPickerSheet(
            picker = picker,
            books = state.books,
            listedBookIds = listedBookIds,
            onClose = onCloseLibraryPicker,
            onPick = onPickLibraryBook,
        )
    }
}

@Composable
private fun ToReadSectionHeading(
    title: String,
    count: Int,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        SectionHeading(
            text = title,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            modifier = Modifier.padding(bottom = NostosSpacing.small),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

@Composable
private fun ToReadHeader(
    onBack: () -> Unit,
    onOpenAddChooser: () -> Unit,
    discoverSupported: Boolean,
    onOpenDiscover: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        BackButton(onClick = onBack)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle(
                text = stringResource(R.string.toread_title),
                modifier = Modifier.weight(1f),
            )
            if (discoverSupported) {
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_binoculars),
                    contentDescription = stringResource(R.string.discover_title),
                    onClick = onOpenDiscover,
                    modifier = Modifier.testTag("toread-open-discover"),
                )
            }
            NostosTopBarIconButton(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = stringResource(R.string.toread_add),
                onClick = onOpenAddChooser,
                modifier = Modifier.testTag("toread-add"),
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToReadAddSheet(
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onOpenLibraryPicker: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge)
                    .testTag("toread-add-sheet"),
        ) {
            Text(
                text = stringResource(R.string.toread_edit_add_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.large))
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                NostosChoiceRow(
                    title = stringResource(R.string.toread_add_manually),
                    subtitle = stringResource(R.string.toread_add_manually_sub),
                    leadingIcon = painterResource(R.drawable.ic_pencil_simple),
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_caret_right),
                            contentDescription = null,
                            modifier = Modifier.size(NostosSizes.choiceTrailSize),
                            tint = colors.muted,
                        )
                    },
                    onClick = {
                        haptics.tapSelection()
                        onAdd()
                    },
                    modifier = Modifier.testTag("toread-add-manually"),
                )
                NostosChoiceRow(
                    title = stringResource(R.string.toread_acquire_from_library),
                    subtitle = stringResource(R.string.toread_add_from_library_sub),
                    leadingIcon = painterResource(R.drawable.ic_library),
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_caret_right),
                            contentDescription = null,
                            modifier = Modifier.size(NostosSizes.choiceTrailSize),
                            tint = colors.muted,
                        )
                    },
                    onClick = {
                        haptics.tapSelection()
                        onOpenLibraryPicker()
                    },
                    modifier = Modifier.testTag("toread-add-from-library"),
                )
            }
        }
    }
}

@Composable
private fun ToReadRow(
    entry: ToReadEntry,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canUnlink: Boolean,
    canAcquire: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onLinkSuggested: (String) -> Unit,
    onDismissSuggestion: (String) -> Unit,
    onUnlink: () -> Unit,
    onAcquire: () -> Unit,
    onToggleNextUp: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onCheckOff: () -> Unit,
) {
    val colors = NostosTheme.colors
    val item = entry.entry
    val book = entry.book
    val linkedId = item.bookId ?: item.linkedBookId
    val openLabel =
        if (book != null) {
            stringResource(R.string.toread_open_book, item.title)
        } else {
            stringResource(R.string.toread_edit)
        }
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = NostosSizes.touchTarget)
                        .clickable(
                            onClickLabel = openLabel,
                            role = Role.Button,
                            onClick = onOpen,
                        ).semantics(mergeDescendants = true) { role = Role.Button },
            ) {
                BookCover(
                    bookId = book?.id ?: item.id,
                    coverVersion = book?.coverVersion,
                    title = item.title,
                    author = item.author,
                    modifier = Modifier.width(NostosSizes.rowCoverWidth),
                    contentDescription = coverDescription(item.title, item.author),
                )
                Spacer(Modifier.width(NostosSpacing.medium))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    if (!item.author.isNullOrBlank()) {
                        Text(
                            text = item.author.orEmpty(),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                    if (!item.notes.isNullOrBlank()) {
                        Text(
                            text = item.notes.orEmpty(),
                            modifier = Modifier.padding(top = NostosSpacing.small),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.recommendedBy.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.toread_recommended_by, item.recommendedBy.orEmpty()),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                    if (linkedId != null && book == null) {
                        Text(
                            text = stringResource(R.string.toread_linked_not_on_phone),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                    if (item.pendingSync) {
                        Text(
                            text = stringResource(R.string.toread_syncing),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                }
            }
            ToReadRowMenu(
                title = item.title,
                nextUp = item.isNextUp,
                canMoveUp = canMoveUp,
                canMoveDown = canMoveDown,
                onAcquire = onAcquire.takeIf { linkedId == null && canAcquire },
                onUnlink = onUnlink.takeIf { linkedId != null && canUnlink },
                onToggleNextUp = onToggleNextUp,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onEdit = onEdit,
                onDelete = onDelete,
            )
        }
        if (entry.isFinished) {
            ToReadFinishedRow(
                entryId = item.id,
                title = item.title,
                onCheckOff = onCheckOff,
            )
        }
        ToReadSuggestions(
            entry = entry,
            onLink = { suggestion -> onLinkSuggested(suggestion.id) },
            onDismiss = { suggestion -> onDismissSuggestion(suggestion.id) },
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
private fun ToReadFinishedRow(
    entryId: String,
    title: String,
    onCheckOff: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val status: @Composable (Modifier) -> Unit = { statusModifier ->
        Row(
            modifier = statusModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.statusIcon),
                tint = colors.accent,
            )
            Spacer(Modifier.width(NostosSpacing.xSmall))
            Text(
                text = stringResource(R.string.toread_finished),
                style = NostosType.detailMuted,
                color = colors.accent,
            )
        }
    }
    val checkOffButton: @Composable () -> Unit = {
        NostosCompactButton(
            text = stringResource(R.string.toread_check_off),
            onClick = {
                haptics.confirmAction()
                onCheckOff()
            },
            style = NostosButtonStyle.Outline,
            leadingIcon = painterResource(R.drawable.ic_check),
            contentDescription = stringResource(R.string.toread_check_off_action, title),
            modifier = Modifier.testTag("toread-check-off-$entryId"),
        )
    }
    if (largeText) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            status(Modifier.fillMaxWidth())
            checkOffButton()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            status(Modifier.weight(1f))
            checkOffButton()
        }
    }
}

/** Everything that can be done with one entry, behind one button. */
@Composable
private fun ToReadRowMenu(
    title: String,
    nextUp: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onAcquire: (() -> Unit)?,
    onUnlink: (() -> Unit)?,
    onToggleNextUp: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptics = rememberNostosHaptics()
    var open by remember { mutableStateOf(false) }
    val choose: (() -> Unit) -> () -> Unit = { action ->
        {
            open = false
            haptics.tapSelection()
            action()
        }
    }
    Box {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = stringResource(R.string.toread_row_actions, title),
            onClick = { open = true },
            tint = NostosTheme.colors.muted,
            inset = NostosSizes.topBarOverflowInset,
        )
        NostosMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onAcquire != null) {
                NostosMenuItem(text = stringResource(R.string.toread_acquire_action), onClick = choose(onAcquire))
            }
            NostosMenuItem(
                text = stringResource(if (nextUp) R.string.toread_make_someday else R.string.toread_make_next_up),
                onClick = choose { onToggleNextUp(!nextUp) },
            )
            if (canMoveUp) {
                NostosMenuItem(text = stringResource(R.string.brain_kinds_move_up_short), onClick = choose(onMoveUp))
            }
            if (canMoveDown) {
                NostosMenuItem(text = stringResource(R.string.brain_kinds_move_down_short), onClick = choose(onMoveDown))
            }
            if (onUnlink != null) {
                NostosMenuItem(text = stringResource(R.string.toread_unlink), onClick = choose(onUnlink))
            }
            NostosMenuItem(text = stringResource(R.string.toread_edit), onClick = choose(onEdit))
            NostosMenuItem(
                text = stringResource(R.string.toread_delete),
                onClick = {
                    open = false
                    haptics.confirmAction()
                    onDelete()
                },
                danger = true,
            )
        }
    }
}

@Composable
private fun ToReadUndoBar(
    deleted: ToReadUndo,
    onUndo: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    Column(modifier = Modifier.fillMaxWidth().background(colors.surface)) {
        LineDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    stringResource(
                        when {
                            deleted.restoreFailed -> R.string.toread_restore_failed
                            deleted.checkedOff -> R.string.toread_checked_off
                            else -> R.string.toread_deleted
                        },
                    ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            if (!deleted.restoreFailed) {
                NostosTextAction(
                    text = stringResource(R.string.toread_undo),
                    onClick = {
                        haptics.tapSelection()
                        onUndo()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToReadEditSheet(
    editing: ToReadEditState,
    books: List<BookSummary>,
    canUnlink: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onTitleChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onRecommendedByChange: (String) -> Unit,
    onIsbnChange: (String) -> Unit,
    onNextUpChange: (Boolean) -> Unit,
    onSelectBook: (BookSummary?) -> Unit,
    onUnlink: () -> Unit,
    onOpenScanner: () -> Unit,
    onCloseScanner: () -> Unit,
    onBarcodeScanned: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    var detailsOpen by rememberSaveable(editing.id) { mutableStateOf(false) }
    val showDetails =
        detailsOpen || editing.scannerOpen || editing.recommendedBy.isNotBlank() ||
            editing.isbn.isNotBlank() || editing.bookId != null
    NostosSheet(onDismissRequest = onCancel) {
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
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        stringResource(
                            if (editing.id == null) R.string.toread_edit_add_title else R.string.toread_edit_title,
                        ),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                if (!showDetails) {
                    NostosTopBarIconButton(
                        painter = painterResource(R.drawable.ic_barcode),
                        contentDescription = stringResource(R.string.capture_scan_open),
                        onClick = onOpenScanner,
                        enabled = !editing.saving,
                    )
                }
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosTextField(
                value = editing.title,
                onValueChange = onTitleChange,
                label = stringResource(R.string.toread_field_title),
                isError = editing.missingTitle,
            )
            if (editing.missingTitle) {
                Text(
                    text = stringResource(R.string.toread_title_required),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosTextField(
                value = editing.author,
                onValueChange = onAuthorChange,
                label = stringResource(R.string.toread_field_author),
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosMultilineField(
                value = editing.notes,
                onValueChange = onNotesChange,
                label = stringResource(R.string.toread_field_notes),
                supportingText = stringResource(R.string.toread_notes_becomes_note),
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.touchTarget)
                        .toggleable(
                            value = editing.nextUp,
                            role = Role.Switch,
                            onValueChange = {
                                haptics.tapSelection()
                                onNextUpChange(it)
                            },
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.toread_next_up_toggle),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                NostosSwitch(
                    checked = editing.nextUp,
                    onCheckedChange = null,
                )
            }
            if (showDetails) {
                Spacer(Modifier.height(NostosSpacing.medium))
                NostosTextField(
                    value = editing.recommendedBy,
                    onValueChange = onRecommendedByChange,
                    label = stringResource(R.string.toread_field_recommended_by),
                )
                Spacer(Modifier.height(NostosSpacing.medium))
                ToReadIsbnField(
                    editing = editing,
                    onIsbnChange = onIsbnChange,
                    onOpenScanner = onOpenScanner,
                    onCloseScanner = onCloseScanner,
                    onBarcodeScanned = onBarcodeScanned,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.toread_field_link_book),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                        Text(
                            text = editing.bookTitle ?: stringResource(R.string.toread_no_book),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                        )
                    }
                    if (editing.id != null && editing.bookId != null && canUnlink) {
                        NostosTextAction(
                            text = stringResource(R.string.toread_unlink),
                            onClick = onUnlink,
                        )
                    }
                }
                BookSelector(
                    editing = editing,
                    books = books,
                    showNone = editing.id == null || editing.bookId == null || canUnlink,
                    onSelectBook = onSelectBook,
                )
            } else {
                NostosListAction(
                    text = stringResource(R.string.toread_more_details),
                    onClick = { detailsOpen = true },
                    trailing = painterResource(R.drawable.ic_caret_down),
                    modifier = Modifier.testTag("toread-more-details"),
                )
            }
            if (editing.failed) {
                HelpNotice(
                    title = stringResource(R.string.toread_save_failed),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    danger = true,
                )
            }
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = {
                    haptics.confirmAction()
                    onSave()
                },
                enabled = !editing.saving,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancel,
                enabled = !editing.saving,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}

@Composable
private fun BookSelector(
    editing: ToReadEditState,
    books: List<BookSummary>,
    showNone: Boolean,
    onSelectBook: (BookSummary?) -> Unit,
) {
    // The edit sheet shows a compact picker of library books when available.
    if (books.isEmpty()) return
    var open by remember(editing.id) { mutableStateOf(false) }
    var query by remember(editing.id) { mutableStateOf("") }
    val needle = query.trim().lowercase(Locale.ROOT)
    val matches =
        remember(books, needle) {
            if (needle.isEmpty()) {
                books
            } else {
                books.filter { book ->
                    book.title.lowercase(Locale.ROOT).contains(needle) ||
                        book.author
                            .orEmpty()
                            .lowercase(Locale.ROOT)
                            .contains(needle)
                }
            }
        }
    NostosTextAction(
        text = stringResource(R.string.toread_choose_book),
        onClick = { open = !open },
    )
    if (open) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.toread_book_search),
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showNone) {
                NostosTextAction(
                    text = stringResource(R.string.toread_book_none),
                    onClick = {
                        onSelectBook(null)
                        open = false
                    },
                )
            }
            matches.take(12).forEach { book ->
                Column {
                    NostosTextAction(
                        text = book.title,
                        onClick = {
                            onSelectBook(book)
                            open = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LineDivider()
                }
            }
        }
    }
}
