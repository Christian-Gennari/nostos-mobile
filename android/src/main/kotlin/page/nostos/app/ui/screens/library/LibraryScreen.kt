package page.nostos.app.ui.screens.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.data.LibraryView
import page.nostos.app.navigation.BooksRootView
import page.nostos.app.ui.components.AdaptiveTwoPane
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.BooksViewSwitch
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.LocalCoverSharedTransition
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.isExpandedLayout
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus
import kotlin.math.roundToInt

private data class ChipSpec(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onToggleView: () -> Unit,
    onToggleOptions: () -> Unit,
    onSortSelect: (LibrarySort) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onDownloadedToggle: () -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    onClearSearchAndFilters: () -> Unit,
    onSync: () -> Unit,
    onRetry: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHome: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onDownloadCollection: (String) -> Unit = {},
    onRemoveCollectionDownloads: (String) -> Unit = {},
    onOpenToRead: () -> Unit = {},
    onFavouritesToggle: () -> Unit = {},
    onUnsortedToggle: () -> Unit = {},
    onFormatToggle: (String) -> Unit = {},
    onQuickActions: (String) -> Unit = {},
    onDismissQuickActions: () -> Unit = {},
    onOpenQuickActionsCollections: (String) -> Unit = {},
    onFavouriteChange: (String, Boolean) -> Unit = { _, _ -> },
    onRatingChange: (String, Int) -> Unit = { _, _ -> },
    onStatusSelect: (String, ReadingStatus) -> Unit = { _, _ -> },
    onSelectBook: (String) -> Unit = {},
    onDeleteBook: (String) -> Unit = {},
    onDismissBookCollections: () -> Unit = {},
    onToggleBookCollection: (String) -> Unit = {},
    onFinishAllEditions: () -> Unit = {},
    onFinishOnlyEdition: () -> Unit = {},
    onDismissFinishPrompt: () -> Unit = {},
    onEnterSelection: () -> Unit = {},
    onToggleSelection: (String) -> Unit = {},
    onLeaveSelection: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onAddSelectionToCollection: (String) -> Unit = {},
    onRemoveSelectionFromCollection: () -> Unit = {},
    onMarkSelectionFinished: () -> Unit = {},
    onDeleteSelection: () -> Unit = {},
    onManageCollections: () -> Unit = {},
    onCloseCollectionsSheet: () -> Unit = {},
    onNewCollection: () -> Unit = {},
    onAddCollectionInside: (String) -> Unit = {},
    onRenameCollection: (String) -> Unit = {},
    onMoveCollection: (String) -> Unit = {},
    onDeleteCollection: (String) -> Unit = {},
    onCollectionEditorNameChange: (String) -> Unit = {},
    onConfirmCollectionEditor: () -> Unit = {},
    onDismissCollectionEditor: () -> Unit = {},
    onDismissCollectionMove: () -> Unit = {},
    onSelectCollectionMove: (String?) -> Unit = {},
    onDismissCollectionError: () -> Unit = {},
    onChooseFile: (Uri) -> Unit = {},
    onCreatePaperBook: () -> Unit = {},
    onScanIsbn: () -> Unit = {},
    onDismissFailure: (LibraryFailureNotice) -> Unit = {},
    onDismissFileAddFailure: () -> Unit = {},
    onDismissDialog: () -> Unit = {},
    onConfirmDialog: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    BackHandler(enabled = state.selecting) { onLeaveSelection() }
    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        val contentModifier =
            Modifier
                .widthIn(max = adaptiveContentMaxWidth())
                .fillMaxWidth()
                .fillMaxSize()
        val density = LocalDensity.current
        val largeText = density.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        val narrowScreen = maxWidth < NostosSizes.minThreeColumnWidth
        Column(modifier = contentModifier) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // At 150% text and more a grid cannot show full titles; rows keep every word readable.
                if (state.view == LibraryView.List || largeText) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(
                                start = NostosSpacing.screen,
                                end = NostosSpacing.screen,
                                top = NostosSpacing.xLarge,
                                bottom = NostosSpacing.xScreen,
                            ),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        item(key = "library-header") {
                            LibraryHeader(
                                state = state,
                                largeText = largeText,
                                onOpenHome = onOpenHome,
                                onQueryChange = onQueryChange,
                                onToggleView = onToggleView,
                                onToggleOptions = onToggleOptions,
                                onDownloadedToggle = onDownloadedToggle,
                                onStatusToggle = onStatusToggle,
                                onTypeToggle = onTypeToggle,
                                onCollectionToggle = onCollectionToggle,
                                onClearFilters = onClearFilters,
                                onOpenDownloads = onOpenDownloads,
                                onDownloadCollection = onDownloadCollection,
                                onRemoveCollectionDownloads = onRemoveCollectionDownloads,
                                onOpenToRead = onOpenToRead,
                                onFavouritesToggle = onFavouritesToggle,
                                onUnsortedToggle = onUnsortedToggle,
                                onFormatToggle = onFormatToggle,
                                onEnterSelection = onEnterSelection,
                                onChooseFile = onChooseFile,
                                onCreatePaperBook = onCreatePaperBook,
                                onScanIsbn = onScanIsbn,
                                onDismissFailure = onDismissFailure,
                                onDismissFileAddFailure = onDismissFileAddFailure,
                            )
                        }
                        libraryContentRows(
                            state,
                            onRetry,
                            onSync,
                            onClearSearchAndFilters,
                            bookContent = { book ->
                                LibraryListRow(
                                    book = book,
                                    showDivider = true,
                                    largeText = largeText,
                                    selecting = state.selecting,
                                    selected = book.id in state.selectedIds,
                                    onClick = { onOpenBook(book.id) },
                                    onQuickActions = { onQuickActions(book.id) },
                                    onToggleSelection = { onToggleSelection(book.id) },
                                )
                            },
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (narrowScreen) 2 else 3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(
                                start = NostosSpacing.screen,
                                end = NostosSpacing.screen,
                                top = NostosSpacing.xLarge,
                                bottom = NostosSpacing.xScreen,
                            ),
                        horizontalArrangement = Arrangement.spacedBy(NostosSizes.gridGap),
                        verticalArrangement = Arrangement.spacedBy(NostosSizes.gridRowGap),
                    ) {
                        item(key = "library-header", span = { GridItemSpan(maxLineSpan) }) {
                            LibraryHeader(
                                state = state,
                                largeText = largeText,
                                onOpenHome = onOpenHome,
                                onQueryChange = onQueryChange,
                                onToggleView = onToggleView,
                                onToggleOptions = onToggleOptions,
                                onDownloadedToggle = onDownloadedToggle,
                                onStatusToggle = onStatusToggle,
                                onTypeToggle = onTypeToggle,
                                onCollectionToggle = onCollectionToggle,
                                onClearFilters = onClearFilters,
                                onOpenDownloads = onOpenDownloads,
                                onDownloadCollection = onDownloadCollection,
                                onRemoveCollectionDownloads = onRemoveCollectionDownloads,
                                onOpenToRead = onOpenToRead,
                                onFavouritesToggle = onFavouritesToggle,
                                onUnsortedToggle = onUnsortedToggle,
                                onFormatToggle = onFormatToggle,
                                onEnterSelection = onEnterSelection,
                                onChooseFile = onChooseFile,
                                onCreatePaperBook = onCreatePaperBook,
                                onScanIsbn = onScanIsbn,
                                onDismissFailure = onDismissFailure,
                                onDismissFileAddFailure = onDismissFileAddFailure,
                            )
                        }
                        libraryGridContent(
                            state,
                            onRetry,
                            onSync,
                            onClearSearchAndFilters,
                            bookContent = { book ->
                                LibraryGridTile(
                                    book = book,
                                    selecting = state.selecting,
                                    selected = book.id in state.selectedIds,
                                    onClick = { onOpenBook(book.id) },
                                    onQuickActions = { onQuickActions(book.id) },
                                    onToggleSelection = { onToggleSelection(book.id) },
                                )
                            },
                        )
                    }
                }
            }
            if (state.selecting) {
                LibrarySelectionBar(
                    selectedCount = state.selectedIds.size,
                    collections = state.collections,
                    inCollection = state.filter.collectionId != null,
                    canEditBooks = state.canEditBooks,
                    canDeleteBooks = state.canDeleteBooks,
                    onSelectAll = onSelectAll,
                    onAddToCollection = onAddSelectionToCollection,
                    onRemoveFromCollection = onRemoveSelectionFromCollection,
                    onMarkFinished = onMarkSelectionFinished,
                    onDelete = onDeleteSelection,
                    onLeave = onLeaveSelection,
                )
            }
        }
    }
    if (state.optionsOpen) {
        LibraryFilterSheet(
            state = state,
            onDismiss = onToggleOptions,
            onSortSelect = onSortSelect,
            onTypeToggle = onTypeToggle,
            onStatusToggle = onStatusToggle,
            onCollectionToggle = onCollectionToggle,
            onClearFilters = onClearFilters,
            onFavouritesToggle = onFavouritesToggle,
            onUnsortedToggle = onUnsortedToggle,
            onFormatToggle = onFormatToggle,
            onManageCollections = onManageCollections,
        )
    }
    if (state.collectionsSheetOpen) {
        LibraryCollectionsSheet(
            state = state,
            onDismiss = onCloseCollectionsSheet,
            onNewCollection = onNewCollection,
            onAddInside = onAddCollectionInside,
            onRename = onRenameCollection,
            onMove = onMoveCollection,
            onDelete = onDeleteCollection,
            onDismissError = onDismissCollectionError,
        )
    }
    state.collectionEditor?.let { editor ->
        LibraryCollectionEditorDialog(
            editor = editor,
            onNameChange = onCollectionEditorNameChange,
            onConfirm = onConfirmCollectionEditor,
            onDismiss = onDismissCollectionEditor,
        )
    }
    state.collectionMove?.let { move ->
        LibraryCollectionMoveSheet(
            move = move,
            onSelect = onSelectCollectionMove,
            onDismiss = onDismissCollectionMove,
        )
    }
    state.quickActions?.let { quickActions ->
        LibraryQuickActionsSheet(
            quickActions = quickActions,
            canEditBooks = state.canEditBooks,
            canDeleteBooks = state.canDeleteBooks,
            onDismiss = onDismissQuickActions,
            onOpen = { bookId ->
                onDismissQuickActions()
                onOpenBook(bookId)
            },
            onStatusSelect = onStatusSelect,
            onFavouriteChange = onFavouriteChange,
            onRatingChange = onRatingChange,
            onCollections = onOpenQuickActionsCollections,
            onSelect = onSelectBook,
            onDelete = onDeleteBook,
        )
    }
    state.bookCollections?.let { bookCollections ->
        LibraryBookCollectionsSheet(
            state = bookCollections,
            collections = state.collections,
            onToggle = onToggleBookCollection,
            onDismiss = onDismissBookCollections,
        )
    }
    state.finishPrompt?.let { prompt ->
        LibraryFinishEditionsDialog(
            prompt = prompt,
            onFinishAll = onFinishAllEditions,
            onFinishOnly = onFinishOnlyEdition,
            onDismiss = onDismissFinishPrompt,
        )
    }
    when (val dialog = state.dialog) {
        is LibraryDialogState.DeleteBook -> {
            LibraryDeleteBookDialog(
                dialog = dialog,
                onConfirm = onConfirmDialog,
                onDismiss = onDismissDialog,
            )
        }

        is LibraryDialogState.DeleteSelection -> {
            LibraryDeleteSelectionDialog(
                dialog = dialog,
                onConfirm = onConfirmDialog,
                onDismiss = onDismissDialog,
            )
        }

        is LibraryDialogState.DeleteCollection -> {
            LibraryDeleteCollectionDialog(
                dialog = dialog,
                onConfirm = onConfirmDialog,
                onDismiss = onDismissDialog,
            )
        }

        else -> {
            Unit
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.libraryGridContent(
    state: LibraryUiState,
    onRetry: () -> Unit,
    onSync: () -> Unit,
    onClearSearchAndFilters: () -> Unit,
    bookContent: @Composable androidx.compose.foundation.lazy.grid.LazyGridItemScope.(BookSummary) -> Unit,
) {
    when {
        state.error -> {
            item(key = "library-error", span = { GridItemSpan(maxLineSpan) }) {
                LibraryError(onRetry = onRetry)
            }
        }

        !state.loaded -> {
            if (state.loading) {
                item(key = "library-loading", span = { GridItemSpan(maxLineSpan) }) {
                    LoadingLine()
                }
            }
        }

        !state.hasAnyBooks -> {
            item(key = "library-empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    title = stringResource(R.string.library_empty_title),
                    body = stringResource(R.string.library_empty_body),
                ) {
                    NostosButton(text = stringResource(R.string.settings_sync_now), onClick = onSync)
                }
            }
        }

        state.books.isEmpty() -> {
            item(key = "library-no-results", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    title = stringResource(R.string.library_no_matches_title),
                    body = stringResource(R.string.library_no_matches_body),
                ) {
                    NostosButton(
                        text = stringResource(R.string.library_clear_search_and_filters),
                        onClick = onClearSearchAndFilters,
                        style = NostosButtonStyle.Outline,
                    )
                }
            }
        }

        else -> {
            items(
                count = state.books.size,
                key = { index -> "book-${state.books[index].id}" },
            ) { index ->
                bookContent(state.books[index])
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.libraryContentRows(
    state: LibraryUiState,
    onRetry: () -> Unit,
    onSync: () -> Unit,
    onClearSearchAndFilters: () -> Unit,
    bookContent: @Composable androidx.compose.foundation.lazy.LazyItemScope.(BookSummary) -> Unit,
) {
    when {
        state.error -> {
            item(key = "library-error") { LibraryError(onRetry = onRetry) }
        }

        !state.loaded -> {
            if (state.loading) {
                item(key = "library-loading") { LoadingLine() }
            }
        }

        !state.hasAnyBooks -> {
            item(key = "library-empty") {
                EmptyState(
                    title = stringResource(R.string.library_empty_title),
                    body = stringResource(R.string.library_empty_body),
                ) {
                    NostosButton(text = stringResource(R.string.settings_sync_now), onClick = onSync)
                }
            }
        }

        state.books.isEmpty() -> {
            item(key = "library-no-results") {
                EmptyState(
                    title = stringResource(R.string.library_no_matches_title),
                    body = stringResource(R.string.library_no_matches_body),
                ) {
                    NostosButton(
                        text = stringResource(R.string.library_clear_search_and_filters),
                        onClick = onClearSearchAndFilters,
                        style = NostosButtonStyle.Outline,
                    )
                }
            }
        }

        else -> {
            items(
                count = state.books.size,
                key = { index -> "book-${state.books[index].id}" },
            ) { index ->
                bookContent(state.books[index])
            }
        }
    }
}

@Composable
private fun LoadingLine() {
    Text(
        text = stringResource(R.string.library_loading),
        modifier = Modifier.padding(top = NostosSpacing.xLarge),
        style = MaterialTheme.typography.bodyLarge,
        color = NostosTheme.colors.muted,
    )
}

@Composable
private fun LibraryError(onRetry: () -> Unit) {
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

@Composable
private fun LibraryHeader(
    state: LibraryUiState,
    largeText: Boolean,
    onOpenHome: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleView: () -> Unit,
    onToggleOptions: () -> Unit,
    onDownloadedToggle: () -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDownloadCollection: (String) -> Unit,
    onRemoveCollectionDownloads: (String) -> Unit,
    onOpenToRead: () -> Unit,
    onFavouritesToggle: () -> Unit,
    onUnsortedToggle: () -> Unit,
    onFormatToggle: (String) -> Unit,
    onEnterSelection: () -> Unit,
    onChooseFile: (Uri) -> Unit,
    onCreatePaperBook: () -> Unit,
    onScanIsbn: () -> Unit,
    onDismissFailure: (LibraryFailureNotice) -> Unit,
    onDismissFileAddFailure: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val title = stringResource(R.string.nav_library)
        Box(
            modifier =
                Modifier
                    .size(NostosSpacing.none)
                    .semantics {
                        heading()
                        contentDescription = title
                    },
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stacked = largeText || maxWidth < NostosSizes.libraryInlineHeaderMinWidth
            if (stacked) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    BooksViewSwitch(
                        active = BooksRootView.Library,
                        onSelect = { view ->
                            if (view == BooksRootView.Home) onOpenHome()
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LibraryHeaderIcons(
                            state = state,
                            onToggleView = onToggleView,
                            onToggleOptions = onToggleOptions,
                            onOpenDownloads = onOpenDownloads,
                            onOpenToRead = onOpenToRead,
                            onEnterSelection = onEnterSelection,
                            onChooseFile = onChooseFile,
                            onCreatePaperBook = onCreatePaperBook,
                            onScanIsbn = onScanIsbn,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BooksViewSwitch(
                        active = BooksRootView.Library,
                        onSelect = { view ->
                            if (view == BooksRootView.Home) onOpenHome()
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    LibraryHeaderIcons(
                        state = state,
                        onToggleView = onToggleView,
                        onToggleOptions = onToggleOptions,
                        onOpenDownloads = onOpenDownloads,
                        onOpenToRead = onOpenToRead,
                        onEnterSelection = onEnterSelection,
                        onChooseFile = onChooseFile,
                        onCreatePaperBook = onCreatePaperBook,
                        onScanIsbn = onScanIsbn,
                    )
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.medium))
        SearchField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.library_search_placeholder),
        )
        if (state.fileAddFailed) {
            Spacer(Modifier.height(NostosSpacing.small))
            HelpNotice(
                title = stringResource(R.string.library_file_failed_title),
                body = stringResource(R.string.library_file_failed_body),
                modifier = Modifier.testTag("library-file-failed"),
                danger = true,
            ) {
                NostosTextAction(
                    text = stringResource(R.string.library_failure_dismiss),
                    onClick = onDismissFileAddFailure,
                )
            }
        }
        state.failures.forEach { notice ->
            Spacer(Modifier.height(NostosSpacing.small))
            LibraryFailureNoticeCard(
                notice = notice,
                onDismiss = { onDismissFailure(notice) },
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
        val activeCollection = state.selectedCollection
        val extraStatus = state.filter.status?.takeIf { it != ReadingStatus.Reading }
        val extraType = state.filter.type?.takeIf { it != BookType.Audiobook }
        val activeFormat = state.filter.format
        val chips =
            buildList {
                add(
                    ChipSpec(
                        label = stringResource(R.string.library_filter_all),
                        selected = !state.hasActiveFilters,
                        onClick = onClearFilters,
                    ),
                )
                add(
                    ChipSpec(
                        label = stringResource(R.string.library_filter_on_phone),
                        selected = state.filter.downloaded == true,
                        onClick = onDownloadedToggle,
                    ),
                )
                add(
                    ChipSpec(
                        label = stringResource(R.string.library_filter_reading),
                        selected = state.filter.status == ReadingStatus.Reading,
                        onClick = { onStatusToggle(ReadingStatus.Reading) },
                    ),
                )
                add(
                    ChipSpec(
                        label = stringResource(R.string.library_filter_audiobooks),
                        selected = state.filter.type == BookType.Audiobook,
                        onClick = { onTypeToggle(BookType.Audiobook) },
                    ),
                )
                if (state.filter.favourites == true) {
                    add(
                        ChipSpec(
                            label = stringResource(R.string.library_filter_favourites),
                            selected = true,
                            onClick = onFavouritesToggle,
                        ),
                    )
                }
                if (state.filter.unsorted == true) {
                    add(
                        ChipSpec(
                            label = stringResource(R.string.library_filter_unsorted),
                            selected = true,
                            onClick = onUnsortedToggle,
                        ),
                    )
                }
                if (extraStatus != null) {
                    add(
                        ChipSpec(
                            label = statusLabel(extraStatus),
                            selected = true,
                            onClick = { onStatusToggle(extraStatus) },
                        ),
                    )
                }
                if (extraType != null) {
                    add(
                        ChipSpec(
                            label = typeFilterLabel(extraType),
                            selected = true,
                            onClick = { onTypeToggle(extraType) },
                        ),
                    )
                }
                if (activeFormat != null) {
                    add(
                        ChipSpec(
                            label = formatFilterLabel(activeFormat),
                            selected = true,
                            onClick = { onFormatToggle(activeFormat) },
                        ),
                    )
                }
                if (activeCollection != null) {
                    add(
                        ChipSpec(
                            label = activeCollection.name,
                            selected = true,
                            onClick = { onCollectionToggle(activeCollection.id) },
                        ),
                    )
                }
            }
        LibraryChipRow(chips = chips, key = state.filter)
        state.selectedCollection?.let { collection ->
            CollectionDownloadActions(
                collection = collection,
                onDownloadCollection = onDownloadCollection,
                onRemoveCollectionDownloads = onRemoveCollectionDownloads,
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
    }
}

@Composable
private fun CollectionDownloadActions(
    collection: CollectionNode,
    onDownloadCollection: (String) -> Unit,
    onRemoveCollectionDownloads: (String) -> Unit,
) {
    var confirming by rememberSaveable(collection.id) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        Text(
            text = stringResource(R.string.library_collection_downloads_heading, collection.name),
            style = NostosType.sectionLabel,
            color = NostosTheme.colors.text,
        )
        Spacer(Modifier.height(NostosSpacing.xSmall))
        if (!confirming) {
            NostosButton(
                text = stringResource(R.string.library_download_collection),
                onClick = { onDownloadCollection(collection.id) },
                style = NostosButtonStyle.Outline,
                leadingIcon = painterResource(R.drawable.ic_download),
                modifier = Modifier.testTag("library-download-collection"),
            )
            NostosTextAction(
                text = stringResource(R.string.library_remove_collection_downloads),
                onClick = { confirming = true },
                modifier = Modifier.testTag("library-remove-collection-downloads"),
                danger = true,
            )
        } else {
            HelpNotice(
                title = stringResource(R.string.downloads_remove_collection_confirm_title, collection.name),
                body = stringResource(R.string.downloads_remove_collection_confirm_body),
            ) {
                NostosButton(
                    text = stringResource(R.string.downloads_remove_collection_action),
                    onClick = {
                        confirming = false
                        onRemoveCollectionDownloads(collection.id)
                    },
                    style = NostosButtonStyle.Danger,
                )
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { confirming = false },
                    style = NostosButtonStyle.Quiet,
                )
            }
        }
    }
}

@Composable
private fun LibraryHeaderIcons(
    state: LibraryUiState,
    onToggleView: () -> Unit,
    onToggleOptions: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenToRead: () -> Unit,
    onEnterSelection: () -> Unit,
    onChooseFile: (Uri) -> Unit,
    onCreatePaperBook: () -> Unit,
    onScanIsbn: () -> Unit,
) {
    val haptics = rememberNostosHaptics()
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    NostosTopBarIconButton(
        painter = painterResource(R.drawable.ic_bookmark),
        contentDescription = stringResource(R.string.toread_open),
        onClick = onOpenToRead,
    )
    NostosTopBarIconButton(
        painter =
            painterResource(
                if (state.view == LibraryView.Grid) R.drawable.ic_list else R.drawable.ic_grid,
            ),
        contentDescription =
            stringResource(
                if (state.view == LibraryView.Grid) {
                    R.string.library_show_list
                } else {
                    R.string.library_show_grid
                },
            ),
        onClick = {
            haptics.tapSelection()
            onToggleView()
        },
    )
    NostosTopBarIconButton(
        painter = painterResource(R.drawable.ic_filter),
        contentDescription = stringResource(R.string.library_filters_and_sort),
        onClick = onToggleOptions,
        showBadge = state.hasActiveFilters,
    )
    NostosTopBarIconButton(
        painter = painterResource(R.drawable.ic_download),
        contentDescription = stringResource(R.string.library_open_downloads),
        onClick = onOpenDownloads,
    )
    LibraryAddBookMenu(
        onChooseFile = onChooseFile,
        onPaperBook = onCreatePaperBook,
        onScanIsbn = onScanIsbn,
    )
    Box {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = stringResource(R.string.library_more_actions),
            onClick = { menuOpen = true },
            modifier = Modifier.testTag("library-toolbar-menu"),
        )
        NostosMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            NostosMenuItem(
                text = stringResource(R.string.library_quick_select),
                onClick = {
                    menuOpen = false
                    onEnterSelection()
                },
                modifier = Modifier.testTag("library-toolbar-select"),
            )
        }
    }
}

@Composable
private fun LibraryChipRow(
    chips: List<ChipSpec>,
    key: Any?,
    bleedMargin: Dp = NostosSpacing.screen,
) {
    val listState = rememberLazyListState()
    val haptics = rememberNostosHaptics()
    val fontScale = LocalDensity.current.fontScale
    val selectedIndex = chips.indexOfLast { it.selected }
    LaunchedEffect(selectedIndex, key, fontScale) {
        if (selectedIndex >= 0) {
            listState.requestScrollToItem(selectedIndex)
        }
    }
    val rowModifier =
        if (bleedMargin > 0.dp) {
            Modifier.fillMaxWidth().bleedHorizontal(bleedMargin)
        } else {
            Modifier.fillMaxWidth()
        }
    LazyRow(
        state = listState,
        modifier = rowModifier,
        contentPadding = PaddingValues(horizontal = NostosSpacing.screen),
        horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(chips.size, key = { index -> "chip-$index-${chips[index].label}" }) { index ->
            val chip = chips[index]
            NostosChip(
                label = chip.label,
                selected = chip.selected,
                onClick = {
                    haptics.tapSelection()
                    chip.onClick()
                },
            )
        }
    }
}

/** Filter options wrap onto new lines so no label is ever clipped or hidden off screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryChipFlow(chips: List<ChipSpec>) {
    val haptics = rememberNostosHaptics()
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.screen),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        chips.forEach { chip ->
            NostosChip(
                label = chip.label,
                selected = chip.selected,
                onClick = {
                    haptics.tapSelection()
                    chip.onClick()
                },
            )
        }
    }
}

private fun Modifier.bleedHorizontal(margin: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = margin.roundToPx()
        val parentWidth = constraints.maxWidth
        if (parentWidth == Constraints.Infinity) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) {
                placeable.place(0, 0)
            }
        }
        val expandedWidth = parentWidth + extra * 2
        val placeable =
            measurable.measure(
                Constraints(
                    minWidth = expandedWidth,
                    maxWidth = expandedWidth,
                    minHeight = constraints.minHeight,
                    maxHeight = constraints.maxHeight,
                ),
            )
        layout(parentWidth, placeable.height) {
            placeable.place(-extra, 0)
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryFilterSheet(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onSortSelect: (LibrarySort) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    onFavouritesToggle: () -> Unit,
    onUnsortedToggle: () -> Unit,
    onFormatToggle: (String) -> Unit,
    onManageCollections: () -> Unit,
) {
    NostosSheet(onDismissRequest = onDismiss) {
        LibraryFilterSheetContent(
            state = state,
            onDismiss = onDismiss,
            onSortSelect = onSortSelect,
            onTypeToggle = onTypeToggle,
            onStatusToggle = onStatusToggle,
            onCollectionToggle = onCollectionToggle,
            onClearFilters = onClearFilters,
            onFavouritesToggle = onFavouritesToggle,
            onUnsortedToggle = onUnsortedToggle,
            onFormatToggle = onFormatToggle,
            onManageCollections = onManageCollections,
        )
    }
}

/** The filter sheet body, also rendered directly in large-text previews. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryFilterSheetContent(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onSortSelect: (LibrarySort) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
    onFavouritesToggle: () -> Unit = {},
    onUnsortedToggle: () -> Unit = {},
    onFormatToggle: (String) -> Unit = {},
    onManageCollections: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("library-filter-sheet")
                .padding(bottom = NostosSpacing.medium),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.screen),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_filters_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosTextAction(
                    text = stringResource(R.string.library_clear_filters),
                    onClick = onClearFilters,
                    enabled = state.hasActiveFilters,
                )
            }
            SheetOptionRow(title = stringResource(R.string.library_sort_label)) {
                val chips =
                    LIBRARY_SORT_ORDER.map { sort ->
                        ChipSpec(
                            label = sortLabel(sort),
                            selected = state.sort == sort,
                            onClick = { onSortSelect(sort) },
                        )
                    }
                LibraryChipFlow(chips = chips)
            }
            val counts = state.counts
            SheetOptionRow(title = stringResource(R.string.library_type_label)) {
                val chips =
                    buildList {
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_all), counts.all),
                                selected = state.filter.type == null && state.filter.format == null,
                                onClick = {
                                    state.filter.type?.let(onTypeToggle)
                                    state.filter.format?.let(onFormatToggle)
                                },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_audiobooks), counts.audiobooks),
                                selected = state.filter.type == BookType.Audiobook,
                                onClick = { onTypeToggle(BookType.Audiobook) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_ebooks), counts.ebooks),
                                selected = state.filter.type == BookType.Ebook,
                                onClick = { onTypeToggle(BookType.Ebook) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_pdfs), counts.pdfs),
                                selected = state.filter.format == LibraryFilter.FORMAT_PDF,
                                onClick = { onFormatToggle(LibraryFilter.FORMAT_PDF) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_physical), counts.physical),
                                selected = state.filter.type == BookType.Physical,
                                onClick = { onTypeToggle(BookType.Physical) },
                            ),
                        )
                    }
                LibraryChipFlow(chips = chips)
            }
            SheetOptionRow(title = stringResource(R.string.library_status_label)) {
                val chips =
                    buildList {
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_all), counts.all),
                                selected =
                                    state.filter.status == null &&
                                        state.filter.favourites != true &&
                                        state.filter.unsorted != true,
                                onClick = {
                                    state.filter.status?.let(onStatusToggle)
                                    if (state.filter.favourites == true) onFavouritesToggle()
                                    if (state.filter.unsorted == true) onUnsortedToggle()
                                },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(statusLabel(ReadingStatus.Unread), counts.notStarted),
                                selected = state.filter.status == ReadingStatus.Unread,
                                onClick = { onStatusToggle(ReadingStatus.Unread) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(statusLabel(ReadingStatus.Reading), counts.reading),
                                selected = state.filter.status == ReadingStatus.Reading,
                                onClick = { onStatusToggle(ReadingStatus.Reading) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_favourites), counts.favourites),
                                selected = state.filter.favourites == true,
                                onClick = onFavouritesToggle,
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(statusLabel(ReadingStatus.Finished), counts.finished),
                                selected = state.filter.status == ReadingStatus.Finished,
                                onClick = { onStatusToggle(ReadingStatus.Finished) },
                            ),
                        )
                        add(
                            ChipSpec(
                                label = countedLabel(stringResource(R.string.library_filter_unsorted), counts.unsorted),
                                selected = state.filter.unsorted == true,
                                onClick = onUnsortedToggle,
                            ),
                        )
                    }
                LibraryChipFlow(chips = chips)
            }
            if (state.collections.isNotEmpty() || state.canManageCollections) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(top = NostosSpacing.medium, bottom = NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.library_collections_label),
                        modifier = Modifier.weight(1f),
                        style = NostosType.sectionLabel,
                        color = colors.text,
                    )
                    if (state.canManageCollections) {
                        NostosTextAction(
                            text = stringResource(R.string.library_collection_manage),
                            onClick = onManageCollections,
                            modifier = Modifier.testTag("library-collections-manage"),
                        )
                    }
                }
                if (state.collections.isNotEmpty()) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen),
                    ) {
                        state.collections.forEach { node ->
                            CollectionRow(
                                node = node,
                                selected = state.filter.collectionId == node.id,
                                count = counts.collections[node.id] ?: 0,
                                onClick = { onCollectionToggle(node.id) },
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.library_collections_empty),
                        modifier = Modifier.padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.large))
        NostosButton(
            text = pluralStringResource(R.plurals.library_show_books, state.books.size, state.books.size),
            onClick = onDismiss,
            modifier = Modifier.padding(horizontal = NostosSpacing.screen),
        )
    }
}

@Composable
private fun SheetOptionRow(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium)) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = NostosSpacing.screen),
            style = NostosType.sectionLabel,
            color = colors.text,
        )
        Spacer(Modifier.height(NostosSpacing.small))
        content()
    }
}

@Composable
private fun CollectionRow(
    node: CollectionNode,
    selected: Boolean,
    onClick: () -> Unit,
    count: Int? = null,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = onClick,
                    ).padding(
                        start = NostosSpacing.medium + NostosSizes.collectionIndent * node.depth,
                        top = NostosSpacing.small,
                        bottom = NostosSpacing.small,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = node.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    modifier = Modifier.padding(end = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                    tint = colors.text,
                )
            }
        }
        LineDivider()
    }
}

@Composable
private fun LibraryGridTile(
    book: BookSummary,
    onClick: () -> Unit,
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    onQuickActions: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, book.title)
    val actionsLabel = stringResource(R.string.library_book_actions, book.title)
    val haptics = rememberNostosHaptics()
    val itemModifier =
        if (selecting) {
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = selected,
                    role = Role.Checkbox,
                    onValueChange = { onToggleSelection() },
                )
        } else {
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = {
                        haptics.confirmAction()
                        onQuickActions()
                    },
                )
        }
    Column(
        modifier =
            itemModifier.semantics(mergeDescendants = true) {
                if (selecting) {
                    role = Role.Checkbox
                } else {
                    role = Role.Button
                    customActions =
                        listOf(
                            CustomAccessibilityAction(actionsLabel) {
                                onQuickActions()
                                true
                            },
                        )
                }
            },
    ) {
        Box {
            BookCover(
                bookId = book.id,
                coverVersion = book.coverVersion,
                title = book.title,
                author = book.author,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = coverDescription(book.title, book.author),
                sharedKey = "cover-${book.id}",
            )
            if (selecting) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(NostosSpacing.small)
                            .background(colors.surface, RoundedCornerShape(NostosSizes.checkboxCorner))
                            .testTag("library-tick-${book.id}"),
                ) {
                    NostosCheckbox(checked = selected, onCheckedChange = null)
                }
            }
        }
        Text(
            text = book.title,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = NostosType.gridTitle,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.padding(top = NostosSpacing.xSmall).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (book.downloaded) {
                Icon(
                    painter = painterResource(R.drawable.ic_check_circle),
                    contentDescription = stringResource(R.string.library_filter_on_phone),
                    modifier = Modifier.size(NostosSizes.iconTiny),
                    tint = colors.lightText,
                )
                Spacer(Modifier.width(NostosSpacing.xSmall))
            }
            Text(
                text = book.author.orEmpty(),
                modifier = Modifier.weight(1f),
                style = NostosType.detailMuted,
                color = colors.lightText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (book.editionCount > 1) {
            EditionIndicator(
                book = book,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
            )
        }
    }
}

/**
 * A quiet marker for a work with several editions. It sits beside the author
 * or progress line so covers stay clean. The headphones icon appears when the
 * work also has an audiobook edition.
 */
@Composable
private fun EditionIndicator(
    book: BookSummary,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = modifier.testTag("library-edition-indicator"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter =
                painterResource(
                    if (BookType.Audiobook in book.editionTypes) R.drawable.ic_headphones else R.drawable.ic_stack,
                ),
            contentDescription =
                if (BookType.Audiobook in book.editionTypes) {
                    stringResource(R.string.book_type_audiobook)
                } else {
                    null
                },
            modifier = Modifier.size(NostosSizes.iconTiny),
            tint = colors.lightText,
        )
        Spacer(Modifier.width(NostosSpacing.xSmall))
        Text(
            text = pluralStringResource(R.plurals.book_editions_count, book.editionCount, book.editionCount),
            style = NostosType.detailMuted,
            color = colors.lightText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryListRow(
    book: BookSummary,
    showDivider: Boolean,
    largeText: Boolean,
    onClick: () -> Unit,
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    onQuickActions: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, book.title)
    val actionsLabel = stringResource(R.string.library_book_actions, book.title)
    val haptics = rememberNostosHaptics()
    val rowModifier =
        if (selecting) {
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .toggleable(
                    value = selected,
                    role = Role.Checkbox,
                    onValueChange = { onToggleSelection() },
                )
        } else {
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .combinedClickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = {
                        haptics.confirmAction()
                        onQuickActions()
                    },
                ).semantics(mergeDescendants = true) {
                    role = Role.Button
                    customActions =
                        listOf(
                            CustomAccessibilityAction(actionsLabel) {
                                onQuickActions()
                                true
                            },
                        )
                }
        }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .then(rowModifier)
                        .padding(vertical = NostosSizes.listRowVertical),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    Box(
                        modifier =
                            Modifier
                                .padding(end = NostosSpacing.small)
                                .testTag("library-tick-${book.id}"),
                    ) {
                        NostosCheckbox(checked = selected, onCheckedChange = null)
                    }
                }
                BookCover(
                    bookId = book.id,
                    coverVersion = book.coverVersion,
                    title = book.title,
                    author = book.author,
                    modifier = Modifier.width(NostosSizes.rowCoverWidth),
                    contentDescription = coverDescription(book.title, book.author),
                    sharedKey = "cover-${book.id}",
                )
                Column(
                    modifier =
                        Modifier
                            .padding(start = NostosSpacing.large)
                            .weight(1f),
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = if (largeText) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val hasAuthor = !book.author.isNullOrBlank()
                    if (hasAuthor || book.downloaded) {
                        Row(
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (book.downloaded) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check_circle),
                                    contentDescription = stringResource(R.string.library_filter_on_phone),
                                    modifier = Modifier.size(NostosSizes.iconTiny),
                                    tint = colors.lightText,
                                )
                                if (hasAuthor) {
                                    Spacer(Modifier.width(NostosSpacing.xSmall))
                                }
                            }
                            if (hasAuthor) {
                                Text(
                                    text = book.author.orEmpty(),
                                    style = NostosType.detailMuted,
                                    color = colors.lightText,
                                    maxLines = if (largeText) Int.MAX_VALUE else 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = NostosSpacing.xSmall).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = listProgressLabel(book),
                            modifier = Modifier.weight(1f),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                        if (book.editionCount > 1) {
                            Spacer(Modifier.width(NostosSpacing.small))
                            EditionIndicator(book = book)
                        }
                    }
                }
            }
            NostosIconButton(
                painter = painterResource(R.drawable.ic_more_vertical),
                contentDescription = actionsLabel,
                onClick = onQuickActions,
                modifier = Modifier.testTag("library-row-actions-${book.id}"),
            )
        }
        if (showDivider) LineDivider()
    }
}

@Composable
private fun listProgressLabel(book: BookSummary): String {
    if (book.readingStatus == ReadingStatus.Finished) {
        return stringResource(R.string.library_status_finished)
    }
    if (book.readingStatus == ReadingStatus.Unread && book.progressPercent <= 0.0) {
        return stringResource(R.string.home_progress_not_started)
    }
    val percent = book.progressPercent.roundToInt().coerceIn(0, 100)
    val type =
        stringResource(
            when (book.type) {
                BookType.Ebook -> R.string.book_type_ebook
                BookType.Audiobook -> R.string.book_type_audiobook
                BookType.Physical -> R.string.book_type_physical
            },
        )
    return stringResource(R.string.home_open_progress, type, percent)
}

/** Sort options in the web library's order, with the app's Author sort kept. */
private val LIBRARY_SORT_ORDER =
    listOf(
        LibrarySort.Recent,
        LibrarySort.RecentlyFinished,
        LibrarySort.Added,
        LibrarySort.Title,
        LibrarySort.Author,
        LibrarySort.HighestRated,
    )

@Composable
private fun sortLabel(sort: LibrarySort): String =
    stringResource(
        when (sort) {
            LibrarySort.Recent -> R.string.library_sort_recent
            LibrarySort.Title -> R.string.library_sort_title
            LibrarySort.Author -> R.string.library_sort_author
            LibrarySort.Added -> R.string.library_sort_added
            LibrarySort.RecentlyFinished -> R.string.library_sort_recently_finished
            LibrarySort.HighestRated -> R.string.library_sort_highest_rated
        },
    )

@Composable
internal fun countedLabel(
    label: String,
    count: Int,
): String = stringResource(R.string.library_filter_counted, label, count)

@Composable
private fun typeFilterLabel(type: BookType): String =
    stringResource(
        when (type) {
            BookType.Ebook -> R.string.library_filter_ebooks
            BookType.Audiobook -> R.string.library_filter_audiobooks
            BookType.Physical -> R.string.library_filter_physical
        },
    )

@Composable
private fun formatFilterLabel(format: String): String =
    if (format == LibraryFilter.FORMAT_PDF) {
        stringResource(R.string.library_filter_pdfs)
    } else {
        format
    }

@Composable
internal fun statusLabel(status: ReadingStatus): String =
    stringResource(
        when (status) {
            ReadingStatus.Unread -> R.string.library_status_unread
            ReadingStatus.Reading -> R.string.library_status_reading
            ReadingStatus.Finished -> R.string.library_status_finished
        },
    )

/**
 * Library with an optional Book detail pane on large tablets and unfolded
 * foldables. The selected book id survives rotation and fold/unfold changes.
 */
@Composable
fun AdaptiveLibraryScreen(
    onOpenBookCompact: (String) -> Unit,
    startPane: @Composable (modifier: Modifier, onOpenBook: (String) -> Unit) -> Unit,
    endPane: @Composable (bookId: String, onBack: () -> Unit, onOpenBook: (String) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    onSelectedBookChange: (String?) -> Unit = {},
) {
    val expanded = isExpandedLayout()
    var selectedBookId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(expanded, selectedBookId) {
        onSelectedBookChange(if (expanded) selectedBookId else null)
    }
    if (!expanded) {
        startPane(modifier.fillMaxSize(), onOpenBookCompact)
        return
    }
    BackHandler(enabled = selectedBookId != null) {
        selectedBookId = null
    }
    CompositionLocalProvider(LocalCoverSharedTransition provides null) {
        AdaptiveTwoPane(
            modifier = modifier,
            start = {
                startPane(Modifier.fillMaxSize(), { bookId -> selectedBookId = bookId })
            },
            end = {
                val selected = selectedBookId
                if (selected != null) {
                    key(selected) {
                        endPane(
                            selected,
                            { selectedBookId = null },
                            { bookId -> selectedBookId = bookId },
                        )
                    }
                } else {
                    LibraryPanePrompt()
                }
            },
        )
    }
}

@Composable
private fun LibraryPanePrompt() {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(NostosSpacing.screen),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.library_select_book_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.library_select_book_body),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
