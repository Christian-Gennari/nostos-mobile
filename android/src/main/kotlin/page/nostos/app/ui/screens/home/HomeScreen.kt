package page.nostos.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.DayPart
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onConnectAgain: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenBook: (bookId: String, highlightId: String?) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onRetry: () -> Unit = onRefresh,
    onForeground: () -> Unit = {},
    onContinue: (BookSummary) -> Unit = {},
    onOpenCapture: () -> Unit = {},
    onOpenToRead: () -> Unit = {},
    discoverSupported: Boolean = false,
    onOpenDiscover: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onForeground() }
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize().background(colors.background),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .widthIn(max = adaptiveContentMaxWidth())
                        .fillMaxSize(),
            ) {
                val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
                val topBarCapture = largeText && maxWidth < NostosSizes.narrowCaptureTopBarWidth
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(
                                top = NostosSpacing.xLarge,
                                bottom =
                                    if (topBarCapture) {
                                        NostosSpacing.xScreen
                                    } else {
                                        NostosSpacing.xScreen + NostosSizes.fabSize
                                    },
                            ),
                ) {
                    if (topBarCapture) {
                        ScreenTitle(text = greetingText(state.greetingDay, state.greetingPart))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NostosTopBarIconButton(
                                painter = painterResource(R.drawable.ic_bookmark),
                                contentDescription = stringResource(R.string.home_to_read),
                                onClick = onOpenToRead,
                            )
                            NostosTopBarIconButton(
                                painter = painterResource(R.drawable.ic_plus),
                                contentDescription = stringResource(R.string.home_quick_capture),
                                onClick = onOpenCapture,
                                modifier = Modifier.testTag("home-capture"),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ScreenTitle(
                                text = greetingText(state.greetingDay, state.greetingPart),
                                modifier = Modifier.weight(1f),
                            )
                            NostosTopBarIconButton(
                                painter = painterResource(R.drawable.ic_bookmark),
                                contentDescription = stringResource(R.string.home_to_read),
                                onClick = onOpenToRead,
                            )
                        }
                    }
                    Spacer(Modifier.height(NostosSpacing.xSmall))
                    val syncLineHeight =
                        with(LocalDensity.current) {
                            MaterialTheme.typography.bodyMedium
                                .lineHeight
                                .toDp()
                        }
                    Box(modifier = Modifier.height(syncLineHeight)) {
                        if (state.syncing) {
                            Text(
                                text = stringResource(R.string.sync_running),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(NostosSpacing.xSmall))
                    state.reconnect?.let { reason ->
                        QuietNotice(
                            text =
                                stringResource(
                                    when (reason) {
                                        ReconnectReason.SignedOutByServer -> R.string.home_signed_out_notice
                                        ReconnectReason.KeyUnavailable -> R.string.home_key_lost_notice
                                    },
                                ),
                        )
                        Spacer(Modifier.height(NostosSpacing.medium))
                        NostosButton(
                            text = stringResource(R.string.action_connect_again),
                            onClick = onConnectAgain,
                            style = NostosButtonStyle.Outline,
                        )
                        Spacer(Modifier.height(NostosSpacing.medium))
                    }
                    when {
                        state.error -> {
                            Spacer(Modifier.height(NostosSpacing.large))
                            HelpTextNotice(
                                help =
                                    HelpText(
                                        R.string.error_local_title,
                                        R.string.error_local_body,
                                    ),
                                danger = true,
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.action_try_again),
                                    onClick = onRetry,
                                    style = NostosButtonStyle.Outline,
                                )
                            }
                        }

                        !state.loaded -> {
                            if (state.loading) {
                                Spacer(Modifier.height(NostosSpacing.xLarge))
                                Text(
                                    text = stringResource(R.string.home_loading),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.muted,
                                )
                            }
                        }

                        state.current == null -> {
                            HomeEmptyState(
                                title =
                                    stringResource(
                                        if (state.hasAnyBooks) {
                                            R.string.home_nothing_open_title
                                        } else {
                                            R.string.home_first_run_title
                                        },
                                    ),
                                body =
                                    stringResource(
                                        if (state.hasAnyBooks) {
                                            R.string.home_nothing_open_body
                                        } else {
                                            R.string.home_first_run_body
                                        },
                                    ),
                                onOpenLibrary = onOpenLibrary,
                                onOpenToRead = onOpenToRead,
                                discoverSupported = discoverSupported,
                                onOpenDiscover = onOpenDiscover,
                            )
                            HomeHighlightSection(
                                highlight = state.highlight,
                                onOpen = { highlight ->
                                    onOpenBook(highlight.bookId, highlight.annotationId)
                                },
                            )
                        }

                        else -> {
                            CurrentBook(
                                book = state.current,
                                onOpen = { onOpenBook(state.current.id, null) },
                                onContinue = { onContinue(state.current) },
                            )
                            Spacer(Modifier.height(NostosSpacing.large))
                            LineDivider()
                            state.openBooks.forEachIndexed { index, book ->
                                if (index > 0) LineDivider()
                                OpenBookRow(
                                    book = book,
                                    onClick = { onOpenBook(book.id, null) },
                                )
                            }
                            if (state.openBooks.isNotEmpty()) {
                                LineDivider()
                            }
                            OpenLibraryRow(onClick = onOpenLibrary)
                            if (discoverSupported) {
                                DiscoverRow(onClick = onOpenDiscover)
                            }
                            HomeHighlightSection(
                                highlight = state.highlight,
                                onOpen = { highlight ->
                                    onOpenBook(highlight.bookId, highlight.annotationId)
                                },
                            )
                        }
                    }
                }
                if (!topBarCapture) {
                    CaptureFab(
                        onClick = onOpenCapture,
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = NostosSpacing.xLarge, bottom = NostosSpacing.xLarge),
                    )
                }
            }
        }
    }
}

@Composable
private fun CaptureFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.home_quick_capture)
    val shape = RoundedCornerShape(NostosSizes.fabCorner)
    Box(
        modifier =
            modifier
                .testTag("home-capture")
                .size(NostosSizes.fabSize)
                .clip(shape)
                .background(colors.primary)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    contentDescription = label
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconMedium),
            tint = colors.onPrimary,
        )
    }
}

@Composable
private fun HomeEmptyState(
    title: String,
    body: String,
    onOpenLibrary: () -> Unit,
    onOpenToRead: () -> Unit,
    discoverSupported: Boolean,
    onOpenDiscover: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge)) {
        Icon(
            painter = painterResource(R.drawable.ic_nostos_arch),
            contentDescription = null,
            modifier =
                Modifier
                    .offset(x = -NostosSizes.emptyMarkInset)
                    .size(NostosSizes.emptyMarkSize),
            tint = colors.lightText,
        )
        Spacer(Modifier.height(NostosSpacing.large))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.text,
        )
        Text(
            text = body,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Spacer(Modifier.height(NostosSpacing.large))
        LineDivider()
        Spacer(Modifier.height(NostosSpacing.xLarge))
        NostosButton(
            text = stringResource(R.string.action_open_library),
            onClick = onOpenLibrary,
        )
        Spacer(Modifier.height(NostosSpacing.xSmall))
        NostosTextAction(
            text = stringResource(R.string.home_to_read),
            onClick = onOpenToRead,
            modifier = Modifier.fillMaxWidth(),
        )
        if (discoverSupported) {
            NostosTextAction(
                text = stringResource(R.string.discover_title),
                onClick = onOpenDiscover,
                leadingIcon = painterResource(R.drawable.ic_binoculars),
                modifier = Modifier.fillMaxWidth().testTag("home-open-discover"),
            )
        }
    }
}

@Composable
private fun greetingText(
    day: String,
    part: DayPart,
): String =
    stringResource(
        when (part) {
            DayPart.Morning -> R.string.home_greeting_morning
            DayPart.Afternoon -> R.string.home_greeting_afternoon
            DayPart.Evening -> R.string.home_greeting_evening
            DayPart.Night -> R.string.home_greeting_night
        },
        day,
    )

@Composable
private fun CurrentBook(
    book: BookSummary,
    onOpen: () -> Unit,
    onContinue: () -> Unit,
) {
    val openLabel = stringResource(R.string.home_open_book, book.title)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stacked =
            maxWidth < NostosSizes.heroMinRowWidth ||
                LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        if (stacked) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BookCover(
                    bookId = book.id,
                    coverVersion = book.coverVersion,
                    title = book.title,
                    author = book.author,
                    modifier =
                        Modifier
                            .width(NostosSizes.homeCoverWidth)
                            .clickable(
                                onClickLabel = openLabel,
                                role = Role.Button,
                                onClick = onOpen,
                            ),
                    contentDescription = coverDescription(book.title, book.author),
                    sharedKey = "cover-${book.id}",
                )
                CurrentBookInfo(
                    book = book,
                    onOpen = onOpen,
                    onContinue = onContinue,
                    modifier = Modifier.padding(top = NostosSpacing.large),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(
                    bookId = book.id,
                    coverVersion = book.coverVersion,
                    title = book.title,
                    author = book.author,
                    modifier =
                        Modifier
                            .width(NostosSizes.homeCoverWidth)
                            .clickable(
                                onClickLabel = openLabel,
                                role = Role.Button,
                                onClick = onOpen,
                            ),
                    contentDescription = coverDescription(book.title, book.author),
                    sharedKey = "cover-${book.id}",
                )
                CurrentBookInfo(
                    book = book,
                    onOpen = onOpen,
                    onContinue = onContinue,
                    modifier =
                        Modifier
                            .padding(start = NostosSpacing.large)
                            .weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CurrentBookInfo(
    book: BookSummary,
    onOpen: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.home_open_book, book.title)
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = openLabel,
                        role = Role.Button,
                        onClick = onOpen,
                    ).semantics(mergeDescendants = true) { role = Role.Button },
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.headlineSmall,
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
            Text(
                text = progressText(book),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
        NostosCompactButton(
            text = stringResource(R.string.home_continue),
            onClick = onContinue,
        )
    }
}

@Composable
private fun OpenBookRow(
    book: BookSummary,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.home_open_book, book.title)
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
                .padding(vertical = NostosSizes.rowVertical),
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
            )
            Text(
                text = openBookProgressText(book),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        Icon(
            painter =
                painterResource(
                    when {
                        book.type == BookType.Audiobook -> R.drawable.ic_headphones
                        book.format.equals("pdf", ignoreCase = true) -> R.drawable.ic_file_text
                        else -> R.drawable.ic_book
                    },
                ),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.lightText,
        )
    }
}

@Composable
private fun OpenLibraryRow(onClick: () -> Unit) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.action_open_library)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .testTag("home-open-library")
                .padding(vertical = NostosSizes.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = colors.muted,
        )
        Spacer(Modifier.width(NostosSpacing.small))
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
    }
}

@Composable
private fun DiscoverRow(onClick: () -> Unit) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.discover_title)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .testTag("home-open-discover")
                .padding(vertical = NostosSizes.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_binoculars),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
        Spacer(Modifier.width(NostosSpacing.small))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = colors.muted,
        )
        Spacer(Modifier.width(NostosSpacing.small))
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
    }
}

@Composable
private fun HomeHighlightSection(
    highlight: HomeHighlight?,
    onOpen: (HomeHighlight) -> Unit,
) {
    if (highlight == null) return
    val colors = NostosTheme.colors
    SectionHeading(
        text = stringResource(R.string.home_kept_in_month, highlight.monthName),
    )
    val openLabel = stringResource(R.string.home_open_highlight, highlight.bookTitle)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = { onOpen(highlight) },
                ).semantics(mergeDescendants = true) { role = Role.Button },
    ) {
        QuoteBlock(
            text = highlight.quote,
            style = MaterialTheme.typography.titleLarge,
            pen = highlightPen(highlight.pen),
        )
        val bookTitle = highlight.bookTitle.ifBlank { stringResource(R.string.book_unknown_title) }
        val meta =
            when {
                !highlight.author.isNullOrBlank() && !highlight.passage.isNullOrBlank() -> {
                    stringResource(
                        R.string.home_highlight_meta_with_passage,
                        highlight.author.orEmpty(),
                        bookTitle,
                        highlight.passage,
                    )
                }

                !highlight.author.isNullOrBlank() -> {
                    stringResource(R.string.home_highlight_meta, highlight.author.orEmpty(), bookTitle)
                }

                !highlight.passage.isNullOrBlank() -> {
                    stringResource(R.string.home_highlight_meta_no_author_passage, bookTitle, highlight.passage)
                }

                else -> {
                    stringResource(R.string.home_highlight_meta_book_only, bookTitle)
                }
            }
        Text(
            text = meta,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

@Composable
private fun progressText(book: BookSummary): String =
    when {
        book.readingStatus == ReadingStatus.Finished -> {
            stringResource(R.string.library_status_finished)
        }

        book.readingStatus == ReadingStatus.Unread && book.progressPercent <= 0.0 -> {
            stringResource(R.string.home_progress_not_started)
        }

        book.type == BookType.Audiobook -> {
            stringResource(R.string.book_listen_progress, book.progressPercent.roundToInt().coerceIn(0, 100))
        }

        else -> {
            stringResource(R.string.home_progress_read, book.progressPercent.roundToInt().coerceIn(0, 100))
        }
    }

@Composable
private fun openBookProgressText(book: BookSummary): String {
    if (book.readingStatus == ReadingStatus.Unread && book.progressPercent <= 0.0) {
        return stringResource(R.string.home_progress_not_started)
    }
    val typeLabel =
        stringResource(
            when (book.type) {
                BookType.Ebook -> R.string.book_type_ebook
                BookType.Audiobook -> R.string.book_type_audiobook
                BookType.Physical -> R.string.book_type_physical
            },
        )
    if (book.readingStatus == ReadingStatus.Finished) {
        return stringResource(R.string.book_meta_join, typeLabel, stringResource(R.string.library_status_finished))
    }
    val percent = book.progressPercent.roundToInt().coerceIn(0, 100)
    return stringResource(R.string.home_open_progress, typeLabel, percent)
}
