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
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Topic

/** One immutable state for the audiobook player screen. */
data class AudioPlayerUiState(
    val player: PlayerUiState = PlayerUiState(),
    val annotations: List<Annotation> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val ebookEdition: BookSummary? = null,
    val clipEditFailed: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioPlayerViewModel(
    private val player: AudioPlayerController,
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
) : ViewModel() {
    private val clipEditFailed = MutableStateFlow(false)
    private val bookIdFlow = player.state.map { it.bookId }.distinctUntilChanged()

    private val annotationsFlow: Flow<List<Annotation>> =
        bookIdFlow.flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList()) else observeAnnotations(bookId)
        }

    private val topicsFlow: Flow<List<Topic>> = observeTopics()

    private val ebookFlow: Flow<BookSummary?> =
        bookIdFlow.flatMapLatest { bookId ->
            if (bookId == null) {
                flowOf(null)
            } else {
                observeBookDetail(bookId).map { detail ->
                    detail?.editions?.firstOrNull { it.type == BookType.Ebook }
                }
            }
        }

    val state: StateFlow<AudioPlayerUiState> =
        combine(
            player.state,
            annotationsFlow,
            topicsFlow,
            ebookFlow,
            clipEditFailed,
        ) { playerState, annotations, topics, ebook, failed ->
            AudioPlayerUiState(
                player = playerState,
                annotations = annotations,
                topics = topics,
                ebookEdition = ebook,
                clipEditFailed = failed,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AudioPlayerUiState(player = player.state.value),
        )

    /** Loads the requested book, or shows the current player state when [bookId] is null. */
    fun open(
        bookId: String?,
        startSeconds: Double? = null,
    ) {
        if (bookId == null) return
        val current = player.state.value
        if (current.bookId == bookId && startSeconds == null && current.loaded) return
        player.playBook(bookId, startSeconds)
    }

    fun retry() {
        val bookId = state.value.player.bookId ?: return
        player.playBook(bookId)
    }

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

    fun saveClip() {
        player.saveClip30s()
    }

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
}
