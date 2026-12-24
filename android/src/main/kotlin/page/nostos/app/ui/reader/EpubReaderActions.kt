package page.nostos.app.ui.reader

import page.nostos.app.ui.reader.epub.EpubTocEntry
import page.nostos.app.ui.reader.epub.ReaderSearchResult
import page.nostos.app.ui.reader.epub.ReaderSheet
import page.nostos.app.ui.reader.epub.TopicSuggestion

/** Callbacks the reader overlay sends to its host Activity and ViewModel. */
class EpubReaderActions(
    val onBack: () -> Unit = {},
    val onOpenSheet: (ReaderSheet) -> Unit = {},
    val onCloseSheet: () -> Unit = {},
    val onTocClick: (EpubTocEntry) -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSearchSubmit: () -> Unit = {},
    val onSearchResultClick: (ReaderSearchResult) -> Unit = {},
    val onRemoteJump: () -> Unit = {},
    val onRemoteDismiss: () -> Unit = {},
    val onPenSelect: (HighlightPen) -> Unit = {},
    val onSaveHighlight: () -> Unit = {},
    val onSavePassage: () -> Unit = {},
    val onAddNote: () -> Unit = {},
    val onAskNostos: () -> Unit = {},
    val onCopySelection: () -> Unit = {},
    val onDismissSelection: () -> Unit = {},
    val onNoteContentChange: (String) -> Unit = {},
    val onNoteTopicSuggestion: (TopicSuggestion) -> Unit = {},
    val onSaveNote: () -> Unit = {},
    val onCancelNote: () -> Unit = {},
    val onAnnotationClick: (String) -> Unit = {},
    val onEditorContentChange: (String) -> Unit = {},
    val onEditorRecolor: (String, HighlightPen) -> Unit = { _, _ -> },
    val onEditorTopicSuggestion: (TopicSuggestion) -> Unit = {},
    val onEditorSave: () -> Unit = {},
    val onEditorDelete: () -> Unit = {},
    val onEditorDismiss: () -> Unit = {},
    val onFootnoteDismiss: () -> Unit = {},
    val onImageDismiss: () -> Unit = {},
    val onThemeSelect: (ReaderTheme) -> Unit = {},
    val onPageModeSelect: (ReaderPageMode) -> Unit = {},
    val onTypefaceSelect: (ReaderTypeface) -> Unit = {},
    val onFontSizeStep: (Int) -> Unit = {},
    val onLineHeightStep: (Int) -> Unit = {},
    val onMarginsStep: (Int) -> Unit = {},
    val onVolumeKeysChange: (Boolean) -> Unit = {},
    val onSwitchToAudio: (String) -> Unit = {},
)
