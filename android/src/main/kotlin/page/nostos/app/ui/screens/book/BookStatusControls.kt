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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun readingStatusLabel(status: ReadingStatus): String =
    stringResource(
        when (status) {
            ReadingStatus.Unread -> R.string.home_progress_not_started
            ReadingStatus.Reading -> R.string.library_status_reading
            ReadingStatus.Finished -> R.string.library_status_finished
        },
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookStatusSection(
    state: BookUiState,
    book: Book,
    actions: BookPageUiActions,
    modifier: Modifier = Modifier,
) {
    val percent = book.progressPercent.roundToInt().coerceIn(0, 100)
    val finishedAt = book.finishedAtMillis
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        BookStatusControl(
            status = book.readingStatus,
            percent = percent,
            onSelect = actions.onRequestReadingStatus,
        )
        if (book.type == BookType.Physical) {
            PaperPageStepper(
                bookId = book.id,
                page = state.paperPage,
                count = state.paperPageCount,
                onStep = actions.onStepPaperPage,
                onCommit = actions.onCommitPaperPage,
                onOpenEditDetails = actions.onOpenEditDetails,
            )
        }
        if (finishedAt != null && state.supportsBookEdit) {
            FinishedDateControl(
                bookId = book.id,
                finishedAtMillis = finishedAt,
                showLabel = book.readingStatus != ReadingStatus.Finished,
                onSetFinishedDate = actions.onSetFinishedDate,
            )
        }
    }
}

@Composable
internal fun BookStatusControl(
    status: ReadingStatus,
    percent: Int,
    onSelect: (ReadingStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val label = readingStatusLabel(status)
    Box(modifier = modifier) {
        NostosCompactButton(
            text =
                if (status == ReadingStatus.Reading && percent > 0) {
                    stringResource(R.string.book_meta_join, label, stringResource(R.string.reader_percent, percent))
                } else {
                    label
                },
            onClick = { menuOpen = true },
            style = NostosButtonStyle.Outline,
            trailingIcon = painterResource(R.drawable.ic_caret_down),
            modifier = Modifier.testTag("book-status-control"),
        )
        NostosMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            BookStatusMenuItems(
                current = status,
                onSelect = { selected ->
                    menuOpen = false
                    onSelect(selected)
                },
            )
        }
    }
}

@Composable
internal fun BookStatusMenuItems(
    current: ReadingStatus,
    onSelect: (ReadingStatus) -> Unit,
) {
    val options =
        listOf(
            ReadingStatus.Unread to R.string.home_progress_not_started,
            ReadingStatus.Reading to R.string.library_status_reading,
            ReadingStatus.Finished to R.string.library_status_finished,
        )
    for ((status, label) in options) {
        NostosMenuItem(
            text = stringResource(label),
            onClick = { if (status != current) onSelect(status) },
            selected = status == current,
        )
    }
}

@Composable
internal fun PaperPageStepper(
    bookId: String,
    page: Int?,
    count: Int?,
    onStep: (Int) -> Unit,
    onCommit: (String) -> Unit,
    onOpenEditDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val focusManager = LocalFocusManager.current
    var pageText by rememberSaveable(bookId) { mutableStateOf(page?.toString().orEmpty()) }
    var lastCommitted by rememberSaveable(bookId) { mutableStateOf(page?.toString().orEmpty()) }
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(page) {
        val next = page?.toString().orEmpty()
        pageText = next
        lastCommitted = next
    }

    fun commit() {
        val typed = pageText.trim()
        if (typed.isEmpty() || typed.toIntOrNull() == null || typed.toIntOrNull() == 0) {
            pageText = page?.toString().orEmpty()
            return
        }
        if (typed != lastCommitted) {
            lastCommitted = typed
            onCommit(typed)
        }
    }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.offset(x = -NostosSizes.starInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_minus),
                contentDescription = stringResource(R.string.book_page_previous),
                onClick = { onStep(-1) },
                enabled = page != null && page > 1,
            )
            NostosTextField(
                value = pageText,
                onValueChange = { value ->
                    pageText = value.filter { it.isDigit() }.take(NostosSizes.PAGE_INPUT_MAX_DIGITS)
                },
                modifier =
                    Modifier
                        .width(NostosSizes.pageInputWidth)
                        .onFocusChanged { focusState ->
                            if (hadFocus && !focusState.isFocused) commit()
                            hadFocus = focusState.isFocused
                        }.testTag("book-page-field"),
                contentDescription = stringResource(R.string.book_page_stepper_label),
                placeholder = stringResource(R.string.book_page_placeholder),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            commit()
                            focusManager.clearFocus()
                        },
                    ),
                singleLine = true,
            )
            if (count != null) {
                Text(
                    text = stringResource(R.string.book_page_of, count),
                    modifier = Modifier.padding(start = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            NostosIconButton(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = stringResource(R.string.book_page_next),
                onClick = { onStep(1) },
                enabled = !(page != null && count != null && page >= count),
            )
        }
        if (page != null && count == null) {
            Text(
                text = stringResource(R.string.book_page_hint),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            NostosTextAction(
                text = stringResource(R.string.book_menu_edit_details),
                onClick = onOpenEditDetails,
            )
        }
    }
}

@Composable
internal fun FinishedDateControl(
    bookId: String,
    finishedAtMillis: Long,
    showLabel: Boolean,
    onSetFinishedDate: (Int, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val date =
        remember(finishedAtMillis) {
            Instant.ofEpochMilli(finishedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        }
    val label =
        remember(date, locale) {
            DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(date)
        }
    var pickerOpen by rememberSaveable(bookId) { mutableStateOf(false) }
    Row(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.corner))
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.book_finished_edit),
                    onClick = { pickerOpen = true },
                ).padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        if (showLabel) {
            Text(
                text = stringResource(R.string.book_finished_on),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
    }
    if (pickerOpen) {
        FinishedDatePicker(
            date = date,
            onDismiss = { pickerOpen = false },
            onSelect = { picked ->
                pickerOpen = false
                onSetFinishedDate(picked.year, picked.monthValue, picked.dayOfMonth)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinishedDatePicker(
    date: LocalDate,
    onDismiss: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    val colors = NostosTheme.colors
    val today = LocalDate.now()
    val todayUtc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayUtc

                    override fun isSelectableYear(year: Int): Boolean = year <= today.year
                },
        )
    val pickerColors =
        DatePickerDefaults.colors(
            containerColor = colors.surface,
            titleContentColor = colors.muted,
            headlineContentColor = colors.text,
            weekdayContentColor = colors.muted,
            subheadContentColor = colors.muted,
            navigationContentColor = colors.text,
            dayContentColor = colors.text,
            disabledDayContentColor = colors.faint,
            selectedDayContainerColor = colors.accentFill,
            selectedDayContentColor = colors.onAccentFill,
            todayContentColor = colors.accent,
            todayDateBorderColor = colors.accent,
            yearContentColor = colors.text,
            currentYearContentColor = colors.accent,
            selectedYearContainerColor = colors.accentFill,
            selectedYearContentColor = colors.onAccentFill,
            disabledYearContentColor = colors.faint,
        )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            NostosTextAction(
                text = stringResource(R.string.action_ok),
                onClick = {
                    val selected = state.selectedDateMillis
                    if (selected != null) {
                        onSelect(Instant.ofEpochMilli(selected).atZone(ZoneOffset.UTC).toLocalDate())
                    } else {
                        onDismiss()
                    }
                },
            )
        },
        dismissButton = {
            NostosTextAction(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
        colors = pickerColors,
    ) {
        DatePicker(
            state = state,
            title = {
                Text(
                    text = stringResource(R.string.book_finished_on),
                    modifier = Modifier.padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.muted,
                )
            },
            colors = pickerColors,
        )
    }
}

@Composable
internal fun ResetProgressDialog(
    otherEditionCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val place =
        when (otherEditionCount) {
            0 -> {
                stringResource(R.string.book_reset_place_single)
            }

            1 -> {
                stringResource(R.string.book_reset_place_both)
            }

            else -> {
                val count = otherEditionCount + 1
                pluralStringResource(R.plurals.book_reset_place_many, count, count)
            }
        }
    NostosDialog(
        title = stringResource(R.string.book_reset_title),
        body = stringResource(R.string.book_reset_body, place),
        confirmText = stringResource(R.string.book_reset_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = true,
    )
}

@Composable
internal fun FinishEditionsDialog(
    prompt: FinishEditionsPrompt,
    onConfirmAll: () -> Unit,
    onOnlyThis: () -> Unit,
    onDismiss: () -> Unit,
) {
    val names = editionFinishLabels(prompt.otherEditions)
    val separator = stringResource(R.string.book_list_separator)
    val joined =
        when (names.size) {
            0 -> ""
            1 -> names[0]
            2 -> stringResource(R.string.book_name_and, names[0], names[1])
            else -> stringResource(R.string.book_name_and, names.dropLast(1).joinToString(separator), names.last())
        }
    val body = pluralStringResource(R.plurals.book_finish_prompt_body, names.size, joined)
    NostosDialog(
        title = stringResource(R.string.book_finish_prompt_title),
        body = body,
        confirmText = stringResource(R.string.book_finish_prompt_confirm),
        onConfirm = onConfirmAll,
        onDismiss = onDismiss,
    ) {
        NostosButton(
            text = stringResource(R.string.book_finish_prompt_only),
            onClick = onOnlyThis,
            style = NostosButtonStyle.Outline,
        )
    }
}

@Composable
internal fun editionFinishLabels(editions: List<BookSummary>): List<String> {
    val base = editions.map { editionTypeLabel(it.type) }
    val counts = base.groupingBy { it }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return base.mapIndexed { index, label ->
        if ((counts[label] ?: 0) <= 1) {
            label
        } else {
            val detail = editions[index].edition?.trim()?.takeIf { it.isNotEmpty() }
            if (detail != null) {
                stringResource(R.string.book_edition_label_detail, label, detail)
            } else {
                val copy = (seen[label] ?: 0) + 1
                seen[label] = copy
                stringResource(R.string.book_edition_label_copy, label, copy)
            }
        }
    }
}

@Composable
internal fun editionTypeLabel(type: BookType): String =
    stringResource(
        when (type) {
            BookType.Ebook -> R.string.book_type_ebook
            BookType.Audiobook -> R.string.book_type_audiobook
            BookType.Physical -> R.string.book_type_physical
        },
    )
