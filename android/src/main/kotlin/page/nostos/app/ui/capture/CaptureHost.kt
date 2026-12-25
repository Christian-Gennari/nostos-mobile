package page.nostos.app.ui.capture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import page.nostos.app.AppContainer
import page.nostos.app.ui.AppViewModelFactory

/** Wires [CaptureViewModel] and [CaptureScreen] for the app route and share target. */
@Composable
fun CaptureHost(
    container: AppContainer,
    initialText: String? = null,
    initialBookId: String? = null,
    initialPage: String? = null,
    initialMode: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit = {},
) {
    val factory =
        remember(container, initialText, initialBookId, initialPage, initialMode) {
            AppViewModelFactory(
                container,
                captureInitialText = initialText,
                captureInitialBookId = initialBookId,
                captureInitialPage = initialPage,
                captureInitialMode = initialMode,
            )
        }
    val viewModel: CaptureViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    CaptureScreen(
        state = state,
        onBack = onBack,
        onModeSelect = viewModel::setMode,
        onNoteTextChange = viewModel::updateNoteText,
        onNoteBookChange = viewModel::updateNoteBook,
        onNotePageChange = viewModel::updateNotePage,
        onSaveNote = viewModel::saveNote,
        onPhotoBookChange = viewModel::updatePhotoBook,
        onPhotoPageChange = viewModel::updatePhotoPage,
        onPhotoNoteChange = viewModel::updatePhotoNote,
        onOcrQuoteChange = viewModel::updateOcrQuoteText,
        onPhotoBitmap = viewModel::onPhotoBitmap,
        onPhotoFailed = viewModel::onPhotoFailed,
        onClearPhoto = viewModel::clearPhoto,
        onToggleOcrWord = viewModel::toggleOcrWord,
        onToggleOcrLine = viewModel::toggleOcrLine,
        onSavePhotoQuote = viewModel::savePhotoQuote,
        onBookTitleChange = viewModel::updateBookTitle,
        onBookAuthorChange = viewModel::updateBookAuthor,
        onBookIsbnChange = viewModel::updateBookIsbn,
        onLookupBook = viewModel::lookupBookIsbn,
        onOpenScanner = viewModel::openScanner,
        onCloseScanner = viewModel::closeScanner,
        onBarcodeScanned = viewModel::onBarcodeScanned,
        onSaveBook = viewModel::saveBook,
        onRetryPending = viewModel::retryPending,
        onSaved = onSaved,
    )
}
