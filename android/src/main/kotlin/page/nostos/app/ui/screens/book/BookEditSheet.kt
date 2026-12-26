package page.nostos.app.ui.screens.book

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosTab
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection

private data class EditFieldDef(
    val key: String,
    val label: Int,
    @StringRes val placeholder: Int = 0,
    val multiline: Boolean = false,
    val numeric: Boolean = false,
)

private val BOOK_FIELDS =
    listOf(
        EditFieldDef("author", R.string.book_edit_author, R.string.book_edit_placeholder_author),
        EditFieldDef("subtitle", R.string.book_edit_subtitle, R.string.book_edit_placeholder_subtitle),
        EditFieldDef("description", R.string.book_edit_description, multiline = true),
        EditFieldDef("categories", R.string.book_edit_categories, R.string.book_edit_placeholder_categories),
        EditFieldDef("series", R.string.book_detail_series, R.string.book_edit_placeholder_series),
        EditFieldDef("volume", R.string.book_edit_volume, R.string.book_edit_placeholder_volume),
        EditFieldDef("firstPublished", R.string.book_edit_first_published, R.string.book_edit_placeholder_first_published),
    )

private val EDITION_FIELDS =
    listOf(
        EditFieldDef("translator", R.string.book_edit_translator, R.string.book_edit_placeholder_translator),
        EditFieldDef("editor", R.string.book_edit_editor, R.string.book_edit_placeholder_editor),
        EditFieldDef("narrator", R.string.book_detail_narrator, R.string.book_edit_placeholder_narrator),
        EditFieldDef("publisher", R.string.book_edit_publisher, R.string.book_edit_placeholder_publisher),
        EditFieldDef("placeOfPublication", R.string.book_edit_place, R.string.book_edit_placeholder_place),
        EditFieldDef("publishedDate", R.string.book_edit_published_date, R.string.book_edit_placeholder_published_date),
        EditFieldDef("edition", R.string.book_edit_edition, R.string.book_edit_placeholder_edition),
        EditFieldDef(
            "editionSubtitle",
            R.string.book_edit_edition_subtitle,
            R.string.book_edit_placeholder_edition_subtitle,
        ),
        EditFieldDef(
            "editionDescription",
            R.string.book_edit_edition_description,
            R.string.book_edit_placeholder_edition_description,
            multiline = true,
        ),
        EditFieldDef("language", R.string.book_detail_language, R.string.book_edit_placeholder_language),
        EditFieldDef("pageCount", R.string.book_edit_page_count, R.string.book_edit_placeholder_page_count, numeric = true),
        EditFieldDef("asin", R.string.book_edit_asin, R.string.book_edit_placeholder_asin),
        EditFieldDef("isbn", R.string.book_edit_isbn, R.string.book_edit_placeholder_isbn),
    )

private fun fieldValue(
    draft: BookEditDraft,
    key: String,
): String =
    when (key) {
        "author" -> draft.author
        "subtitle" -> draft.subtitle
        "description" -> draft.description
        "categories" -> draft.categories
        "series" -> draft.series
        "volume" -> draft.volume
        "firstPublished" -> draft.firstPublished
        "translator" -> draft.translator
        "editor" -> draft.editor
        "narrator" -> draft.narrator
        "publisher" -> draft.publisher
        "placeOfPublication" -> draft.placeOfPublication
        "publishedDate" -> draft.publishedDate
        "edition" -> draft.edition
        "editionSubtitle" -> draft.editionSubtitle
        "editionDescription" -> draft.editionDescription
        "language" -> draft.language
        "pageCount" -> draft.pageCount
        "asin" -> draft.asin
        "isbn" -> draft.isbn
        else -> ""
    }

private fun withField(
    draft: BookEditDraft,
    key: String,
    value: String,
): BookEditDraft =
    when (key) {
        "author" -> draft.copy(author = value)
        "subtitle" -> draft.copy(subtitle = value)
        "description" -> draft.copy(description = value)
        "categories" -> draft.copy(categories = value)
        "series" -> draft.copy(series = value)
        "volume" -> draft.copy(volume = value)
        "firstPublished" -> draft.copy(firstPublished = value)
        "translator" -> draft.copy(translator = value)
        "editor" -> draft.copy(editor = value)
        "narrator" -> draft.copy(narrator = value)
        "publisher" -> draft.copy(publisher = value)
        "placeOfPublication" -> draft.copy(placeOfPublication = value)
        "publishedDate" -> draft.copy(publishedDate = value)
        "edition" -> draft.copy(edition = value)
        "editionSubtitle" -> draft.copy(editionSubtitle = value)
        "editionDescription" -> draft.copy(editionDescription = value)
        "language" -> draft.copy(language = value)
        "pageCount" -> draft.copy(pageCount = value.filter { it.isDigit() }.take(NostosSizes.PAGE_INPUT_MAX_DIGITS))
        "asin" -> draft.copy(asin = value)
        "isbn" -> draft.copy(isbn = value)
        else -> draft
    }

@Composable
internal fun BookEditScreen(
    edit: BookEditUi,
    book: Book,
    collections: List<Collection>,
    coverVersion: String?,
    supportsCoverWrite: Boolean,
    supportsCollectionsWrite: Boolean,
    actions: BookPageUiActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    BackHandler(onBack = actions.onRequestCloseEdit)
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .testTag("book-edit-screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.small, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = actions.onRequestCloseEdit)
            Spacer(Modifier.height(NostosSpacing.small))
            Text(
                text = stringResource(R.string.book_edit_title),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.text,
            )
            Text(
                text =
                    if (edit.editionCount > 1) {
                        pluralStringResource(
                            R.plurals.book_edit_subtitle_multi,
                            edit.editionCount,
                            book.title,
                            edit.editionCount,
                        )
                    } else {
                        book.title
                    },
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            val header: @Composable () -> Unit = {
                EditCoverHeader(
                    book = book,
                    draft = edit.draft,
                    coverVersion = coverVersion,
                    lookupBusy = edit.lookupBusy,
                    onFillIsbn = actions.onFillIsbn,
                    onChangeCover = actions.onChangeCover,
                    onRemoveCover = actions.onRequestRemoveCover.takeIf { supportsCoverWrite && coverVersion != null },
                )
                edit.lookupNotice?.let { notice ->
                    Spacer(Modifier.height(NostosSpacing.small))
                    when (notice) {
                        EditLookupNotice.Filled -> {
                            QuietNotice(text = stringResource(R.string.book_edit_lookup_filled))
                        }

                        EditLookupNotice.NothingToFill -> {
                            QuietNotice(text = stringResource(R.string.book_edit_lookup_nothing))
                        }

                        EditLookupNotice.Failed -> {
                            HelpNotice(
                                title = stringResource(R.string.book_edit_lookup_failed),
                                danger = true,
                            )
                        }
                    }
                }
            }
            if (edit.showTabs) {
                Row(horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                    NostosTab(
                        label = stringResource(R.string.book_edit_tab_book),
                        selected = edit.activeTab == BookEditTab.Book,
                        onClick = { actions.onSelectEditTab(BookEditTab.Book) },
                    )
                    NostosTab(
                        label = stringResource(R.string.book_edit_tab_edition),
                        selected = edit.activeTab == BookEditTab.Edition,
                        onClick = { actions.onSelectEditTab(BookEditTab.Edition) },
                    )
                }
                if (edit.activeTab == BookEditTab.Book) {
                    Text(
                        text =
                            pluralStringResource(
                                R.plurals.book_edit_tab_book_hint,
                                edit.editionCount,
                                edit.editionCount,
                            ),
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                }
            } else {
                header()
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            val showBookPanel = !edit.showTabs || edit.activeTab == BookEditTab.Book
            val showEditionPanel = !edit.showTabs || edit.activeTab == BookEditTab.Edition
            if (showBookPanel) {
                TitleField(edit = edit, onChange = actions.onEditDraftChange)
                BOOK_FIELDS.forEach { def ->
                    EditField(
                        def = def,
                        edit = edit,
                        onChange = actions.onEditDraftChange,
                    )
                }
            }
            if (showEditionPanel) {
                if (edit.showTabs) {
                    header()
                    Spacer(Modifier.height(NostosSpacing.medium))
                }
                EDITION_FIELDS.forEach { def ->
                    val isOwnText = def.key == "editionSubtitle" || def.key == "editionDescription"
                    if (isOwnText && !edit.showTabs) return@forEach
                    EditField(
                        def = def,
                        edit = edit,
                        onChange = actions.onEditDraftChange,
                    )
                }
                if (supportsCollectionsWrite) {
                    Spacer(Modifier.height(NostosSpacing.large))
                    CollectionsEditor(
                        edit = edit,
                        collections = collections,
                        actions = actions,
                    )
                }
            }
            ChipsSection(
                edit = edit,
                showBookPanel = showBookPanel,
                showEditionPanel = showEditionPanel,
                onReveal = actions.onRevealEditField,
            )
            if (edit.saveFailed) {
                Spacer(Modifier.height(NostosSpacing.medium))
                HelpNotice(
                    title = stringResource(R.string.error_local_title),
                    body = stringResource(R.string.book_edit_save_failed),
                    danger = true,
                )
            }
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text =
                    stringResource(
                        if (edit.saving) R.string.book_edit_saving else R.string.book_edit_save,
                    ),
                onClick = actions.onSaveEdit,
                enabled = edit.draft.titleValid && !edit.saving,
                modifier = Modifier.testTag("book-edit-save"),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = actions.onRequestCloseEdit,
                enabled = !edit.saving,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
    if (edit.discardConfirm) {
        NostosDialog(
            title = stringResource(R.string.book_edit_discard_title),
            body = stringResource(R.string.book_edit_discard_body),
            confirmText = stringResource(R.string.book_edit_discard_confirm),
            onConfirm = actions.onConfirmDiscardEdit,
            onDismiss = actions.onCancelDiscardEdit,
            dismissText = stringResource(R.string.book_edit_discard_keep),
            danger = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditCoverHeader(
    book: Book,
    draft: BookEditDraft,
    coverVersion: String?,
    lookupBusy: Boolean,
    onFillIsbn: () -> Unit,
    onChangeCover: () -> Unit,
    onRemoveCover: (() -> Unit)?,
) {
    val colors = NostosTheme.colors
    val format = editionFormatLabel(draft.type, book.format)
    val statement = draft.edition.trim().ifEmpty { draft.publisher.trim() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            bookId = book.id,
            coverVersion = coverVersion,
            title = draft.title.ifBlank { book.title },
            author = draft.author.ifBlank { book.author },
            modifier = Modifier.width(NostosSizes.coverCompactWidth),
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text =
                    if (statement.isNotEmpty()) {
                        stringResource(R.string.book_meta_join, format, statement)
                    } else {
                        format
                    },
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            FlowRow(
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                var coverMenuOpen by rememberSaveable { mutableStateOf(false) }
                Box {
                    NostosCompactButton(
                        text = stringResource(R.string.book_edit_change_cover),
                        onClick = { if (onRemoveCover == null) onChangeCover() else coverMenuOpen = true },
                        style = NostosButtonStyle.Outline,
                    )
                    NostosMenu(expanded = coverMenuOpen, onDismissRequest = { coverMenuOpen = false }) {
                        NostosMenuItem(
                            text = stringResource(R.string.book_cover_choose),
                            onClick = {
                                coverMenuOpen = false
                                onChangeCover()
                            },
                            modifier = Modifier.testTag("book-cover-choose"),
                        )
                        if (onRemoveCover != null) {
                            NostosMenuItem(
                                text = stringResource(R.string.book_cover_remove),
                                onClick = {
                                    coverMenuOpen = false
                                    onRemoveCover()
                                },
                                danger = true,
                                modifier = Modifier.testTag("book-cover-remove"),
                            )
                        }
                    }
                }
                if (draft.type != BookType.Audiobook) {
                    NostosCompactButton(
                        text =
                            stringResource(
                                if (lookupBusy) R.string.capture_lookup_busy else R.string.book_edit_fill_isbn,
                            ),
                        onClick = onFillIsbn,
                        enabled = !lookupBusy,
                        style = NostosButtonStyle.Outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleField(
    edit: BookEditUi,
    onChange: (BookEditDraft) -> Unit,
) {
    val valid = edit.draft.titleValid
    NostosTextField(
        value = edit.draft.title,
        onValueChange = { onChange(edit.draft.copy(title = it)) },
        label = stringResource(R.string.capture_book_title_label),
        placeholder = stringResource(R.string.book_edit_placeholder_title),
        isError = !valid,
        supportingText = if (!valid) stringResource(R.string.capture_book_title_required) else null,
        modifier = Modifier.fillMaxWidth().padding(bottom = NostosSpacing.medium),
    )
}

@Composable
private fun EditField(
    def: EditFieldDef,
    edit: BookEditUi,
    onChange: (BookEditDraft) -> Unit,
) {
    if (!edit.showField(def.key)) return
    val value = fieldValue(edit.draft, def.key)
    val label = stringResource(def.label)
    val update = { next: String -> onChange(withField(edit.draft, def.key, next)) }
    if (def.multiline) {
        NostosMultilineField(
            value = value,
            onValueChange = update,
            label = label,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = NostosSpacing.medium)
                    .testTag("book-edit-${def.key}"),
        )
    } else {
        NostosTextField(
            value = value,
            onValueChange = update,
            label = label,
            placeholder = if (def.placeholder != 0) stringResource(def.placeholder) else null,
            keyboardOptions =
                if (def.numeric) {
                    KeyboardOptions(keyboardType = KeyboardType.Number)
                } else {
                    KeyboardOptions.Default
                },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = NostosSpacing.medium)
                    .testTag("book-edit-${def.key}"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipsSection(
    edit: BookEditUi,
    showBookPanel: Boolean,
    showEditionPanel: Boolean,
    onReveal: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val defs =
        buildList {
            if (showBookPanel) addAll(BOOK_FIELDS)
            if (showEditionPanel) {
                EDITION_FIELDS.forEach { def ->
                    val isOwnText = def.key == "editionSubtitle" || def.key == "editionDescription"
                    if (!isOwnText || edit.showTabs) add(def)
                }
            }
        }
    val chips = defs.filter { edit.allowedByFormat(it.key) && !edit.showField(it.key) }
    if (chips.isEmpty()) return
    Text(
        text = stringResource(R.string.book_edit_add_detail),
        modifier = Modifier.padding(top = NostosSpacing.medium, bottom = NostosSpacing.small),
        style = NostosType.detailMuted,
        color = colors.lightText,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        chips.forEach { def ->
            val label = stringResource(def.label)
            val addLabel = stringResource(R.string.book_edit_add_detail_label, label)
            NostosChip(
                label = label,
                selected = false,
                onClick = { onReveal(def.key) },
                painter = painterResource(R.drawable.ic_plus),
                modifier = Modifier.semantics { contentDescription = addLabel },
            )
        }
    }
}

@Composable
private fun CollectionsEditor(
    edit: BookEditUi,
    collections: List<Collection>,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    val nodes = flattenCollections(collections)
    Text(
        text = stringResource(R.string.book_collections_heading),
        style = MaterialTheme.typography.titleMedium,
        color = colors.text,
    )
    Spacer(Modifier.height(NostosSpacing.xSmall))
    if (nodes.isEmpty()) {
        Text(
            text = stringResource(R.string.book_edit_collections_empty),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            nodes.forEach { node ->
                val checked = node.id in edit.draft.collectionIds
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = NostosSizes.touchTarget)
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = { actions.onToggleEditCollection(node.id) },
                            ).padding(start = NostosSizes.collectionIndent * node.depth),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosCheckbox(checked = checked)
                    Spacer(Modifier.width(NostosSpacing.small))
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(NostosSpacing.small))
    NostosTextField(
        value = edit.newCollectionName,
        onValueChange = actions.onNewCollectionNameChange,
        label = stringResource(R.string.book_edit_new_collection),
        placeholder = stringResource(R.string.book_edit_placeholder_new_collection),
        isError = edit.newCollectionError,
        supportingText = if (edit.newCollectionError) stringResource(R.string.book_edit_create_collection_failed) else null,
        modifier = Modifier.fillMaxWidth().testTag("book-edit-new-collection"),
    )
    Spacer(Modifier.height(NostosSpacing.xSmall))
    NostosCompactButton(
        text = stringResource(R.string.book_edit_create_collection),
        onClick = actions.onCreateEditCollection,
        enabled = edit.newCollectionName.trim().isNotEmpty(),
        style = NostosButtonStyle.Outline,
    )
}
