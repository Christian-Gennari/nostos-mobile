package page.nostos.app.readaloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.data.ReadAloudPreferencesStore
import page.nostos.shared.protocol.ReadAloudStatusDto
import page.nostos.shared.protocol.ReadAloudVoiceDto

/** One natural voice the server offers, as the voice menu lists it. */
data class ReadAloudVoiceInfo(
    val id: String,
    val name: String,
    val language: String,
)

/** Why no natural voice is offered, or why none is chosen for this book, in the person's terms. */
sealed interface ReadAloudVoiceNote {
    /** "Natural voices are not included in your plan." */
    data object PlanExcludesNaturalVoices : ReadAloudVoiceNote

    /** "No natural voice reads this book's language yet." */
    data object NoNaturalVoiceForLanguage : ReadAloudVoiceNote

    /** "The natural voice is not available right now." */
    data object NaturalVoiceUnavailable : ReadAloudVoiceNote

    /** "No speech server is connected. Add one in Settings → AI connections." */
    data object NoSpeechServer : ReadAloudVoiceNote

    /** "This book does not say its language. Choose a natural voice that speaks it." */
    data object ChooseNaturalVoiceLanguage : ReadAloudVoiceNote
}

/** Everything the read-aloud bar and voice menu draw. */
data class ReadAloudUiState(
    /** True while a text reader is attached and can be read. */
    val available: Boolean = false,
    val status: ReadAloudStatus = ReadAloudStatus.Idle,
    val rate: Double = 1.0,
    val notice: ReadAloudNotice? = null,
    val buffering: Boolean = false,
    val activeVoiceId: String? = null,
    /** Natural voices for the open book's language; empty when there are none. */
    val voices: List<ReadAloudVoiceInfo> = emptyList(),
    /** True when the host meters the natural voice (Cloud). */
    val managed: Boolean = false,
    /** 'device' or the id of a server voice. */
    val selectedVoice: String = DEVICE_VOICE,
    val voiceNote: ReadAloudVoiceNote? = null,
) {
    val active: Boolean
        get() = status != ReadAloudStatus.Idle

    val playing: Boolean
        get() = status == ReadAloudStatus.Playing || status == ReadAloudStatus.Starting

    companion object {
        const val DEVICE_VOICE = "device"

        /** Test hooks and the compile-time copy of the web's default voice choice. */
        val Empty = ReadAloudUiState()
    }
}

/**
 * Owns the read-aloud controller, the two voices and the server status for the
 * open book. Ported from the web reader shell's read-aloud wiring:
 *
 * - the server's natural voices are used only when the server lists the
 *   `read_aloud` feature and its status says `available`;
 * - "this device's voice" always works, offline and without the feature;
 * - a server voice that fails falls back to the device's voice with a notice;
 * - starting pauses the audiobook player; the audiobook starting stops reading.
 */
class ReadAloudSession(
    private val scope: CoroutineScope,
    private val preferences: ReadAloudPreferencesStore,
    private val featureEnabled: suspend () -> Boolean,
    private val readStatus: suspend (language: String?) -> ReadAloudStatusDto,
    private val fetchSpeech: suspend (text: String, voiceId: String?, language: String?) -> ByteArray,
    audioPlayer: ReadAloudAudioPlayer,
    speechEngine: DeviceSpeechEngine,
    private val pauseAudiobook: () -> Unit = {},
    private val stopReadAlong: () -> Unit = {},
) {
    val controller =
        ReadAloudController(
            scope = scope,
            initialRate = preferences.rate(),
            saveRate = { rate -> runCatching { preferences.setRate(rate) } },
        )

    private val serverStatus = MutableStateFlow<ReadAloudStatusDto?>(null)
    private val voiceChoice = MutableStateFlow(preferences.voice())
    private val bookTitle = MutableStateFlow<String?>(null)
    private val attached = MutableStateFlow(false)
    private var statusRequest: Deferred<ReadAloudStatusDto>? = null
    private var startJob: Job? = null

    private val deviceVoice = DeviceReadAloudVoice(speechEngine, scope)
    private val serverVoice =
        ServerReadAloudVoice(
            scope = scope,
            fetchAudio = fetchSpeech,
            voiceId = { serverVoiceId() },
            player = audioPlayer,
        )

    private val initial =
        readAloudUiState(
            controllerState = controller.state.value,
            server = serverStatus.value,
            choice = voiceChoice.value,
            available = false,
        )

    /** What the bar and voice menu show. */
    val state: StateFlow<ReadAloudUiState> =
        combine(controller.state, serverStatus, voiceChoice, bookTitle, attached) { controllerState, server, choice, _, isAttached ->
            readAloudUiState(controllerState, server, choice, isAttached)
        }.stateIn(scope, SharingStarted.Eagerly, initial)

    /** The open book's title, for the playback notification. */
    val currentTitle: StateFlow<String?> = bookTitle

    /**
     * Makes the open reader's text readable. A new reader resets the server
     * status and uses the device's voice until reading starts.
     */
    fun attach(
        source: ReaderReadAloud?,
        title: String? = null,
    ) {
        if (source !== controller.attachedSource) {
            serverStatus.value = null
            statusRequest?.cancel()
            statusRequest = null
            serverVoice.forget()
            controller.setVoices(deviceVoice)
            controller.attach(source)
        }
        bookTitle.value = title
        attached.value = source != null
    }

    /**
     * The reader of [source] closed. Another reader may have attached already
     * (switching edition opens the next one first); that one stays.
     */
    fun detach(source: ReaderReadAloud?) {
        if (source != null && source === controller.attachedSource) attach(null)
    }

    /** From the Listen while reading sheet: starts or stops reading inside the tap. */
    fun chooseReadAloud() {
        toggle()
    }

    fun toggle() {
        if (controller.state.value.active) {
            startJob?.cancel()
            startJob = null
            controller.stop()
            return
        }
        if (startJob?.isActive == true) return
        startJob =
            scope.launch {
                try {
                    stopReadAlong()
                    pauseAudiobook()
                    // Inside the tap: prime before asking the server which voices exist.
                    serverVoice.prime()
                    deviceVoice.prime()
                    applyVoices(loadServerStatus())
                    controller.start()
                } finally {
                    startJob = null
                }
            }
    }

    fun setVoice(choice: String) {
        voiceChoice.value = choice
        try {
            preferences.setVoice(choice)
        } catch (_: Throwable) {
            // The choice still applies for this session.
        }
        val server = serverStatus.value ?: return
        val wasActive = controller.state.value.active
        if (wasActive) controller.stop()
        serverVoice.forget()
        applyVoices(server)
        if (wasActive) {
            serverVoice.prime()
            scope.launch { controller.start() }
        }
    }

    fun setRate(rate: Double) = controller.setRate(rate)

    fun cycleRate() = controller.cycleRate()

    fun next() = controller.next()

    fun previous() = controller.previous()

    fun pause() = controller.pause()

    fun resume() = controller.resume()

    fun stop() = controller.stop()

    fun dismissNotice() = controller.dismissNotice()

    /** Audio focus was lost, a call started or headphones were unplugged. */
    fun pauseForInterruption() = controller.pause()

    /** The audiobook player started: read aloud steps aside. */
    fun stopForAudiobook() {
        if (controller.state.value.active) controller.stop()
    }

    private fun applyVoices(server: ReadAloudStatusDto?) {
        // A book that does not say its language has no default voice: until
        // one is chosen, the device reads it.
        val useServer =
            server != null &&
                server.available &&
                voiceChoice.value != ReadAloudUiState.DEVICE_VOICE &&
                serverVoiceId() != null
        if (useServer) {
            controller.setVoices(serverVoice, deviceVoice)
        } else {
            controller.setVoices(deviceVoice)
        }
    }

    /** Asks the server once per open book which voices it has for the book's language. */
    private suspend fun loadServerStatus(): ReadAloudStatusDto {
        serverStatus.value?.let { return it }
        statusRequest?.let { return it.await() }
        val request =
            scope.async {
                val status =
                    try {
                        if (featureEnabled()) {
                            readStatus(controller.attachedSource?.language())
                        } else {
                            ReadAloudStatusDto()
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        ReadAloudStatusDto()
                    }
                serverStatus.value = status
                statusRequest = null
                status
            }
        statusRequest = request
        return request.await()
    }

    private fun serverVoiceId(): String? {
        val server = serverStatus.value ?: return null
        if (!server.available) return null
        val choice = voiceChoice.value
        return if (choice != null && server.voices.any { it.id == choice }) {
            choice
        } else {
            server.defaultVoice
        }
    }

    private fun selectedVoice(
        server: ReadAloudStatusDto?,
        choice: String?,
    ): String {
        if (choice == ReadAloudUiState.DEVICE_VOICE) return ReadAloudUiState.DEVICE_VOICE
        val serverId = serverVoiceId(server, choice)
        return serverId ?: ReadAloudUiState.DEVICE_VOICE
    }

    private fun serverVoiceId(
        server: ReadAloudStatusDto?,
        choice: String?,
    ): String? {
        if (server == null || !server.available) return null
        return if (choice != null && server.voices.any { it.id == choice }) choice else server.defaultVoice
    }

    private fun readAloudUiState(
        controllerState: ReadAloudControllerState,
        server: ReadAloudStatusDto?,
        choice: String?,
        available: Boolean,
    ): ReadAloudUiState {
        val voices =
            if (server?.available == true) {
                server.voices.map { it.toInfo() }
            } else {
                emptyList()
            }
        val serverId = serverVoiceId(server, choice)
        return ReadAloudUiState(
            available = available,
            status = controllerState.status,
            rate = controllerState.rate,
            notice = controllerState.notice,
            buffering = controllerState.buffering,
            activeVoiceId = controllerState.activeVoiceId,
            voices = voices,
            managed = server?.managed == true,
            selectedVoice = selectedVoice(server, choice),
            voiceNote = voiceNote(server, serverId),
        )
    }

    private fun voiceNote(
        server: ReadAloudStatusDto?,
        serverVoiceId: String?,
    ): ReadAloudVoiceNote? {
        if (server == null) return null
        if (server.available) {
            return if (server.reason == REASON_LANGUAGE_UNKNOWN && serverVoiceId == null) {
                ReadAloudVoiceNote.ChooseNaturalVoiceLanguage
            } else {
                null
            }
        }
        return when (server.reason) {
            "read_aloud_access_denied" -> ReadAloudVoiceNote.PlanExcludesNaturalVoices

            "read_aloud_unsupported_language" -> ReadAloudVoiceNote.NoNaturalVoiceForLanguage

            "read_aloud_not_configured",
            "read_aloud_disabled",
            -> if (server.managed) ReadAloudVoiceNote.NaturalVoiceUnavailable else ReadAloudVoiceNote.NoSpeechServer

            else -> ReadAloudVoiceNote.NaturalVoiceUnavailable
        }
    }

    private fun ReadAloudVoiceDto.toInfo(): ReadAloudVoiceInfo = ReadAloudVoiceInfo(id = id, name = name, language = language)

    companion object {
        const val REASON_LANGUAGE_UNKNOWN = "read_aloud_language_unknown"
        const val REASON_ACCESS_DENIED = "read_aloud_access_denied"
        const val REASON_UNSUPPORTED_LANGUAGE = "read_aloud_unsupported_language"

        /**
         * The web's `readAloudVoiceLabel`: "Emma" when every voice has the same
         * accent, "Emma · British" when one language has several, and
         * "Sara · Italian" when the voices span several languages.
         */
        fun readAloudVoiceLabel(
            voice: ReadAloudVoiceInfo,
            all: List<ReadAloudVoiceInfo>,
            accentLabel: (String) -> String? = { ACCENTS[it] },
            languageName: (String) -> String = ::englishLanguageName,
        ): String {
            val accents = all.map { it.language }.toSet()
            if (accents.size < 2) return voice.name
            val languages = all.map { it.language.substringBefore('-') }.toSet()
            if (languages.size > 1) {
                return "${voice.name} · ${languageName(voice.language)}"
            }
            val accent = accentLabel(voice.language)
            return if (accent != null) "${voice.name} · $accent" else voice.name
        }

        private val ACCENTS = mapOf("en-GB" to "British", "en-US" to "American", "pt-BR" to "Brazilian")

        private fun englishLanguageName(tag: String): String {
            val locale = java.util.Locale.forLanguageTag(tag)
            val language = locale.getDisplayLanguage(java.util.Locale.ENGLISH).replaceFirstChar { it.uppercase() }
            val accent = ACCENTS[tag]
            return if (accent != null) "$accent $language" else language
        }
    }
}
