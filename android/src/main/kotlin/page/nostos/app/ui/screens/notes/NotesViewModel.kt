package page.nostos.app.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind
import java.util.Locale

/** How the Notes tab groups its entries. */
enum class NotesGrouping {
    ByBook,
    ByTopic,
}

/** A topic chip on a note, with its web kind and colour key when known. */
data class NoteTopic(
    val id: String,
    val name: String,
    val kind: TopicKind? = null,
)

/** One note or highlight with the book and topic names it needs. */
data class NoteEntry(
    val annotation: Annotation,
    val bookTitle: String?,
    val author: String?,
    val topics: List<NoteTopic>,
    val bookDownloaded: Boolean = false,
    val bookFormat: String? = null,
)

/** A group of notes in newest-first order. A null title falls back to a UI label. */
data class NoteGroup(
    val key: String,
    val title: String?,
    val subtitle: String?,
    val notes: List<NoteEntry>,
    val kind: TopicKind? = null,
)

/** The note text editor sheet state. */
data class NoteEditState(
    val id: String,
    val quote: String?,
    val text: String,
    val bookTitle: String?,
    val highlightColour: String? = null,
    val failed: Boolean = false,
    val topics: List<NoteTopic> = emptyList(),
    val topicSuggestions: List<NoteTopic> = emptyList(),
)

/** What the Notes editor saves in one transaction. */
data class NoteEditDraft(
    val id: String,
    val content: String,
    val topicIds: List<String> = emptyList(),
    val highlightColour: String? = null,
)

/** The deleted note waiting for an undo. */
data class DeletedNote(
    val id: String,
    val restoreFailed: Boolean = false,
)

/** One immutable state for the Notes tab. */
data class NotesUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val query: String = "",
    val grouping: NotesGrouping = NotesGrouping.ByBook,
    val groups: List<NoteGroup> = emptyList(),
    val totalNotes: Int = 0,
    val topicIdsByName: Map<String, String> = emptyMap(),
    val focusTopicId: String? = null,
    val focusTopicName: String? = null,
    val editing: NoteEditState? = null,
    val undo: DeletedNote? = null,
)

private data class NotesContent(
    val annotations: List<Annotation>,
    val books: List<BookSummary>,
    val topics: List<Topic>,
    val kinds: List<TopicKind>,
)

class NotesViewModel(
    private val observeAnnotations: () -> Flow<List<Annotation>>,
    private val observeBooks: () -> Flow<List<BookSummary>>,
    private val observeTopics: () -> Flow<List<Topic>>,
    private val saveNoteText: suspend (id: String, content: String) -> Boolean,
    private val deleteNote: suspend (id: String) -> Boolean,
    private val restoreNote: suspend (id: String) -> Boolean,
    private val savedState: SavedStateHandle,
    initialTopicId: String? = null,
    private val observeTopicKinds: () -> Flow<List<TopicKind>> = { flowOf(emptyList()) },
    private val saveNote: suspend (NoteEditDraft) -> Boolean = { draft ->
        saveNoteText(draft.id, draft.content)
    },
) : ViewModel() {
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val grouping =
        MutableStateFlow(
            savedState
                .get<String>(KEY_GROUPING)
                ?.let { stored -> NotesGrouping.entries.firstOrNull { it.name == stored } }
                ?: if (initialTopicId != null) NotesGrouping.ByTopic else NotesGrouping.ByBook,
        )
    private val focusTopicId = MutableStateFlow(savedState.get<String>(KEY_FOCUS_TOPIC) ?: initialTopicId)
    private val content = MutableStateFlow<NotesContent?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val editing = MutableStateFlow(restoreEditing(savedState))
    private val undo = MutableStateFlow<DeletedNote?>(null)
    private var observeJob: Job? = null
    private var undoTimer: Job? = null

    init {
        if (initialTopicId != null) {
            savedState[KEY_FOCUS_TOPIC] = initialTopicId
            savedState[KEY_GROUPING] = NotesGrouping.ByTopic.name
        }
        startObserving()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (content.value == null && !error.value) loadingVisible.value = true
        }
    }

    private fun restoreEditing(state: SavedStateHandle): NoteEditState? {
        val id = state.get<String>(KEY_EDIT_ID) ?: return null
        val text = state.get<String>(KEY_EDIT_TEXT).orEmpty()
        val quote = state.get<String>(KEY_EDIT_QUOTE)
        val bookTitle = state.get<String>(KEY_EDIT_BOOK)
        val colour = state.get<String>(KEY_EDIT_COLOUR)
        val topics = decodeEditTopics(state.get<String>(KEY_EDIT_TOPICS))
        return NoteEditState(
            id = id,
            quote = quote,
            text = text,
            bookTitle = bookTitle,
            highlightColour = colour,
            topics = topics,
        )
    }

    private fun startObserving() {
        observeJob?.cancel()
        error.value = false
        observeJob =
            viewModelScope.launch {
                try {
                    combine(
                        observeAnnotations(),
                        observeBooks(),
                        observeTopics(),
                        observeTopicKinds(),
                    ) { annotations, books, topics, kinds -> NotesContent(annotations, books, topics, kinds) }
                        .collect { newContent ->
                            content.value = newContent
                            error.value = false
                        }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    error.value = true
                }
            }
    }

    private fun kindFor(
        topic: Topic,
        kindsById: Map<String, TopicKind>,
    ): TopicKind? = topic.kindId?.let(kindsById::get)

    private fun noteTopic(
        topic: Topic,
        kindsById: Map<String, TopicKind>,
    ): NoteTopic = NoteTopic(id = topic.id, name = topic.name, kind = kindFor(topic, kindsById))

    private fun entriesFor(currentContent: NotesContent): List<NoteEntry> {
        val books = currentContent.books.associateBy { it.id }
        val topics = currentContent.topics.associateBy { it.id }
        val kindsById = currentContent.kinds.associateBy { it.id }
        return currentContent.annotations
            .sortedWith(compareByDescending<Annotation> { it.updatedAtMillis }.thenBy { it.id })
            .map { annotation ->
                val book = books[annotation.bookId]
                NoteEntry(
                    annotation = annotation,
                    bookTitle = book?.title,
                    author = book?.author,
                    topics =
                        annotation.topicIds.mapNotNull { topicId ->
                            topics[topicId]?.let { noteTopic(it, kindsById) }
                        },
                    bookDownloaded = book?.downloaded == true,
                    bookFormat = book?.format,
                )
            }
    }

    private fun matchesQuery(
        entry: NoteEntry,
        needle: String,
    ): Boolean {
        if (needle.isEmpty()) return true
        val annotation = entry.annotation
        val haystacks =
            listOfNotNull(
                annotation.selectedText,
                annotation.content,
                annotation.passageTitle,
                entry.bookTitle,
                entry.author,
            ) + entry.topics.map { it.name }
        return haystacks.any { it.lowercase(Locale.ROOT).contains(needle) }
    }

    private fun groupEntries(
        entries: List<NoteEntry>,
        groupingMode: NotesGrouping,
        topicsById: Map<String, Topic>,
        kindsById: Map<String, TopicKind>,
    ): List<NoteGroup> {
        if (entries.isEmpty()) return emptyList()
        return when (groupingMode) {
            NotesGrouping.ByBook -> {
                entries
                    .groupBy { it.annotation.bookId }
                    .map { (bookId, notes) ->
                        val first = notes.first()
                        NoteGroup(
                            key = bookId,
                            title = first.bookTitle,
                            subtitle = first.author,
                            notes = notes,
                        )
                    }.sortedWith(compareByDescending<NoteGroup> { group -> group.notes.maxOf { it.annotation.updatedAtMillis } })
            }

            NotesGrouping.ByTopic -> {
                val groups = mutableMapOf<String, MutableList<NoteEntry>>()
                val titles = mutableMapOf<String, String?>()
                val kinds = mutableMapOf<String, TopicKind?>()
                for (entry in entries) {
                    if (entry.topics.isEmpty()) {
                        groups.getOrPut(UNGROUPED_KEY) { mutableListOf() }.add(entry)
                        titles[UNGROUPED_KEY] = null
                        kinds[UNGROUPED_KEY] = null
                    } else {
                        for (topic in entry.topics) {
                            val key = "topic:${topic.id}"
                            groups.getOrPut(key) { mutableListOf() }.add(entry)
                            titles[key] = topic.name
                            kinds[key] =
                                topic.kind ?: topicsById[topic.id]?.let { kindFor(it, kindsById) }
                        }
                    }
                }
                groups
                    .map { (key, notes) ->
                        NoteGroup(
                            key = key,
                            title = titles[key],
                            subtitle = null,
                            notes =
                                notes.sortedWith(
                                    compareByDescending<NoteEntry> { it.annotation.updatedAtMillis }
                                        .thenBy { it.annotation.id },
                                ),
                            kind = kinds[key],
                        )
                    }.sortedWith(compareByDescending<NoteGroup> { group -> group.notes.maxOf { it.annotation.updatedAtMillis } })
            }
        }
    }

    private fun buildState(
        currentContent: NotesContent?,
        currentQuery: String,
        currentGrouping: NotesGrouping,
        currentFocusTopicId: String?,
        currentEditing: NoteEditState?,
        currentUndo: DeletedNote?,
        hasError: Boolean,
        showLoading: Boolean,
    ): NotesUiState {
        val allEntries = currentContent?.let { entriesFor(it) }.orEmpty()
        val needle = currentQuery.trim().lowercase(Locale.ROOT)
        val topicsById = currentContent?.topics?.associateBy { it.id }.orEmpty()
        val kindsById = currentContent?.kinds?.associateBy { it.id }.orEmpty()
        val focused =
            allEntries.filter { entry ->
                currentFocusTopicId == null || entry.annotation.topicIds.contains(currentFocusTopicId)
            }
        val searched = focused.filter { entry -> matchesQuery(entry, needle) }
        val groups =
            if (currentFocusTopicId != null && currentGrouping == NotesGrouping.ByTopic) {
                if (searched.isEmpty()) {
                    emptyList()
                } else {
                    val topic = topicsById[currentFocusTopicId]
                    listOf(
                        NoteGroup(
                            key = "topic:$currentFocusTopicId",
                            title = currentFocusTopicId.let { topicsById[it]?.name },
                            subtitle = null,
                            notes =
                                searched.sortedWith(
                                    compareByDescending<NoteEntry> { it.annotation.updatedAtMillis }
                                        .thenBy { it.annotation.id },
                                ),
                            kind = topic?.let { kindFor(it, kindsById) },
                        ),
                    )
                }
            } else if (currentContent == null) {
                emptyList()
            } else {
                groupEntries(searched, currentGrouping, topicsById, kindsById)
            }
        return NotesUiState(
            loaded = currentContent != null,
            loading = showLoading && currentContent == null && !hasError,
            error = hasError && currentContent == null,
            query = currentQuery,
            grouping = currentGrouping,
            groups = groups,
            totalNotes = allEntries.size,
            topicIdsByName = topicIdsByName(currentContent?.topics.orEmpty()),
            focusTopicId = currentFocusTopicId,
            focusTopicName = currentFocusTopicId?.let { topicsById[it]?.name },
            editing = currentEditing,
            undo = currentUndo,
        )
    }

    val state: StateFlow<NotesUiState> =
        combine(
            content,
            query,
            grouping,
        ) { currentContent, currentQuery, currentGrouping -> Triple(currentContent, currentQuery, currentGrouping) }
            .combine(
                combine(focusTopicId, editing, undo) { focus, edit, deleted -> Triple(focus, edit, deleted) },
            ) { (currentContent, currentQuery, currentGrouping), (focus, edit, deleted) ->
                Triple(currentContent, currentQuery, currentGrouping) to Triple(focus, edit, deleted)
            }.combine(
                combine(error, loadingVisible) { hasError, showLoading -> hasError to showLoading },
            ) { (contentPart, other), (hasError, showLoading) ->
                val (currentContent, currentQuery, currentGrouping) = contentPart
                val (focus, edit, deleted) = other
                buildState(
                    currentContent = currentContent,
                    currentQuery = currentQuery,
                    currentGrouping = currentGrouping,
                    currentFocusTopicId = focus,
                    currentEditing = edit,
                    currentUndo = deleted,
                    hasError = hasError,
                    showLoading = showLoading,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue =
                    NotesUiState(
                        query = query.value,
                        grouping = grouping.value,
                        focusTopicId = focusTopicId.value,
                        editing = editing.value,
                    ),
            )

    fun updateQuery(value: String) {
        query.value = value
        savedState[KEY_QUERY] = value
    }

    fun setGrouping(value: NotesGrouping) {
        grouping.value = value
        savedState[KEY_GROUPING] = value.name
    }

    /** Shows the notes for one topic, for example from a `[[topic]]` mention. */
    fun openTopic(topicId: String) {
        focusTopicId.value = topicId
        grouping.value = NotesGrouping.ByTopic
        savedState[KEY_FOCUS_TOPIC] = topicId
        savedState[KEY_GROUPING] = NotesGrouping.ByTopic.name
    }

    fun clearTopicFocus() {
        focusTopicId.value = null
        savedState.remove<String>(KEY_FOCUS_TOPIC)
    }

    private fun topicOptions(currentContent: NotesContent): List<NoteTopic> {
        val kindsById = currentContent.kinds.associateBy { it.id }
        return currentContent.topics.map { noteTopic(it, kindsById) }
    }

    private fun suggestionsFor(
        currentContent: NotesContent?,
        text: String,
        selected: List<NoteTopic>,
    ): List<NoteTopic> {
        if (currentContent == null) return emptyList()
        val selectedIds = selected.map { it.id }.toSet()
        val available = topicOptions(currentContent).filterNot { it.id in selectedIds }
        val mentionQuery = activeTopicMentionQuery(text)
        if (mentionQuery == null) return available.take(MAX_SUGGESTIONS)
        val needle = topicNameKey(mentionQuery)
        if (needle.isEmpty()) return available.take(MAX_SUGGESTIONS)
        return available.filter { topicNameKey(it.name).contains(needle) }.take(MAX_SUGGESTIONS)
    }

    private fun activeTopicMentionQuery(text: String): String? {
        val open = text.lastIndexOf("[[")
        if (open < 0) return null
        val close = text.lastIndexOf("]]")
        if (close > open) return null
        return text.substring(open + 2).trim()
    }

    private fun replaceActiveMention(
        text: String,
        topicName: String,
    ): String {
        val open = text.lastIndexOf("[[")
        if (open < 0) return "$text[[$topicName]] ".trimStart()
        val close = text.lastIndexOf("]]")
        if (close > open) return "$text [[$topicName]] "
        return text.substring(0, open) + "[[$topicName]] "
    }

    private fun removeTopicMentions(
        text: String,
        topicName: String,
    ): String {
        val target = topicNameKey(topicName)
        val regex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\]|\\r|\\n|\\|)[^\\r\\n|])*)\\]\\]")
        return regex.replace(text) { match ->
            val name = match.groupValues[1].trim()
            if (name.isNotEmpty() && topicNameKey(name) == target) "" else match.value
        }
    }

    private fun saveEditingDraft(edit: NoteEditState) {
        editing.value = edit
        savedState[KEY_EDIT_ID] = edit.id
        savedState[KEY_EDIT_TEXT] = edit.text
        edit.quote?.let { savedState[KEY_EDIT_QUOTE] = it } ?: savedState.remove<String>(KEY_EDIT_QUOTE)
        edit.bookTitle?.let { savedState[KEY_EDIT_BOOK] = it } ?: savedState.remove<String>(KEY_EDIT_BOOK)
        edit.highlightColour?.let { savedState[KEY_EDIT_COLOUR] = it } ?: savedState.remove<String>(KEY_EDIT_COLOUR)
        if (edit.topics.isEmpty()) {
            savedState.remove<String>(KEY_EDIT_TOPICS)
        } else {
            savedState[KEY_EDIT_TOPICS] = encodeEditTopics(edit.topics)
        }
    }

    fun beginEdit(id: String) {
        val currentContent = content.value
        val entry = findEntry(id) ?: return
        val annotation = entry.annotation
        val edit =
            NoteEditState(
                id = annotation.id,
                quote = annotation.selectedText?.takeIf { it.isNotBlank() },
                text = annotation.content,
                bookTitle = entry.bookTitle,
                highlightColour = annotation.highlightColour,
                topics = entry.topics,
                topicSuggestions = suggestionsFor(currentContent, annotation.content, entry.topics),
            )
        saveEditingDraft(edit)
    }

    fun updateEditText(value: String) {
        val current = editing.value ?: return
        val updated =
            current.copy(
                text = value,
                failed = false,
                topicSuggestions = suggestionsFor(content.value, value, current.topics),
            )
        saveEditingDraft(updated)
    }

    /** Changes the highlight pen of the note being edited (amber, sage, sky, rose). */
    fun updateEditColour(value: String) {
        val current = editing.value ?: return
        val canonical =
            when (value.trim().lowercase(Locale.ROOT)) {
                "amber", "yellow" -> "amber"
                "sage", "green" -> "sage"
                "sky", "blue" -> "sky"
                "rose", "pink", "red" -> "rose"
                else -> return
            }
        saveEditingDraft(current.copy(highlightColour = canonical, failed = false))
    }

    /** Adds an explicit topic chip to the note being edited. */
    fun addEditTopic(topicId: String) {
        val current = editing.value ?: return
        if (current.topics.any { it.id == topicId }) return
        val currentContent = content.value ?: return
        val topic = topicOptions(currentContent).firstOrNull { it.id == topicId } ?: return
        val topics = current.topics + topic
        saveEditingDraft(
            current.copy(
                topics = topics,
                failed = false,
                topicSuggestions = suggestionsFor(currentContent, current.text, topics),
            ),
        )
    }

    /** Removes an explicit topic chip and its `[[Topic]]` mentions from the draft. */
    fun removeEditTopic(topicId: String) {
        val current = editing.value ?: return
        val topic = current.topics.firstOrNull { it.id == topicId } ?: return
        val topics = current.topics.filterNot { it.id == topicId }
        val text = removeTopicMentions(current.text, topic.name)
        saveEditingDraft(
            current.copy(
                text = text,
                topics = topics,
                failed = false,
                topicSuggestions = suggestionsFor(content.value, text, topics),
            ),
        )
    }

    /**
     * Applies a topic suggestion: completes an active `[[...` mention in the
     * text when one is open, otherwise adds an explicit topic chip.
     */
    fun applyEditTopicSuggestion(topicId: String) {
        val current = editing.value ?: return
        val currentContent = content.value ?: return
        val topic = topicOptions(currentContent).firstOrNull { it.id == topicId } ?: return
        val open = activeTopicMentionQuery(current.text)
        val topics = if (current.topics.any { it.id == topicId }) current.topics else current.topics + topic
        if (open != null) {
            val text = replaceActiveMention(current.text, topic.name)
            saveEditingDraft(
                current.copy(
                    text = text,
                    topics = topics,
                    failed = false,
                    topicSuggestions = suggestionsFor(currentContent, text, topics),
                ),
            )
        } else if (current.topics.none { it.id == topicId }) {
            saveEditingDraft(
                current.copy(
                    topics = topics,
                    failed = false,
                    topicSuggestions = suggestionsFor(currentContent, current.text, topics),
                ),
            )
        }
    }

    fun cancelEdit() {
        editing.value = null
        clearEditSavedState()
    }

    fun saveEdit() {
        val current = editing.value ?: return
        if (current.failed) editing.value = current.copy(failed = false)
        viewModelScope.launch {
            val saved =
                try {
                    saveNote(
                        NoteEditDraft(
                            id = current.id,
                            content = current.text,
                            topicIds = current.topics.map { it.id },
                            highlightColour = current.highlightColour,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            val latest = editing.value ?: return@launch
            if (latest.id != current.id) return@launch
            if (saved) {
                editing.value = null
                clearEditSavedState()
            } else {
                editing.value = latest.copy(failed = true)
            }
        }
    }

    private fun clearEditSavedState() {
        savedState.remove<String>(KEY_EDIT_ID)
        savedState.remove<String>(KEY_EDIT_TEXT)
        savedState.remove<String>(KEY_EDIT_QUOTE)
        savedState.remove<String>(KEY_EDIT_BOOK)
        savedState.remove<String>(KEY_EDIT_COLOUR)
        savedState.remove<String>(KEY_EDIT_TOPICS)
    }

    private fun findEntry(id: String): NoteEntry? {
        val currentContent = content.value ?: return null
        return entriesFor(currentContent).firstOrNull { it.annotation.id == id }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val deleted =
                try {
                    deleteNote(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (!deleted) return@launch
            if (editing.value?.id == id) {
                editing.value = null
                clearEditSavedState()
            }
            undo.value = DeletedNote(id)
            undoTimer?.cancel()
            undoTimer =
                viewModelScope.launch {
                    delay(UNDO_MILLIS)
                    if (undo.value?.id == id) undo.value = null
                }
        }
    }

    fun undoDelete() {
        val deleted = undo.value ?: return
        if (deleted.restoreFailed) return
        undoTimer?.cancel()
        viewModelScope.launch {
            val restored =
                try {
                    restoreNote(deleted.id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (restored) {
                if (undo.value?.id == deleted.id) undo.value = null
            } else if (undo.value?.id == deleted.id) {
                undo.value = DeletedNote(id = deleted.id, restoreFailed = true)
                undoTimer =
                    viewModelScope.launch {
                        delay(UNDO_MILLIS)
                        if (undo.value?.id == deleted.id && undo.value?.restoreFailed == true) undo.value = null
                    }
            }
        }
    }

    fun dismissUndo() {
        undoTimer?.cancel()
        undo.value = null
    }

    fun retry() {
        startObserving()
    }

    companion object {
        const val KEY_QUERY = "notes_query"
        const val KEY_GROUPING = "notes_grouping"
        const val KEY_FOCUS_TOPIC = "notes_focus_topic"
        const val KEY_EDIT_ID = "notes_edit_id"
        const val KEY_EDIT_TEXT = "notes_edit_text"
        const val KEY_EDIT_QUOTE = "notes_edit_quote"
        const val KEY_EDIT_BOOK = "notes_edit_book"
        const val KEY_EDIT_COLOUR = "notes_edit_colour"
        const val KEY_EDIT_TOPICS = "notes_edit_topics"
        const val LOADING_DELAY_MILLIS = 300L
        const val UNDO_MILLIS = 6_000L
        const val UNGROUPED_KEY = "notes:ungrouped"
        const val MAX_SUGGESTIONS = 12
        private const val TOPIC_FIELD_SEPARATOR = '\u001F'
        private const val TOPIC_ROW_SEPARATOR = '\n'

        private fun encodeEditTopics(topics: List<NoteTopic>): String =
            topics.joinToString(TOPIC_ROW_SEPARATOR.toString()) { topic ->
                listOf(
                    topic.id,
                    topic.name,
                    topic.kind?.id.orEmpty(),
                    topic.kind?.name.orEmpty(),
                    topic.kind?.colorKey.orEmpty(),
                    topic.kind
                        ?.sortOrder
                        ?.toString()
                        .orEmpty(),
                ).joinToString(TOPIC_FIELD_SEPARATOR.toString())
            }

        private fun decodeEditTopics(encoded: String?): List<NoteTopic> {
            if (encoded.isNullOrEmpty()) return emptyList()
            return encoded.split(TOPIC_ROW_SEPARATOR).mapNotNull { row ->
                if (row.isEmpty()) return@mapNotNull null
                val fields = row.split(TOPIC_FIELD_SEPARATOR)
                val id = fields.getOrNull(0).orEmpty()
                val name = fields.getOrNull(1).orEmpty()
                if (id.isEmpty()) return@mapNotNull null
                val kindId = fields.getOrNull(2).orEmpty()
                val kind =
                    if (kindId.isEmpty()) {
                        null
                    } else {
                        TopicKind(
                            id = kindId,
                            name = fields.getOrNull(3).orEmpty(),
                            normalizedName = fields.getOrNull(3).orEmpty().uppercase(Locale.ROOT),
                            colorKey = fields.getOrNull(4).orEmpty(),
                            sortOrder = fields.getOrNull(5)?.toIntOrNull() ?: 0,
                        )
                    }
                NoteTopic(id = id, name = name, kind = kind)
            }
        }
    }
}
