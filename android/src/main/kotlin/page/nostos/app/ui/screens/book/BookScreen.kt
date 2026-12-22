package page.nostos.app.ui.screens.book

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.DetailRow
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.MarkedText
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus

@Composable
fun BookScreen(
    state: BookUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onRead: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
                Spacer(Modifier.weight(1f))
                val book = state.detail?.book
                if (book != null) {
                    Icon(
                        painter =
                            painterResource(
                                if (book.favourite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
                            ),
                        contentDescription =
                            stringResource(
                                if (book.favourite) {
                                    R.string.book_favourite_yes
                                } else {
                                    R.string.book_favourite_no
                                },
                            ),
                        modifier = Modifier.size(NostosSizes.iconMedium),
                        tint = if (book.favourite) colors.text else colors.lightText,
                    )
                }
            }
            when {
                state.error -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.large),
                    ) {
                        HelpTextNotice(
                            help = HelpText(R.string.error_local_title, R.string.error_local_body),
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

                state.missing || state.detail == null -> {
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

                else -> {
                    BookContent(
                        state = state,
                        detail = state.detail,
                        onDownload = onDownload,
                        onRead = onRead,
                        onOpenBook = onOpenBook,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookContent(
    state: BookUiState,
    detail: BookDetail,
    onDownload: () -> Unit,
    onRead: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val highlightIndex =
        if (state.highlightId != null) {
            state.annotations.indexOfFirst { it.id == state.highlightId }
        } else {
            -1
        }
    LaunchedEffect(state.loaded, state.highlightId, state.annotations.size) {
        if (state.loaded && highlightIndex >= 0) {
            listState.scrollToItem(1 + highlightIndex)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = NostosSpacing.screen,
                end = NostosSpacing.screen,
                top = NostosSpacing.xSmall,
                bottom = NostosSpacing.xScreen,
            ),
    ) {
        item(key = "book-main") {
            BookMain(
                state = state,
                detail = detail,
                onDownload = onDownload,
                onRead = onRead,
                onOpenBook = onOpenBook,
            )
        }
        if (state.annotations.isNotEmpty()) {
            itemsIndexed(
                items = state.annotations,
                key = { _, annotation -> annotation.id },
            ) { index, annotation ->
                BookAnnotationItem(
                    annotation = annotation,
                    topicNames = annotation.topicIds.mapNotNull { state.topicNames[it] },
                    isLast = index == state.annotations.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun BookMain(
    state: BookUiState,
    detail: BookDetail,
    onDownload: () -> Unit,
    onRead: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val colors = NostosTheme.colors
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
        BookAction(
            state = state,
            detail = detail,
            onDownload = onDownload,
            onRead = onRead,
        )
        if (state.description.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_about_heading))
            Text(
                text = state.description,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
        SectionHeading(text = stringResource(R.string.book_details_heading))
        book.published?.takeIf { it.isNotBlank() }?.let { published ->
            DetailRow(
                label = stringResource(R.string.book_detail_published),
                value = published,
            )
        }
        book.language?.takeIf { it.isNotBlank() }?.let { language ->
            DetailRow(
                label = stringResource(R.string.book_detail_language),
                value = language,
            )
        }
        book.format?.takeIf { it.isNotBlank() }?.let { format ->
            DetailRow(
                label = stringResource(R.string.book_detail_format),
                value = format,
            )
        }
        DetailRow(
            label = stringResource(R.string.book_detail_reading_status),
            value = readingStatusLabel(book.readingStatus),
        )
        RatingRow(rating = book.rating)
        DetailRow(
            label = stringResource(R.string.book_detail_favourite),
            value =
                stringResource(
                    if (book.favourite) R.string.book_detail_yes else R.string.book_detail_no,
                ),
        )
        DetailRow(
            label = stringResource(R.string.book_detail_on_phone),
            value = onPhoneLabel(detail.localFile, book.hasFile),
        )
        if (detail.editions.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_other_editions))
            detail.editions.forEachIndexed { index, edition ->
                EditionRow(
                    edition = edition,
                    onClick = { onOpenBook(edition.id) },
                )
                if (index < detail.editions.lastIndex) LineDivider()
            }
            if (detail.editions.isNotEmpty()) LineDivider()
        }
        if (detail.collections.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.book_collections_heading))
            CollectionsList(detail.collections)
        }
        NotesHeading(count = state.annotations.size)
        if (state.annotations.isEmpty()) {
            Text(
                text = stringResource(R.string.book_no_notes),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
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
        val seriesLine = seriesLine(book)
        if (seriesLine.isNotEmpty()) {
            Text(
                text = seriesLine,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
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
    onDownload: () -> Unit,
    onRead: () -> Unit,
) {
    val colors = NostosTheme.colors
    val book = detail.book
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge)) {
        when (state.primaryAction) {
            BookPrimaryAction.Read -> {
                NostosButton(
                    text = stringResource(R.string.book_action_read),
                    onClick = onRead,
                    leadingIcon = painterResource(R.drawable.ic_book),
                )
                if (state.readNotice) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    QuietNotice(text = stringResource(R.string.book_reader_not_ready))
                }
            }

            BookPrimaryAction.Download -> {
                NostosButton(
                    text =
                        stringResource(
                            if (state.downloading) R.string.book_action_downloading else R.string.book_action_download,
                        ),
                    onClick = onDownload,
                    enabled = !state.downloading,
                    leadingIcon = painterResource(R.drawable.ic_download),
                )
            }

            BookPrimaryAction.None -> {
                QuietNotice(text = stringResource(R.string.book_no_file))
            }
        }
        val detailLine =
            when (state.primaryAction) {
                BookPrimaryAction.Read -> {
                    stringResource(R.string.book_on_this_phone)
                }

                BookPrimaryAction.Download -> {
                    stringResource(
                        if (state.downloading) {
                            R.string.book_downloading_to_phone
                        } else {
                            R.string.book_download_hint
                        },
                    )
                }

                BookPrimaryAction.None -> {
                    if (book.hasFile) stringResource(R.string.book_not_on_this_phone) else ""
                }
            }
        if (detailLine.isNotEmpty()) {
            Text(
                text = detailLine,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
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
private fun RatingRow(rating: Int) {
    val colors = NostosTheme.colors
    val safeRating = rating.coerceIn(0, 5)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.book_detail_rating),
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        Row(
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(5) { index ->
                Icon(
                    painter =
                        painterResource(
                            if (index < safeRating) R.drawable.ic_star_filled else R.drawable.ic_star,
                        ),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconTiny),
                    tint = if (index < safeRating) colors.text else colors.lightText,
                )
                Spacer(Modifier.width(NostosSpacing.xSmall))
            }
            Text(
                text =
                    if (safeRating == 0) {
                        stringResource(R.string.book_not_rated)
                    } else {
                        stringResource(R.string.book_rating_value, safeRating)
                    },
                modifier = Modifier.padding(start = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
private fun readingStatusLabel(status: ReadingStatus): String =
    stringResource(
        when (status) {
            ReadingStatus.Unread -> R.string.library_status_unread
            ReadingStatus.Reading -> R.string.library_status_reading
            ReadingStatus.Finished -> R.string.library_status_finished
        },
    )

@Composable
private fun onPhoneLabel(
    localFile: LocalFileInfo?,
    hasFile: Boolean,
): String {
    val context = LocalContext.current
    return when (localFile?.state) {
        LocalFileState.Done -> {
            if (localFile.bytes > 0) {
                stringResource(
                    R.string.book_on_this_phone_size,
                    Formatter.formatShortFileSize(context, localFile.bytes),
                )
            } else {
                stringResource(R.string.book_on_this_phone)
            }
        }

        LocalFileState.Running, LocalFileState.Queued -> {
            stringResource(R.string.book_downloading_to_phone)
        }

        LocalFileState.Paused -> {
            stringResource(R.string.book_download_paused)
        }

        LocalFileState.Failed -> {
            stringResource(R.string.book_download_failed)
        }

        else -> {
            stringResource(
                if (hasFile) R.string.book_not_on_this_phone else R.string.book_no_file,
            )
        }
    }
}

@Composable
private fun EditionRow(
    edition: BookSummary,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, edition.title)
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
        }
        Text(
            text =
                stringResource(
                    when (edition.type) {
                        BookType.Ebook -> R.string.book_type_ebook
                        BookType.Audiobook -> R.string.book_type_audiobook
                        BookType.Physical -> R.string.book_type_physical
                    },
                ),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

@Composable
private fun CollectionsList(collections: List<Collection>) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        collections.forEach { collection ->
            Text(
                text = collection.name,
                modifier = Modifier.padding(vertical = NostosSpacing.xSmall),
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
            modifier = Modifier.weight(1f),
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

@Composable
private fun BookAnnotationItem(
    annotation: Annotation,
    topicNames: List<String>,
    isLast: Boolean,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = NostosSpacing.medium),
    ) {
        val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
        if (quote != null) {
            MarkedText(
                text = quote,
                style = MaterialTheme.typography.titleLarge,
                pen = highlightPen(annotation.highlightColour),
            )
        }
        if (annotation.content.isNotBlank()) {
            Text(
                text = annotation.content,
                modifier = Modifier.padding(top = if (quote != null) NostosSpacing.small else NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = if (quote != null) colors.muted else colors.text,
            )
        }
        val hasMeta =
            topicNames.isNotEmpty() ||
                !annotation.passageTitle.isNullOrBlank() ||
                annotation.placedState == PlacedState.NotPlaced
        if (hasMeta) {
            Row(
                modifier = Modifier.padding(top = NostosSpacing.small),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                topicNames.forEach { name -> TopicLabel(name) }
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
                }
            }
        }
        if (!isLast) {
            LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
        }
    }
}
