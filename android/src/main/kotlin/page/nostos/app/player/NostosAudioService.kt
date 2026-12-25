package page.nostos.app.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import page.nostos.app.MainActivity
import page.nostos.app.NostosApplication
import page.nostos.app.R
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.parseAudioSeconds

/**
 * Foreground audiobook service: attaches a MediaLibrarySession to the app's
 * single player for lock-screen, headset, Bluetooth and Android Auto control,
 * and exposes a custom lock-screen command to save a 30-second clip.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class NostosAudioService : MediaLibraryService() {
    private lateinit var container: page.nostos.app.AppContainer
    private lateinit var playerController: AudioPlayerController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as? NostosApplication
        checkNotNull(app) { "NostosAudioService needs NostosApplication" }
        container = app.container
        playerController = container.playerController
        val player: Player = playerController.ensurePlayer()
        val sessionActivity =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val mediaSession =
            MediaLibrarySession
                .Builder(this, player, libraryCallback)
                .setSessionActivity(sessionActivity)
                .setCustomLayout(listOf(saveClipButton()))
                .build()
        session = mediaSession
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider
                .Builder(this)
                .setChannelName(R.string.player_notification_channel)
                .build()
                .apply { setSmallIcon(R.drawable.ic_headphones) },
        )
        // The app plays without a MediaController, so nothing else adds the
        // session. Without it Media3 shows no notification and never enters
        // the foreground, and the system ends the app.
        addSession(mediaSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun saveClipButton(): CommandButton =
        CommandButton
            .Builder()
            .setSessionCommand(AudioCommands.saveClipCommand)
            .setDisplayName(getString(R.string.player_save_clip))
            .setIconResId(R.drawable.ic_clip)
            .build()

    private val libraryCallback =
        object : MediaLibrarySession.Callback {
            override fun onConnectAsync(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.ConnectionResult> =
                Futures.immediateFuture(acceptController(session, controller, saveClipButton()))

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: androidx.media3.session.SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == AudioCommands.SAVE_CLIP_30S) {
                    scope.launch { playerController.saveClip30s() }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<MediaItem>> =
                Futures.immediateFuture(
                    LibraryResult.ofItem(
                        AudioPlayerMedia.browseItem(
                            mediaId = AudioCommands.ROOT_ID,
                            title = getString(R.string.app_name),
                        ),
                        params,
                    ),
                )

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String,
            ): ListenableFuture<LibraryResult<MediaItem>> =
                runFuture {
                    try {
                        val result: LibraryResult<MediaItem> =
                            when (val ref = parseAutoId(mediaId)) {
                                AutoRef.Root -> {
                                    LibraryResult.ofItem(
                                        AudioPlayerMedia.browseItem(AudioCommands.ROOT_ID, getString(R.string.app_name)),
                                        null,
                                    )
                                }

                                AutoRef.Continue -> {
                                    LibraryResult.ofItem(
                                        AudioPlayerMedia.browseItem(
                                            AudioCommands.CONTINUE_LISTENING_ID,
                                            getString(R.string.player_continue_listening),
                                        ),
                                        null,
                                    )
                                }

                                AutoRef.Downloaded -> {
                                    LibraryResult.ofItem(
                                        AudioPlayerMedia.browseItem(
                                            AudioCommands.DOWNLOADED_ID,
                                            getString(R.string.player_downloaded_audiobooks),
                                        ),
                                        null,
                                    )
                                }

                                is AutoRef.Book -> {
                                    val book = container.libraryRepository.book(ref.bookId)
                                    if (book == null) {
                                        LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                                    } else {
                                        LibraryResult.ofItem(bookBrowseItem(book), null)
                                    }
                                }

                                is AutoRef.Play -> {
                                    val book = container.libraryRepository.book(ref.bookId)
                                    LibraryResult.ofItem(
                                        AudioPlayerMedia.browseItem(
                                            mediaId = mediaId,
                                            title = book?.title ?: getString(R.string.book_unknown_title),
                                            subtitle = book?.author,
                                            browsable = false,
                                            playable = true,
                                        ),
                                        null,
                                    )
                                }

                                AutoRef.Unknown -> {
                                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                                }
                            }
                        result
                    } catch (_: Throwable) {
                        LibraryResult.ofError(SessionError.ERROR_IO)
                    }
                }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>> =
                runFuture {
                    try {
                        val items =
                            when (val ref = parseAutoId(parentId)) {
                                AutoRef.Root -> {
                                    listOf(
                                        AudioPlayerMedia.browseItem(
                                            AudioCommands.CONTINUE_LISTENING_ID,
                                            getString(R.string.player_continue_listening),
                                        ),
                                        AudioPlayerMedia.browseItem(
                                            AudioCommands.DOWNLOADED_ID,
                                            getString(R.string.player_downloaded_audiobooks),
                                        ),
                                    )
                                }

                                AutoRef.Continue -> {
                                    container.libraryRepository.audiobooksInProgress(50).map(::bookBrowseItem)
                                }

                                AutoRef.Downloaded -> {
                                    container.libraryRepository.downloadedAudiobooks(200).map(::bookBrowseItem)
                                }

                                is AutoRef.Book -> {
                                    bookChildren(ref.bookId)
                                }

                                is AutoRef.Play,
                                AutoRef.Unknown,
                                -> {
                                    emptyList()
                                }
                            }
                        val paged = paginate(items, page, pageSize)
                        LibraryResult.ofItemList(paged, params)
                    } catch (_: Throwable) {
                        LibraryResult.ofError(SessionError.ERROR_IO, params)
                    }
                }

            override fun onAddMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
            ): ListenableFuture<List<MediaItem>> =
                runFuture {
                    val resolved = mutableListOf<MediaItem>()
                    for (item in mediaItems) {
                        val ref = parseAutoId(item.mediaId)
                        val refBookId = autoBookId(ref)
                        if (refBookId != null) {
                            val playlist = resolveBookPlaylist(refBookId)
                            if (playlist != null) {
                                resolved += playlist.items
                                continue
                            }
                        }
                        resolved += item
                    }
                    resolved
                }

            override fun onSetMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
                runFuture {
                    try {
                        val resolved = mutableListOf<MediaItem>()
                        var overrideStart: Pair<Int, Long>? = null
                        for ((index, item) in mediaItems.withIndex()) {
                            val ref = parseAutoId(item.mediaId)
                            val refBookId = autoBookId(ref)
                            if (refBookId != null) {
                                val playlist = resolveBookPlaylist(refBookId)
                                if (playlist != null) {
                                    if (index == startIndex) {
                                        val startSeconds =
                                            if (ref is AutoRef.Play && ref.startMs != null) {
                                                ref.startMs / 1000.0
                                            } else {
                                                playlist.startSeconds
                                            }
                                        val tracks = playlist.book.playableTracks
                                        val location = AudioPlaybackMath.locate(tracks, startSeconds)
                                        overrideStart =
                                            (resolved.size + (location?.listIndex ?: 0)) to
                                            (((location?.positionInTrackSeconds ?: 0.0) * 1000.0).toLong())
                                    }
                                    resolved += playlist.items
                                    continue
                                }
                            }
                            resolved += item
                        }
                        if (resolved.isEmpty()) {
                            return@runFuture MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
                        }
                        val startIdx =
                            (overrideStart?.first ?: startIndex).coerceIn(0, resolved.lastIndex)
                        val startPos =
                            (overrideStart?.second ?: startPositionMs).coerceAtLeast(0L)
                        MediaSession.MediaItemsWithStartPosition(resolved, startIdx, startPos)
                    } catch (_: Throwable) {
                        val idx = startIndex.coerceIn(0, maxOf(0, mediaItems.lastIndex))
                        MediaSession.MediaItemsWithStartPosition(mediaItems, idx, startPositionMs.coerceAtLeast(0L))
                    }
                }
        }

    private fun bookBrowseItem(book: Book): MediaItem =
        AudioPlayerMedia.browseItem(
            mediaId = AudioCommands.bookId(book.id),
            title = book.title,
            subtitle = book.author,
            browsable = true,
            playable = true,
        )

    private suspend fun bookChildren(bookId: String): List<MediaItem> {
        val book = container.libraryRepository.book(bookId) ?: return emptyList()
        val progress = container.progressRepository.get(bookId)
        val savedSeconds =
            progress?.positionSeconds
                ?: parseAudioSeconds(progress?.locator)
                ?: 0.0
        val children = mutableListOf<MediaItem>()
        children +=
            AudioPlayerMedia.browseItem(
                mediaId = AudioCommands.playId(bookId, (savedSeconds * 1000.0).toLong()),
                title = book.title,
                subtitle = getString(R.string.player_play_book),
                browsable = false,
                playable = true,
            )
        if (book.chapters.isNotEmpty()) {
            book.chapters.forEachIndexed { index, chapter ->
                val title = chapter.title.ifBlank { getString(R.string.player_chapter_untitled) }
                children +=
                    AudioPlayerMedia.browseItem(
                        mediaId = AudioCommands.playId(bookId, (chapter.startSeconds * 1000.0).toLong()),
                        title = getString(R.string.player_chapter_number, index + 1, title),
                        subtitle = AudioPlaybackMath.formatTime(chapter.startSeconds),
                        browsable = false,
                        playable = true,
                    )
            }
        } else {
            book.playableTracks.forEach { track ->
                children +=
                    AudioPlayerMedia.browseItem(
                        mediaId = AudioCommands.playId(bookId, (track.startOffsetSeconds * 1000.0).toLong()),
                        title = track.title.ifBlank { book.title },
                        subtitle = AudioPlaybackMath.formatTime(track.startOffsetSeconds),
                        browsable = false,
                        playable = true,
                    )
            }
        }
        return children
    }

    private data class ResolvedPlaylist(
        val book: Book,
        val items: List<MediaItem>,
        val startSeconds: Double,
    )

    private suspend fun resolveBookPlaylist(bookId: String): ResolvedPlaylist? {
        val book = container.libraryRepository.book(bookId) ?: return null
        val origin = container.currentSessionOrigin().orEmpty()
        val token = container.tokenStore.load()
        val playlist = container.audioRepository.resolvePlaylist(origin, token, book)
        if (playlist.isEmpty()) return null
        val progress = container.progressRepository.get(bookId)
        val start =
            progress?.positionSeconds
                ?: parseAudioSeconds(progress?.locator)
                ?: 0.0
        return ResolvedPlaylist(
            book = book,
            items = AudioPlayerMedia.buildItems(book, playlist),
            startSeconds = start,
        )
    }

    private sealed interface AutoRef {
        data object Root : AutoRef

        data object Continue : AutoRef

        data object Downloaded : AutoRef

        data class Book(
            val bookId: String,
        ) : AutoRef

        data class Play(
            val bookId: String,
            val startMs: Long?,
        ) : AutoRef

        data object Unknown : AutoRef
    }

    private fun autoBookId(ref: AutoRef): String? =
        when (ref) {
            is AutoRef.Play -> ref.bookId
            is AutoRef.Book -> ref.bookId
            else -> null
        }

    private fun parseAutoId(mediaId: String): AutoRef =
        when {
            mediaId == AudioCommands.ROOT_ID -> {
                AutoRef.Root
            }

            mediaId == AudioCommands.CONTINUE_LISTENING_ID -> {
                AutoRef.Continue
            }

            mediaId == AudioCommands.DOWNLOADED_ID -> {
                AutoRef.Downloaded
            }

            mediaId.startsWith(AudioCommands.BOOK_PREFIX) -> {
                val id = mediaId.removePrefix(AudioCommands.BOOK_PREFIX)
                if (id.isBlank()) AutoRef.Unknown else AutoRef.Book(id)
            }

            mediaId.startsWith(AudioCommands.PLAY_PREFIX) -> {
                val rest = mediaId.removePrefix(AudioCommands.PLAY_PREFIX)
                val split = rest.lastIndexOf(':')
                if (split <= 0) {
                    AutoRef.Unknown
                } else {
                    val id = rest.substring(0, split)
                    val start = rest.substring(split + 1).toLongOrNull()
                    AutoRef.Play(id, start?.takeIf { it >= 0L })
                }
            }

            else -> {
                AutoRef.Unknown
            }
        }

    private fun paginate(
        items: List<MediaItem>,
        page: Int,
        pageSize: Int,
    ): List<MediaItem> {
        if (page <= 0 && (pageSize <= 0 || pageSize >= items.size)) return items
        val size = if (pageSize <= 0) items.size else pageSize
        val from = page.coerceAtLeast(0) * size
        if (from >= items.size) return emptyList()
        return items.subList(from, minOf(items.size, from + size))
    }

    private fun <T> runFuture(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        scope.launch {
            try {
                future.set(block())
            } catch (failure: Throwable) {
                future.setException(failure)
            }
        }
        return future
    }
}

/**
 * What a controller of the audiobook session may do: Media3's defaults for it,
 * and saving a clip when the system trusts it. Do not build this from
 * `super.onConnect`: that result is a marker without any command, and then the
 * notification sees an empty playlist and never stays.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun acceptController(
    session: MediaSession,
    controller: MediaSession.ControllerInfo,
    saveClip: CommandButton,
): MediaSession.ConnectionResult {
    val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
    if (controller.isTrusted) {
        result
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                    .buildUpon()
                    .add(AudioCommands.saveClipCommand)
                    .build(),
            ).setCustomLayout(listOf(saveClip))
    }
    return result.build()
}
