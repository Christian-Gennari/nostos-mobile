package page.nostos.app.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.RelatedNote
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicKind
import page.nostos.shared.repository.TopicWritingUsage
import java.util.Locale

/** How the Notes tab groups its entries. */
enum class NotesGrouping {
    ByBook,
    ByTopic,
}

/** Ordering of a note list. */
enum class NotesOrder {
    Newest,
    Oldest,
    ByBook,
}

/** A place inside the Brain. */
enum class BrainPlace {
    All,
    Passages,
    Unsorted,
    Topics,
    Map,
    Kinds,
}

/** How the topic list is sorted. */
enum class NotesTopicSort {
    MostUsed,
    Alphabetical,
}

/** A book that has notes in the current place. */
data class NoteBookFilter(
    val bookId: String,
    val title: String,
    val noteCount: Int,
)

/** A topic with its kind, note count and newest activity. */
data class BrainTopicSummary(
    val topic: Topic,
    val kind: TopicKind?,
    val noteCount: Int,
    val bookCount: Int,
    val updatedAtMillis: Long,
)

/** Another topic that shares notes with the selected topic. */
data class BrainCoTopic(
    val topic: NoteTopic,
    val sharedNotes: Int,
)

/** The topic page inside the Brain. */
data class BrainTopicDetail(
    val topic: Topic,
    val kind: TopicKind?,
    val noteCount: Int,
    val bookCount: Int,
    val notes: List<NoteEntry>,
    val oftenWith: List<BrainCoTopic>,
    val withTopicId: String? = null,
    val withTopicName: String? = null,
    val narrowedCount: Int = notes.size,
    /** Documents that cite a note with the topic or naming it, newest edit first. */
    val usedIn: List<TopicWritingUsage> = emptyList(),
)

/** One unsorted note in the Sort one by one flow. */
data class BrainTriageState(
    val index: Int,
    val total: Int,
    val note: NoteEntry?,
    val selectedTopicIds: List<String>,
    val topics: List<NoteTopic>,
    val failed: Boolean = false,
)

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

/** The deleted note or notes waiting for an undo. */
data class DeletedNote(
    val ids: List<String>,
    val restoreFailed: Boolean = false,
) {
    constructor(id: String, restoreFailed: Boolean = false) : this(listOf(id), restoreFailed)

    val id: String get() = ids.firstOrNull().orEmpty()

    val count: Int get() = ids.size
}

/** One immutable state for the Brain tab. */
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
    val place: BrainPlace = BrainPlace.All,
    val order: NotesOrder = NotesOrder.ByBook,
    val bookFilterId: String? = null,
    val availableBooks: List<NoteBookFilter> = emptyList(),
    val passagesCount: Int = 0,
    val unsortedCount: Int = 0,
    val allTopics: List<BrainTopicSummary> = emptyList(),
    val topicKinds: List<TopicKind> = emptyList(),
    val topicQuery: String = "",
    val topicSort: NotesTopicSort = NotesTopicSort.MostUsed,
    val topicKindFilter: String? = null,
    val topics: List<BrainTopicSummary> = emptyList(),
    val selectedTopicId: String? = null,
    val topicDetail: BrainTopicDetail? = null,
    val triage: BrainTriageState? = null,
    val allEntries: List<NoteEntry> = emptyList(),
    val topicSaveError: Boolean = false,
    val canWriteTopics: Boolean = false,
    val canWriteKinds: Boolean = false,
    val topicFailures: List<LibraryWriteFailure> = emptyList(),
    val selecting: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val relatedNotes: List<RelatedNote> = emptyList(),
    val moreFromBook: List<RelatedNote> = emptyList(),
)

private data class NotesContent(
    val annotations: List<Annotation>,
    val books: List<BookSummary>,
    val topics: List<Topic>,
    val kinds: List<TopicKind>,
)

private data class TriageSession(
    val noteIds: List<String>,
    val index: Int,
    val selectedTopicIds: List<String>,
    val failed: Boolean = false,
) {
    val currentId: String?
        get() = noteIds.getOrNull(index)
}

private data class ContentInput(
    val content: NotesContent?,
    val query: String,
    val grouping: NotesGrouping,
    val order: NotesOrder,
    val place: BrainPlace,
)

private data class TopicInput(
    val bookFilterId: String?,
    val topicQuery: String,
    val topicSort: NotesTopicSort,
    val topicKindFilter: String?,
    val selectedTopicId: String?,
)

private data class DetailInput(
    val focusTopicId: String?,
    val withTopicId: String?,
    val editing: NoteEditState?,
    val undo: DeletedNote?,
    val triage: TriageSession?,
    val usedIn: List<TopicWritingUsage> = emptyList(),
)

private data class SelectionInput(
    val selecting: Boolean,
    val selectedIds: Set<String>,
    val relatedNotes: List<RelatedNote>,
    val moreFromBook: List<RelatedNote>,
)

private data class BrainFlags(
    val hasError: Boolean,
    val showLoading: Boolean,
    val hasTopicError: Boolean,
    val features: Set<String>,
    val failures: List<LibraryWriteFailure>,
)

class NotesViewModel(
    private val observeAnnotations: () -> Flow<List<Annotation>>,
    /** Every edition: a note can belong to an edition the library list hides. */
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
    private val saveTopic: suspend (TopicDraft) -> String = {
        throw IllegalStateException("Saving topics is not available")
    },
    private val deleteNotes: suspend (List<String>) -> Boolean = { ids -> ids.all { deleteNote(it) } },
    private val restoreNotes: suspend (List<String>) -> Boolean = { ids -> ids.all { restoreNote(it) } },
    private val addTopicToNotes: suspend (noteIds: List<String>, topicId: String) -> Int = { _, _ -> 0 },
    private val relatedNotes: suspend (String, Int) -> List<RelatedNote> = { _, _ -> emptyList() },
    private val moreFromBook: suspend (String, Int) -> List<RelatedNote> = { _, _ -> emptyList() },
    private val observeTopicWritings: (String) -> Flow<List<TopicWritingUsage>> = { flowOf(emptyList()) },
    private val observeFeatures: () -> Flow<Set<String>> = { flowOf(emptySet()) },
    private val observeTopicFailures: () -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
    private val writes: BrainWriteActions = BrainWriteActions(),
) : ViewModel() {
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val grouping =
        MutableStateFlow(
            savedState
                .get<String>(KEY_GROUPING)
                ?.let { stored -> NotesGrouping.entries.firstOrNull { it.name == stored } }
                ?: if (initialTopicId != null) NotesGrouping.ByTopic else NotesGrouping.ByBook,
        )
    private val order = MutableStateFlow(savedEnum(KEY_ORDER, NotesOrder.ByBook))
    private val place = MutableStateFlow(savedEnum(KEY_PLACE, BrainPlace.All))
    private val bookFilterId = MutableStateFlow(savedState.get<String>(KEY_BOOK_FILTER))
    private val topicQuery = MutableStateFlow(savedState.get<String>(KEY_TOPIC_QUERY).orEmpty())
    private val topicSort = MutableStateFlow(savedEnum(KEY_TOPIC_SORT, NotesTopicSort.MostUsed))
    private val topicKindFilter = MutableStateFlow(savedState.get<String>(KEY_TOPIC_KIND_FILTER))
    private val selectedTopicId = MutableStateFlow(savedState.get<String>(KEY_SELECTED_TOPIC) ?: initialTopicId)
    private val withTopicId = MutableStateFlow<String?>(null)
    private val triageSession = MutableStateFlow<TriageSession?>(null)
    private val focusTopicId = MutableStateFlow(savedState.get<String>(KEY_FOCUS_TOPIC) ?: initialTopicId)
    private val content = MutableStateFlow<NotesContent?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val topicSaveError = MutableStateFlow(false)
    private val editing = MutableStateFlow(restoreEditing(savedState))
    private val undo = MutableStateFlow<DeletedNote?>(null)
    private val selecting = MutableStateFlow(savedState.get<Boolean>(KEY_SELECTING) ?: false)
    private val selected = MutableStateFlow(readSelection(savedState))
    private val related = MutableStateFlow<List<RelatedNote>>(emptyList())
    private val moreFromBookState = MutableStateFlow<List<RelatedNote>>(emptyList())
    private val detailNoteId = MutableStateFlow<String?>(null)
    private var detailJob: Job? = null
    private var observeJob: Job? = null
    private var undoTimer: Job? = null

    init {
        if (initialTopicId != null) {
            savedState[KEY_FOCUS_TOPIC] = initialTopicId
            savedState[KEY_GROUPING] = NotesGrouping.ByTopic.name
            savedState[KEY_SELECTED_TOPIC] = initialTopicId
        }
        startObserving()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (content.value == null && !error.value) loadingVisible.value = true
        }
    }

    /** Drops ticks from notes that a filter, a search or a sync took out of the list. */
    private fun pruneSelection(snapshot: NotesUiState) {
        if (!snapshot.loaded || selected.value.isEmpty()) return
        val visible = visibleNoteIds(snapshot.groups, snapshot.topicDetail, snapshot.place)
        val pruned = selected.value.filterTo(linkedSetOf()) { it in visible }
        if (pruned.size != selected.value.size) {
            selected.value = pruned
            persistSelection()
        }
    }

    private fun visibleNoteIds(
        currentGroups: List<NoteGroup>,
        currentTopicDetail: BrainTopicDetail?,
        currentPlace: BrainPlace,
    ): Set<String> =
        when {
            currentTopicDetail != null -> {
                currentTopicDetail.notes.mapTo(linkedSetOf()) { it.annotation.id }
            }

            currentPlace == BrainPlace.Topics ||
                currentPlace == BrainPlace.Map ||
                currentPlace == BrainPlace.Kinds -> {
                emptySet()
            }

            else -> {
                currentGroups.flatMapTo(linkedSetOf()) { group -> group.notes.map { it.annotation.id } }
            }
        }

    private fun persistSelection() {
        savedState[KEY_SELECTING] = selecting.value
        val ids = selected.value
        if (ids.isEmpty()) {
            savedState.remove<String>(KEY_SELECTED)
        } else {
            savedState[KEY_SELECTED] = ids.joinToString(",")
        }
    }

    private inline fun <reified T : Enum<T>> savedEnum(
        key: String,
        default: T,
    ): T =
        savedState
            .get<String>(key)
            ?.let { stored -> enumValues<T>().firstOrNull { it.name == stored } }
            ?: default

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
        currentOrder: NotesOrder,
        currentPlace: BrainPlace,
        currentBookFilterId: String?,
        currentTopicQuery: String,
        currentTopicSort: NotesTopicSort,
        currentTopicKindFilter: String?,
        currentSelectedTopicId: String?,
        currentWithTopicId: String?,
        currentTriageSession: TriageSession?,
        hasTopicSaveError: Boolean,
        canWriteTopics: Boolean,
        canWriteKinds: Boolean,
        failures: List<LibraryWriteFailure>,
        currentSelection: SelectionInput,
        currentUsedIn: List<TopicWritingUsage>,
    ): NotesUiState {
        val allEntries = currentContent?.let { entriesFor(it) }.orEmpty()
        val needle = currentQuery.trim().lowercase(Locale.ROOT)
        val topicsById = currentContent?.topics?.associateBy { it.id }.orEmpty()
        val kindsById = currentContent?.kinds?.associateBy { it.id }.orEmpty()
        val kinds = currentContent?.kinds.orEmpty()

        val noteCountByTopic = mutableMapOf<String, Int>()
        val booksByTopic = mutableMapOf<String, MutableSet<String>>()
        val updatedByTopic = mutableMapOf<String, Long>()
        for (entry in allEntries) {
            for (topicId in entry.annotation.topicIds.distinct()) {
                noteCountByTopic[topicId] = (noteCountByTopic[topicId] ?: 0) + 1
                booksByTopic.getOrPut(topicId) { mutableSetOf() }.add(entry.annotation.bookId)
                updatedByTopic[topicId] = maxOf(updatedByTopic[topicId] ?: 0L, entry.annotation.updatedAtMillis)
            }
        }
        val allTopics =
            currentContent
                ?.topics
                .orEmpty()
                .map { topic ->
                    BrainTopicSummary(
                        topic = topic,
                        kind = kindFor(topic, kindsById),
                        noteCount = noteCountByTopic[topic.id] ?: 0,
                        bookCount = booksByTopic[topic.id]?.size ?: 0,
                        updatedAtMillis = updatedByTopic[topic.id] ?: 0L,
                    )
                }
        val allTopicsById = allTopics.associateBy { it.topic.id }
        val passagesCount = allEntries.count { it.annotation.kind == AnnotationKind.Passage }
        val unsortedCount = allEntries.count { it.topics.isEmpty() }
        val placeEntries =
            when (currentPlace) {
                BrainPlace.Passages -> allEntries.filter { it.annotation.kind == AnnotationKind.Passage }
                BrainPlace.Unsorted -> allEntries.filter { it.topics.isEmpty() }
                else -> allEntries
            }
        val availableBooks =
            placeEntries
                .groupBy { it.annotation.bookId }
                .map { (bookId, notes) ->
                    NoteBookFilter(
                        bookId = bookId,
                        title = notes.first().bookTitle.orEmpty(),
                        noteCount = notes.size,
                    )
                }.sortedWith(compareBy<NoteBookFilter> { it.title.lowercase(Locale.ROOT) }.thenBy { it.bookId })
        val bookFiltered =
            if (currentBookFilterId == null) {
                placeEntries
            } else {
                placeEntries.filter { it.annotation.bookId == currentBookFilterId }
            }
        val focused =
            bookFiltered.filter { entry ->
                currentFocusTopicId == null || entry.annotation.topicIds.contains(currentFocusTopicId)
            }
        val searched = focused.filter { entry -> matchesQuery(entry, needle) }
        val groups =
            when {
                currentFocusTopicId != null && currentGrouping == NotesGrouping.ByTopic -> {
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
                }

                currentContent == null -> {
                    emptyList()
                }

                currentGrouping == NotesGrouping.ByTopic -> {
                    groupEntries(searched, NotesGrouping.ByTopic, topicsById, kindsById)
                }

                currentOrder == NotesOrder.ByBook -> {
                    groupEntries(searched, NotesGrouping.ByBook, topicsById, kindsById)
                }

                else -> {
                    if (searched.isEmpty()) {
                        emptyList()
                    } else {
                        val sorted =
                            searched.sortedWith(
                                if (currentOrder == NotesOrder.Oldest) {
                                    compareBy<NoteEntry> { it.annotation.updatedAtMillis }.thenBy { it.annotation.id }
                                } else {
                                    compareByDescending<NoteEntry> { it.annotation.updatedAtMillis }
                                        .thenBy { it.annotation.id }
                                },
                            )
                        listOf(NoteGroup(key = FLAT_GROUP_KEY, title = null, subtitle = null, notes = sorted))
                    }
                }
            }

        val topicNeedle = currentTopicQuery.trim().lowercase(Locale.ROOT)
        val topics =
            allTopics
                .filter { summary ->
                    val kindFilter = currentTopicKindFilter
                    val kindOk =
                        kindFilter == null ||
                            if (kindFilter == NO_KIND_FILTER) {
                                summary.topic.kindId == null
                            } else {
                                summary.topic.kindId == kindFilter
                            }
                    val queryOk =
                        topicNeedle.isEmpty() ||
                            summary.topic.name
                                .lowercase(Locale.ROOT)
                                .contains(topicNeedle) ||
                            summary.topic.description
                                ?.lowercase(Locale.ROOT)
                                ?.contains(topicNeedle) == true
                    kindOk && queryOk
                }.sortedWith(
                    if (currentTopicSort == NotesTopicSort.Alphabetical) {
                        compareBy<BrainTopicSummary> { topicNameKey(it.topic.name) }
                    } else {
                        compareByDescending<BrainTopicSummary> { it.noteCount }
                            .thenBy { topicNameKey(it.topic.name) }
                    },
                )

        val topicDetail =
            currentSelectedTopicId?.let { selectedId ->
                val summary = allTopicsById[selectedId]
                if (summary == null) {
                    null
                } else {
                    val topicEntries = allEntries.filter { entry -> entry.annotation.topicIds.contains(selectedId) }
                    val coCounts = mutableMapOf<String, Int>()
                    for (entry in topicEntries) {
                        for (topicId in entry.annotation.topicIds.distinct()) {
                            if (topicId != selectedId) coCounts[topicId] = (coCounts[topicId] ?: 0) + 1
                        }
                    }
                    val oftenWith =
                        coCounts
                            .mapNotNull { (topicId, shared) ->
                                val other = allTopicsById[topicId] ?: return@mapNotNull null
                                BrainCoTopic(
                                    topic = NoteTopic(other.topic.id, other.topic.name, other.kind),
                                    sharedNotes = shared,
                                )
                            }.sortedWith(
                                compareByDescending<BrainCoTopic> { it.sharedNotes }
                                    .thenBy { topicNameKey(it.topic.name) },
                            ).take(OFTEN_WITH_LIMIT)
                    val narrowed =
                        if (currentWithTopicId == null) {
                            topicEntries
                        } else {
                            topicEntries.filter { it.annotation.topicIds.contains(currentWithTopicId) }
                        }
                    val sortedNotes =
                        narrowed.sortedWith(
                            compareByDescending<NoteEntry> { it.annotation.updatedAtMillis }
                                .thenBy { it.annotation.id },
                        )
                    BrainTopicDetail(
                        topic = summary.topic,
                        kind = summary.kind,
                        noteCount = summary.noteCount,
                        bookCount = summary.bookCount,
                        notes = sortedNotes,
                        oftenWith = oftenWith,
                        withTopicId = currentWithTopicId,
                        withTopicName = currentWithTopicId?.let { allTopicsById[it]?.topic?.name },
                        narrowedCount = sortedNotes.size,
                        usedIn = currentUsedIn,
                    )
                }
            }

        val triage =
            currentTriageSession?.let { session ->
                val entry = allEntries.firstOrNull { it.annotation.id == session.currentId }
                val baseTopics =
                    allTopics
                        .sortedWith(
                            compareByDescending<BrainTopicSummary> { it.noteCount }
                                .thenByDescending { it.updatedAtMillis }
                                .thenBy { topicNameKey(it.topic.name) },
                        ).take(TRIAGE_TOPIC_LIMIT)
                        .map { summary -> NoteTopic(summary.topic.id, summary.topic.name, summary.kind) }
                val baseIds = baseTopics.mapTo(mutableSetOf()) { it.id }
                val extraSelected =
                    session.selectedTopicIds
                        .filter { it !in baseIds }
                        .mapNotNull { id ->
                            allTopicsById[id]?.let { summary ->
                                NoteTopic(summary.topic.id, summary.topic.name, summary.kind)
                            }
                        }
                BrainTriageState(
                    index = session.index,
                    total = session.noteIds.size,
                    note = entry,
                    selectedTopicIds = session.selectedTopicIds,
                    topics = extraSelected + baseTopics,
                    failed = session.failed,
                )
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
            place = currentPlace,
            order = currentOrder,
            bookFilterId = currentBookFilterId,
            availableBooks = availableBooks,
            passagesCount = passagesCount,
            unsortedCount = unsortedCount,
            allTopics = allTopics,
            topicKinds = kinds,
            topicQuery = currentTopicQuery,
            topicSort = currentTopicSort,
            topicKindFilter = currentTopicKindFilter,
            topics = topics,
            selectedTopicId = currentSelectedTopicId,
            topicDetail = topicDetail,
            triage = triage,
            allEntries = allEntries,
            topicSaveError = hasTopicSaveError,
            canWriteTopics = canWriteTopics,
            canWriteKinds = canWriteKinds,
            topicFailures = failures,
            selecting = currentSelection.selecting,
            selectedIds =
                if (currentSelection.selectedIds.isEmpty()) {
                    emptySet()
                } else {
                    currentSelection.selectedIds intersect visibleNoteIds(groups, topicDetail, currentPlace)
                },
            relatedNotes = currentSelection.relatedNotes,
            moreFromBook = currentSelection.moreFromBook,
        )
    }

    private val contentPart: Flow<ContentInput> =
        combine(content, query, grouping, order, place) { currentContent, currentQuery, currentGrouping, currentOrder, currentPlace ->
            ContentInput(currentContent, currentQuery, currentGrouping, currentOrder, currentPlace)
        }

    private val topicPart: Flow<TopicInput> =
        combine(bookFilterId, topicQuery, topicSort, topicKindFilter, selectedTopicId) { filter, tQuery, tSort, tKind, selected ->
            TopicInput(filter, tQuery, tSort, tKind, selected)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val topicWritings: Flow<List<TopicWritingUsage>> =
        selectedTopicId.flatMapLatest { topicId ->
            if (topicId == null) flowOf(emptyList()) else observeTopicWritings(topicId)
        }

    private val detailCore: Flow<DetailInput> =
        combine(focusTopicId, withTopicId, editing, undo, triageSession) { focus, with, edit, deleted, triage ->
            DetailInput(focus, with, edit, deleted, triage)
        }

    private val detailPart: Flow<DetailInput> =
        combine(detailCore, topicWritings) { detail, usedIn ->
            detail.copy(usedIn = usedIn)
        }

    private val selectionPart: Flow<SelectionInput> =
        combine(selecting, selected, related, moreFromBookState) { isSelecting, selectedIds, relatedNotes, bookNotes ->
            SelectionInput(isSelecting, selectedIds, relatedNotes, bookNotes)
        }

    val state: StateFlow<NotesUiState> =
        combine(
            contentPart,
            topicPart,
            detailPart,
            selectionPart,
            combine(
                error,
                loadingVisible,
                topicSaveError,
                observeFeatures(),
                observeTopicFailures(),
            ) { hasError, showLoading, hasTopicError, features, failures ->
                BrainFlags(hasError, showLoading, hasTopicError, features, failures)
            },
        ) { inputs, topicsInput, detailInput, selectionInput, flags ->
            buildState(
                currentContent = inputs.content,
                currentQuery = inputs.query,
                currentGrouping = inputs.grouping,
                currentFocusTopicId = detailInput.focusTopicId,
                currentEditing = detailInput.editing,
                currentUndo = detailInput.undo,
                hasError = flags.hasError,
                showLoading = flags.showLoading,
                currentOrder = inputs.order,
                currentPlace = inputs.place,
                currentBookFilterId = topicsInput.bookFilterId,
                currentTopicQuery = topicsInput.topicQuery,
                currentTopicSort = topicsInput.topicSort,
                currentTopicKindFilter = topicsInput.topicKindFilter,
                currentSelectedTopicId = topicsInput.selectedTopicId,
                currentWithTopicId = detailInput.withTopicId,
                currentTriageSession = detailInput.triage,
                hasTopicSaveError = flags.hasTopicError,
                canWriteTopics = ServerFeatures.TOPICS_WRITE in flags.features,
                canWriteKinds = ServerFeatures.TOPIC_KINDS_WRITE in flags.features,
                failures = flags.failures,
                currentSelection = selectionInput,
                currentUsedIn = detailInput.usedIn,
            )
        }.onEach(::pruneSelection).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                NotesUiState(
                    query = query.value,
                    grouping = grouping.value,
                    focusTopicId = focusTopicId.value,
                    editing = editing.value,
                    place = place.value,
                    order = order.value,
                    bookFilterId = bookFilterId.value,
                    topicQuery = topicQuery.value,
                    topicSort = topicSort.value,
                    topicKindFilter = topicKindFilter.value,
                    selectedTopicId = selectedTopicId.value,
                    selecting = selecting.value,
                    selectedIds = selected.value,
                ),
        )

    fun updateQuery(value: String) {
        query.value = value
        savedState[KEY_QUERY] = value
    }

    fun setGrouping(value: NotesGrouping) {
        grouping.value = value
        if (value == NotesGrouping.ByBook) order.value = NotesOrder.ByBook
        savedState[KEY_GROUPING] = value.name
        savedState[KEY_ORDER] = order.value.name
    }

    fun setOrder(value: NotesOrder) {
        order.value = value
        grouping.value = NotesGrouping.ByBook
        savedState[KEY_ORDER] = value.name
        savedState[KEY_GROUPING] = NotesGrouping.ByBook.name
    }

    fun setPlace(value: BrainPlace) {
        place.value = value
        savedState[KEY_PLACE] = value.name
        selectedTopicId.value = null
        withTopicId.value = null
        focusTopicId.value = null
        savedState.remove<String>(KEY_SELECTED_TOPIC)
        savedState.remove<String>(KEY_FOCUS_TOPIC)
    }

    fun setBookFilter(bookId: String?) {
        bookFilterId.value = bookId
        if (bookId == null) {
            savedState.remove<String>(KEY_BOOK_FILTER)
        } else {
            savedState[KEY_BOOK_FILTER] = bookId
        }
    }

    fun updateTopicQuery(value: String) {
        topicQuery.value = value
        savedState[KEY_TOPIC_QUERY] = value
    }

    fun setTopicSort(value: NotesTopicSort) {
        topicSort.value = value
        savedState[KEY_TOPIC_SORT] = value.name
    }

    fun setTopicKindFilter(value: String?) {
        topicKindFilter.value = value
        if (value == null) {
            savedState.remove<String>(KEY_TOPIC_KIND_FILTER)
        } else {
            savedState[KEY_TOPIC_KIND_FILTER] = value
        }
    }

    /** Shows the notes for one topic, for example from a `[[topic]]` mention. */
    fun openTopic(topicId: String) {
        topicSaveError.value = false
        focusTopicId.value = topicId
        grouping.value = NotesGrouping.ByTopic
        selectedTopicId.value = topicId
        withTopicId.value = null
        savedState[KEY_FOCUS_TOPIC] = topicId
        savedState[KEY_GROUPING] = NotesGrouping.ByTopic.name
        savedState[KEY_SELECTED_TOPIC] = topicId
    }

    fun clearTopicFocus() {
        topicSaveError.value = false
        focusTopicId.value = null
        selectedTopicId.value = null
        withTopicId.value = null
        savedState.remove<String>(KEY_FOCUS_TOPIC)
        savedState.remove<String>(KEY_SELECTED_TOPIC)
    }

    /** Leaves a topic page and returns to the Brain's normal places. */
    fun closeTopicDetail() {
        topicSaveError.value = false
        selectedTopicId.value = null
        withTopicId.value = null
        focusTopicId.value = null
        grouping.value = NotesGrouping.ByBook
        order.value = NotesOrder.ByBook
        savedState.remove<String>(KEY_SELECTED_TOPIC)
        savedState.remove<String>(KEY_FOCUS_TOPIC)
        savedState[KEY_GROUPING] = NotesGrouping.ByBook.name
        savedState[KEY_ORDER] = NotesOrder.ByBook.name
    }

    fun setTopicWith(topicId: String?) {
        withTopicId.value = if (topicId == null || withTopicId.value == topicId) null else topicId
    }

    /** Saves the reader's own words about a topic; empty text clears them. */
    fun saveTopicDescription(
        topicId: String,
        text: String,
    ) {
        val currentContent = content.value ?: return
        val topic = currentContent.topics.firstOrNull { it.id == topicId } ?: return
        val description = text.trim().takeIf { it.isNotEmpty() }
        topicSaveError.value = false
        val writeRoutes = state.value.canWriteTopics
        viewModelScope.launch {
            try {
                if (writeRoutes) {
                    val result = runWrite { writes.setDescription(topicId, description) }
                    topicSaveError.value = result !is LibraryWriteResult.Queued
                } else {
                    saveTopic(
                        TopicDraft(
                            id = topic.id,
                            name = topic.name,
                            description = description,
                            kindId = topic.kindId,
                            kindSource = if (topic.kindId != null) topic.kindSource else null,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                topicSaveError.value = true
            }
        }
    }

    /** Sets or clears a topic's kind as the reader's own choice (`kindSource = reader`). */
    fun setTopicKind(
        topicId: String,
        kindId: String?,
    ) {
        val currentContent = content.value ?: return
        val topic = currentContent.topics.firstOrNull { it.id == topicId } ?: return
        topicSaveError.value = false
        val writeRoutes = state.value.canWriteTopics
        viewModelScope.launch {
            try {
                if (writeRoutes) {
                    val result = runWrite { writes.setKind(listOf(topicId), kindId) }
                    topicSaveError.value = result !is LibraryWriteResult.Queued
                } else {
                    saveTopic(
                        TopicDraft(
                            id = topic.id,
                            name = topic.name,
                            description = topic.description,
                            kindId = kindId,
                            kindSource = if (kindId != null) KIND_SOURCE_READER else null,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                topicSaveError.value = true
            }
        }
    }

    private suspend fun runWrite(block: suspend () -> LibraryWriteResult): LibraryWriteResult =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            LibraryWriteResult.Failed(NostosError.LocalFailure())
        }

    /** Moves an open topic page (and any note filter) to the topic that survived a merge. */
    private fun followSurvivor(
        sourceId: String,
        survivorId: String,
    ) {
        if (sourceId == survivorId || survivorId.isEmpty()) return
        if (selectedTopicId.value == sourceId) {
            selectedTopicId.value = survivorId
            savedState[KEY_SELECTED_TOPIC] = survivorId
        }
        if (focusTopicId.value == sourceId) {
            focusTopicId.value = survivorId
            savedState[KEY_FOCUS_TOPIC] = survivorId
        }
        if (withTopicId.value == sourceId) withTopicId.value = null
    }

    /** Renames a topic; a name another live topic already has merges the two and opens the survivor. */
    fun renameTopic(
        id: String,
        name: String,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runWrite { writes.renameTopic(id, name) }
            if (result is LibraryWriteResult.Queued) followSurvivor(id, result.id)
            onResult(result)
        }
    }

    /** Merges topic [id] into [targetId] and opens the survivor when the source's page is open. */
    fun mergeTopic(
        id: String,
        targetId: String,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runWrite { writes.mergeTopic(id, targetId) }
            if (result is LibraryWriteResult.Queued) followSurvivor(id, result.id)
            onResult(result)
        }
    }

    /** Deletes a topic; a deleted topic's page goes back. */
    fun deleteTopic(
        id: String,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val deleted =
                try {
                    writes.deleteTopic(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (deleted) {
                if (withTopicId.value == id) withTopicId.value = null
                if (selectedTopicId.value == id || focusTopicId.value == id) closeTopicDetail()
            }
            onResult(deleted)
        }
    }

    /** Assigns [kindId] to several topics at once, or clears their kind when null. */
    fun setTopicKinds(
        ids: List<String>,
        kindId: String?,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(runWrite { writes.setKind(ids, kindId) })
        }
    }

    /** Creates a topic kind; the repository picks a client id and queues it. */
    fun createKind(
        name: String,
        colorKey: String,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(runWrite { writes.createKind(name, colorKey) })
        }
    }

    /** Renames or recolours a topic kind, swapping colours when [swapColor] is set. */
    fun updateKind(
        id: String,
        name: String?,
        colorKey: String?,
        swapColor: Boolean,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(runWrite { writes.updateKind(id, name, colorKey, swapColor) })
        }
    }

    /** Saves the kinds' new order from the sorter's drag handle or move actions. */
    fun reorderKinds(
        ids: List<String>,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(runWrite { writes.reorderKinds(ids) })
        }
    }

    /** Deletes a topic kind and clears the topics-list filter when it named that kind. */
    fun deleteKind(
        id: String,
        onResult: (LibraryWriteResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runWrite { writes.deleteKind(id) }
            if (result is LibraryWriteResult.Queued && topicKindFilter.value == id) setTopicKindFilter(null)
            onResult(result)
        }
    }

    /** Dismisses one refused topic or kind write. */
    fun clearTopicFailure(
        kind: LibraryWriteKind,
        entityId: String,
    ) {
        viewModelScope.launch {
            try {
                writes.clearFailure(kind, entityId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The notice stays until the next read if the local clear fails.
            }
        }
    }

    fun startTriage() {
        val currentContent = content.value ?: return
        val entries = entriesFor(currentContent)
        val needle = query.value.trim().lowercase(Locale.ROOT)
        val bookId = bookFilterId.value
        val unsorted =
            entries
                .filter { it.topics.isEmpty() }
                .filter { bookId == null || it.annotation.bookId == bookId }
                .filter { matchesQuery(it, needle) }
        val ordered =
            when (order.value) {
                NotesOrder.Oldest -> {
                    unsorted.sortedWith(compareBy<NoteEntry> { it.annotation.updatedAtMillis }.thenBy { it.annotation.id })
                }

                NotesOrder.ByBook -> {
                    unsorted.sortedWith(
                        compareBy<NoteEntry> { it.bookTitle.orEmpty().lowercase(Locale.ROOT) }
                            .thenByDescending { it.annotation.updatedAtMillis }
                            .thenBy { it.annotation.id },
                    )
                }

                NotesOrder.Newest -> {
                    unsorted
                }
            }
        val ids = ordered.map { it.annotation.id }
        if (ids.isEmpty()) return
        triageSession.value = TriageSession(noteIds = ids, index = 0, selectedTopicIds = emptyList())
    }

    fun triageToggleTopic(topicId: String) {
        val session = triageSession.value ?: return
        val selected =
            if (topicId in session.selectedTopicIds) {
                session.selectedTopicIds - topicId
            } else {
                session.selectedTopicIds + topicId
            }
        triageSession.value = session.copy(selectedTopicIds = selected, failed = false)
    }

    /** Finds or creates a topic by name and selects it for the current unsorted note. */
    fun triageAddTopic(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        if (triageSession.value == null) return
        viewModelScope.launch {
            val id =
                try {
                    saveTopic(TopicDraft(name = trimmed))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            val latest = triageSession.value ?: return@launch
            if (id == null) {
                triageSession.value = latest.copy(failed = true)
                return@launch
            }
            if (id !in latest.selectedTopicIds) {
                triageSession.value = latest.copy(selectedTopicIds = latest.selectedTopicIds + id, failed = false)
            }
        }
    }

    /** Links the selected topics to the current note and moves on. */
    fun triageSaveAndNext() {
        val session = triageSession.value ?: return
        val entry = currentTriageEntry(session)
        if (entry == null) {
            advanceTriage(session)
            return
        }
        val annotation = entry.annotation
        val topicIds = session.selectedTopicIds.distinct()
        viewModelScope.launch {
            val saved =
                try {
                    saveNote(
                        NoteEditDraft(
                            id = annotation.id,
                            content = annotation.content,
                            topicIds = topicIds,
                            highlightColour = annotation.highlightColour,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            val latest = triageSession.value ?: return@launch
            if (latest.index != session.index || latest.currentId != session.currentId) return@launch
            if (saved) {
                advanceTriage(latest)
            } else {
                triageSession.value = latest.copy(failed = true)
            }
        }
    }

    fun triageSkipNext() {
        val session = triageSession.value ?: return
        advanceTriage(session)
    }

    fun triagePrevious() {
        val session = triageSession.value ?: return
        if (session.index <= 0) return
        val previousIndex = session.index - 1
        val previousTopicIds =
            session.noteIds
                .getOrNull(previousIndex)
                ?.let(::triageTopicIdsForNote)
                .orEmpty()
        triageSession.value =
            session.copy(
                index = previousIndex,
                selectedTopicIds = previousTopicIds,
                failed = false,
            )
    }

    fun triageExit() {
        triageSession.value = null
    }

    private fun triageTopicIdsForNote(noteId: String): List<String> =
        content.value
            ?.annotations
            ?.firstOrNull { it.id == noteId }
            ?.topicIds
            .orEmpty()

    private fun currentTriageEntry(session: TriageSession): NoteEntry? {
        val id = session.currentId ?: return null
        val currentContent = content.value ?: return null
        return entriesFor(currentContent).firstOrNull { it.annotation.id == id }
    }

    private fun advanceTriage(session: TriageSession) {
        val next = session.index + 1
        triageSession.value =
            if (next >= session.noteIds.size) {
                null
            } else {
                val nextTopicIds =
                    session.noteIds
                        .getOrNull(next)
                        ?.let(::triageTopicIdsForNote)
                        .orEmpty()
                session.copy(
                    index = next,
                    selectedTopicIds = nextTopicIds,
                    failed = false,
                )
            }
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

    /** Starts or leaves selection mode from the list toolbar. */
    fun toggleSelecting() {
        if (selecting.value) {
            leaveSelection()
        } else {
            selecting.value = true
            selected.value = emptySet()
            persistSelection()
        }
    }

    /** Enters selection mode with one note ticked (long press or row menu). */
    fun startSelecting(noteId: String) {
        selecting.value = true
        selected.value = setOf(noteId)
        persistSelection()
    }

    fun setSelected(
        noteId: String,
        on: Boolean,
    ) {
        val next = selected.value.toMutableSet()
        if (on) next.add(noteId) else next.remove(noteId)
        selected.value = next
        persistSelection()
    }

    /** Ticks every note currently shown in the list. */
    fun selectAll() {
        val current = state.value
        selected.value = visibleNoteIds(current.groups, current.topicDetail, current.place)
        persistSelection()
    }

    fun leaveSelection() {
        if (!selecting.value && selected.value.isEmpty()) return
        selecting.value = false
        selected.value = emptySet()
        persistSelection()
    }

    /** Adds an existing live topic to every selected note that lacks it. */
    fun addTopicToSelection(topicId: String) {
        val ids = state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                addTopicToNotes(ids, topicId)
                topicSaveError.value = false
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                topicSaveError.value = true
            }
        }
    }

    /** Creates a topic by name, then adds it to every selected note that lacks it. */
    fun createTopicForSelection(name: String) {
        val trimmed = name.trim()
        val ids = state.value.selectedIds.toList()
        if (trimmed.isEmpty() || ids.isEmpty()) return
        viewModelScope.launch {
            val topicId =
                try {
                    saveTopic(TopicDraft(name = trimmed))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (topicId == null) {
                topicSaveError.value = true
                return@launch
            }
            try {
                addTopicToNotes(ids, topicId)
                topicSaveError.value = false
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                topicSaveError.value = true
            }
        }
    }

    /** Deletes every selected note in one batch, with one undo for the batch. */
    fun deleteSelected() {
        val ids = state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deleted =
                try {
                    deleteNotes(ids)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (!deleted) return@launch
            if (editing.value?.id in ids) {
                editing.value = null
                clearEditSavedState()
            }
            if (detailNoteId.value in ids) showNoteContext(null)
            selecting.value = false
            selected.value = emptySet()
            persistSelection()
            undo.value = DeletedNote(ids)
            undoTimer?.cancel()
            undoTimer =
                viewModelScope.launch {
                    delay(UNDO_MILLIS)
                    if (undo.value?.ids == ids) undo.value = null
                }
        }
    }

    /** Loads the related notes and same-book peers of the open note. */
    fun showNoteContext(noteId: String?) {
        if (detailNoteId.value == noteId) return
        detailNoteId.value = noteId
        detailJob?.cancel()
        related.value = emptyList()
        moreFromBookState.value = emptyList()
        if (noteId == null) return
        detailJob =
            viewModelScope.launch {
                val relatedList =
                    try {
                        relatedNotes(noteId, AnnotationRepository.RELATED_LIMIT)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        emptyList()
                    }
                val bookList =
                    try {
                        moreFromBook(noteId, AnnotationRepository.RELATED_LIMIT)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        emptyList()
                    }
                if (detailNoteId.value == noteId) {
                    related.value = relatedList
                    moreFromBookState.value = bookList
                }
            }
    }

    /** Creates a topic by name while editing a note and adds it as a chip. */
    fun createEditTopic(name: String) {
        val trimmed = name.trim()
        val current = editing.value ?: return
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id =
                try {
                    saveTopic(TopicDraft(name = trimmed))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (id == null) {
                val latest = editing.value ?: return@launch
                if (latest.id == current.id) editing.value = latest.copy(failed = true)
                return@launch
            }
            val latest = editing.value ?: return@launch
            if (latest.id != current.id) return@launch
            if (latest.topics.any { it.id == id }) return@launch
            val topics = latest.topics + NoteTopic(id = id, name = trimmed)
            saveEditingDraft(
                latest.copy(
                    topics = topics,
                    failed = false,
                    topicSuggestions = suggestionsFor(content.value, latest.text, topics),
                ),
            )
        }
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
            if (detailNoteId.value == id) showNoteContext(null)
            if (id in selected.value) {
                selected.value = selected.value - id
                if (selected.value.isEmpty() && selecting.value) selecting.value = false
                persistSelection()
            }
            undo.value = DeletedNote(id)
            undoTimer?.cancel()
            undoTimer =
                viewModelScope.launch {
                    delay(UNDO_MILLIS)
                    if (undo.value?.ids == listOf(id)) undo.value = null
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
                    if (deleted.ids.size == 1) {
                        restoreNote(deleted.id)
                    } else {
                        restoreNotes(deleted.ids)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (restored) {
                if (undo.value?.ids == deleted.ids) undo.value = null
            } else if (undo.value?.ids == deleted.ids) {
                undo.value = deleted.copy(restoreFailed = true)
                undoTimer =
                    viewModelScope.launch {
                        delay(UNDO_MILLIS)
                        if (undo.value?.ids == deleted.ids && undo.value?.restoreFailed == true) undo.value = null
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
        const val KEY_ORDER = "notes_order"
        const val KEY_PLACE = "brain_place"
        const val KEY_BOOK_FILTER = "brain_book_filter"
        const val KEY_TOPIC_QUERY = "brain_topic_query"
        const val KEY_TOPIC_SORT = "brain_topic_sort"
        const val KEY_TOPIC_KIND_FILTER = "brain_topic_kind_filter"
        const val KEY_SELECTED_TOPIC = "brain_selected_topic"
        const val KEY_SELECTING = "notes_selecting"
        const val KEY_SELECTED = "notes_selected"
        const val NO_KIND_FILTER = "none"
        const val KIND_SOURCE_READER = "reader"
        const val FLAT_GROUP_KEY = "notes:flat"
        const val LOADING_DELAY_MILLIS = 300L
        const val UNDO_MILLIS = 6_000L
        const val UNGROUPED_KEY = "notes:ungrouped"
        const val MAX_SUGGESTIONS = 12
        const val OFTEN_WITH_LIMIT = 8
        const val TRIAGE_TOPIC_LIMIT = 24
        private const val TOPIC_FIELD_SEPARATOR = '\u001F'
        private const val TOPIC_ROW_SEPARATOR = '\n'

        private fun readSelection(savedState: SavedStateHandle): Set<String> =
            savedState
                .get<String>(KEY_SELECTED)
                .orEmpty()
                .split(",")
                .filter { it.isNotEmpty() }
                .toSet()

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
