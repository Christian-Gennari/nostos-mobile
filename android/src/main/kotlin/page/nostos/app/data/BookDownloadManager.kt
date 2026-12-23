package page.nostos.app.data

import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.LocalTrackInfo
import page.nostos.shared.util.LocalClock
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The result of one download attempt. */
sealed interface DownloadOutcome {
    data object Done : DownloadOutcome

    data object Paused : DownloadOutcome

    data object Cancelled : DownloadOutcome

    data object WaitingWifi : DownloadOutcome

    data class Failed(
        val reason: String,
    ) : DownloadOutcome
}

/** The stop requested for an active download job. */
private enum class DesiredStop {
    Pause,
    Cancel,
    Close,
}

/**
 * The persistent download manager: one queue row per book in `local_files`,
 * HTTP Range resume through a `.part` file, Wi-Fi-only waiting, disk space
 * checks and atomic replacement of changed server files.
 *
 * It never touches annotations, reading progress or the outbox. Removing a
 * download deletes only its book file and its `local_files` row.
 */
class BookDownloadManager(
    private val scope: CoroutineScope,
    private val repository: LibraryRepository,
    private val audioRepository: AudioRepository,
    private val apiProvider: () -> NostosApi?,
    private val booksDirectory: File,
    private val clock: LocalClock,
    private val diskSpaceChecker: DiskSpaceChecker,
    private val networkChecker: DownloadNetworkChecker,
    private val preferences: DownloadPreferences,
    private val scheduler: DownloadWorkScheduler,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val activeJobs = mutableMapOf<String, Job>()
    private val desiredStops = mutableMapOf<String, DesiredStop>()
    private val mutexes = mutableMapOf<String, Mutex>()

    @Volatile
    private var closed = false

    private fun mutexFor(bookId: String): Mutex =
        synchronized(lock) {
            mutexes.getOrPut(bookId) { Mutex() }
        }

    private fun partFile(bookId: String): File = File(booksDirectory, "$bookId.part")

    /** Starts one download; a second tap while it runs returns the same job. */
    fun requestDownload(
        bookId: String,
        allowMetered: Boolean = false,
    ): Job =
        synchronized(lock) {
            if (closed) return scope.launch { }
            val active = activeJobs[bookId]
            if (active?.isActive == true) return active
            desiredStops.remove(bookId)
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    val self = coroutineContext[Job]
                    try {
                        withContext(ioDispatcher) {
                            processBook(bookId, allowMetered = allowMetered, scheduleOnWait = true)
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        // processBook records every expected failure on the row.
                    } finally {
                        synchronized(lock) {
                            if (activeJobs[bookId] === self) activeJobs.remove(bookId)
                        }
                    }
                }
            activeJobs[bookId] = job
            job.start()
            job
        }

    /** Starts every book file in a collection and its nested collections. */
    fun requestCollection(
        collectionId: String,
        allowMetered: Boolean = false,
    ): Job =
        scope.launch {
            val bookIds = repository.bookIdsForCollection(collectionId)
            bookIds.map { bookId -> requestDownload(bookId, allowMetered) }.joinAll()
        }

    /** Pauses a download, keeping its `.part` bytes for an HTTP Range resume. */
    suspend fun pause(bookId: String) {
        val job =
            synchronized(lock) {
                desiredStops[bookId] = DesiredStop.Pause
                activeJobs[bookId]?.also { it.cancel() }
            }
        scheduler.cancel(bookId)
        job?.join()
        val row = repository.localFile(bookId) ?: return
        if (row.state == LocalFileState.Done) return
        val part = partFile(bookId).takeIf { it.isFile }
        withContext(NonCancellable + ioDispatcher) {
            repository.saveLocalFile(
                row.copy(
                    state = LocalFileState.Paused,
                    bytes = part?.length() ?: row.bytes,
                    localPath = row.localPath,
                    failureReason = null,
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = part?.absolutePath,
                ),
            )
        }
        synchronized(lock) {
            desiredStops.remove(bookId)
            if (activeJobs[bookId]?.isActive != true) activeJobs.remove(bookId)
        }
    }

    /** Cancels a download and removes its partial file. */
    suspend fun cancel(bookId: String) {
        val job =
            synchronized(lock) {
                desiredStops[bookId] = DesiredStop.Cancel
                activeJobs.remove(bookId)?.also { it.cancel() }
            }
        scheduler.cancel(bookId)
        job?.join()
        val row = repository.localFile(bookId)
        if (row?.state == LocalFileState.Done) {
            synchronized(lock) { desiredStops.remove(bookId) }
            return
        }
        runCatching { partFile(bookId).delete() }
        runCatching {
            booksDirectory.listFiles()?.forEach { file ->
                if (file.name.startsWith("$bookId.track") && file.name.endsWith(".part")) {
                    file.delete()
                }
            }
        }
        if (row != null) {
            val keptFile = row.localPath?.let { File(it) }?.takeIf { it.isFile }
            if (keptFile != null) {
                repository.saveLocalFile(
                    row.copy(
                        state = LocalFileState.Done,
                        bytes = keptFile.length(),
                        totalBytes = keptFile.length(),
                        partialPath = null,
                        needsRefresh = false,
                        failureReason = null,
                        updatedAtMillis = clock.nowMillis(),
                    ),
                )
            } else {
                if (row.state != LocalFileState.Done) {
                    runCatching {
                        booksDirectory.listFiles()?.forEach { file ->
                            if (file.name.startsWith("$bookId.track")) file.delete()
                        }
                    }
                }
                repository.deleteLocalFile(bookId)
            }
        }
        synchronized(lock) { desiredStops.remove(bookId) }
    }

    /**
     * Removes a downloaded book file and its queue row. Book metadata, notes
     * and reading progress stay untouched.
     */
    suspend fun remove(bookId: String) {
        val job =
            synchronized(lock) {
                desiredStops[bookId] = DesiredStop.Cancel
                activeJobs.remove(bookId)?.also { it.cancel() }
            }
        scheduler.cancel(bookId)
        job?.join()
        runCatching {
            booksDirectory.listFiles()?.forEach { file ->
                if (file.name == "$bookId.part" || file.name.startsWith("$bookId.")) {
                    file.delete()
                }
            }
        }
        repository.deleteLocalFile(bookId)
        synchronized(lock) { desiredStops.remove(bookId) }
    }

    suspend fun removeCollection(collectionId: String) {
        repository.bookIdsForCollection(collectionId).forEach { bookId -> remove(bookId) }
    }

    suspend fun removeAll() {
        repository.allLocalFiles().forEach { file -> remove(file.bookId) }
    }

    /**
     * Recovers on app start: running rows go back to queued and resume from
     * their `.part` file; waiting Wi-Fi rows stay waiting until the network fits.
     */
    suspend fun recover() {
        if (closed) return
        repository.requeueInterruptedDownloads(clock.nowMillis())
        audioRepository.requeueInterrupted(clock.nowMillis())
        val files = repository.allLocalFiles()
        for (file in files) {
            when (file.state) {
                LocalFileState.Queued,
                LocalFileState.WaitingWifi,
                -> {
                    requestDownload(file.bookId)
                }

                else -> {}
            }
        }
        scheduleRefreshes()
    }

    /** Queues every downloaded file that sync marked for a refresh. */
    suspend fun scheduleRefreshes() {
        if (closed) return
        val files = repository.allLocalFiles()
        for (file in files) {
            if (file.state == LocalFileState.Done && file.needsRefresh) {
                requestDownload(file.bookId)
            }
        }
    }

    /** Starts waiting and queued downloads when an unmetered network returns. */
    fun onNetworkAvailable() {
        if (closed) return
        scope.launch {
            if (preferences.wifiOnly.value && networkChecker.isMetered()) return@launch
            val files = repository.allLocalFiles()
            for (file in files) {
                if (file.state == LocalFileState.WaitingWifi || file.state == LocalFileState.Queued) {
                    requestDownload(file.bookId)
                }
            }
        }
    }

    /** Called when the Wi-Fi-only preference changes. Turning it off starts waiting rows. */
    fun onWifiOnlyChanged(enabled: Boolean) {
        if (!enabled) onNetworkAvailable()
    }

    /** Runs one download inside the WorkManager worker process. */
    suspend fun runWorker(bookId: String): DownloadOutcome {
        if (closed) return DownloadOutcome.Cancelled
        return processBook(bookId, allowMetered = false, scheduleOnWait = false)
    }

    /** Runs one download now and waits, for callers that need the final state. */
    suspend fun downloadNow(bookId: String): Boolean {
        if (closed) return false
        val outcome = processBook(bookId, allowMetered = false, scheduleOnWait = true)
        return outcome is DownloadOutcome.Done
    }

    /** Stops active jobs without changing rows; used before unpair or a new server. */
    fun close() {
        closed = true
        val jobs =
            synchronized(lock) {
                activeJobs.keys.forEach { bookId -> desiredStops[bookId] = DesiredStop.Close }
                val list = activeJobs.values.toList()
                activeJobs.clear()
                list
            }
        jobs.forEach { it.cancel() }
    }

    private suspend fun processBook(
        bookId: String,
        allowMetered: Boolean,
        scheduleOnWait: Boolean,
    ): DownloadOutcome =
        mutexFor(bookId).withLock {
            withContext(ioDispatcher) {
                doProcessBook(bookId, allowMetered, scheduleOnWait)
            }
        }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private suspend fun doProcessBook(
        bookId: String,
        allowMetered: Boolean,
        scheduleOnWait: Boolean,
    ): DownloadOutcome {
        if (closed) return DownloadOutcome.Cancelled
        val api = apiProvider() ?: return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        val detail = repository.observeBookDetail(bookId).first() ?: return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        val book = detail.book
        if (!book.hasFile) return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        if (book.type == BookType.Audiobook && book.tracks.isNotEmpty()) {
            return processAudiobookTracks(bookId, book, allowMetered, scheduleOnWait)
        }
        val fileName = safeBookFileName(bookId, book.format) ?: return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        val directory = booksDirectory.apply { mkdirs() }
        val target = File(directory, fileName)
        val part = File(directory, "$bookId.part")
        val existing = repository.localFile(bookId)
        val fingerprint = book.fileFingerprint
        val targetExists = target.isFile
        val existingPath = existing?.localPath
        val hadDownloadedFile = targetExists && !existingPath.isNullOrBlank()
        val oldLocalPath = if (hadDownloadedFile) existingPath else null
        val now = clock.nowMillis()

        val alreadyDone =
            existing?.state == LocalFileState.Done &&
                !existing.needsRefresh &&
                targetExists &&
                (fingerprint == null || existing.version == null || existing.version == fingerprint)
        if (alreadyDone) {
            if (fingerprint != null && existing.version != fingerprint) {
                repository.saveLocalFile(
                    existing.copy(
                        version = fingerprint,
                        etag = existing.etag ?: book.fileEtag,
                        updatedAtMillis = now,
                    ),
                )
            }
            return DownloadOutcome.Done
        }

        if (!allowMetered && preferences.wifiOnly.value && networkChecker.isMetered()) {
            val partLength = part.takeIf { it.isFile }?.length() ?: 0L
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.WaitingWifi,
                    bytes = if (partLength > 0) partLength else existing?.bytes ?: 0L,
                    totalBytes = book.fileSize ?: existing?.totalBytes,
                    version = fingerprint ?: existing?.version,
                    etag = existing?.etag,
                    localPath = existing?.localPath,
                    failureReason = null,
                    updatedAtMillis = now,
                    partialPath = existing?.partialPath ?: part.takeIf { it.isFile }?.absolutePath,
                    needsRefresh = existing?.needsRefresh ?: false,
                ),
            )
            if (scheduleOnWait) scheduler.enqueue(bookId, wifiOnly = true)
            return DownloadOutcome.WaitingWifi
        }
        if (allowMetered) scheduler.cancel(bookId)
        if (scheduleOnWait) {
            scheduler.enqueue(bookId, wifiOnly = preferences.wifiOnly.value && !allowMetered)
        }

        val version = fingerprint ?: existing?.version
        val existingPartialPath = existing?.partialPath
        val versionMatches = existing?.version == null || fingerprint == null || existing.version == fingerprint

        var rangeStart: Long? = null
        var resumeEtag: String? = null
        if (existing?.state == LocalFileState.Done && targetExists) {
            val canResumeRefresh =
                part.isFile &&
                    part.length() > 0 &&
                    existing.partialPath == part.absolutePath &&
                    versionMatches &&
                    !existing.etag.isNullOrBlank()
            if (canResumeRefresh) {
                rangeStart = part.length()
                resumeEtag = existing.etag
            } else {
                part.delete()
            }
        } else if (
            part.isFile &&
            part.length() > 0 &&
            versionMatches &&
            (existingPartialPath.isNullOrBlank() || existingPartialPath == part.absolutePath)
        ) {
            rangeStart = part.length()
            resumeEtag = existing?.etag
        } else if (part.exists()) {
            part.delete()
        }

        val totalHint = book.fileSize ?: existing?.totalBytes
        if (rangeStart != null && totalHint != null && totalHint > 0 && rangeStart > totalHint) {
            part.delete()
            rangeStart = null
            resumeEtag = null
        }

        val startingBytes = rangeStart ?: 0L
        val knownTotal = totalHint?.takeIf { it > 0 }
        val startRequired =
            if (knownTotal != null) {
                (knownTotal - startingBytes).coerceAtLeast(0L)
            } else {
                SPACE_HEADROOM_BYTES
            }
        try {
            ensureSpace(directory, startRequired, knownTotal != null)
        } catch (_: NoSpaceException) {
            part.delete()
            return recordNoSpace(
                bookId = bookId,
                totalHint = totalHint,
                version = version,
                oldLocalPath = oldLocalPath,
                existing = existing,
            )
        }

        var bytes = startingBytes
        var totalBytes: Long? = knownTotal
        var currentEtag: String? = resumeEtag
        val initialPercent = percentOf(bytes, totalBytes)
        repository.saveLocalFile(
            LocalFileInfo(
                bookId = bookId,
                state = LocalFileState.Running,
                bytes = bytes,
                totalBytes = totalBytes,
                version = version,
                etag = currentEtag,
                localPath = oldLocalPath,
                failureReason = null,
                updatedAtMillis = clock.nowMillis(),
                partialPath = part.absolutePath,
                needsRefresh = false,
            ),
        )

        var lastObservedTotal = totalBytes
        try {
            var attempt = 0
            var lastPercentSaved = initialPercent
            var lastSavedBytes = bytes
            while (true) {
                val requestRange = rangeStart
                val requestIfRange = resumeEtag
                try {
                    api.streamBookFile(
                        bookId = bookId,
                        rangeStart = requestRange,
                        ifRange = requestIfRange,
                    ) { response ->
                        val restart = response.status == 200
                        val startOffset = if (restart) 0L else (requestRange ?: 0L)
                        if (!restart && requestRange != null) {
                            val headerStart = response.contentRange?.let(::parseRangeStart)
                            if (headerStart != null && headerStart != requestRange) {
                                throw IOException("unexpected range start $headerStart")
                            }
                        }
                        totalBytes =
                            response.totalLength
                                ?: if (restart) {
                                    response.contentLength
                                } else {
                                    requestRange?.plus(response.contentLength ?: 0L)
                                }
                        currentEtag = response.etag ?: if (restart) null else requestIfRange
                        bytes = startOffset
                        lastObservedTotal = totalBytes
                        val output = FileOutputStream(part, !restart && requestRange != null)
                        try {
                            repository.saveLocalFile(
                                LocalFileInfo(
                                    bookId = bookId,
                                    state = LocalFileState.Running,
                                    bytes = bytes,
                                    totalBytes = totalBytes,
                                    version = version,
                                    etag = currentEtag,
                                    localPath = oldLocalPath,
                                    failureReason = null,
                                    updatedAtMillis = clock.nowMillis(),
                                    partialPath = part.absolutePath,
                                    needsRefresh = false,
                                ),
                            )
                            if (restart) lastPercentSaved = -1
                            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                            var lastSpaceCheck = if (bytes == 0L) Long.MIN_VALUE else bytes
                            while (true) {
                                val read = response.body.readAvailable(buffer, 0, buffer.size)
                                if (read < 0) break
                                if (read == 0) continue
                                if (lastSpaceCheck == Long.MIN_VALUE || bytes - lastSpaceCheck >= SPACE_CHECK_BYTES) {
                                    val remaining = totalBytes?.let { total -> (total - (bytes + read)).coerceAtLeast(0L) }
                                    ensureSpace(directory, remaining ?: 0L, totalBytes != null)
                                    lastSpaceCheck = bytes
                                }
                                output.write(buffer, 0, read)
                                bytes += read
                                val percent = percentOf(bytes, totalBytes)
                                if (percent != null && percent != lastPercentSaved) {
                                    lastPercentSaved = percent
                                    lastSavedBytes = bytes
                                    repository.saveLocalFile(
                                        LocalFileInfo(
                                            bookId = bookId,
                                            state = LocalFileState.Running,
                                            bytes = bytes,
                                            totalBytes = totalBytes,
                                            version = version,
                                            etag = currentEtag,
                                            localPath = oldLocalPath,
                                            failureReason = null,
                                            updatedAtMillis = clock.nowMillis(),
                                            partialPath = part.absolutePath,
                                            needsRefresh = false,
                                        ),
                                    )
                                } else if (totalBytes == null && bytes - lastSavedBytes >= SAVE_PROGRESS_BYTES) {
                                    lastSavedBytes = bytes
                                    repository.saveLocalFile(
                                        LocalFileInfo(
                                            bookId = bookId,
                                            state = LocalFileState.Running,
                                            bytes = bytes,
                                            totalBytes = null,
                                            version = version,
                                            etag = currentEtag,
                                            localPath = oldLocalPath,
                                            failureReason = null,
                                            updatedAtMillis = clock.nowMillis(),
                                            partialPath = part.absolutePath,
                                            needsRefresh = false,
                                        ),
                                    )
                                }
                            }
                            output.flush()
                        } finally {
                            output.close()
                        }
                    }
                    break
                } catch (error: NostosError.ServerError) {
                    if (error.status == HTTP_RANGE_NOT_SATISFIABLE && attempt == 0) {
                        attempt += 1
                        part.delete()
                        rangeStart = null
                        resumeEtag = null
                        bytes = 0L
                        currentEtag = null
                        totalBytes = knownTotal
                        repository.saveLocalFile(
                            LocalFileInfo(
                                bookId = bookId,
                                state = LocalFileState.Running,
                                bytes = 0L,
                                totalBytes = totalBytes,
                                version = version,
                                etag = null,
                                localPath = oldLocalPath,
                                failureReason = null,
                                updatedAtMillis = clock.nowMillis(),
                                partialPath = part.absolutePath,
                                needsRefresh = false,
                            ),
                        )
                        continue
                    }
                    throw error
                }
            }

            val finalLength = part.length()
            val complete =
                if (totalBytes != null && totalBytes!! > 0) {
                    finalLength == totalBytes
                } else {
                    finalLength > 0 || totalBytes == 0L
                }
            if (!complete) {
                throw IOException("incomplete download: $finalLength of $totalBytes bytes")
            }
            moveAtomically(part, target)
            val doneTotal = totalBytes?.takeIf { it > 0 } ?: finalLength
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = finalLength,
                    totalBytes = doneTotal,
                    version = version,
                    etag = currentEtag ?: existing?.etag ?: book.fileEtag,
                    localPath = target.absolutePath,
                    failureReason = null,
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = null,
                    needsRefresh = false,
                ),
            )
            return DownloadOutcome.Done
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                if (synchronized(lock) { desiredStops[bookId] } == DesiredStop.Pause) {
                    val length = part.takeIf { it.isFile }?.length() ?: 0L
                    repository.saveLocalFile(
                        LocalFileInfo(
                            bookId = bookId,
                            state = LocalFileState.Paused,
                            bytes = length,
                            totalBytes = totalBytes ?: lastObservedTotal ?: totalHint,
                            version = version,
                            etag = currentEtag ?: resumeEtag ?: existing?.etag,
                            localPath = oldLocalPath,
                            failureReason = null,
                            updatedAtMillis = clock.nowMillis(),
                            partialPath = part.takeIf { it.isFile }?.absolutePath,
                            needsRefresh = false,
                        ),
                    )
                }
            }
            throw cancellation
        } catch (error: Throwable) {
            if (closed) return DownloadOutcome.Cancelled
            val noSpace = isNoSpaceError(error) || runCatching { diskSpaceChecker.availableBytes(directory) <= 0L }.getOrDefault(false)
            if (noSpace) {
                part.delete()
                return recordNoSpace(
                    bookId = bookId,
                    totalHint = totalBytes ?: totalHint,
                    version = version,
                    oldLocalPath = oldLocalPath,
                    existing = existing,
                )
            }
            val reason = downloadFailureReason(error)
            val partialLength = part.takeIf { it.isFile }?.length() ?: 0L
            if (partialLength <= 0L) part.delete()
            if (oldLocalPath != null && File(oldLocalPath).isFile) {
                val oldFile = File(oldLocalPath)
                repository.saveLocalFile(
                    LocalFileInfo(
                        bookId = bookId,
                        state = LocalFileState.Done,
                        bytes = oldFile.length(),
                        totalBytes = book.fileSize ?: oldFile.length(),
                        version = version,
                        etag = currentEtag ?: existing?.etag,
                        localPath = oldLocalPath,
                        failureReason = reason,
                        updatedAtMillis = clock.nowMillis(),
                        partialPath = if (partialLength > 0L) part.absolutePath else null,
                        needsRefresh = true,
                    ),
                )
            } else {
                repository.saveLocalFile(
                    LocalFileInfo(
                        bookId = bookId,
                        state = LocalFileState.Failed,
                        bytes = partialLength.coerceAtLeast(0L),
                        totalBytes = totalBytes ?: totalHint,
                        version = version,
                        etag = currentEtag ?: resumeEtag ?: existing?.etag,
                        localPath = null,
                        failureReason = reason,
                        updatedAtMillis = clock.nowMillis(),
                        partialPath = if (partialLength > 0L) part.absolutePath else null,
                        needsRefresh = false,
                    ),
                )
            }
            return DownloadOutcome.Failed(reason)
        }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private suspend fun processAudiobookTracks(
        bookId: String,
        book: Book,
        allowMetered: Boolean,
        scheduleOnWait: Boolean,
    ): DownloadOutcome {
        val api = apiProvider() ?: return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        val tracks = book.playableTracks.filter { !it.singleFile }
        if (tracks.isEmpty()) return DownloadOutcome.Failed(LocalFileFailureReasons.OTHER)
        val directory = booksDirectory.apply { mkdirs() }
        val existing = repository.localFile(bookId)
        val fingerprint =
            book.fileFingerprint
                ?: tracks.joinToString("|") { track -> "${track.index}:${track.etag}:${track.sizeBytes}" }
        val existingTracks = audioRepository.tracks(bookId).associateBy { it.trackIndex }
        val isTrackDone = { track: page.nostos.shared.repository.AudioTrack ->
            val row = existingTracks[track.index]
            val path = row?.localPath
            row != null &&
                row.state == LocalFileState.Done &&
                !path.isNullOrBlank() &&
                File(path).isFile &&
                (track.etag.isBlank() || row.etag.isNullOrBlank() || row.etag == track.etag)
        }
        val allDone = tracks.all(isTrackDone)
        val now = clock.nowMillis()
        if (existing?.state == LocalFileState.Done && !existing.needsRefresh && allDone) {
            if (existing.version != fingerprint) {
                repository.saveLocalFile(existing.copy(version = fingerprint, updatedAtMillis = now))
            }
            return DownloadOutcome.Done
        }
        val totalBytes = tracks.sumOf { it.sizeBytes.coerceAtLeast(0L) }.takeIf { it > 0 } ?: existing?.totalBytes
        val doneBytesByTrack =
            tracks
                .filter(isTrackDone)
                .associate { track -> track.index to (existingTracks[track.index]?.bytes ?: 0L) }
                .toMutableMap()
        val bytesDone = { doneBytesByTrack.values.sum() }
        if (!allowMetered && preferences.wifiOnly.value && networkChecker.isMetered()) {
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.WaitingWifi,
                    bytes = bytesDone(),
                    totalBytes = totalBytes,
                    version = fingerprint,
                    etag = existing?.etag ?: book.fileEtag,
                    localPath = existing?.localPath,
                    failureReason = null,
                    updatedAtMillis = now,
                    partialPath = null,
                    needsRefresh = false,
                ),
            )
            if (scheduleOnWait) scheduler.enqueue(bookId, wifiOnly = true)
            return DownloadOutcome.WaitingWifi
        }
        if (allowMetered) scheduler.cancel(bookId)
        if (scheduleOnWait) {
            scheduler.enqueue(bookId, wifiOnly = preferences.wifiOnly.value && !allowMetered)
        }
        val remaining = totalBytes?.let { (it - bytesDone()).coerceAtLeast(0L) } ?: SPACE_HEADROOM_BYTES
        try {
            ensureSpace(directory, remaining, totalBytes != null)
        } catch (_: NoSpaceException) {
            return recordNoSpace(
                bookId = bookId,
                totalHint = totalBytes,
                version = fingerprint,
                oldLocalPath = existing?.localPath,
                existing = existing,
            )
        }
        repository.saveLocalFile(
            LocalFileInfo(
                bookId = bookId,
                state = LocalFileState.Running,
                bytes = bytesDone(),
                totalBytes = totalBytes,
                version = fingerprint,
                etag = existing?.etag ?: book.fileEtag,
                localPath = existing?.localPath,
                failureReason = null,
                updatedAtMillis = clock.nowMillis(),
                partialPath = null,
                needsRefresh = false,
            ),
        )
        try {
            for (track in tracks) {
                if (isTrackDone(track)) continue
                val fileName =
                    safeTrackFileName(bookId, track.index, book.format, track.mimeType)
                        ?: "$bookId.track${track.index}.bin"
                val target = File(directory, fileName)
                val part = File(directory, "$bookId.track${track.index}.part")
                val existingTrack = existingTracks[track.index]
                var rangeStart: Long? = null
                var resumeEtag: String? = null
                if (part.isFile && part.length() > 0) {
                    val etagMatches = track.etag.isBlank() || existingTrack?.etag.isNullOrBlank() || existingTrack.etag == track.etag
                    if (etagMatches && (track.sizeBytes <= 0 || part.length() < track.sizeBytes)) {
                        rangeStart = part.length()
                        resumeEtag = existingTrack?.etag?.takeIf { it.isNotBlank() } ?: track.etag.takeIf { it.isNotBlank() }
                    } else {
                        part.delete()
                    }
                }
                var trackBytes = rangeStart ?: 0L
                var trackTotal = track.sizeBytes.takeIf { it > 0 } ?: existingTrack?.totalBytes
                var currentEtag = resumeEtag ?: track.etag.takeIf { it.isNotBlank() }
                audioRepository.saveTrack(
                    LocalTrackInfo(
                        bookId = bookId,
                        trackIndex = track.index,
                        state = LocalFileState.Running,
                        bytes = trackBytes,
                        totalBytes = trackTotal,
                        etag = currentEtag,
                        localPath = null,
                        failureReason = null,
                        updatedAtMillis = clock.nowMillis(),
                        partialPath = part.absolutePath,
                        mimeType = track.mimeType,
                        durationSeconds = track.durationSeconds,
                        title = track.title,
                        startOffsetSeconds = track.startOffsetSeconds,
                    ),
                )
                val requestRange = rangeStart
                val requestIfRange = resumeEtag
                api.streamAudioTrack(
                    bookId = bookId,
                    trackIndex = track.index,
                    rangeStart = requestRange,
                    ifRange = requestIfRange,
                ) { response ->
                    val restart = response.status == 200
                    if (restart) trackBytes = 0L
                    trackTotal = response.totalLength ?: trackTotal
                    currentEtag = response.etag ?: if (restart) null else requestIfRange ?: existingTrack?.etag
                    val output = FileOutputStream(part, !restart && requestRange != null)
                    try {
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        while (true) {
                            val read = response.body.readAvailable(buffer, 0, buffer.size)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            trackBytes += read
                        }
                        output.flush()
                    } finally {
                        output.close()
                    }
                }
                val length = part.length()
                val complete =
                    if (trackTotal != null && trackTotal!! > 0) {
                        length == trackTotal
                    } else {
                        length > 0 || trackTotal == 0L
                    }
                if (!complete) {
                    throw IOException("incomplete audio track ${track.index}: $length of $trackTotal bytes")
                }
                moveAtomically(part, target)
                val doneTotal = trackTotal?.takeIf { it > 0 } ?: length
                audioRepository.saveTrack(
                    LocalTrackInfo(
                        bookId = bookId,
                        trackIndex = track.index,
                        state = LocalFileState.Done,
                        bytes = length,
                        totalBytes = doneTotal,
                        etag = currentEtag ?: track.etag.takeIf { it.isNotBlank() },
                        localPath = target.absolutePath,
                        failureReason = null,
                        updatedAtMillis = clock.nowMillis(),
                        partialPath = null,
                        mimeType = track.mimeType,
                        durationSeconds = track.durationSeconds,
                        title = track.title,
                        startOffsetSeconds = track.startOffsetSeconds,
                    ),
                )
                doneBytesByTrack[track.index] = length
                repository.saveLocalFile(
                    LocalFileInfo(
                        bookId = bookId,
                        state = LocalFileState.Running,
                        bytes = bytesDone(),
                        totalBytes = totalBytes,
                        version = fingerprint,
                        etag = existing?.etag ?: book.fileEtag,
                        localPath = existing?.localPath,
                        failureReason = null,
                        updatedAtMillis = clock.nowMillis(),
                        partialPath = null,
                        needsRefresh = false,
                    ),
                )
            }
            val finalBytes = bytesDone()
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = finalBytes,
                    totalBytes = totalBytes?.takeIf { it > 0 } ?: finalBytes,
                    version = fingerprint,
                    etag = existing?.etag ?: book.fileEtag,
                    localPath = existing?.localPath,
                    failureReason = null,
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = null,
                    needsRefresh = false,
                ),
            )
            return DownloadOutcome.Done
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                if (synchronized(lock) { desiredStops[bookId] } == DesiredStop.Pause) {
                    for (track in tracks) {
                        val row = audioRepository.track(bookId, track.index) ?: continue
                        if (row.state == LocalFileState.Running) {
                            val part = partOfTrack(bookId, track.index)
                            audioRepository.saveTrack(
                                row.copy(
                                    state = LocalFileState.Paused,
                                    bytes = part.takeIf { it.isFile }?.length() ?: row.bytes,
                                    updatedAtMillis = clock.nowMillis(),
                                ),
                            )
                        }
                    }
                    repository.saveLocalFile(
                        LocalFileInfo(
                            bookId = bookId,
                            state = LocalFileState.Paused,
                            bytes = bytesDone(),
                            totalBytes = totalBytes,
                            version = fingerprint,
                            etag = existing?.etag ?: book.fileEtag,
                            localPath = existing?.localPath,
                            failureReason = null,
                            updatedAtMillis = clock.nowMillis(),
                            partialPath = null,
                            needsRefresh = false,
                        ),
                    )
                }
            }
            throw cancellation
        } catch (error: Throwable) {
            if (closed) return DownloadOutcome.Cancelled
            val reason = downloadFailureReason(error)
            val failedRow = repository.localFile(bookId)
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Failed,
                    bytes = bytesDone(),
                    totalBytes = totalBytes,
                    version = fingerprint,
                    etag = failedRow?.etag ?: book.fileEtag,
                    localPath = failedRow?.localPath,
                    failureReason = reason,
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = null,
                    needsRefresh = false,
                ),
            )
            return DownloadOutcome.Failed(reason)
        }
    }

    private fun partOfTrack(
        bookId: String,
        trackIndex: Int,
    ): File = File(booksDirectory, "$bookId.track$trackIndex.part")

    private suspend fun recordNoSpace(
        bookId: String,
        totalHint: Long?,
        version: String?,
        oldLocalPath: String?,
        existing: LocalFileInfo?,
    ): DownloadOutcome {
        val now = clock.nowMillis()
        if (oldLocalPath != null && File(oldLocalPath).isFile) {
            val oldFile = File(oldLocalPath)
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = oldFile.length(),
                    totalBytes = totalHint ?: oldFile.length(),
                    version = version,
                    etag = existing?.etag,
                    localPath = oldLocalPath,
                    failureReason = LocalFileFailureReasons.NO_SPACE,
                    updatedAtMillis = now,
                    partialPath = null,
                    needsRefresh = true,
                ),
            )
        } else {
            repository.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Failed,
                    bytes = 0L,
                    totalBytes = totalHint,
                    version = version,
                    etag = null,
                    localPath = null,
                    failureReason = LocalFileFailureReasons.NO_SPACE,
                    updatedAtMillis = now,
                    partialPath = null,
                    needsRefresh = false,
                ),
            )
        }
        return DownloadOutcome.Failed(LocalFileFailureReasons.NO_SPACE)
    }

    private fun ensureSpace(
        directory: File,
        remainingBytes: Long,
        totalKnown: Boolean,
    ) {
        val available = diskSpaceChecker.availableBytes(directory)
        if (available <= 0L) throw NoSpaceException()
        val required =
            if (totalKnown) {
                remainingBytes.coerceAtLeast(1L)
            } else {
                minOf(remainingBytes.coerceAtLeast(1L), SPACE_HEADROOM_BYTES)
            }
        if (available < required) throw NoSpaceException()
    }

    private fun moveAtomically(
        source: File,
        target: File,
    ) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun percentOf(
        bytes: Long,
        totalBytes: Long?,
    ): Int? {
        if (totalBytes == null || totalBytes <= 0L) return null
        return ((bytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }

    private fun parseRangeStart(contentRange: String?): Long? {
        val text = contentRange ?: return null
        if (!text.startsWith("bytes ")) return null
        val range = text.substring(6).substringBefore('/')
        val dash = range.indexOf('-')
        if (dash <= 0) return null
        return range.substring(0, dash).trim().toLongOrNull()
    }

    private fun downloadFailureReason(error: Throwable): String =
        when (error) {
            is NostosError.Offline, is NostosError.Timeout, is NostosError.NotFound -> {
                LocalFileFailureReasons.OFFLINE
            }

            is NostosError.ServerError, is NostosError.RateLimited -> {
                LocalFileFailureReasons.SERVER
            }

            is IOException -> {
                LocalFileFailureReasons.STORAGE
            }

            else -> {
                LocalFileFailureReasons.OTHER
            }
        }

    internal class NoSpaceException : IOException("ENOSPC: no space left on device")

    companion object {
        const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
        const val SPACE_HEADROOM_BYTES = 1L * 1024 * 1024
        const val SPACE_CHECK_BYTES = 256L * 1024
        const val SAVE_PROGRESS_BYTES = 256L * 1024
        const val HTTP_RANGE_NOT_SATISFIABLE = 416

        internal fun isNoSpaceError(error: Throwable): Boolean =
            generateSequence(error) { it.cause }
                .take(8)
                .any { cause ->
                    cause is NoSpaceException ||
                        (
                            cause is IOException &&
                                (
                                    cause.message.orEmpty().contains("ENOSPC", ignoreCase = true) ||
                                        cause.message.orEmpty().contains("no space", ignoreCase = true)
                                )
                        )
                }
    }
}
