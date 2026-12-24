package page.nostos.app.ui.reader

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ReaderThemeSwatchPicker
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.reader.epub.EpubCfiBridge
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubTocEntry
import page.nostos.app.ui.reader.epub.PlacementState
import page.nostos.app.ui.reader.epub.ReaderImageInspect
import page.nostos.app.ui.reader.epub.ReaderSearchResult
import page.nostos.app.ui.theme.HankenGroteskFontFamily
import page.nostos.app.ui.theme.LibronFontFamily
import page.nostos.app.ui.theme.NewsreaderFontFamily
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState
import kotlin.math.roundToInt

@Composable
fun NoteDraftSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val draft = state.noteDraft ?: return
    val colors = NostosTheme.colors
    ReaderBottomSheet(
        onDismiss = actions.onCancelNote,
        scrollable = true,
    ) {
        ReaderSheetHeader(
            title = stringResource(R.string.reader_note_new_title),
            onClose = actions.onCancelNote,
        )
        QuoteBlock(
            text = draft.selection.text,
            style = MaterialTheme.typography.titleLarge,
            pen = draft.pen.composeColor(),
        )
        Spacer(Modifier.padding(top = NostosSpacing.large))
        PenSelectorRow(
            selected = draft.pen,
            onSelect = actions.onPenSelect,
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        NostosMultilineField(
            value = draft.content,
            onValueChange = actions.onNoteContentChange,
            label = stringResource(R.string.notes_edit_label),
            modifier = Modifier.heightIn(min = ReaderSizes.noteFieldMinHeight),
        )
        TopicSuggestionChips(
            suggestions = draft.suggestions,
            onSelect = actions.onNoteTopicSuggestion,
            modifier = Modifier.padding(top = NostosSpacing.small),
        )
        if (draft.failed) {
            Text(
                text = stringResource(R.string.reader_note_save_failed),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }
        Spacer(Modifier.padding(top = NostosSpacing.large))
        NostosButton(
            text = stringResource(R.string.action_save),
            onClick = actions.onSaveNote,
            enabled = !draft.saving,
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        NostosButton(
            text = stringResource(R.string.action_cancel),
            onClick = actions.onCancelNote,
            enabled = !draft.saving,
            style = NostosButtonStyle.Quiet,
        )
    }
}

@Composable
fun AnnotationEditorSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val editor = state.annotationEditor ?: return
    val colors = NostosTheme.colors
    ReaderBottomSheet(
        onDismiss = actions.onEditorDismiss,
        scrollable = true,
    ) {
        ReaderSheetHeader(
            title =
                stringResource(
                    if (editor.kind == AnnotationKind.Passage || editor.quote == null) {
                        R.string.notes_edit_title
                    } else {
                        R.string.reader_edit_highlight
                    },
                ),
            onClose = actions.onEditorDismiss,
        )
        editor.quote?.let { quote ->
            QuoteBlock(
                text = quote,
                style = MaterialTheme.typography.titleLarge,
                pen = editor.pen.composeColor(),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
        }
        PenSelectorRow(
            selected = editor.pen,
            onSelect = { pen -> actions.onEditorRecolor(editor.id, pen) },
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        NostosMultilineField(
            value = editor.content,
            onValueChange = actions.onEditorContentChange,
            label = stringResource(R.string.notes_edit_label),
            modifier = Modifier.heightIn(min = ReaderSizes.noteFieldMinHeight),
        )
        TopicSuggestionChips(
            suggestions = editor.suggestions,
            onSelect = actions.onEditorTopicSuggestion,
            modifier = Modifier.padding(top = NostosSpacing.small),
        )
        if (editor.failed) {
            Text(
                text = stringResource(R.string.reader_note_save_failed),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }
        Spacer(Modifier.padding(top = NostosSpacing.large))
        NostosButton(
            text = stringResource(R.string.action_save),
            onClick = actions.onEditorSave,
            enabled = !editor.saving,
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        NostosButton(
            text = stringResource(R.string.reader_delete),
            onClick = actions.onEditorDelete,
            enabled = !editor.saving,
            style = NostosButtonStyle.Outline,
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        NostosButton(
            text = stringResource(R.string.action_cancel),
            onClick = actions.onEditorDismiss,
            enabled = !editor.saving,
            style = NostosButtonStyle.Quiet,
        )
    }
}

@Composable
fun TocSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    val current = EpubCfiBridge.normalizeHref(state.currentHref)
    ReaderBottomSheet(onDismiss = actions.onCloseSheet) {
        ReaderSheetHeader(
            title = stringResource(R.string.reader_toc_title),
            onClose = actions.onCloseSheet,
        )
        if (state.toc.isEmpty()) {
            Text(
                text = stringResource(R.string.reader_toc_empty),
                modifier = Modifier.padding(vertical = NostosSpacing.large),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = ReaderSizes.sheetListMaxHeight),
            ) {
                items(state.toc, key = { it.id }) { entry ->
                    val isCurrent =
                        current.isNotEmpty() && EpubCfiBridge.normalizeHref(entry.href) == current
                    TocRow(
                        entry = entry,
                        selected = isCurrent,
                        onClick = { actions.onTocClick(entry) },
                    )
                    LineDivider()
                }
            }
        }
    }
}

@Composable
private fun TocRow(
    entry: EpubTocEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val title =
        entry.title.ifBlank { stringResource(R.string.reader_toc_untitled) }
    val indent = NostosSpacing.large * entry.depth.coerceIn(0, 4)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    role = Role.Button,
                    onClickLabel = title,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.selected = selected
                }.padding(
                    start = indent,
                    top = NostosSpacing.small,
                    bottom = NostosSpacing.small,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style =
                if (selected) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyLarge
                },
            color = if (selected) colors.text else colors.muted,
        )
        if (selected) {
            Box(
                modifier =
                    Modifier
                        .padding(start = NostosSpacing.small)
                        .size(NostosSpacing.small)
                        .background(colors.accent, RoundedCornerShape(percent = 50)),
            )
        }
    }
}

@Composable
fun SearchSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    val search = state.search
    ReaderBottomSheet(onDismiss = actions.onCloseSheet) {
        ReaderSheetHeader(
            title = stringResource(R.string.reader_search_title),
            onClose = actions.onCloseSheet,
        )
        SearchField(
            value = search.query,
            onValueChange = actions.onSearchQueryChange,
            placeholder = stringResource(R.string.reader_search_placeholder),
            onSearch = actions.onSearchSubmit,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            NostosTextAction(
                text = stringResource(R.string.reader_chrome_search),
                onClick = actions.onSearchSubmit,
                enabled = search.query.isNotBlank() && !search.searching,
            )
        }
        when {
            search.searching -> {
                Text(
                    text = stringResource(R.string.search_loading),
                    modifier = Modifier.padding(vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }

            search.failed -> {
                Text(
                    text = stringResource(R.string.reader_search_failed),
                    modifier = Modifier.padding(vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.error,
                )
            }

            search.searched && search.results.isEmpty() -> {
                Text(
                    text = stringResource(R.string.reader_search_empty),
                    modifier = Modifier.padding(vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }

            else -> {
                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = ReaderSizes.sheetListMaxHeight),
                ) {
                    itemsIndexed(
                        items = search.results,
                        key = { index, result -> "$index-${result.locator.href}" },
                    ) { _, result ->
                        SearchResultRow(
                            result = result,
                            onClick = { actions.onSearchResultClick(result) },
                        )
                        LineDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: ReaderSearchResult,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    role = Role.Button,
                    onClickLabel = result.snippet,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
    ) {
        result.title?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        Text(
            text = result.snippet,
            modifier = Modifier.padding(top = if (result.title.isNullOrBlank()) NostosSpacing.none else NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
    }
}

@Composable
fun NotesSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    ReaderBottomSheet(onDismiss = actions.onCloseSheet) {
        ReaderSheetHeader(
            title = stringResource(R.string.reader_notes_title),
            onClose = actions.onCloseSheet,
        )
        if (state.annotations.isEmpty()) {
            Column(modifier = Modifier.padding(vertical = NostosSpacing.large)) {
                Text(
                    text = stringResource(R.string.reader_notes_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.reader_notes_empty_body),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = ReaderSizes.sheetListMaxHeight),
            ) {
                items(state.annotations, key = { it.id }) { annotation ->
                    val unplaced =
                        state.placements[annotation.id] == PlacementState.Unplaced ||
                            annotation.placedState == PlacedState.NotPlaced
                    AnnotationDrawerRow(
                        annotation = annotation,
                        unplaced = unplaced,
                        onClick = { actions.onAnnotationClick(annotation.id) },
                    )
                    LineDivider()
                }
            }
        }
    }
}

@Composable
private fun AnnotationDrawerRow(
    annotation: Annotation,
    unplaced: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.reader_open_highlight),
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
    ) {
        if (quote != null) {
            QuoteBlock(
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
        annotation.passageTitle?.takeIf { it.isNotBlank() }?.let { passage ->
            Text(
                text = passage,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        if (unplaced) {
            Text(
                text = stringResource(R.string.reader_not_placed_description),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.text,
            )
        }
    }
}

@Composable
fun TextSettingsSheet(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    val preferences = state.preferences
    ReaderBottomSheet(
        onDismiss = actions.onCloseSheet,
        scrollable = true,
    ) {
        ReaderSheetHeader(
            title = stringResource(R.string.reader_text_title),
            onClose = actions.onCloseSheet,
        )
        SettingsSectionTitle(stringResource(R.string.reader_theme_title), topPadding = false)
        ReaderThemeSwatchPicker(
            selected = preferences.theme,
            onSelect = actions.onThemeSelect,
        )
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        ReaderSegmentedToggle(
            options =
                ReaderPageMode.entries.map { mode ->
                    mode to
                        stringResource(
                            when (mode) {
                                ReaderPageMode.Paginated -> R.string.reader_page_mode_paginated
                                ReaderPageMode.Scrolling -> R.string.reader_page_mode_scrolling
                            },
                        )
                },
            selected = preferences.pageMode,
            onSelect = actions.onPageModeSelect,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.large))
        SettingsSectionTitle(stringResource(R.string.reader_typeface_title))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderTypeface.entries.forEach { typeface ->
                NostosChip(
                    label = stringResource(readerTypefaceLabel(typeface)),
                    selected = preferences.typeface == typeface,
                    onClick = { actions.onTypefaceSelect(typeface) },
                    labelFontFamily = readerTypefacePreview(typeface),
                )
            }
        }
        ReaderStepper(
            title = stringResource(R.string.reader_font_size_title),
            value = stringResource(R.string.reader_font_size_value, (preferences.fontSize * 100).roundToInt()),
            decreaseDescription = stringResource(R.string.reader_font_smaller),
            increaseDescription = stringResource(R.string.reader_font_larger),
            onDecrease = { actions.onFontSizeStep(-1) },
            onIncrease = { actions.onFontSizeStep(1) },
            decreaseEnabled = preferences.fontSize > ReaderPreferences.MIN_FONT_SIZE + 0.001,
            increaseEnabled = preferences.fontSize < ReaderPreferences.MAX_FONT_SIZE - 0.001,
            modifier = Modifier.padding(top = NostosSpacing.small),
        )
        ReaderStepper(
            title = stringResource(R.string.reader_line_height_title),
            value = stringResource(R.string.reader_line_height_value, preferences.lineHeight),
            decreaseDescription = stringResource(R.string.reader_line_height_smaller),
            increaseDescription = stringResource(R.string.reader_line_height_larger),
            onDecrease = { actions.onLineHeightStep(-1) },
            onIncrease = { actions.onLineHeightStep(1) },
            decreaseEnabled = preferences.lineHeight > ReaderPreferences.MIN_LINE_HEIGHT + 0.001,
            increaseEnabled = preferences.lineHeight < ReaderPreferences.MAX_LINE_HEIGHT - 0.001,
        )
        ReaderStepper(
            title = stringResource(R.string.reader_margins_title),
            value = stringResource(R.string.reader_margins_value, (preferences.margins * 100).roundToInt()),
            decreaseDescription = stringResource(R.string.reader_margins_smaller),
            increaseDescription = stringResource(R.string.reader_margins_larger),
            onDecrease = { actions.onMarginsStep(-1) },
            onIncrease = { actions.onMarginsStep(1) },
            decreaseEnabled = preferences.margins > ReaderPreferences.MIN_MARGINS + 0.001,
            increaseEnabled = preferences.margins < ReaderPreferences.MAX_MARGINS - 0.001,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.small))
        val volumeTitle = stringResource(R.string.reader_volume_keys_title)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(top = NostosSpacing.small)
                    .toggleable(
                        value = preferences.volumeKeysTurnPages,
                        role = Role.Switch,
                        onValueChange = actions.onVolumeKeysChange,
                    ).semantics(mergeDescendants = true) { contentDescription = volumeTitle },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = volumeTitle,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            NostosSwitch(
                checked = preferences.volumeKeysTurnPages,
                onCheckedChange = null,
            )
        }
    }
}

@Composable
private fun <T> ReaderSegmentedToggle(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = NostosTheme.colors
    val containerShape = RoundedCornerShape(percent = 50)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(colors.surfaceAlt, containerShape)
                .border(NostosSpacing.hairline, colors.border, containerShape)
                .padding(NostosSpacing.xSmall),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val itemShape = RoundedCornerShape(percent = 50)
            val selectedSurface = if (colors.isLight) colors.surface else colors.dockPill
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(itemShape)
                        .background(
                            if (isSelected) selectedSurface else Color.Transparent,
                            itemShape,
                        ).then(
                            if (isSelected) {
                                Modifier.border(NostosSpacing.hairline, colors.border, itemShape)
                            } else {
                                Modifier
                            },
                        ).clickable(
                            role = Role.Button,
                            onClickLabel = label,
                            onClick = { onSelect(value) },
                        ).semantics {
                            role = Role.Button
                            this.selected = isSelected
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = if (isSelected) NostosType.navLabelSelected else NostosType.chipLabel,
                    color = if (isSelected) colors.text else colors.muted,
                    maxLines = 1,
                )
            }
        }
    }
}

@androidx.annotation.StringRes
private fun readerTypefaceLabel(typeface: ReaderTypeface): Int =
    when (typeface) {
        ReaderTypeface.Libron -> R.string.reader_typeface_libron
        ReaderTypeface.Publisher -> R.string.reader_typeface_publisher
        ReaderTypeface.Newsreader -> R.string.reader_typeface_newsreader
        ReaderTypeface.Sans -> R.string.reader_typeface_sans
        ReaderTypeface.Mono -> R.string.reader_typeface_mono
    }

private fun readerTypefacePreview(typeface: ReaderTypeface): FontFamily =
    when (typeface) {
        ReaderTypeface.Libron -> LibronFontFamily
        ReaderTypeface.Publisher -> FontFamily.Serif
        ReaderTypeface.Newsreader -> NewsreaderFontFamily
        ReaderTypeface.Sans -> HankenGroteskFontFamily
        ReaderTypeface.Mono -> FontFamily.Monospace
    }

@Composable
private fun SettingsSectionTitle(
    text: String,
    topPadding: Boolean = true,
) {
    Text(
        text = text,
        modifier =
            Modifier
                .padding(
                    top = if (topPadding) NostosSpacing.medium else NostosSpacing.xSmall,
                    bottom = NostosSpacing.xSmall,
                ).semantics { heading() },
        style = NostosType.sectionLabel,
        color = NostosTheme.colors.text,
    )
}

@Composable
fun FootnoteOverlay(
    text: String,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(ReaderSizes.dialogCorner)
    Box(modifier = Modifier.fillMaxSize()) {
        ReaderScrim(onDismiss = actions.onFootnoteDismiss)
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = ReaderSizes.dialogMaxWidth)
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen)
                    .background(colors.surface, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .navigationBarsPadding()
                    .padding(NostosSpacing.screen),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.reader_footnote_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.reader_footnote_close),
                    onClick = actions.onFootnoteDismiss,
                    tint = colors.muted,
                )
            }
            Text(
                text = text,
                modifier =
                    Modifier
                        .padding(top = NostosSpacing.small)
                        .heightIn(max = ReaderSizes.sheetListMaxHeight)
                        .verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.reader_close),
                onClick = actions.onFootnoteDismiss,
                style = NostosButtonStyle.Outline,
            )
        }
    }
}

@Composable
fun ImageInspectorOverlay(
    image: ReaderImageInspect,
    actions: EpubReaderActions,
) {
    val colors = NostosTheme.colors
    val caption = image.caption?.takeIf { it.isNotBlank() }
    val description = caption ?: image.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.reader_image_untitled)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background.copy(alpha = ReaderSizes.IMAGE_SCRIM_ALPHA))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { actions.onImageDismiss() })
                }.statusBarsPadding()
                .navigationBarsPadding()
                .padding(NostosSpacing.screen),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = image.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.reader_image_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    if (caption != null) {
                        Text(
                            text = caption,
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                }
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.reader_image_close),
                    onClick = actions.onImageDismiss,
                    tint = colors.text,
                )
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = NostosSpacing.large),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap: ImageBitmap? =
                    remember(image.imageBytes) {
                        image.imageBytes?.let { bytes ->
                            runCatching {
                                BitmapFactory
                                    .decodeByteArray(bytes, 0, bytes.size)
                                    ?.asImageBitmap()
                            }.getOrNull()
                        }
                    }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = description,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.reader_image_untitled),
                        style = NostosType.readingBody,
                        color = colors.muted,
                    )
                }
            }
        }
    }
}
