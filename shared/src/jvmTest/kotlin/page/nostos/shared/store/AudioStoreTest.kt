package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.AudioChapterDto
import page.nostos.shared.protocol.AudioTrackDto
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.AudioTrack
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.EditionHandoff
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.LocalTrackInfo
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.support.newInMemoryDatabase
import page.nostos.shared.sync.SyncResult
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioStoreTest {
    @Test
    fun migrationFromVersion3AddsAudioColumnsAndTrackTable(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v3")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val v3 = MigrationTestSupport.exportedSchema(3).readText()
            val driver =
                androidx.sqlite.driver.bundled
                    .BundledSQLiteDriver()
            val connection = driver.open(path)
            try {
                val root =
                    (
                        kotlinx.serialization.json.Json
                            .parseToJsonElement(v3) as kotlinx.serialization.json.JsonObject
                    ).getValue("database") as kotlinx.serialization.json.JsonObject
                for (element in root.getValue("entities") as kotlinx.serialization.json.JsonArray) {
                    val entity = element as kotlinx.serialization.json.JsonObject
                    val table = (entity.getValue("tableName") as kotlinx.serialization.json.JsonPrimitive).content
                    val createSql =
                        (entity.getValue("createSql") as kotlinx.serialization.json.JsonPrimitive)
                            .content
                            .replace("\${TABLE_NAME}", table)
                    connection.prepare(createSql).use { it.step() }
                    (entity["indices"] as? kotlinx.serialization.json.JsonArray)?.forEach { index ->
                        val indexObject = index as kotlinx.serialization.json.JsonObject
                        val sql =
                            (indexObject.getValue("createSql") as kotlinx.serialization.json.JsonPrimitive)
                                .content
                                .replace("\${TABLE_NAME}", table)
                        connection.prepare(sql).use { it.step() }
                    }
                }
                for (element in root.getValue("setupQueries") as kotlinx.serialization.json.JsonArray) {
                    connection.prepare((element as kotlinx.serialization.json.JsonPrimitive).content).use { it.step() }
                }
                connection
                    .prepare(
                        "INSERT INTO books (id, workId, type, title, hasFile, rating, favourite, readingStatus, " +
                            "progressPercent, addedAtMillis) VALUES ('old-audio', 'work-a', 'audiobook', 'Old Audio', 1, 0, 0, 'unread', 0, 1)",
                    ).use { it.step() }
                connection.prepare("PRAGMA user_version = 3").use { it.step() }
            } finally {
                connection.close()
            }

            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            val book = migrated.bookDao().get("old-audio")
            assertEquals("Old Audio", book?.title)
            assertNull(book?.tracksJson)
            assertTrue(migrated.localTrackDao().getForBook("old-audio").isEmpty())
            migrated.close()
            directory.deleteRecursively()
        }

    @Test
    fun libraryPersistsAudiobookMetadataTracksAndChapters(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000701"
            server.addBook(
                FakeBook(
                    id = bookId,
                    type = "audiobook",
                    title = "Audio Book",
                    format = "m4b",
                    hasFile = true,
                    mediaType = "audiobook",
                    durationSeconds = 1200.0,
                    tracks =
                        listOf(
                            AudioTrackDto(
                                index = 1,
                                title = "Part 1",
                                durationSeconds = 600.0,
                                startOffsetSeconds = 0.0,
                                sizeBytes = 1000,
                                mimeType = "audio/mpeg",
                                etag = "\"t1\"",
                            ),
                            AudioTrackDto(
                                index = 2,
                                title = "Part 2",
                                durationSeconds = 600.0,
                                startOffsetSeconds = 600.0,
                                sizeBytes = 1000,
                                mimeType = "audio/mpeg",
                                etag = "\"t2\"",
                            ),
                        ),
                    chapters =
                        listOf(
                            AudioChapterDto("Chapter 1", 0.0, 300.0),
                            AudioChapterDto("Chapter 2", 300.0, 600.0),
                        ),
                ),
            )
            server.setBookFile(bookId, ByteArray(10) { 1 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val book = device.library.book(bookId)
            assertNotNull(book)
            assertEquals("audiobook", book.mediaType)
            assertEquals(1200.0, book.durationSeconds)
            assertEquals(2, book.tracks.size)
            assertEquals("Part 2", book.tracks[1].title)
            assertEquals(600.0, book.tracks[1].startOffsetSeconds)
            assertEquals(2, book.chapters.size)
            assertEquals(300.0, book.chapters[0].endSeconds)
            assertEquals(BookType.Audiobook, book.type)
            device.close()
        }

    @Test
    fun audioProgressAndPlaybackRateSyncBothWays(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000702"
            server.addBook(FakeBook(id = bookId, type = "audiobook", title = "Playhead", format = "m4b", hasFile = true))
            server.setBookFile(bookId, ByteArray(10) { 2 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.saveAudio(bookId, 450.5, 1000.0, ReadingStatus.Reading, 1.25)
            val local = device.progress.get(bookId)!!
            assertEquals(450.5, local.positionSeconds)
            assertEquals(1.25, local.playbackRate)
            assertEquals(45.05, local.percent, 0.0001)
            assertEquals("audio:450.5", local.locator)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val remote = server.progressOf(bookId)
            assertNotNull(remote)
            assertEquals("450.5", remote.locator)
            assertEquals(1.25, remote.playbackRate)
            assertEquals(45, remote.percent)

            // A position saved on the web comes back with position seconds and speed.
            clock.advance(5000)
            server.setServerProgress(
                bookId,
                "750",
                75,
                clock.nowMillis(),
                "reading",
                positionSeconds = 750.0,
                playbackRate = 1.5,
            )
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val pulled = device.progress.get(bookId)!!
            assertEquals(750.0, pulled.positionSeconds)
            assertEquals(1.5, pulled.playbackRate)
            assertEquals(75.0, pulled.percent)
            device.close()
        }

    @Test
    fun clipsSaveEditBoundsAndSyncWithAudioAnchorFields(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000703"
            server.addBook(FakeBook(id = bookId, type = "audiobook", title = "Clips", format = "m4b", hasFile = true))
            server.setBookFile(bookId, ByteArray(10) { 3 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            val bounds = AudioPlaybackMath.clipBounds(300.0)
            val clipId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        kind = page.nostos.shared.repository.AnnotationKind.Passage,
                        content = "Keep this about [[Attention]]",
                        sourceAnchorKind = AudioAnchorKind.CLIP,
                        clipStartSeconds = bounds.first,
                        clipEndSeconds = bounds.second,
                    ),
                )
            val saved = device.annotations.get(clipId)!!
            assertEquals(270.0, saved.clipStartSeconds)
            assertEquals(300.0, saved.clipEndSeconds)
            assertEquals("270", saved.sourceAnchorValue)
            assertEquals("300", saved.passageEnd)
            assertTrue(saved.isAudioClip)
            assertEquals(page.nostos.shared.repository.PlacedState.Placed, saved.placedState)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val remote = server.notesSnapshot().single()
            assertEquals("audio_timestamp", remote.sourceAnchorKind)
            assertEquals("passage", remote.kind)
            assertEquals(270.0, remote.clipStartSeconds)
            assertEquals(300.0, remote.clipEndSeconds)

            // Editing the note and trimming the bounds keeps the anchor and queues sync.
            clock.advance(2000)
            assertTrue(device.annotations.updateClip(clipId, 275.0, 295.0, "Trimmed [[Memory]]"))
            val edited = device.annotations.get(clipId)!!
            assertEquals(275.0, edited.clipStartSeconds)
            assertEquals(295.0, edited.clipEndSeconds)
            assertEquals("275", edited.sourceAnchorValue)
            assertEquals("295", edited.passageEnd)
            assertEquals("Trimmed [[Memory]]", edited.content)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val remoteEdited = server.notesSnapshot().single()
            assertEquals(275.0, remoteEdited.clipStartSeconds)
            assertEquals(295.0, remoteEdited.clipEndSeconds)
            assertTrue(remoteEdited.content.startsWith("Trimmed [[Memory]]"))
            device.close()
        }

    @Test
    fun plainAudioTimestampNoteSavesWithoutClipBoundsAndSyncsAsATimestamp() =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000705"
            server.addBook(FakeBook(id = bookId, type = "audiobook", title = "Notes", format = "m4b", hasFile = true))
            server.setBookFile(bookId, ByteArray(10) { 4 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            val noteId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        kind = page.nostos.shared.repository.AnnotationKind.Note,
                        content = "Remember this at 6:40",
                        cfiRange = "400",
                        sourceAnchorKind = AudioAnchorKind.TIMESTAMP,
                        sourceAnchorValue = "400",
                    ),
                )
            val saved = device.annotations.get(noteId)!!
            assertEquals("400", saved.sourceAnchorValue)
            assertEquals(AudioAnchorKind.TIMESTAMP, saved.sourceAnchorKind)
            assertNull(saved.clipStartSeconds)
            assertNull(saved.clipEndSeconds)
            assertFalse(saved.isAudioClip)
            assertEquals("note", saved.kind.wire)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val remote = server.notesSnapshot().single()
            assertEquals("audio_timestamp", remote.sourceAnchorKind)
            assertEquals("400", remote.sourceAnchorValue)
            assertNull(remote.clipStartSeconds)
            assertNull(remote.clipEndSeconds)
            assertEquals("note", remote.kind)
            device.close()
        }

    @Test
    fun localTracksResolveDownloadedFilesAndAuthenticatedStreamUrls(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val audio = AudioRepository(db)
            val book =
                page.nostos.shared.repository.Book(
                    id = "019b6f3e-4444-7000-8000-000000000704",
                    workId = "work-704",
                    type = BookType.Audiobook,
                    title = "Streaming",
                    author = "A",
                    subtitle = null,
                    series = null,
                    volume = null,
                    language = null,
                    published = null,
                    description = null,
                    format = "mp3",
                    hasFile = true,
                    coverVersion = null,
                    rating = 0,
                    favourite = false,
                    readingStatus = ReadingStatus.Unread,
                    progressPercent = 0.0,
                    location = null,
                    lastReadAtMillis = null,
                    finishedAtMillis = null,
                    duration = null,
                    narrator = null,
                    durationSeconds = 100.0,
                    tracks =
                        listOf(
                            AudioTrack(index = 1, title = "One", durationSeconds = 50.0, startOffsetSeconds = 0.0),
                            AudioTrack(index = 2, title = "Two", durationSeconds = 50.0, startOffsetSeconds = 50.0),
                        ),
                )
            val remote = audio.resolveSource("https://nostos.test/", "secret", book, book.tracks[0])
            assertIs<page.nostos.shared.repository.AudioPlaybackSource.Remote>(remote)
            assertEquals("https://nostos.test/mobile/v1/books/${book.id}/tracks/1", remote.url)
            assertEquals("Bearer secret", remote.headers["Authorization"])

            audio.saveTrack(
                LocalTrackInfo(
                    bookId = book.id,
                    trackIndex = 1,
                    state = LocalFileState.Done,
                    localPath = "/data/track1.mp3",
                    bytes = 10,
                    updatedAtMillis = 1,
                ),
            )
            val local = audio.resolveSource("https://nostos.test", "secret", book, book.tracks[0])
            assertIs<page.nostos.shared.repository.AudioPlaybackSource.Local>(local)
            assertEquals("/data/track1.mp3", local.path)
            assertEquals(1, audio.observeTracks(book.id).first().size)
            // The second track still streams.
            assertIs<page.nostos.shared.repository.AudioPlaybackSource.Remote>(
                audio.resolveSource("https://nostos.test", "secret", book, book.tracks[1]),
            )
            db.close()
        }

    @Test
    fun singleFileAudiobookUsesFileRouteAndSyntheticTrack(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val audio = AudioRepository(db)
            val book =
                page.nostos.shared.repository.Book(
                    id = "019b6f3e-4444-7000-8000-000000000705",
                    workId = "work-705",
                    type = BookType.Audiobook,
                    title = "Single File",
                    author = "A",
                    subtitle = null,
                    series = null,
                    volume = null,
                    language = null,
                    published = null,
                    description = null,
                    format = "m4b",
                    hasFile = true,
                    coverVersion = null,
                    rating = 0,
                    favourite = false,
                    readingStatus = ReadingStatus.Unread,
                    progressPercent = 0.0,
                    location = null,
                    lastReadAtMillis = null,
                    finishedAtMillis = null,
                    duration = "01:00:00",
                    narrator = null,
                )
            assertEquals(3600.0, book.totalDurationSeconds)
            assertEquals(1, book.playableTracks.size)
            assertTrue(book.playableTracks.single().singleFile)
            val source = audio.resolveSource("https://nostos.test", "tok", book, book.playableTracks.single())
            assertIs<page.nostos.shared.repository.AudioPlaybackSource.Remote>(source)
            assertEquals("https://nostos.test/mobile/v1/books/${book.id}/file", source.url)
            db.close()
        }

    @Test
    fun editionHandoffMapsPercentToSecondsAndBack() {
        assertEquals(450.0, EditionHandoff.ebookPercentToAudioSeconds(45.0, 1000.0))
        assertEquals(60.0, EditionHandoff.audioSecondsToEbookPercent(300.0, 500.0))
        assertNull(EditionHandoff.ebookPercentToAudioSeconds(50.0, null))
        assertNull(EditionHandoff.audioSecondsToEbookPercent(50.0, 0.0))
        val toAudio = EditionHandoff.toAudiobook("audio-id", 25.0, 3600.0)
        assertEquals(900.0, toAudio.positionSeconds)
        assertEquals("audio:900", toAudio.locator)
        assertEquals(25.0, toAudio.percent)
        val toEbook = EditionHandoff.toEbook("ebook-id", 900.0, 3600.0)
        assertEquals(25.0, toEbook.percent)
        assertEquals("", toEbook.locator)
        assertEquals(BookType.Ebook, toEbook.targetType)
    }

    @Test
    fun playbackMathLocatesTracksChaptersSpeedAndSmartRewind() {
        val tracks =
            listOf(
                AudioTrack(index = 1, durationSeconds = 100.0, startOffsetSeconds = 0.0),
                AudioTrack(index = 2, durationSeconds = 200.0, startOffsetSeconds = 100.0),
            )
        val located = AudioPlaybackMath.locate(tracks, 130.0)
        assertNotNull(located)
        assertEquals(1, located.listIndex)
        assertEquals(30.0, located.positionInTrackSeconds)
        assertEquals(130.0, located.absoluteSeconds)
        assertEquals(130.0, AudioPlaybackMath.absoluteSeconds(tracks, 1, 30.0))

        val chapters =
            listOf(
                AudioChapter("One", 0.0, 40.0),
                AudioChapter("Two", 40.0, 80.0),
            )
        assertEquals(0, AudioPlaybackMath.chapterIndexAt(chapters, 10.0))
        assertEquals(1, AudioPlaybackMath.chapterIndexAt(chapters, 55.0))
        assertEquals(40.0, AudioPlaybackMath.chapterEndSeconds(chapters, 0, 100.0))
        assertEquals(80.0, AudioPlaybackMath.chapterEndSeconds(chapters, 1, 100.0))

        assertEquals(1.15f, AudioPlaybackMath.clampSpeed(1.15f))
        assertEquals(1.15f, AudioPlaybackMath.clampSpeed(1.16f))
        assertEquals(1.0f, AudioPlaybackMath.clampSpeed(Float.NaN))
        assertEquals(1.15f, AudioPlaybackMath.nudgeSpeed(1.1f, 1))
        assertEquals(1.1f, AudioPlaybackMath.nudgeSpeed(1.15f, -1))
        assertEquals(3.0f, AudioPlaybackMath.nudgeSpeed(3.0f, 1))
        assertEquals(0.5f, AudioPlaybackMath.nudgeSpeed(0.5f, -1))
        var walked = 0.5f
        val labels = mutableListOf<String>()
        while (walked < 3.0f) {
            labels += AudioPlaybackMath.formatSpeed(walked)
            walked = AudioPlaybackMath.nudgeSpeed(walked, 1)
        }
        assertEquals(50, labels.toSet().size)
        assertTrue(labels.all { it.length <= 4 }, labels.toString())
        assertTrue("1.15" in labels)
        assertEquals(3.0f, AudioPlaybackMath.clampSpeed(9f))
        assertEquals(0.5f, AudioPlaybackMath.clampSpeed(0.1f))
        assertEquals(0.0, AudioPlaybackMath.smartRewindSeconds(5_000))
        assertEquals(3.0, AudioPlaybackMath.smartRewindSeconds(30_000))
        assertEquals(10.0, AudioPlaybackMath.smartRewindSeconds(180_000))
        assertEquals(15.0, AudioPlaybackMath.smartRewindSeconds(900_000))

        val bounds = AudioPlaybackMath.clipBounds(20.0)
        assertEquals(0.0, bounds.first)
        assertEquals(20.0, bounds.second)
        assertEquals("1:05:00", AudioPlaybackMath.formatTime(3900.0))
        assertEquals("2:05", AudioPlaybackMath.formatTime(125.0))
        assertFalse(AudioPlaybackMath.clipBounds(100.0).second <= 0.0)
    }

    @Test
    fun siblingEditionLookupAndHandoffUseSharedWorkId(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val workId = "019b6f3e-5555-7000-8000-000000000790"
            val ebookId = "019b6f3e-4444-7000-8000-000000000791"
            val audioId = "019b6f3e-4444-7000-8000-000000000792"
            server.addBook(FakeBook(id = ebookId, workId = workId, title = "Same Work", format = "epub"))
            server.addBook(
                FakeBook(
                    id = audioId,
                    workId = workId,
                    type = "audiobook",
                    title = "Same Work Audio",
                    format = "m4b",
                    durationSeconds = 1000.0,
                ),
            )
            server.setBookFile(ebookId, ByteArray(10) { 1 })
            server.setBookFile(audioId, ByteArray(10) { 2 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            assertEquals(audioId, device.library.siblingEdition(ebookId, BookType.Audiobook)?.id)
            assertEquals(ebookId, device.library.siblingEdition(audioId, BookType.Ebook)?.id)
            assertNull(device.library.siblingEdition(ebookId, BookType.Physical))

            device.progress.saveAudio(audioId, 250.0, 1000.0, ReadingStatus.Reading, 1.5)
            val audioState = device.progress.get(audioId)!!
            val toEbook =
                EditionHandoff.toEbook(
                    targetBookId = ebookId,
                    audioSeconds = audioState.positionSeconds,
                    audioDurationSeconds = 1000.0,
                )
            assertEquals(25.0, toEbook.percent)
            val toAudio =
                EditionHandoff.toAudiobook(
                    targetBookId = audioId,
                    ebookPercent = toEbook.percent,
                    audiobookDurationSeconds = 1000.0,
                )
            assertEquals(250.0, toAudio.positionSeconds)
            device.close()
        }
}
