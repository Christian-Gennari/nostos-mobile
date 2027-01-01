package page.nostos.app.ui.capture

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import page.nostos.app.data.RecordedAudio
import page.nostos.app.data.VoiceRecorder
import page.nostos.shared.protocol.PageCaptureRequestWire
import page.nostos.shared.protocol.PageCaptureResponseWire
import page.nostos.shared.repository.AssistantAvailability
import page.nostos.shared.repository.AssistantStatus
import page.nostos.shared.util.UuidV7

enum class PageCaptureVoice { Idle, Recording, Transcribing }

enum class PageCaptureVoiceError { Permission, Recorder, Failed }

/** Why a capture needs the reader. */
enum class PageCaptureProblem {
    NoText,
    OtherTranslation,
    NoEbook,
    EbookNotReady,
    Unclear,
    PhotoUnreadable,
    Failed,
}

data class PageCaptureState(
    /** The server can do this and the reader has AI there. */
    val available: Boolean = false,
    val voiceAvailable: Boolean = false,
    val hasPhoto: Boolean = false,
    /** The reader chose to mark the words themselves. */
    val byHand: Boolean = false,
    val words: String = "",
    val voice: PageCaptureVoice = PageCaptureVoice.Idle,
    val voiceSeconds: Int = 0,
    val voiceError: PageCaptureVoiceError? = null,
    val working: Boolean = false,
    val problem: PageCaptureProblem? = null,
    /** Reading the photo itself could still work, and the reader has not allowed it. */
    val photoCouldHelp: Boolean = false,
    val photosAllowed: Boolean = false,
    val bookMissing: Boolean = false,
    /** The quote that was saved, for the notice. */
    val savedQuote: String? = null,
    val savedNote: String = "",
    /** Set while a quote read from the photo waits to be compared with it. */
    val check: PageCaptureCheck? = null,
) {
    /** This way of keeping a quote stands in for marking the words by hand. */
    val shown: Boolean get() = check != null || (available && hasPhoto && !byHand)

    val canSave: Boolean
        get() =
            when (voice) {
                PageCaptureVoice.Recording -> true
                PageCaptureVoice.Transcribing -> false
                PageCaptureVoice.Idle -> words.isNotBlank()
            }
}

data class PageCaptureCheck(
    val noteId: String,
    val savedQuote: String,
    val quote: String = savedQuote,
    val failed: Boolean = false,
)

/**
 * One photo and a few words become a highlight with a note (Nostos#2080). The
 * phone reads the photo; its text and the reader's words go to the paired
 * server, which finds the passage. The photo itself follows only when no
 * edition holds the page and the reader allowed that.
 *
 * Runs in the app's scope: a capture finishes when the screen is left. If it
 * then cannot be placed, the words are kept as an ordinary note.
 */
class PageCaptureController(
    val scope: CoroutineScope,
    private val status: suspend () -> AssistantStatus,
    private val send: suspend (bookId: String, request: PageCaptureRequestWire) -> PageCaptureResponseWire,
    private val encodePhoto: suspend (Bitmap) -> String,
    private val recorder: VoiceRecorder,
    private val transcribe: suspend (RecordedAudio) -> String,
    photosAllowed: Boolean,
    private val rememberPhotosAllowed: (Boolean) -> Unit,
    private val correctQuote: suspend (noteId: String, quote: String) -> Boolean,
    private val keepWords: suspend (bookId: String, words: String, page: Int?) -> Unit,
    private val onSaved: () -> Unit,
) {
    private val mutableState = MutableStateFlow(PageCaptureState(photosAllowed = photosAllowed))
    val state: StateFlow<PageCaptureState> = mutableState.asStateFlow()

    private var photo: Bitmap? = null
    private var pageText: Deferred<String>? = null
    private var target: Target? = null
    private var spoken = false
    private var left = false
    private var idempotencyKey = UuidV7.newId()
    private var voiceJob: Job? = null

    private data class Target(
        val bookId: String,
        val page: Int?,
        val pageTyped: Boolean,
    )

    init {
        scope.launch {
            val answer = quietly { status() } ?: return@launch
            mutableState.update {
                it.copy(
                    available = answer.availability == AssistantAvailability.Available,
                    voiceAvailable = answer.voiceAvailable,
                )
            }
        }
    }

    /** A new photo; [text] is what the phone reads on it, which may still be under way. */
    fun onPhoto(
        bitmap: Bitmap,
        text: Deferred<String>,
    ) {
        photo = bitmap
        pageText = text
        idempotencyKey = UuidV7.newId()
        mutableState.update {
            it.copy(hasPhoto = true, byHand = false, problem = null, photoCouldHelp = false, savedQuote = null, check = null)
        }
    }

    /** The photo goes; the words stay for the next one. */
    fun clearPhoto() {
        photo = null
        pageText = null
        cancelVoice()
        mutableState.update {
            it.copy(hasPhoto = false, byHand = false, problem = null, photoCouldHelp = false, savedQuote = null, check = null)
        }
    }

    /** The quote was marked by hand and saved with these words as its note. */
    fun savedByHand() {
        clearPhoto()
        setWords("")
    }

    fun setWords(value: String) {
        // Other words are another note; the same words sent again are not.
        idempotencyKey = UuidV7.newId()
        mutableState.update { it.copy(words = value, voiceError = null) }
    }

    fun bookChosen() = mutableState.update { it.copy(bookMissing = false) }

    fun chooseByHand() {
        cancelVoice()
        mutableState.update { it.copy(byHand = true, problem = null) }
    }

    /** Back from marking by hand to saying it. */
    fun chooseBySaying() = mutableState.update { it.copy(byHand = false) }

    /** Saves; while recording, stops first and saves what was said. */
    fun save(
        bookId: String?,
        page: Int?,
        pageTyped: Boolean,
    ) {
        val current = mutableState.value
        if (current.working || current.voice == PageCaptureVoice.Transcribing) return
        if (bookId == null) {
            mutableState.update { it.copy(bookMissing = true) }
            return
        }
        mutableState.update { it.copy(bookMissing = false) }
        val next = Target(bookId, page, pageTyped)
        if (next.bookId != target?.bookId) idempotencyKey = UuidV7.newId()
        target = next
        if (current.voice == PageCaptureVoice.Recording) stopVoice(thenSave = true) else capture()
    }

    /** The reader allows sending photos from here on, and this one goes now. */
    fun allowPhotos() {
        setPhotosAllowed(true)
        capture()
    }

    fun setPhotosAllowed(allowed: Boolean) {
        rememberPhotosAllowed(allowed)
        mutableState.update { it.copy(photosAllowed = allowed) }
    }

    private fun capture() {
        val to = target ?: return
        val bitmap = photo ?: return
        val words = mutableState.value.words.trim()
        if (words.isEmpty()) return
        mutableState.update { it.copy(working = true, problem = null, photoCouldHelp = false) }
        scope.launch {
            val text = quietly { pageText?.await() }.orEmpty().take(MAX_PAGE_TEXT)
            val request =
                PageCaptureRequestWire(
                    pageText = text,
                    words = words,
                    page = to.page,
                    spoken = spoken,
                    clientId = CLIENT_ID,
                    idempotencyKey = idempotencyKey,
                )
            val first =
                if (text.isBlank()) {
                    PageCaptureResponseWire(outcome = NO_TEXT)
                } else {
                    quietly { send(to.bookId, request) } ?: return@launch fail(PageCaptureProblem.Failed)
                }
            if (first.outcome !in NOT_IN_AN_EDITION) return@launch finish(first, bitmap)
            if (!mutableState.value.photosAllowed) {
                return@launch fail(problemOf(first.outcome), photoCouldHelp = true)
            }
            val second =
                quietly {
                    // Only a page the reader typed: the model sees the printed number itself.
                    send(to.bookId, request.copy(page = to.page.takeIf { to.pageTyped }, photo = encodePhoto(bitmap)))
                } ?: return@launch fail(PageCaptureProblem.Failed)
            finish(second, bitmap, photoSent = true)
        }
    }

    private suspend fun finish(
        response: PageCaptureResponseWire,
        bitmap: Bitmap,
        photoSent: Boolean = false,
    ) {
        val note = response.note
        if (response.outcome != SAVED || note == null) {
            return fail(if (photoSent) PageCaptureProblem.PhotoUnreadable else problemOf(response.outcome))
        }
        val quote = note.selectedText.orEmpty()
        photo = null
        pageText = null
        spoken = false
        idempotencyKey = UuidV7.newId()
        mutableState.update {
            it.copy(
                working = false,
                hasPhoto = false,
                words = "",
                savedQuote = quote,
                savedNote = note.content,
                check = if (response.readFromPhoto) PageCaptureCheck(note.id, quote) else null,
            )
        }
        onSaved()
    }

    private suspend fun fail(
        problem: PageCaptureProblem,
        photoCouldHelp: Boolean = false,
    ) {
        val to = target
        val words = mutableState.value.words.trim()
        if (left && to != null) {
            if (words.isNotEmpty()) quietly { keepWords(to.bookId, words, to.page) }
            return
        }
        mutableState.update { it.copy(working = false, problem = problem, photoCouldHelp = photoCouldHelp) }
    }

    fun setCheckedQuote(value: String) = mutableState.update { it.copy(check = it.check?.copy(quote = value, failed = false)) }

    /** The quote was compared with the photo; the photo is let go. */
    fun checked() {
        val check = mutableState.value.check ?: return
        val quote = check.quote.trim()
        if (quote.isEmpty()) return
        if (quote == check.savedQuote.trim()) {
            mutableState.update { it.copy(check = null) }
            return
        }
        scope.launch {
            val corrected = quietly { correctQuote(check.noteId, quote) } == true
            mutableState.update {
                if (corrected) it.copy(check = null, savedQuote = quote) else it.copy(check = it.check?.copy(failed = true))
            }
        }
    }

    // Voice

    fun startVoice() {
        if (mutableState.value.voice != PageCaptureVoice.Idle) return
        if (!recorder.start()) return failVoice(PageCaptureVoiceError.Recorder)
        mutableState.update { it.copy(voice = PageCaptureVoice.Recording, voiceSeconds = 0, voiceError = null) }
        voiceJob =
            scope.launch {
                while (isActive) {
                    delay(SECOND_MILLIS)
                    mutableState.update { it.copy(voiceSeconds = it.voiceSeconds + 1) }
                    if (mutableState.value.voiceSeconds >= MAX_VOICE_SECONDS) {
                        // Not from inside the job that stopVoice cancels.
                        scope.launch { stopVoice() }
                        break
                    }
                }
            }
    }

    fun stopVoice(thenSave: Boolean = false) {
        if (mutableState.value.voice != PageCaptureVoice.Recording) return
        voiceJob?.cancel()
        val audio = recorder.stop() ?: return failVoice(PageCaptureVoiceError.Failed)
        mutableState.update { it.copy(voice = PageCaptureVoice.Transcribing) }
        voiceJob =
            scope.launch {
                val said = quietly { transcribe(audio) }?.trim().orEmpty()
                if (said.isEmpty()) return@launch failVoice(PageCaptureVoiceError.Failed)
                spoken = true
                idempotencyKey = UuidV7.newId()
                mutableState.update {
                    it.copy(
                        voice = PageCaptureVoice.Idle,
                        words = listOf(it.words.trim(), said).filter(String::isNotEmpty).joinToString(" "),
                    )
                }
                if (thenSave) capture()
            }
    }

    fun cancelVoice() {
        voiceJob?.cancel()
        recorder.cancel()
        mutableState.update { it.copy(voice = PageCaptureVoice.Idle, voiceError = null) }
    }

    fun failVoice(error: PageCaptureVoiceError) = mutableState.update { it.copy(voice = PageCaptureVoice.Idle, voiceError = error) }

    /** The screen is gone. A capture under way goes on; a recording does not. */
    fun leave() {
        left = true
        if (mutableState.value.voice == PageCaptureVoice.Recording) cancelVoice()
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }

    private fun problemOf(outcome: String): PageCaptureProblem =
        when (outcome) {
            NO_TEXT -> PageCaptureProblem.NoText
            "page_not_found" -> PageCaptureProblem.OtherTranslation
            "no_digital_edition" -> PageCaptureProblem.NoEbook
            "text_not_ready" -> PageCaptureProblem.EbookNotReady
            else -> PageCaptureProblem.Unclear
        }

    companion object {
        private const val SAVED = "saved"
        private const val NO_TEXT = "no_text"
        private val NOT_IN_AN_EDITION = setOf(NO_TEXT, "page_not_found", "no_digital_edition", "text_not_ready")
        private const val CLIENT_ID = "android"
        private const val MAX_PAGE_TEXT = 20_000
        private const val SECOND_MILLIS = 1_000L
        private const val MAX_VOICE_SECONDS = 120
    }
}
