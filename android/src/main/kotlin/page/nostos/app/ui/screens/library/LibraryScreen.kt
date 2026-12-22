package page.nostos.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.data.LibraryView
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus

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
) {
    val colors = NostosTheme.colors
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        val contentModifier =
            Modifier
                .widthIn(max = NostosSizes.contentMaxWidth)
                .fillMaxWidth()
                .fillMaxSize()
        val density = LocalDensity.current
        val largeText = density.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        val windowWidth =
            with(density) {
                LocalWindowInfo.current.containerSize.width
                    .toDp()
            }
        val narrowScreen = windowWidth < NostosSizes.minThreeColumnWidth
        // At 200% text a grid cannot show full titles; rows keep every word readable.
        if (state.view == LibraryView.List || largeText) {
            LazyColumn(
                modifier = contentModifier,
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
                        onQueryChange = onQueryChange,
                        onToggleView = onToggleView,
                        onToggleOptions = onToggleOptions,
                        onSortSelect = onSortSelect,
                        onTypeToggle = onTypeToggle,
                        onStatusToggle = onStatusToggle,
                        onDownloadedToggle = onDownloadedToggle,
                        onCollectionToggle = onCollectionToggle,
                        onClearFilters = onClearFilters,
                        onCollectionName = { id -> state.collections.firstOrNull { it.id == id }?.name },
                    )
                }
                libraryContentRows(state, onRetry, onSync, onClearSearchAndFilters) { book ->
                    item(key = "book-${book.id}") {
                        LibraryListRow(
                            book = book,
                            showDivider = true,
                            largeText = largeText,
                            onClick = { onOpenBook(book.id) },
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (narrowScreen) 2 else 3),
                modifier = contentModifier,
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
                        onQueryChange = onQueryChange,
                        onToggleView = onToggleView,
                        onToggleOptions = onToggleOptions,
                        onSortSelect = onSortSelect,
                        onTypeToggle = onTypeToggle,
                        onStatusToggle = onStatusToggle,
                        onDownloadedToggle = onDownloadedToggle,
                        onCollectionToggle = onCollectionToggle,
                        onClearFilters = onClearFilters,
                        onCollectionName = { id -> state.collections.firstOrNull { it.id == id }?.name },
                    )
                }
                libraryGridContent(state, onRetry, onSync, onClearSearchAndFilters) { book ->
                    item(key = "book-${book.id}") {
                        LibraryGridTile(
                            book = book,
                            allowTwoLines = narrowScreen,
                            onClick = { onOpenBook(book.id) },
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.libraryGridContent(
    state: LibraryUiState,
    onRetry: () -> Unit,
    onSync: () -> Unit,
    onClearSearchAndFilters: () -> Unit,
    bookItem: androidx.compose.foundation.lazy.grid.LazyGridScope.(BookSummary) -> Unit,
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
            state.books.forEach { book -> bookItem(book) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.libraryContentRows(
    state: LibraryUiState,
    onRetry: () -> Unit,
    onSync: () -> Unit,
    onClearSearchAndFilters: () -> Unit,
    bookItem: androidx.compose.foundation.lazy.LazyListScope.(BookSummary) -> Unit,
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
            state.books.forEach { book -> bookItem(book) }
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
    onQueryChange: (String) -> Unit,
    onToggleView: () -> Unit,
    onToggleOptions: () -> Unit,
    onSortSelect: (LibrarySort) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onDownloadedToggle: () -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    onCollectionName: (String) -> String?,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle(
                text = stringResource(R.string.nav_library),
                modifier = Modifier.weight(1f),
            )
            NostosIconButton(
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
                onClick = onToggleView,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_filter),
                contentDescription = stringResource(R.string.library_filters_and_sort),
                onClick = onToggleOptions,
            )
        }
        Spacer(Modifier.height(NostosSpacing.medium))
        SearchField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.library_search_placeholder),
        )
        Spacer(Modifier.height(NostosSpacing.small))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosChip(
                label = stringResource(R.string.library_filter_all),
                selected = !state.hasActiveFilters && state.filter.collectionId == null,
                onClick = onClearFilters,
            )
            state.filter.collectionId?.let { id ->
                val name = onCollectionName(id) ?: id
                NostosChip(
                    label = name,
                    selected = true,
                    onClick = { onCollectionToggle(id) },
                )
            }
            NostosChip(
                label = stringResource(R.string.library_filter_on_phone),
                selected = state.filter.downloaded == true,
                onClick = onDownloadedToggle,
            )
            NostosChip(
                label = stringResource(R.string.library_filter_reading),
                selected = state.filter.status == ReadingStatus.Reading,
                onClick = { onStatusToggle(ReadingStatus.Reading) },
            )
            NostosChip(
                label = stringResource(R.string.library_filter_audiobooks),
                selected = state.filter.type == BookType.Audiobook,
                onClick = { onTypeToggle(BookType.Audiobook) },
            )
        }
        if (state.optionsOpen) {
            LibraryOptions(
                state = state,
                onSortSelect = onSortSelect,
                onTypeToggle = onTypeToggle,
                onStatusToggle = onStatusToggle,
                onDownloadedToggle = onDownloadedToggle,
                onCollectionToggle = onCollectionToggle,
                onClearFilters = onClearFilters,
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
    }
}

@Composable
private fun LibraryOptions(
    state: LibraryUiState,
    onSortSelect: (LibrarySort) -> Unit,
    onTypeToggle: (BookType) -> Unit,
    onStatusToggle: (ReadingStatus) -> Unit,
    onDownloadedToggle: () -> Unit,
    onCollectionToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        OptionRow(title = stringResource(R.string.library_sort_label)) {
            LibrarySort.entries.forEach { sort ->
                NostosChip(
                    label = sortLabel(sort),
                    selected = state.sort == sort,
                    onClick = { onSortSelect(sort) },
                )
            }
        }
        OptionRow(title = stringResource(R.string.library_type_label)) {
            NostosChip(
                label = stringResource(R.string.library_filter_all),
                selected = state.filter.type == null,
                onClick = { state.filter.type?.let(onTypeToggle) },
            )
            BookType.entries.forEach { type ->
                NostosChip(
                    label = typeLabel(type),
                    selected = state.filter.type == type,
                    onClick = { onTypeToggle(type) },
                )
            }
        }
        OptionRow(title = stringResource(R.string.library_status_label)) {
            NostosChip(
                label = stringResource(R.string.library_filter_all),
                selected = state.filter.status == null,
                onClick = { state.filter.status?.let(onStatusToggle) },
            )
            ReadingStatus.entries.forEach { status ->
                NostosChip(
                    label = statusLabel(status),
                    selected = state.filter.status == status,
                    onClick = { onStatusToggle(status) },
                )
            }
        }
        Spacer(Modifier.height(NostosSpacing.small))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
        ) {
            NostosChip(
                label = stringResource(R.string.library_filter_on_phone),
                selected = state.filter.downloaded == true,
                onClick = onDownloadedToggle,
            )
            if (state.hasActiveFilters) {
                NostosChip(
                    label = stringResource(R.string.library_clear_filters),
                    selected = false,
                    onClick = onClearFilters,
                )
            }
        }
        if (state.collections.isNotEmpty()) {
            Text(
                text = stringResource(R.string.library_collections_label),
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = NostosType.sectionLabel,
                color = colors.text,
            )
            state.collections.forEach { node ->
                CollectionRow(
                    node = node,
                    selected = state.filter.collectionId == node.id,
                    onClick = { onCollectionToggle(node.id) },
                )
            }
        }
    }
}

@Composable
private fun OptionRow(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        Text(
            text = title,
            style = NostosType.sectionLabel,
            color = colors.text,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun CollectionRow(
    node: CollectionNode,
    selected: Boolean,
    onClick: () -> Unit,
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
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.settings_selected),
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
    allowTwoLines: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, book.title)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button },
    ) {
        BookCover(
            bookId = book.id,
            coverVersion = book.coverVersion,
            title = book.title,
            author = book.author,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = coverDescription(book.title, book.author),
            sharedKey = "cover-${book.id}",
        )
        Text(
            text = book.title,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            maxLines = if (allowTwoLines) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (book.readingStatus == ReadingStatus.Finished) {
                Icon(
                    painter = painterResource(R.drawable.ic_check_circle),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconTiny),
                    tint = colors.lightText,
                )
                Spacer(Modifier.width(NostosSpacing.xSmall))
            }
            Text(
                text = book.author.orEmpty(),
                style = NostosType.detailMuted,
                color = colors.lightText,
                maxLines = if (allowTwoLines) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LibraryListRow(
    book: BookSummary,
    showDivider: Boolean,
    largeText: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, book.title)
    Column(modifier = Modifier.fillMaxWidth()) {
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
                if (!book.author.isNullOrBlank()) {
                    Text(
                        text = book.author.orEmpty(),
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                        maxLines = if (largeText) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = listProgressLabel(book),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (!largeText) {
                Icon(
                    painter =
                        painterResource(
                            if (book.type == BookType.Audiobook) R.drawable.ic_headphones else R.drawable.ic_book,
                        ),
                    contentDescription = null,
                    tint = colors.lightText,
                )
            }
        }
        if (showDivider) LineDivider()
    }
}

@Composable
private fun listProgressLabel(book: BookSummary): String {
    if (book.readingStatus == ReadingStatus.Unread && book.progressPercent <= 0.0) {
        return stringResource(R.string.home_progress_not_started)
    }
    val percent = book.progressPercent.toInt().coerceIn(0, 100)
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

@Composable
private fun sortLabel(sort: LibrarySort): String =
    stringResource(
        when (sort) {
            LibrarySort.Recent -> R.string.library_sort_recent
            LibrarySort.Title -> R.string.library_sort_title
            LibrarySort.Author -> R.string.library_sort_author
            LibrarySort.Added -> R.string.library_sort_added
        },
    )

@Composable
private fun typeLabel(type: BookType): String =
    stringResource(
        when (type) {
            BookType.Ebook -> R.string.book_type_ebook
            BookType.Audiobook -> R.string.book_type_audiobook
            BookType.Physical -> R.string.book_type_physical
        },
    )

@Composable
private fun statusLabel(status: ReadingStatus): String =
    stringResource(
        when (status) {
            ReadingStatus.Unread -> R.string.library_status_unread
            ReadingStatus.Reading -> R.string.library_status_reading
            ReadingStatus.Finished -> R.string.library_status_finished
        },
    )
