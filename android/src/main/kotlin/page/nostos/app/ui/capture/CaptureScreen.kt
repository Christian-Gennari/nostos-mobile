package page.nostos.app.ui.capture

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.R
import page.nostos.app.data.BOOK_FILE_TYPES
import page.nostos.app.data.BookFileMetadata
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.ImageDecode
import page.nostos.app.data.StagedSharedFile
import page.nostos.app.data.displayNameOf
import page.nostos.app.data.stageSharedFile
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import java.io.File
import java.util.Locale

/** What the book picker sheet is choosing a book for. */
private enum class PickerTarget {
    Note,
    Photo,
}

@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onBack: () -> Unit,
    onModeSelect: (CaptureMode) -> Unit,
    onNoteTextChange: (String) -> Unit,
    onNoteBookChange: (String?) -> Unit,
    onNotePageChange: (String) -> Unit,
    onSaveNote: () -> Unit,
    onPhotoBookChange: (String?) -> Unit,
    onPhotoPageChange: (String) -> Unit,
    onPhotoNoteChange: (String) -> Unit,
    onOcrQuoteChange: (String) -> Unit,
    onPhotoBitmap: (Bitmap) -> Unit,
    onPhotoFailed: () -> Unit,
    onClearPhoto: () -> Unit,
    onToggleOcrWord: (Int, Int) -> Unit,
    onToggleOcrLine: (Int) -> Unit,
    onSavePhotoQuote: () -> Unit,
    onBookTitleChange: (String) -> Unit,
    onBookAuthorChange: (String) -> Unit,
    onBookIsbnChange: (String) -> Unit,
    onLookupBook: () -> Unit,
    onOpenScanner: () -> Unit,
    onCloseScanner: () -> Unit,
    onBarcodeScanned: (String) -> Unit,
    onSaveBook: () -> Unit,
    onRetryPending: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSaved: () -> Unit = {},
    onSharedFileStaged: (StagedSharedFile, BookFileMetadata) -> Unit = { _, _ -> },
    onSharedFileFailed: () -> Unit = {},
    pageCaptureActions: PageCaptureActions = PageCaptureActions(),
) {
    val colors = NostosTheme.colors
    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    LaunchedEffect(state.savedNotice) {
        if (state.savedNotice != null) onSaved()
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = onBack)
            ScreenTitle(
                text = stringResource(if (state.forEdition) R.string.book_add_edition else R.string.capture_title),
            )
            if (!state.forEdition) {
                Spacer(Modifier.height(NostosSpacing.medium))
                CaptureModeChips(
                    mode = state.mode,
                    onModeSelect = onModeSelect,
                )
            }
            state.savedNotice?.let { notice ->
                Spacer(Modifier.height(NostosSpacing.medium))
                QuietNotice(
                    text =
                        stringResource(
                            when (notice) {
                                CaptureSavedNotice.Note -> R.string.capture_saved_note
                                CaptureSavedNotice.PhotoQuote -> R.string.capture_saved_quote
                                CaptureSavedNotice.PageQuote -> R.string.page_capture_saved
                                CaptureSavedNotice.PaperBook -> R.string.capture_saved_book
                            },
                            state.pageCapture?.savedQuote.orEmpty(),
                        ),
                )
            }
            when (state.mode) {
                CaptureMode.Note -> {
                    NoteSection(
                        state = state,
                        onTextChange = onNoteTextChange,
                        onPageChange = onNotePageChange,
                        onSave = onSaveNote,
                        onChooseBook = { pickerTarget = PickerTarget.Note },
                    )
                }

                CaptureMode.Photo if state.pageCapture?.shown == true -> {
                    PageCaptureSection(
                        state = state,
                        capture = state.pageCapture,
                        actions = pageCaptureActions,
                        onChooseBook = { pickerTarget = PickerTarget.Photo },
                        onPageChange = onPhotoPageChange,
                        onClearPhoto = onClearPhoto,
                    )
                }

                CaptureMode.Photo -> {
                    PhotoSection(
                        state = state,
                        onChooseBook = { pickerTarget = PickerTarget.Photo },
                        onPageChange = onPhotoPageChange,
                        onNoteChange = onPhotoNoteChange,
                        onOcrQuoteChange = onOcrQuoteChange,
                        onPhotoBitmap = onPhotoBitmap,
                        onPhotoFailed = onPhotoFailed,
                        onClearPhoto = onClearPhoto,
                        onToggleOcrWord = onToggleOcrWord,
                        onToggleOcrLine = onToggleOcrLine,
                        onSave = onSavePhotoQuote,
                    )
                }

                CaptureMode.Book -> {
                    BookSection(
                        state = state,
                        onTitleChange = onBookTitleChange,
                        onAuthorChange = onBookAuthorChange,
                        onIsbnChange = onBookIsbnChange,
                        onLookup = onLookupBook,
                        onOpenScanner = onOpenScanner,
                        onCloseScanner = onCloseScanner,
                        onBarcode = onBarcodeScanned,
                        onSave = onSaveBook,
                        onRetry = onRetryPending,
                        onSharedFileStaged = onSharedFileStaged,
                        onSharedFileFailed = onSharedFileFailed,
                    )
                }
            }
        }
    }
    val target = pickerTarget
    if (target != null) {
        CaptureBookPickerSheet(
            books = state.books,
            selectedBookId = if (target == PickerTarget.Note) state.noteBookId else state.photoBookId,
            onDismiss = { pickerTarget = null },
            onSelect = { bookId ->
                if (target == PickerTarget.Note) onNoteBookChange(bookId) else onPhotoBookChange(bookId)
                pickerTarget = null
            },
        )
    }
}

@Composable
private fun CaptureModeChips(
    mode: CaptureMode,
    onModeSelect: (CaptureMode) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        NostosChip(
            label = stringResource(R.string.capture_mode_note),
            selected = mode == CaptureMode.Note,
            onClick = { onModeSelect(CaptureMode.Note) },
        )
        NostosChip(
            label = stringResource(R.string.capture_mode_photo),
            selected = mode == CaptureMode.Photo,
            onClick = { onModeSelect(CaptureMode.Photo) },
        )
        NostosChip(
            label = stringResource(R.string.capture_mode_book),
            selected = mode == CaptureMode.Book,
            onClick = { onModeSelect(CaptureMode.Book) },
        )
    }
}

/** The book this belongs to; the whole line opens the picker. */
@Composable
internal fun BookSelectionRow(
    label: String,
    selectedTitle: String?,
    onChooseBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NostosListAction(
        text = label,
        value = selectedTitle ?: stringResource(R.string.capture_no_book),
        onClick = onChooseBook,
        trailing = painterResource(R.drawable.ic_caret_right),
        modifier = modifier,
    )
}

@Composable
internal fun selectedBookTitle(
    books: List<BookSummary>,
    bookId: String?,
): String? = books.firstOrNull { it.id == bookId }?.title

@Composable
private fun NoteSection(
    state: CaptureUiState,
    onTextChange: (String) -> Unit,
    onPageChange: (String) -> Unit,
    onSave: () -> Unit,
    onChooseBook: () -> Unit,
) {
    val colors = NostosTheme.colors
    Spacer(Modifier.height(NostosSpacing.large))
    NostosMultilineField(
        value = state.noteText,
        onValueChange = onTextChange,
        label = stringResource(R.string.capture_note_label),
    )
    TopicAutocompleteChips(
        text = state.noteText,
        topics = state.topics,
        onTextChange = onTextChange,
    )
    if (state.noteError) {
        Text(
            text = stringResource(R.string.capture_note_required),
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    if (state.noteSaveError) {
        HelpNotice(
            title = stringResource(R.string.capture_save_failed),
            modifier = Modifier.padding(top = NostosSpacing.small),
            danger = true,
        )
    }
    Spacer(Modifier.height(NostosSpacing.small))
    BookSelectionRow(
        label = stringResource(R.string.capture_book_label),
        selectedTitle = selectedBookTitle(state.books, state.noteBookId),
        onChooseBook = onChooseBook,
    )
    Spacer(Modifier.height(NostosSpacing.small))
    NostosTextField(
        value = state.notePage,
        onValueChange = { value -> onPageChange(value.filter { it.isDigit() }) },
        label = stringResource(R.string.capture_page_label),
        isError = state.notePageError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if (state.notePageError) {
        Text(
            text = stringResource(R.string.capture_page_error),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    Spacer(Modifier.height(NostosSpacing.xLarge))
    NostosButton(
        text = stringResource(R.string.capture_save_note),
        onClick = onSave,
        enabled = !state.noteSaving,
    )
}

@Composable
private fun PhotoSection(
    state: CaptureUiState,
    onChooseBook: () -> Unit,
    onPageChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onOcrQuoteChange: (String) -> Unit,
    onPhotoBitmap: (Bitmap) -> Unit,
    onPhotoFailed: () -> Unit,
    onClearPhoto: () -> Unit,
    onToggleOcrWord: (Int, Int) -> Unit,
    onToggleOcrLine: (Int) -> Unit,
    onSave: () -> Unit,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }

    fun decodeUri(uri: Uri) {
        scope.launch {
            val bitmap =
                withContext(Dispatchers.IO) {
                    runCatching { ImageDecode.decode(context, uri) }.getOrNull()
                }
            if (bitmap != null) onPhotoBitmap(bitmap) else onPhotoFailed()
        }
    }
    val takePicture =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingPhotoUri
            pendingPhotoUri = null
            if (success && uri != null) decodeUri(uri)
        }
    val pickImage =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) decodeUri(uri)
        }
    Spacer(Modifier.height(NostosSpacing.large))
    val density = LocalDensity.current
    val windowWidth =
        with(density) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    val stackedButtons =
        density.fontScale >= NostosSizes.photoButtonStackScale ||
            windowWidth < NostosSizes.photoButtonMinRowWidth
    val buttonPadding =
        PaddingValues(
            horizontal = NostosSizes.photoButtonHorizontalPadding,
            vertical = NostosSpacing.medium,
        )
    val takePhotoButton: @Composable (Modifier) -> Unit = { buttonModifier ->
        NostosButton(
            text = stringResource(R.string.capture_take_photo),
            onClick = {
                runCatching {
                    val uri = newCapturePhotoUri(context)
                    grantCameraUri(context, uri)
                    pendingPhotoUri = uri
                    takePicture.launch(uri)
                }.onFailure { onPhotoFailed() }
            },
            enabled = !state.photoBusy,
            style = NostosButtonStyle.Outline,
            leadingIcon = painterResource(R.drawable.ic_camera),
            contentPadding = buttonPadding,
            leadingIconSpacing = NostosSpacing.xSmall,
            maxLines = 1,
            softWrap = false,
            modifier = buttonModifier.testTag("capture-take-photo"),
        )
    }
    val chooseImageButton: @Composable (Modifier) -> Unit = { buttonModifier ->
        NostosButton(
            text = stringResource(R.string.capture_choose_image),
            onClick = {
                pickImage.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            enabled = !state.photoBusy,
            style = NostosButtonStyle.Outline,
            leadingIcon = painterResource(R.drawable.ic_image),
            contentPadding = buttonPadding,
            leadingIconSpacing = NostosSpacing.xSmall,
            maxLines = 1,
            softWrap = false,
            modifier = buttonModifier.testTag("capture-choose-image"),
        )
    }
    val hasPhoto = (state.photoHasImage || state.ocrLines.isNotEmpty()) && !state.photoError
    if (hasPhoto && !state.photoBusy) {
        // The page is in; its words take over from the buttons.
    } else if (stackedButtons) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            takePhotoButton(Modifier.fillMaxWidth())
            chooseImageButton(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            takePhotoButton(Modifier.weight(1f).fillMaxHeight())
            chooseImageButton(Modifier.weight(1f).fillMaxHeight())
        }
    }
    if (state.photoBusy) {
        Text(
            text = stringResource(R.string.capture_photo_reading),
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
    }
    if (state.photoError) {
        HelpNotice(
            title = stringResource(R.string.capture_photo_error),
            modifier = Modifier.padding(top = NostosSpacing.medium),
            danger = true,
        )
    }
    if (state.ocrLines.isNotEmpty()) {
        Text(
            text = stringResource(R.string.capture_ocr_select),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        OcrSelection(
            lines = state.ocrLines,
            selectedWords = state.ocrSelectedWords,
            onToggleWord = onToggleOcrWord,
            onToggleLine = onToggleOcrLine,
        )
        NostosTextAction(
            text = stringResource(R.string.capture_clear_photo),
            onClick = onClearPhoto,
        )
    } else if (state.photoHasImage && !state.photoBusy) {
        NostosTextAction(
            text = stringResource(R.string.capture_clear_photo),
            onClick = onClearPhoto,
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosMultilineField(
        value = state.ocrQuoteText,
        onValueChange = onOcrQuoteChange,
        label = stringResource(R.string.capture_quote_label),
    )
    TopicAutocompleteChips(
        text = state.ocrQuoteText,
        topics = state.topics,
        onTextChange = onOcrQuoteChange,
    )
    if (state.photoQuoteMissing) {
        Text(
            text = stringResource(R.string.capture_quote_required),
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosMultilineField(
        value = state.photoNote,
        onValueChange = onNoteChange,
        label = stringResource(R.string.capture_note_optional_label),
    )
    TopicAutocompleteChips(
        text = state.photoNote,
        topics = state.topics,
        onTextChange = onNoteChange,
    )
    Spacer(Modifier.height(NostosSpacing.medium))
    BookSelectionRow(
        label = stringResource(R.string.capture_book_label),
        selectedTitle = selectedBookTitle(state.books, state.photoBookId),
        onChooseBook = onChooseBook,
    )
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.photoPage,
        onValueChange = { value -> onPageChange(value.filter { it.isDigit() }) },
        label = stringResource(R.string.capture_page_label),
        isError = state.photoPageError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if (state.photoPageError) {
        Text(
            text = stringResource(R.string.capture_page_error),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    if (state.photoSaveError) {
        HelpNotice(
            title = stringResource(R.string.capture_save_failed),
            modifier = Modifier.padding(top = NostosSpacing.small),
            danger = true,
        )
    }
    Spacer(Modifier.height(NostosSpacing.xLarge))
    NostosButton(
        text = stringResource(R.string.capture_save_quote),
        onClick = onSave,
        enabled = !state.photoSaving,
    )
}

@Composable
private fun OcrSelection(
    lines: List<page.nostos.shared.repository.OcrLine>,
    selectedWords: Set<Int>,
    onToggleWord: (Int, Int) -> Unit,
    onToggleLine: (Int) -> Unit,
) {
    var offset = 0
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        lines.forEachIndexed { lineIndex, line ->
            val lineStart = offset
            offset += line.words.size
            val allSelected =
                line.words.isNotEmpty() &&
                    (0 until line.words.size).all { index -> lineStart + index in selectedWords }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OcrLineWords(
                    lineIndex = lineIndex,
                    words = line.words,
                    lineStart = lineStart,
                    selectedWords = selectedWords,
                    onToggleWord = onToggleWord,
                    modifier = Modifier.weight(1f),
                )
                val lineLabel =
                    stringResource(
                        if (allSelected) R.string.capture_ocr_clear_line else R.string.capture_ocr_select_line,
                    )
                NostosCheckbox(
                    checked = allSelected,
                    onCheckedChange = { onToggleLine(lineIndex) },
                    modifier = Modifier.semantics { contentDescription = lineLabel },
                )
            }
        }
    }
}

/** The recognised line as running text; a tap marks a word the way a pen would. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrLineWords(
    lineIndex: Int,
    words: List<String>,
    lineStart: Int,
    selectedWords: Set<Int>,
    onToggleWord: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    FlowRow(modifier = modifier) {
        words.forEachIndexed { wordIndex, word ->
            val marked = lineStart + wordIndex in selectedWords
            Box(
                modifier =
                    Modifier
                        .heightIn(min = NostosSizes.touchTarget)
                        .toggleable(
                            value = marked,
                            role = Role.Checkbox,
                            onValueChange = { onToggleWord(lineIndex, wordIndex) },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = word,
                    modifier =
                        Modifier
                            .background(if (marked) colors.pens.searchMark else Color.Transparent)
                            .padding(horizontal = NostosSpacing.xSmall),
                    style = NostosType.readingBody,
                    color = if (marked) colors.pens.ink else colors.text,
                )
            }
        }
    }
}

@Composable
private fun BookSection(
    state: CaptureUiState,
    onTitleChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onIsbnChange: (String) -> Unit,
    onLookup: () -> Unit,
    onOpenScanner: () -> Unit,
    onCloseScanner: () -> Unit,
    onBarcode: (String) -> Unit,
    onSave: () -> Unit,
    onRetry: (String) -> Unit,
    onSharedFileStaged: (StagedSharedFile, BookFileMetadata) -> Unit,
    onSharedFileFailed: () -> Unit,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileBusy by remember { mutableStateOf(false) }
    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    fileBusy = true
                    val result =
                        try {
                            withContext(Dispatchers.IO) {
                                val staged =
                                    stageSharedFile(
                                        context = context,
                                        uri = uri,
                                        displayName = displayNameOf(context.contentResolver, uri),
                                    )
                                staged?.let { file ->
                                    file to BookMetadataReader.read(File(file.stagingPath), file.kind)
                                }
                            }
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Throwable) {
                            null
                        }
                    fileBusy = false
                    if (result == null) {
                        onSharedFileFailed()
                    } else {
                        onSharedFileStaged(result.first, result.second)
                    }
                }
            }
        }
    Spacer(Modifier.height(NostosSpacing.medium))
    if (!state.forEdition) {
        NostosListAction(
            text = stringResource(R.string.capture_choose_file),
            onClick = {
                runCatching { pickFile.launch(BOOK_FILE_TYPES) }
                    .onFailure { onSharedFileFailed() }
            },
            painter = painterResource(R.drawable.ic_file_text),
            enabled = !state.bookSaving && !state.bookLookupBusy && !fileBusy,
        )
    }
    if (state.scannerOpen) {
        Text(
            text = stringResource(R.string.capture_scan_help),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        Spacer(Modifier.height(NostosSpacing.medium))
        BarcodeScannerView(
            onBarcode = onBarcode,
            modifier = Modifier.fillMaxWidth().height(NostosSizes.scannerPreviewHeight),
        )
        Spacer(Modifier.height(NostosSpacing.small))
        NostosButton(
            text = stringResource(R.string.capture_scan_close),
            onClick = onCloseScanner,
            style = NostosButtonStyle.Outline,
        )
    } else {
        NostosListAction(
            text = stringResource(R.string.capture_scan_open),
            onClick = onOpenScanner,
            painter = painterResource(R.drawable.ic_barcode),
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.bookIsbn,
        onValueChange = onIsbnChange,
        label = stringResource(R.string.capture_isbn_label),
        placeholder = stringResource(R.string.capture_isbn_placeholder),
        isError = state.bookError == CaptureBookError.InvalidIsbn,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (!state.bookLookupBusy) onLookup() }),
    )
    if (state.bookIsbn.isNotBlank() || state.bookLookupBusy) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.bookLookupBusy) {
                Text(
                    text = stringResource(R.string.capture_lookup_busy),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            NostosTextAction(
                text = stringResource(R.string.capture_lookup_action),
                onClick = onLookup,
                enabled = !state.bookLookupBusy,
            )
        }
    }
    if (state.bookLookupFailed) {
        HelpNotice(
            title = stringResource(R.string.capture_lookup_failed),
            danger = true,
        )
    }
    if (state.bookError == CaptureBookError.InvalidIsbn) {
        Text(
            text = stringResource(R.string.capture_invalid_isbn),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.bookTitle,
        onValueChange = onTitleChange,
        label = stringResource(R.string.capture_book_title_label),
        isError = state.bookError == CaptureBookError.MissingTitle,
    )
    if (state.bookError == CaptureBookError.MissingTitle) {
        Text(
            text = stringResource(R.string.capture_book_title_required),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.bookAuthor,
        onValueChange = onAuthorChange,
        label = stringResource(R.string.capture_book_author_label),
    )
    if (state.bookError == CaptureBookError.SaveFailed) {
        HelpNotice(
            title = stringResource(R.string.capture_save_failed),
            modifier = Modifier.padding(top = NostosSpacing.small),
            danger = true,
        )
    }
    if (state.bookError == CaptureBookError.FileFailed) {
        Text(
            text = stringResource(R.string.capture_file_failed),
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }
    Spacer(Modifier.height(NostosSpacing.xLarge))
    NostosButton(
        text = stringResource(if (state.forEdition) R.string.book_add_edition else R.string.capture_add_book),
        onClick = onSave,
        enabled = !state.bookSaving,
    )
    if (state.pendingBooks.isNotEmpty() && !state.forEdition) {
        PendingBooksSection(
            pendingBooks = state.pendingBooks,
            onRetry = onRetry,
        )
    }
}

@Composable
private fun PendingBooksSection(
    pendingBooks: List<PendingBook>,
    onRetry: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    SectionHeading(text = stringResource(R.string.capture_pending_heading))
    Column(modifier = Modifier.fillMaxWidth()) {
        pendingBooks.forEach { book ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.small)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text =
                        when (book.state) {
                            PendingBookState.BookQueued -> {
                                stringResource(R.string.capture_pending_book_queued)
                            }

                            PendingBookState.UploadQueued -> {
                                stringResource(R.string.capture_pending_upload_queued)
                            }

                            PendingBookState.Uploading -> {
                                uploadingLabel(book)
                            }

                            PendingBookState.Done -> {
                                stringResource(R.string.capture_pending_done)
                            }

                            PendingBookState.Failed -> {
                                stringResource(R.string.capture_pending_failed)
                            }
                        },
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = if (book.state == PendingBookState.Failed) colors.error else colors.muted,
                )
                if (book.state == PendingBookState.Uploading) {
                    Spacer(Modifier.height(NostosSpacing.xSmall))
                    UploadProgress(book)
                }
                if (book.state == PendingBookState.Failed) {
                    NostosTextAction(
                        text = stringResource(R.string.capture_pending_retry),
                        onClick = { onRetry(book.localId) },
                    )
                }
                LineDivider(modifier = Modifier.padding(top = NostosSpacing.small))
            }
        }
    }
}

/** How far an upload is; once every byte is sent the server still has to store the file. */
@Composable
internal fun uploadingLabel(upload: PendingBook): String =
    if (upload.isFinishing) {
        stringResource(R.string.capture_pending_finishing)
    } else {
        stringResource(R.string.capture_pending_uploading, upload.progressPercent)
    }

@Composable
internal fun UploadProgress(upload: PendingBook) {
    if (upload.isFinishing) NostosProgressBar() else NostosProgressBar(progress = upload.progressPercent / 100f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureBookPickerSheet(
    books: List<BookSummary>,
    selectedBookId: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = NostosTheme.colors
    var query by remember { mutableStateOf("") }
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
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
        ) {
            Text(
                text = stringResource(R.string.capture_choose_book_title),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.capture_book_search),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = NostosSizes.sheetListMaxHeight),
            ) {
                if (needle.isEmpty()) {
                    item(key = "capture-no-book") {
                        PickerRow(
                            label = stringResource(R.string.capture_no_book),
                            selected = selectedBookId == null,
                            onClick = { onSelect(null) },
                        )
                    }
                }
                if (matches.isEmpty() && needle.isNotEmpty()) {
                    item(key = "capture-books-empty") {
                        Text(
                            text = stringResource(R.string.capture_books_empty),
                            modifier = Modifier.padding(vertical = NostosSpacing.medium),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                } else {
                    items(items = matches, key = { it.id }) { book ->
                        PickerRow(
                            label = book.title,
                            subtitle = book.author,
                            selected = book.id == selectedBookId,
                            onClick = { onSelect(book.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    label: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        this.selected = selected
                        stateDescription = state
                    }.padding(vertical = NostosSpacing.small),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) colors.accent else colors.text,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
        LineDivider()
    }
}

private fun newCapturePhotoUri(context: Context): Uri {
    val directory = File(context.cacheDir, "capture_photos").apply { mkdirs() }
    val file = File(directory, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun grantCameraUri(
    context: Context,
    uri: Uri,
) {
    val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
    val camera =
        context.packageManager
            .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo
            ?.packageName
            ?: return
    runCatching {
        context.grantUriPermission(
            camera,
            uri,
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}
