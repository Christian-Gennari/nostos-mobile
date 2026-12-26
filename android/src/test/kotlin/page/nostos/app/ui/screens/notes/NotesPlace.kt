package page.nostos.app.ui.screens.notes

import androidx.compose.runtime.Composable
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.shared.repository.Annotation

/** The Notes place of the Brain, with only the callbacks a notes test cares about. */
@Composable
fun NotesPlace(
    state: NotesUiState,
    onQueryChange: (String) -> Unit = {},
    onPlaceSelect: (BrainPlace) -> Unit = {},
    onOrderSelect: (NotesOrder) -> Unit = {},
    onGroupingSelect: (NotesGrouping) -> Unit = {},
    onOpenNote: (String, String) -> Unit = { _, _ -> },
    onEditNote: (String) -> Unit = {},
    onDeleteNote: (String) -> Unit = {},
    onUndoDelete: () -> Unit = {},
    onEditTextChange: (String) -> Unit = {},
    onSaveEdit: () -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onClearListFilters: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onRetry: () -> Unit = {},
    onPlayClip: (Annotation) -> Unit = {},
    selection: NoteSelectionActions = NoteSelectionActions(),
) {
    BrainScreen(
        state = state,
        onPlaceSelect = onPlaceSelect,
        onOrderSelect = onOrderSelect,
        onGroupingSelect = onGroupingSelect,
        onBookFilterSelect = {},
        onClearListFilters = onClearListFilters,
        onQueryChange = onQueryChange,
        onOpenNote = onOpenNote,
        onEditNote = onEditNote,
        onDeleteNote = onDeleteNote,
        onUndoDelete = onUndoDelete,
        onEditTextChange = onEditTextChange,
        onUpdateEditColour = {},
        onApplyEditTopicSuggestion = {},
        onAddEditTopic = {},
        onRemoveEditTopic = {},
        onSaveEdit = onSaveEdit,
        onCancelEdit = onCancelEdit,
        onOpenTopic = {},
        onCloseTopic = {},
        onPlayClip = onPlayClip,
        onOpenCapture = {},
        onOpenLibrary = onOpenLibrary,
        onRetry = onRetry,
        onTopicQueryChange = {},
        onTopicSortSelect = {},
        onTopicKindFilterSelect = {},
        onClearTopicFilters = {},
        onSaveTopicDescription = { _, _ -> },
        onSetTopicKind = { _, _ -> },
        onSelectTopicWith = {},
        onStartTriage = {},
        onTriageToggleTopic = {},
        onTriageAddTopic = {},
        onTriageSaveAndNext = {},
        onTriageSkip = {},
        onTriagePrevious = {},
        onTriageExit = {},
        selection = selection,
    )
}
