package page.nostos.app.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.ui.util.parseTopicMentions
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds

/** The operations the player screen's ViewModel needs from the process-wide player. */
interface AudioPlayer {
    val state: StateFlow<PlayerUiState>

    fun playBook(
        bookId: String,
        startSeconds: Double? = null,
    )

    fun openBook(
        bookId: String,
        startSeconds: Double? = null,
        lookupIntent: LookupIntent = LookupIntent.Continue,
    ) = playBook(bookId, startSeconds)

    fun refreshLookup() = Unit

    fun lookupGoBack() = Unit

    fun lookupReadFromHere() = Unit

    fun lookupUndo() = Unit

    fun lookupDismissUndo() = Unit

    fun lookupRequestReadAgain() = Unit

    fun lookupCancelReadAgain() = Unit

    fun lookupConfirmReadAgain() = Unit

    fun lookupContinueResumeOffer() = Unit

    fun lookupDismissResumeOffer() = Unit

    fun togglePlayPause()

    fun seekTo(seconds: Double)

    fun skipBackward()

    fun skipForward()

    fun previousChapter()

    fun nextChapter()

    fun skipToChapter(index: Int)

    fun setSpeed(speed: Float)

    fun setSkipBackwardSeconds(seconds: Int)

    fun setSkipForwardSeconds(seconds: Int)

    fun setSleepTimerMinutes(minutes: Int?)

    fun setSleepAtChapterEnd()

    fun cancelSleepTimer()
}

/** A plain note being written at one playback moment. */
data class AudioNoteDraft(
    val timeSeconds: Double,
    val content: String = "",
    val selectedTopicIds: Set<String> = emptySet(),
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** The editable clock under the player scrubber. */
data class AudioTimeEdit(
    val text: String,
    val error: Boolean = false,
)

/** One immutable state for the audiobook player screen. */
data class AudioPlayerUiState(
    val player: PlayerUiState = PlayerUiState(),
    val annotations: List<Annotation> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val ebookEdition: BookSummary? = null,
    val editions: List<BookSummary> = emptyList(),
    val clipEditFailed: Boolean = false,
    val noteDraft: AudioNoteDraft? = null,
    val timeEdit: AudioTimeEdit? = null,
    val noteSavedCount: Int = 0,
)

/**
 * Parses a typed time into whole-book seconds: `[h:]mm:ss` as the web player
 * accepts, or bare seconds. Returns null for empty, negative or malformed text.
 */
fun parseAudioTimeInput(input: String): Double? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    val clock = Regex("^(\\d{1,2})(?::(\\d{1,2}))(?::(\\d{1,2}))?$").matchEntire(trimmed)
    if (clock != null) {
        val groups = clock.groupValues
        return if (groups[3].isNotEmpty()) {
            groups[1].toInt() * 3600.0 + groups[2].toInt() * 60.0 + groups[3].toInt()
        } else {
            groups[1].toInt() * 60.0 + groups[2].toInt()
        }
    }
    if (!Regex("^\\d+(?:\\.\\d+)?$").matches(trimmed)) return null
    val seconds = trimmed.toDoubleOrNull() ?: return null
    return if (seconds.isFinite() && seconds >= 0.0) seconds else null
}

private data class AudioPlayerExtras(
    val editions: List<BookSummary>,
    val clipEditFailed: Boolean,
    val noteDraft: AudioNoteDraft?,
    val timeEdit: AudioTimeEdit?,
    val noteSavedCount: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioPlayerViewModel(
    private val player: AudioPlayer,
    observeAnnotations: (String) -> Flow<List<Annotation>>,
    observeTopics: () -> Flow<List<Topic>>,
    observeBookDetail: (String) -> Flow<BookDetail?>,
    private val updateClip: suspend (
        id: String,
        startSeconds: Double,
        endSeconds: Double,
        content: String,
        topicIds: List<String>,
    ) -> Boolean,
    private val deleteClip: suspend (String) -> Boolean = { false },
    private val saveAnnotation: suspend (AnnotationDraft) -> String = { "" },
    private val scheduleSync: () -> Unit = {},
    @Suppress("LongParameterList")
    private val repinAnnotation: suspend (
        id: String,
        sourceAnchorKind: String,
        sourceAnchorValue: String?,
        cfiRange: String?,
        passageEnd: String?,
        selectedText: String?,
        contextBefore: String?,
        contextAfter: String?,
        passageTitle: String?,
    ) -> Boolean = { _, _, _, _, _, _, _, _, _ -> false },
) : ViewModel() {
    private val clipEditFailed = MutableStateFlow(false)
    private val noteDraft = MutableStateFlow<AudioNoteDraft?>(null)
    private val timeEdit = MutableStateFlow<AudioTimeEdit?>(null)
    private val noteSavedCount = MutableStateFlow(0)
    private val bookIdFlow = player.state.map { it.bookId }.distinctUntilChanged()

    private val annotationsFlow: Flow<List<Annotation>> =
        bookIdFlow.flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList()) else observeAnnotations(bookId)
        }

    private val topicsFlow: Flow<List<Topic>> = observeTopics()

    private val editionsFlow: Flow<List<BookSummary>> =
        bookIdFlow.flatMapLatest { bookId ->
            if (bookId == null) {
                flowOf(emptyList())
            } else {
                observeBookDetail(bookId).map { detail -> detail?.editions.orEmpty() }
            }
        }

    private val extrasFlow: Flow<AudioPlayerExtras> =
        combine(
            editionsFlow,
            clipEditFailed,
            noteDraft,
            timeEdit,
            noteSavedCount,
        ) { editions, failed, draft, editing, saved ->
            AudioPlayerExtras(editions, failed, draft, editing, saved)
        }

    val state: StateFlow<AudioPlayerUiState> =
        combine(
            player.state,
            annotationsFlow,
            topicsFlow,
            extrasFlow,
        ) { playerState, annotations, topics, extras ->
            AudioPlayerUiState(
                player = playerState,
                annotations = annotations,
                topics = topics,
                ebookEdition = extras.editions.firstOrNull { it.type == BookType.Ebook },
                editions = extras.editions,
                clipEditFailed = extras.clipEditFailed,
                noteDraft = extras.noteDraft,
                timeEdit = extras.timeEdit,
                noteSavedCount = extras.noteSavedCount,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AudioPlayerUiState(player = player.state.value),
        )

    private var opened = false

    /** Whether the book this screen opened was closed from the mini player since. */
    fun wasClosed(): Boolean = opened && player.state.value.bookId == null

    /** Loads the requested book, or shows the current player state when [bookId] is null. */
    fun open(
        bookId: String?,
        startSeconds: Double? = null,
        lookupIntent: LookupIntent = LookupIntent.Continue,
    ) {
        if (bookId == null) return
        opened = true
        val current = player.state.value
        if (current.bookId == bookId && startSeconds == null && current.loaded &&
            lookupIntent == LookupIntent.Continue
        ) {
            player.refreshLookup()
            return
        }
        player.openBook(bookId, startSeconds, lookupIntent)
    }

    fun retry() {
        val bookId = state.value.player.bookId ?: return
        player.playBook(bookId)
    }

    fun lookupGoBack() = player.lookupGoBack()

    fun lookupReadFromHere() = player.lookupReadFromHere()

    fun lookupUndo() = player.lookupUndo()

    fun lookupDismissUndo() = player.lookupDismissUndo()

    fun lookupRequestReadAgain() = player.lookupRequestReadAgain()

    fun lookupCancelReadAgain() = player.lookupCancelReadAgain()

    fun lookupConfirmReadAgain() = player.lookupConfirmReadAgain()

    fun lookupContinueResumeOffer() = player.lookupContinueResumeOffer()

    fun lookupDismissResumeOffer() = player.lookupDismissResumeOffer()

    fun togglePlayPause() = player.togglePlayPause()

    fun seekTo(seconds: Double) = player.seekTo(seconds)

    fun skipBackward() = player.skipBackward()

    fun skipForward() = player.skipForward()

    fun previousChapter() = player.previousChapter()

    fun nextChapter() = player.nextChapter()

    fun selectChapter(index: Int) = player.skipToChapter(index)

    fun setSpeed(speed: Float) = player.setSpeed(speed)

    fun setSkipBackwardSeconds(seconds: Int) = player.setSkipBackwardSeconds(seconds)

    fun setSkipForwardSeconds(seconds: Int) = player.setSkipForwardSeconds(seconds)

    fun setSleepTimer(minutes: Int?) = player.setSleepTimerMinutes(minutes)

    fun setSleepAtChapterEnd() = player.setSleepAtChapterEnd()

    fun cancelSleepTimer() = player.cancelSleepTimer()

    fun clearClipEditFailed() {
        clipEditFailed.value = false
    }

    fun editClip(
        annotation: Annotation,
        startSeconds: Double,
        endSeconds: Double,
        content: String,
        topicIds: List<String>,
    ) {
        clipEditFailed.value = false
        viewModelScope.launch {
            val saved =
                runCatching {
                    updateClip(annotation.id, startSeconds, endSeconds, content, topicIds)
                }.getOrDefault(false)
            clipEditFailed.value = !saved
        }
    }

    fun deleteClip(id: String) {
        clipEditFailed.value = false
        viewModelScope.launch {
            val deleted = runCatching { deleteClip.invoke(id) }.getOrDefault(false)
            if (!deleted) {
                clipEditFailed.value = true
            }
        }
    }

    // --- Add note at the current time ---

    /** Opens the note editor pinned to the playhead now, without pausing playback. */
    fun openNoteEditor() {
        val current = player.state.value
        if (!current.loaded || noteDraft.value != null) return
        noteDraft.value = AudioNoteDraft(timeSeconds = current.positionSeconds.coerceAtLeast(0.0))
    }

    fun dismissNoteEditor() {
        if (noteDraft.value?.saving == true) return
        noteDraft.value = null
    }

    fun updateNoteDraftContent(content: String) {
        val current = noteDraft.value ?: return
        if (current.saving) return
        noteDraft.value = current.copy(content = content, failed = false)
    }

    fun toggleNoteDraftTopic(topicId: String) {
        val current = noteDraft.value ?: return
        if (current.saving) return
        val selected =
            if (topicId in current.selectedTopicIds) {
                current.selectedTopicIds - topicId
            } else {
                current.selectedTopicIds + topicId
            }
        noteDraft.value = current.copy(selectedTopicIds = selected, failed = false)
    }

    fun saveNoteDraft() {
        val draft = noteDraft.value ?: return
        if (draft.saving) return
        val bookId = player.state.value.bookId ?: return
        val content = draft.content.trim()
        if (content.isEmpty()) return
        val time = formatAudioSeconds(draft.timeSeconds.coerceAtLeast(0.0))
        val mentionKeys = parseTopicMentions(content).mapNotNull { it.topicName }.map(::topicNameKey).toSet()
        val mentionedIds =
            state.value.topics
                .filter { topicNameKey(it.name) in mentionKeys }
                .map { it.id }
        val topicIds = (draft.selectedTopicIds + mentionedIds).distinct()
        noteDraft.value = draft.copy(saving = true, failed = false)
        viewModelScope.launch {
            val saved =
                runCatching {
                    saveAnnotation(
                        AnnotationDraft(
                            bookId = bookId,
                            kind = AnnotationKind.Note,
                            selectedText = null,
                            content = content,
                            cfiRange = time,
                            sourceAnchorKind = AudioAnchorKind.TIMESTAMP,
                            sourceAnchorValue = time,
                            passageEnd = null,
                            clipStartSeconds = null,
                            clipEndSeconds = null,
                            topicIds = topicIds,
                        ),
                    )
                }.isSuccess
            if (saved) {
                scheduleSync()
                noteDraft.value = null
                noteSavedCount.value += 1
            } else {
                noteDraft.value =
                    noteDraft.value?.copy(saving = false, failed = true)
            }
        }
    }

    // --- Tappable clock ---

    fun startTimeEdit() {
        val current = player.state.value
        if (!current.loaded || current.durationSeconds <= 0.0) return
        if (timeEdit.value != null) return
        timeEdit.value =
            AudioTimeEdit(text = AudioPlaybackMath.formatTime(current.positionSeconds.coerceAtLeast(0.0)))
    }

    fun updateTimeEdit(text: String) {
        timeEdit.value = timeEdit.value?.copy(text = text, error = false) ?: return
    }

    fun confirmTimeEdit() {
        val edit = timeEdit.value ?: return
        val seconds = parseAudioTimeInput(edit.text)
        if (seconds == null) {
            timeEdit.value = edit.copy(error = true)
            return
        }
        val duration = player.state.value.durationSeconds
        val target = if (duration > 0.0) seconds.coerceIn(0.0, duration) else seconds.coerceAtLeast(0.0)
        timeEdit.value = null
        player.seekTo(target)
    }

    fun cancelTimeEdit() {
        timeEdit.value = null
    }

    /** Moves a stale note or passage to the playback time now, keeping its text and topics. */
    fun repinAtCurrentTime(annotation: Annotation) {
        val current = player.state.value
        if (!current.loaded) return
        val duration = current.durationSeconds.takeIf { it > 0.0 }
        val now = current.positionSeconds.coerceAtLeast(0.0)
        val clamped = if (duration != null) now.coerceIn(0.0, duration) else now
        val time = Math.round(clamped * 10.0) / 10.0
        val timeText = formatAudioSeconds(time)
        val isPassage = annotation.kind == AnnotationKind.Passage
        val endText: String? =
            if (isPassage) {
                val oldStart = parseAudioSeconds(annotation.sourceAnchorValue)
                val oldEnd = parseAudioSeconds(annotation.passageEnd)
                val length =
                    if (oldStart != null && oldEnd != null && oldEnd > oldStart) {
                        oldEnd - oldStart
                    } else {
                        60.0
                    }
                val end = duration?.let { minOf(it, time + length) } ?: (time + length)
                if (end <= time) return
                formatAudioSeconds(Math.round(end * 10.0) / 10.0)
            } else {
                null
            }
        val cfiRange = if (isPassage) null else timeText
        viewModelScope.launch {
            val saved =
                runCatching {
                    repinAnnotation(
                        annotation.id,
                        AudioAnchorKind.TIMESTAMP,
                        timeText,
                        cfiRange,
                        endText,
                        null,
                        null,
                        null,
                        null,
                    )
                }.getOrDefault(false)
            if (saved) scheduleSync()
        }
    }
}
