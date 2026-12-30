package page.nostos.app.player

import android.app.Application
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.data.PlaybackPreferencesStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.openNostosDatabase
import page.nostos.shared.util.LocalClock
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AudioPlayerControllerLookupTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val dbName = "audio-controller-lookup-${System.nanoTime()}.db"
    private var db: NostosDatabase? = null

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(dbName)
    }

    private class FakePlaybackPreferences : PlaybackPreferencesStore {
        val speeds = mutableMapOf<String, Float>()

        override fun speedFor(bookId: String): Float? = speeds[bookId]

        override fun setSpeed(
            bookId: String,
            speed: Float,
        ) {
            speeds[bookId] = speed
        }

        var lastChosen: Float? = null

        override fun lastChosenSpeed(): Float? = lastChosen

        override fun setLastChosenSpeed(speed: Float) {
            lastChosen = speed
        }

        override val skipBackwardSeconds = MutableStateFlow(30)
        override val skipForwardSeconds = MutableStateFlow(30)

        override fun setSkipBackwardSeconds(seconds: Int) {
            skipBackwardSeconds.value = seconds
        }

        override fun setSkipForwardSeconds(seconds: Int) {
            skipForwardSeconds.value = seconds
        }
    }

    private class FakeExoPlayer {
        val listeners = mutableListOf<Player.Listener>()
        val seekCalls = mutableListOf<Pair<Int, Long>>()
        var pauseCalls = 0
        var playCalls = 0
        var prepareCalls = 0
        var playWhenReady = false
        var isPlaying = false
        var currentPositionMs = 0L
        var currentIndex = 0
        var mediaItemCount = 0
        var durationMs = 1_000_000L
        var playbackState = Player.STATE_READY

        val proxy: ExoPlayer =
            Proxy.newProxyInstance(
                ExoPlayer::class.java.classLoader,
                arrayOf(ExoPlayer::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "addListener" -> {
                        listeners += args[0] as Player.Listener
                        null
                    }

                    "removeListener" -> {
                        listeners -= args[0] as Player.Listener
                        null
                    }

                    "setMediaItems" -> {
                        val items = args[0] as List<*>
                        mediaItemCount = items.size
                        currentIndex = if (args.size > 1) args[1] as Int else 0
                        currentPositionMs = if (args.size > 2) args[2] as Long else 0L
                        null
                    }

                    "setPlayWhenReady" -> {
                        playWhenReady = args[0] as Boolean
                        null
                    }

                    "getPlayWhenReady" -> {
                        playWhenReady
                    }

                    "play" -> {
                        playCalls += 1
                        playWhenReady = true
                        if (!isPlaying) {
                            isPlaying = true
                            listeners.forEach { it.onIsPlayingChanged(true) }
                        }
                        null
                    }

                    "pause" -> {
                        pauseCalls += 1
                        playWhenReady = false
                        if (isPlaying) {
                            isPlaying = false
                            listeners.forEach { it.onIsPlayingChanged(false) }
                        }
                        null
                    }

                    "seekTo" -> {
                        if (args.size == 2) {
                            currentIndex = args[0] as Int
                            currentPositionMs = args[1] as Long
                        } else {
                            currentPositionMs = args[0] as Long
                        }
                        seekCalls += currentIndex to currentPositionMs
                        null
                    }

                    "isPlaying" -> {
                        isPlaying
                    }

                    "getCurrentPosition" -> {
                        currentPositionMs
                    }

                    "getCurrentMediaItemIndex" -> {
                        currentIndex
                    }

                    "getDuration" -> {
                        durationMs
                    }

                    "getMediaItemCount" -> {
                        mediaItemCount
                    }

                    "getPlaybackState" -> {
                        playbackState
                    }

                    "clearMediaItems" -> {
                        // ExoPlayer reports the end of an emptied playlist.
                        mediaItemCount = 0
                        currentPositionMs = 0L
                        listeners.forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
                        null
                    }

                    "prepare" -> {
                        prepareCalls += 1
                        playbackState = Player.STATE_READY
                        null
                    }

                    "release", "stop", "setPlaybackSpeed", "setWakeMode",
                    "setAudioAttributes", "setHandleAudioBecomingNoisy",
                    -> {
                        null
                    }

                    else -> {
                        defaultValue(method.returnType)
                    }
                }
            } as ExoPlayer

        private fun defaultValue(type: Class<*>): Any? =
            when (type) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 0f
                Double::class.javaPrimitiveType -> 0.0
                else -> null
            }
    }

    private data class Harness(
        val controller: AudioPlayerController,
        val exo: FakeExoPlayer,
        val progress: ProgressRepository,
        val db: NostosDatabase,
        val syncs: IntArray,
    )

    private suspend fun seedBook(
        database: NostosDatabase,
        bookId: String,
        readingStatus: String = "reading",
    ) {
        database.useWriterConnection { transactor ->
            transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared(
                    "INSERT OR REPLACE INTO books " +
                        "(id, workId, type, title, hasFile, rating, favourite, readingStatus, " +
                        "progressPercent, addedAtMillis, editionRating, durationSeconds) " +
                        "VALUES ('$bookId', 'work-1', 'audiobook', 'Audio', 1, 0, 0, '$readingStatus', 0.0, 0, 0, 1000.0)",
                ) { statement ->
                    statement.step()
                }
            }
        }
    }

    private suspend fun seedProgress(
        database: NostosDatabase,
        bookId: String,
        locator: String,
        percent: Double,
        seconds: Double,
    ) {
        database.useWriterConnection { transactor ->
            transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared(
                    "INSERT OR REPLACE INTO progress " +
                        "(bookId, locator, percent, readingStatus, updatedAtMillis, positionSeconds, reopenPending) " +
                        "VALUES ('$bookId', '$locator', $percent, 'reading', 1000, $seconds, 0)",
                ) { statement ->
                    statement.step()
                }
                usePrepared(
                    "INSERT OR REPLACE INTO books " +
                        "(id, workId, type, title, hasFile, rating, favourite, readingStatus, " +
                        "progressPercent, location, lastReadAtMillis, addedAtMillis, editionRating, durationSeconds) " +
                        "VALUES ('$bookId', 'work-1', 'audiobook', 'Audio', 1, 0, 0, 'reading', $percent, " +
                        "'$locator', 1000, 0, 0, 1000.0)",
                ) { statement ->
                    statement.step()
                }
            }
        }
    }

    private suspend fun progressOutboxCount(
        database: NostosDatabase,
        bookId: String,
    ): Long =
        database.useWriterConnection { transactor ->
            transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared("SELECT COUNT(*) FROM outbox WHERE kind = 'PROGRESS' AND entityId = '$bookId'") { statement ->
                    if (statement.step()) statement.getLong(0) else 0L
                }
            }
        }

    private suspend fun createHarness(
        scope: CoroutineScope,
        bookId: String = BOOK_ID,
        seedSavedProgress: Boolean = true,
        bookReadingStatus: String = "reading",
        preferences: FakePlaybackPreferences = FakePlaybackPreferences(),
    ): Harness {
        val database = openNostosDatabase(context, dbName, AndroidSQLiteDriver()).also { db = it }
        seedBook(database, bookId, bookReadingStatus)
        if (seedSavedProgress) seedProgress(database, bookId, "audio:120", 12.0, 120.0)
        val exo = FakeExoPlayer()
        val openBooks = OpenBooks()
        val progress = ProgressRepository(database, LocalClock { 1_700_000_000_000L }, openBooks)
        val syncs = intArrayOf(0)
        val controller =
            AudioPlayerController(
                context = context,
                scope = scope,
                library = LibraryRepository(database),
                audio = AudioRepository(database, LocalClock { 1_700_000_000_000L }),
                progress = progress,
                preferences = preferences,
                tokenProvider = { "token" },
                originProvider = { "https://nostos.test" },
                okHttpClient = OkHttpClient(),
                onSyncNeeded = { syncs[0] += 1 },
                nowMillis = { 1_700_000_000_000L },
                createPlayer = { exo.proxy },
            )
        return Harness(controller, exo, progress, database, syncs)
    }

    private fun TestScope.awaitLoaded(controller: AudioPlayerController) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            runCurrent()
            val state = controller.state.value
            if (state.loaded || state.error) break
            Thread.sleep(10)
        }
        runCurrent()
        assertFalse("controller failed to load", controller.state.value.error)
        assertTrue("controller did not finish loading", controller.state.value.loaded)
    }

    private suspend fun TestScope.awaitUntil(condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            runCurrent()
            if (condition()) return
            Thread.sleep(10)
        }
        runCurrent()
        assertTrue("condition was not reached", condition())
    }

    @Test
    fun stopDuringLookupWritesNoProgressOrOutboxAndClearsLookup() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertTrue(h.controller.state.value.lookup.isActive)
            assertEquals(0L, progressOutboxCount(h.db, BOOK_ID))

            h.exo.currentPositionMs = 150_000L
            h.controller.stop()
            runCurrent()

            assertFalse(h.controller.state.value.lookup.isActive)
            val saved = h.progress.get(BOOK_ID)!!
            assertEquals("audio:120", saved.locator)
            assertEquals(120.0, saved.positionSeconds ?: 0.0, 0.001)
            assertEquals("stop during lookup queues no PROGRESS outbox row", 0L, progressOutboxCount(h.db, BOOK_ID))
        }

    @Test
    fun theSyncedSpeedWinsOverAnOlderOneOnThisPhone() =
        runTest(mainDispatcherRule.dispatcher) {
            val preferences = FakePlaybackPreferences().apply { speeds[BOOK_ID] = 1.25f }
            val h = createHarness(backgroundScope, preferences = preferences)
            h.progress.saveAudio(BOOK_ID, 120.0, 1000.0, playbackRate = 1.15f.toDouble())
            assertEquals(1.15, h.progress.get(BOOK_ID)?.playbackRate)

            h.controller.openBook(BOOK_ID, null, LookupIntent.Continue)
            awaitLoaded(h.controller)
            assertEquals(1.15f, h.controller.state.value.playbackRate)
        }

    @Test
    fun aBookWithoutItsOwnSpeedOpensAtTheLastChosenOne() =
        runTest(mainDispatcherRule.dispatcher) {
            val preferences = FakePlaybackPreferences().apply { lastChosen = 1.15f }
            val h = createHarness(backgroundScope, preferences = preferences)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Continue)
            awaitLoaded(h.controller)
            assertEquals(1.15f, h.controller.state.value.playbackRate)

            h.controller.setSpeed(1.3f)
            assertEquals(1.3f, preferences.lastChosen)
            assertEquals(1.3f, preferences.speedFor(BOOK_ID))
        }

    @Test
    fun aSkipLengthChosenInSettingsReachesTheOpenPlayer() =
        runTest(mainDispatcherRule.dispatcher) {
            val preferences = FakePlaybackPreferences()
            val h = createHarness(backgroundScope, preferences = preferences)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Continue)
            awaitLoaded(h.controller)

            preferences.setSkipBackwardSeconds(10)
            preferences.setSkipForwardSeconds(45)
            runCurrent()
            assertEquals(10, h.controller.state.value.skipBackwardSeconds)
            assertEquals(45, h.controller.state.value.skipForwardSeconds)
        }

    @Test
    fun aBookHeardToItsEndStartsAgainFromTheBeginning() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            seedProgress(h.db, BOOK_ID, "audio:999", 99.9, 999.0)
            h.controller.playBook(BOOK_ID, null)
            awaitLoaded(h.controller)
            assertEquals(0L, h.exo.currentPositionMs)
            assertEquals(0.0, h.controller.state.value.positionSeconds, 0.001)

            h.exo.currentPositionMs = 1_000_000L
            h.exo.isPlaying = false
            h.exo.playbackState = Player.STATE_ENDED
            h.controller.togglePlayPause()
            assertEquals(
                0L,
                h.exo.seekCalls
                    .last()
                    .second,
            )
            assertTrue(h.exo.isPlaying)
        }

    @Test
    fun tryAgainAfterALostConnectionPreparesThePlayerAgain() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.playBook(BOOK_ID, null)
            awaitLoaded(h.controller)
            val prepared = h.exo.prepareCalls

            h.exo.isPlaying = false
            h.exo.playbackState = Player.STATE_IDLE
            val lost = PlaybackException("lost", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            h.exo.listeners.forEach { it.onPlayerError(lost) }
            assertTrue(h.controller.state.value.error)

            h.controller.playBook(BOOK_ID, null)
            assertEquals(prepared + 1, h.exo.prepareCalls)
            assertTrue(h.exo.isPlaying)
            assertFalse(h.controller.state.value.error)
        }

    @Test
    fun sameBookLookupActivatesLookupBeforeSeekingWithoutPersisting() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertEquals(0L, progressOutboxCount(h.db, BOOK_ID))

            h.controller.openBook(BOOK_ID, startSeconds = 300.0, lookupIntent = LookupIntent.Lookup)
            awaitUntil {
                h.exo.seekCalls
                    .lastOrNull()
                    ?.second == 300_000L
            }

            assertTrue(h.controller.state.value.lookup.isActive)
            assertEquals(
                120.0,
                h.controller.state.value.lookup.active
                    ?.savedPlace
                    ?.positionSeconds ?: 0.0,
                0.001,
            )
            assertEquals(300.0, h.controller.state.value.positionSeconds, 0.001)
            assertEquals(
                300_000L,
                h.exo.seekCalls
                    .last()
                    .second,
            )
            assertEquals("audio:120", h.progress.get(BOOK_ID)!!.locator)
            assertEquals(0L, progressOutboxCount(h.db, BOOK_ID))

            h.controller.seekTo(250.0, persist = false)
            h.controller.seekTo(260.0)
            runCurrent()
            assertEquals("audio:120", h.progress.get(BOOK_ID)!!.locator)
            assertEquals(0L, progressOutboxCount(h.db, BOOK_ID))
        }

    @Test
    fun sameBookContinueClearsActiveLookupAndResumesSaving() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertTrue(h.controller.state.value.lookup.isActive)

            h.controller.openBook(BOOK_ID, null, LookupIntent.Continue)
            awaitUntil { !h.controller.state.value.lookup.isActive }
            assertFalse(h.controller.state.value.lookup.isActive)

            h.exo.currentPositionMs = 200_000L
            h.controller.seekTo(200.0)
            awaitUntil { h.progress.get(BOOK_ID)?.locator == "audio:200" }
            val saved = h.progress.get(BOOK_ID)!!
            assertEquals("audio:200", saved.locator)
            assertEquals(200.0, saved.positionSeconds ?: 0.0, 0.001)
            assertTrue(progressOutboxCount(h.db, BOOK_ID) > 0L)
        }

    @Test
    fun lookupUndoOnANotStartedAudiobookRestoresStartAndUnreadStatus() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope, seedSavedProgress = false, bookReadingStatus = "unread")
            h.controller.openBook(BOOK_ID, null, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertEquals(
                page.nostos.shared.lookup.LookupEntryStatus.NotStarted,
                h.controller.state.value.lookup.active
                    ?.status,
            )

            h.controller.lookupReadFromHere()
            awaitUntil { h.progress.get(BOOK_ID)?.readingStatus == page.nostos.shared.repository.ReadingStatus.Reading }
            h.controller.lookupUndo()
            awaitUntil {
                val restored = h.progress.get(BOOK_ID)
                restored == null ||
                    (
                        restored.readingStatus == page.nostos.shared.repository.ReadingStatus.Unread &&
                            restored.locator.isEmpty()
                    )
            }
            val restored = h.progress.get(BOOK_ID)
            assertEquals(page.nostos.shared.repository.ReadingStatus.Unread, restored?.readingStatus)
            assertEquals("", restored?.locator.orEmpty())
            assertEquals(0.0, restored?.percent ?: 0.0, 0.0001)
            assertEquals(0.0, h.controller.state.value.positionSeconds, 0.001)
        }

    @Test
    fun refreshLookupOnContinueClearsAnActiveLookup() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, null, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertTrue(h.controller.state.value.lookup.isActive)

            h.controller.refreshLookup()
            awaitUntil { !h.controller.state.value.lookup.isActive }
            assertFalse(h.controller.state.value.lookup.isActive)
        }

    @Test
    fun refreshLookupAfterStopDuringLookupAllowsSubsequentSeekSave() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, 420.0, LookupIntent.Lookup)
            awaitLoaded(h.controller)
            assertTrue(h.controller.state.value.lookup.isActive)

            h.controller.stop()
            runCurrent()
            assertEquals(120.0, h.progress.get(BOOK_ID)?.positionSeconds ?: 0.0, 0.001)

            // Normal Continue open refreshes lookup and clears stoppingFromLookup so saves resume.
            h.controller.refreshLookup()
            awaitUntil { !h.controller.state.value.lookup.isActive }
            h.controller.seekTo(240.0)
            awaitUntil { (h.progress.get(BOOK_ID)?.positionSeconds ?: 0.0) == 240.0 }
            assertEquals(240.0, h.progress.get(BOOK_ID)?.positionSeconds ?: 0.0, 0.001)
        }

    @Test
    fun closeSavesThePlaceAndUnloadsTheBook() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.playBook(BOOK_ID, null)
            awaitLoaded(h.controller)
            assertTrue(h.progress.openBooks.isOpen(BOOK_ID))

            h.exo.currentPositionMs = 300_000L
            h.controller.close()
            assertFalse(h.exo.isPlaying)
            assertEquals(0, h.exo.mediaItemCount)
            assertEquals(null, h.controller.state.value.bookId)
            assertFalse(h.controller.state.value.loaded)
            assertFalse(h.progress.openBooks.isOpen(BOOK_ID))

            awaitUntil { h.progress.get(BOOK_ID)?.positionSeconds == 300.0 }
            runCurrent()
            assertEquals(ReadingStatus.Reading, h.progress.get(BOOK_ID)?.readingStatus)

            // Listen on the book page continues from the saved place.
            h.controller.playBook(BOOK_ID, null)
            awaitLoaded(h.controller)
            assertEquals(300_000L, h.exo.currentPositionMs)
            assertTrue(h.exo.isPlaying)
        }

    @Test
    fun closeDuringLookupKeepsTheSavedPlace() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = createHarness(backgroundScope)
            h.controller.openBook(BOOK_ID, 420.0, LookupIntent.Lookup)
            awaitLoaded(h.controller)

            h.controller.close()
            runCurrent()

            assertEquals(null, h.controller.state.value.bookId)
            assertEquals("audio:120", h.progress.get(BOOK_ID)!!.locator)
            assertEquals(0L, progressOutboxCount(h.db, BOOK_ID))
        }

    companion object {
        private const val BOOK_ID = "019b6f3e-4444-7000-8000-000000000771"
    }
}
