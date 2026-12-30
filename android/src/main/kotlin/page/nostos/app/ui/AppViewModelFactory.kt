package page.nostos.app.ui

import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import page.nostos.app.AppContainer
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.NetworkStatus
import page.nostos.app.data.displayNameOf
import page.nostos.app.data.localCoverFile
import page.nostos.app.data.stageSharedFile
import page.nostos.app.navigation.BookRoute
import page.nostos.app.navigation.DiscoverBookRoute
import page.nostos.app.player.AudioPlayerViewModel
import page.nostos.app.ui.capture.CaptureViewModel
import page.nostos.app.ui.discover.DiscoverBookViewModel
import page.nostos.app.ui.discover.DiscoverViewModel
import page.nostos.app.ui.screens.book.BookPageActions
import page.nostos.app.ui.screens.book.BookViewModel
import page.nostos.app.ui.screens.connect.ConnectViewModel
import page.nostos.app.ui.screens.document.DocumentViewModel
import page.nostos.app.ui.screens.documents.DocumentPickerViewModel
import page.nostos.app.ui.screens.documents.DocumentsViewModel
import page.nostos.app.ui.screens.downloads.DownloadsViewModel
import page.nostos.app.ui.screens.home.HomeViewModel
import page.nostos.app.ui.screens.library.LibraryViewModel
import page.nostos.app.ui.screens.notes.BrainWriteActions
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.screens.pairing.PairingViewModel
import page.nostos.app.ui.screens.search.SearchViewModel
import page.nostos.app.ui.screens.settings.SettingsViewModel
import page.nostos.app.ui.screens.sync.SyncProgressViewModel
import page.nostos.app.ui.screens.toread.ToReadViewModel
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ServerFeatures
import java.io.File
import java.io.IOException

/** One hand-wired factory; ViewModels take explicit, testable dependencies. */
class AppViewModelFactory(
    private val container: AppContainer,
    private val bookRoute: BookRoute? = null,
    private val notesTopicId: String? = null,
    private val documentWritingId: String? = null,
    private val pickerNoteIds: List<String> = emptyList(),
    private val captureInitialText: String? = null,
    private val captureBookTitle: String? = null,
    private val captureBookAuthor: String? = null,
    private val captureBookIsbn: String? = null,
    private val captureBookPublishedDate: String? = null,
    private val captureAcquireEntryId: String? = null,
    private val captureInitialBookId: String? = null,
    private val captureInitialPage: String? = null,
    private val captureInitialMode: String? = null,
    private val captureOpenScanner: Boolean = false,
) : ViewModelProvider.Factory {
    private fun notesViewModel(
        savedState: SavedStateHandle,
        initialTopicId: String? = null,
    ): NotesViewModel =
        NotesViewModel(
            observeAnnotations = { container.annotationRepository.observeRecent(limit = 5_000) },
            observeBooks = { container.libraryRepository.observeLibrary() },
            observeTopics = { container.topicRepository.observeAll() },
            saveNoteText = { id, content ->
                container.runInAppScope {
                    container.annotationRepository.updateContent(id, content)
                }
            },
            deleteNote = { id ->
                container.runInAppScope {
                    container.annotationRepository.delete(id)
                }
            },
            restoreNote = { id ->
                container.runInAppScope {
                    container.annotationRepository.restore(id)
                }
            },
            savedState = savedState,
            initialTopicId = initialTopicId,
            observeTopicKinds = { container.topicRepository.observeKinds() },
            saveNote = { draft ->
                container.runInAppScope {
                    container.annotationRepository.updateNote(
                        id = draft.id,
                        content = draft.content,
                        topicIds = draft.topicIds,
                        highlightColour = draft.highlightColour,
                    )
                }
            },
            saveTopic = { draft ->
                container.runInAppScope { container.topicRepository.save(draft) }
            },
            deleteNotes = { ids ->
                container.runInAppScope { container.annotationRepository.deleteAll(ids) }
            },
            restoreNotes = { ids ->
                container.runInAppScope { container.annotationRepository.restoreAll(ids) }
            },
            addTopicToNotes = { ids, topicId ->
                container.runInAppScope {
                    container.annotationRepository.addTopicToNotes(ids, topicId)
                }
            },
            relatedNotes = { noteId, limit ->
                container.annotationRepository.relatedNotes(noteId, limit)
            },
            moreFromBook = { noteId, limit ->
                container.annotationRepository.moreFromBook(noteId, limit)
            },
            observeTopicWritings = { topicId -> container.writingRepository.observeTopicUsage(topicId) },
            observeFeatures = { container.serverFeatures.observe() },
            observeTopicFailures = { container.topicRepository.observeFailures() },
            writes =
                BrainWriteActions(
                    renameTopic = { id, name ->
                        container.runInAppScope { container.topicRepository.rename(id, name) }
                    },
                    mergeTopic = { id, targetId ->
                        container.runInAppScope { container.topicRepository.merge(id, targetId) }
                    },
                    deleteTopic = { id ->
                        container.runInAppScope { container.topicRepository.delete(id) }
                    },
                    setDescription = { id, text ->
                        container.runInAppScope { container.topicRepository.setDescription(id, text) }
                    },
                    setKind = { ids, kindId ->
                        container.runInAppScope { container.topicRepository.setKind(ids, kindId) }
                    },
                    createKind = { name, colorKey ->
                        container.runInAppScope { container.topicRepository.createKind(name, colorKey) }
                    },
                    updateKind = { id, name, colorKey, swapColor ->
                        container.runInAppScope {
                            container.topicRepository.updateKind(id, name, colorKey, swapColor)
                        }
                    },
                    reorderKinds = { ids ->
                        container.runInAppScope { container.topicRepository.reorderKinds(ids) }
                    },
                    deleteKind = { id ->
                        container.runInAppScope { container.topicRepository.deleteKind(id) }
                    },
                    clearFailure = { kind, entityId ->
                        container.runInAppScope { container.topicRepository.clearFailure(kind, entityId) }
                    },
                ),
        )

    override fun <T : ViewModel> create(
        modelClass: Class<T>,
        extras: CreationExtras,
    ): T {
        val savedState: SavedStateHandle = extras.createSavedStateHandle()
        val viewModel: ViewModel =
            when {
                modelClass.isAssignableFrom(ConnectViewModel::class.java) -> {
                    ConnectViewModel(
                        gateway = container.pairingGateway,
                        savedState = savedState,
                        currentSessionOrigin = { container.currentSessionOrigin() },
                        noticeProvider = { container.currentReconnectReason() },
                    )
                }

                modelClass.isAssignableFrom(PairingViewModel::class.java) -> {
                    PairingViewModel(
                        gateway = container.pairingGateway,
                        savedState = savedState,
                        deviceNameProvider = container.deviceNames,
                        completePairing = { origin, name, token, replace, accountId ->
                            container.completePairing(origin, name, token, replace, accountId)
                        },
                        returnEvents = container.pairingReturns.events,
                        storedSession = { container.sessionStore.load() },
                        pendingChanges = { container.pendingChangesCount() },
                    )
                }

                modelClass.isAssignableFrom(SyncProgressViewModel::class.java) -> {
                    SyncProgressViewModel(
                        statusFlow = container.syncStatus,
                        onRetry = { container.requestSync() },
                        clock = { container.clock.nowMillis() },
                    )
                }

                modelClass.isAssignableFrom(HomeViewModel::class.java) -> {
                    HomeViewModel(
                        launchState = container.launchState,
                        syncStatus = container.syncStatus,
                        deskFlow = container.libraryRepository.observeHomeDesk(limit = 5),
                        bookCountFlow = container.libraryRepository.observeBookCount(),
                        observeHighlightsBefore = { millis ->
                            container.annotationRepository.observeCreatedBefore(millis, limit = 50)
                        },
                        booksFlow = container.libraryRepository.observeLibrary(),
                        highlightStore = container.dailyHighlightStore,
                        onRefresh = { container.requestSync() },
                        clock = { container.clock.nowMillis() },
                    )
                }

                modelClass.isAssignableFrom(LibraryViewModel::class.java) -> {
                    LibraryViewModel(
                        observeLibrary = { filter, sort ->
                            container.libraryRepository.observeLibrary(
                                filter = filter,
                                sort = sort,
                            )
                        },
                        observeCollections = { container.libraryRepository.observeCollections() },
                        observeBookCount = { container.libraryRepository.observeBookCount() },
                        observeCounts = { container.libraryRepository.observeCounts() },
                        choicesStore = container.libraryChoicesStore,
                        savedState = savedState,
                        onSync = { container.requestSync() },
                        onDownloadCollection = { collectionId ->
                            container.requestCollectionDownload(collectionId)
                        },
                        onRemoveCollectionDownloads = { collectionId ->
                            container.removeCollectionDownloads(collectionId)
                        },
                        observeCanEditBooks = {
                            container.serverFeatures.observeSupports(ServerFeatures.BOOK_EDIT)
                        },
                        observeCanDeleteBooks = {
                            container.serverFeatures.observeSupports(ServerFeatures.BOOK_DELETE)
                        },
                        observeCanManageCollections = {
                            container.serverFeatures.observeSupports(ServerFeatures.COLLECTIONS_WRITE)
                        },
                        observeBookCollectionIds = { bookId ->
                            container.libraryRepository.observeBookCollectionIds(bookId)
                        },
                        editBook = { bookId, patch ->
                            container.bookEditRepository.editBook(bookId, patch)
                        },
                        setBookCollections = { bookId, collectionIds ->
                            container.bookEditRepository.setCollections(bookId, collectionIds)
                        },
                        applyReadingStatus = { bookId, status ->
                            container.progressRepository.setReadingStatus(bookId, status)
                        },
                        applyReadingStatusForWork = { bookId, status ->
                            container.progressRepository.setReadingStatusForWork(bookId, status)
                        },
                        loadEditions = { bookId -> container.libraryRepository.editions(bookId) },
                        deleteBook = { bookId -> container.bookEditRepository.deleteBook(bookId) },
                        addBooksToCollection = { bookIds, collectionId ->
                            container.bookEditRepository.addBooksToCollection(bookIds, collectionId)
                        },
                        removeBooksFromCollection = { bookIds, collectionId ->
                            container.bookEditRepository.removeBooksFromCollection(bookIds, collectionId)
                        },
                        applyReadingStatusBatch = { bookIds, status ->
                            container.progressRepository.setReadingStatus(bookIds, status)
                        },
                        deleteBooks = { bookIds -> container.bookEditRepository.deleteBooks(bookIds) },
                        createCollection = { name, parentId ->
                            container.bookEditRepository.createCollection(name, parentId)
                        },
                        updateCollection = { id, name, parentId ->
                            container.bookEditRepository.updateCollection(id, name, parentId)
                        },
                        deleteCollection = { id -> container.bookEditRepository.deleteCollection(id) },
                        addFileBook = { uriText -> addFileBook(container, uriText) },
                        observeFailures = { container.bookEditRepository.observeFailures() },
                        resolveFailureName = { failure ->
                            when (failure.kind) {
                                LibraryWriteKind.Collection -> {
                                    container.libraryRepository.collection(failure.entityId)?.name
                                }

                                else -> {
                                    container.libraryRepository.book(failure.entityId)?.title
                                }
                            }
                        },
                        clearWriteFailure = { kind, entityId ->
                            container.bookEditRepository.clearFailure(kind, entityId)
                        },
                    )
                }

                modelClass.isAssignableFrom(BookViewModel::class.java) -> {
                    val route =
                        bookRoute
                            ?: error("BookViewModel needs a BookRoute from navigation")
                    val actions =
                        BookPageActions(
                            editBook = { id, patch ->
                                container.runInAppScope { container.bookEditRepository.editBook(id, patch) }
                            },
                            setFinishedAt = { id, millis ->
                                container.runInAppScope { container.bookEditRepository.setFinishedAt(id, millis) }
                            },
                            setCover = { id, path ->
                                container.runInAppScope {
                                    container.bookEditRepository.setCover(id, path, contentType = "image/jpeg")
                                }
                            },
                            removeCover = { id ->
                                container.runInAppScope {
                                    val result = container.bookEditRepository.removeCover(id)
                                    if (result is LibraryWriteResult.Queued) {
                                        runCatching { localCoverFile(container.applicationContext, id).delete() }
                                    }
                                    result
                                }
                            },
                            deleteBook = { id ->
                                container.runInAppScope { container.bookEditRepository.deleteBook(id) }
                            },
                            setReadingStatus = { ids, status ->
                                container.runInAppScope { container.progressRepository.setReadingStatus(ids, status) }
                            },
                            setPaperPage = { id, page ->
                                container.runInAppScope { container.progressRepository.setPaperPage(id, page) }
                            },
                            createCollection = { name, parentId ->
                                container.runInAppScope {
                                    container.bookEditRepository.createCollection(name, parentId)
                                }
                            },
                            suggestEditions = { id -> container.bookEditRepository.editionSuggestions(id) },
                            linkEditions = { id, targetId ->
                                container.runInAppScope { container.bookEditRepository.linkEditions(id, targetId) }
                            },
                            unlinkEdition = { id ->
                                container.runInAppScope { container.bookEditRepository.unlinkEdition(id) }
                            },
                            clearFailure = { kind, entityId ->
                                container.runInAppScope {
                                    container.bookEditRepository.clearFailure(kind, entityId)
                                }
                            },
                            startReplaceFile = { id, staged -> container.startBookFileReplace(id, staged) },
                            retryReplaceFile = { id -> container.retryBookUpload(id) },
                            observeFileUpload = { id -> container.observeBookFileUpload(id) },
                            lookupIsbn = { isbn -> container.isbnLookup.lookup(isbn) },
                        )
                    BookViewModel(
                        bookId = route.bookId,
                        highlightId = route.highlightId,
                        observeBookDetail = { bookId -> container.libraryRepository.observeBookDetail(bookId) },
                        observeAnnotations = { bookId -> container.annotationRepository.observeForWorkOf(bookId) },
                        observeTopics = { container.topicRepository.observeAll() },
                        onDownload = { container.requestBookDownload(route.bookId) },
                        onPauseDownload = { container.pauseDownload(route.bookId) },
                        onResumeDownload = { container.resumeDownload(route.bookId) },
                        onCancelDownload = { container.cancelDownload(route.bookId) },
                        onRemoveDownload = { container.removeDownload(route.bookId) },
                        onDownloadOnMobileData = { container.requestDownloadOnMobileData(route.bookId) },
                        actions = actions,
                        observeCollections = { container.libraryRepository.observeCollections() },
                        observeFailures = { bookId -> container.bookEditRepository.observeFailuresFor(bookId) },
                        observeFeatures = { container.serverFeatures.observe() },
                        observeLibrary = { container.libraryRepository.observeLibrary() },
                        notesEditor = notesViewModel(savedState),
                    )
                }

                modelClass.isAssignableFrom(DownloadsViewModel::class.java) -> {
                    DownloadsViewModel(
                        observeDownloads = { container.libraryRepository.observeDownloads() },
                        wifiOnlyFlow = container.downloadPreferences.wifiOnly,
                        availableBytes = { container.availableStorageBytes() },
                        observeCollections = { container.libraryRepository.observeCollections() },
                        observeCollectionLinks = { container.libraryRepository.observeDownloadedCollectionLinks() },
                        onSetWifiOnly = { container.downloadPreferences.setWifiOnly(it) },
                        onDownload = { container.requestBookDownload(it) },
                        onPause = { container.pauseDownload(it) },
                        onResume = { container.resumeDownload(it) },
                        onCancel = { container.cancelDownload(it) },
                        onDownloadAnyway = { container.requestDownloadOnMobileData(it) },
                        onRemove = { container.removeDownload(it) },
                        onClearAll = { container.clearAllDownloads() },
                        onRemoveCollection = { container.removeCollectionDownloads(it) },
                    )
                }

                modelClass.isAssignableFrom(AudioPlayerViewModel::class.java) -> {
                    AudioPlayerViewModel(
                        player = container.playerController,
                        observeAnnotations = { bookId -> container.annotationRepository.observeForBook(bookId) },
                        observeTopics = { container.topicRepository.observeAll() },
                        observeBookDetail = { bookId -> container.libraryRepository.observeBookDetail(bookId) },
                        updateClip = { id, startSeconds, endSeconds, content, topicIds ->
                            container.runInAppScope {
                                container.annotationRepository.updateClip(
                                    id = id,
                                    clipStartSeconds = startSeconds,
                                    clipEndSeconds = endSeconds,
                                    content = content,
                                    topicIds = topicIds,
                                )
                            }
                        },
                        deleteClip = { id ->
                            container.runInAppScope {
                                val deleted = container.annotationRepository.delete(id)
                                if (deleted) container.scheduleSync()
                                deleted
                            }
                        },
                        saveAnnotation = { draft ->
                            container.runInAppScope {
                                container.annotationRepository.save(draft)
                            }
                        },
                        scheduleSync = { container.scheduleSync() },
                        repinAnnotation = {
                            id,
                            sourceAnchorKind,
                            sourceAnchorValue,
                            cfiRange,
                            passageEnd,
                            selectedText,
                            contextBefore,
                            contextAfter,
                            passageTitle,
                            ->
                            container.runInAppScope {
                                container.annotationRepository.repin(
                                    id = id,
                                    sourceAnchorKind = sourceAnchorKind,
                                    sourceAnchorValue = sourceAnchorValue,
                                    cfiRange = cfiRange,
                                    passageEnd = passageEnd,
                                    selectedText = selectedText,
                                    contextBefore = contextBefore,
                                    contextAfter = contextAfter,
                                    passageTitle = passageTitle,
                                )
                            }
                        },
                    )
                }

                modelClass.isAssignableFrom(NotesViewModel::class.java) -> {
                    notesViewModel(savedState, notesTopicId)
                }

                modelClass.isAssignableFrom(DocumentsViewModel::class.java) -> {
                    DocumentsViewModel(
                        observeWritings = { container.writingRepository.observeAll() },
                        observeSupported = { container.serverFeatures.observeSupports(ServerFeatures.WRITINGS) },
                        observeFailures = { container.writingRepository.observeFailures() },
                        observePendingCount = { container.writingRepository.observePendingCount() },
                        syncDocuments = { container.syncDocuments() },
                        clearFailure = { kind, entityId ->
                            container.runInAppScope {
                                container.writingRepository.clearFailure(kind, entityId)
                            }
                        },
                        savedState = savedState,
                    )
                }

                modelClass.isAssignableFrom(DocumentViewModel::class.java) -> {
                    val writingId =
                        documentWritingId ?: error("DocumentViewModel needs a DocumentRoute from navigation")
                    DocumentViewModel(
                        writingId = writingId,
                        observeWriting = { container.writingRepository.observe(writingId) },
                        observeKeptNotes = { container.writingRepository.observeKeptNotes(writingId) },
                        observeFailures = { container.writingRepository.observeFailuresFor(writingId) },
                        observeSupported = { container.serverFeatures.observeSupports(ServerFeatures.WRITINGS) },
                        refreshDocument = { container.refreshDocument(writingId) },
                        detachNote = { noteId ->
                            container.runInAppScope {
                                container.writingRepository.detachNote(writingId, noteId)
                            }
                        },
                        clearFailure = { kind, entityId ->
                            container.runInAppScope {
                                container.writingRepository.clearFailure(kind, entityId)
                            }
                        },
                    )
                }

                modelClass.isAssignableFrom(DocumentPickerViewModel::class.java) -> {
                    DocumentPickerViewModel(
                        noteIds = pickerNoteIds,
                        observeDocuments = { container.writingRepository.observeAll() },
                        observeSupported = { container.serverFeatures.observeSupports(ServerFeatures.WRITINGS) },
                        createDocument = { name ->
                            container.runInAppScope { container.writingRepository.createDocument(name) }
                        },
                        attachNote = { writingId, noteId ->
                            container.runInAppScope {
                                container.writingRepository.attachNote(writingId, noteId)
                            }
                        },
                        keptNoteIds = { writingId -> container.writingRepository.keptNoteIds(writingId) },
                    )
                }

                modelClass.isAssignableFrom(ToReadViewModel::class.java) -> {
                    ToReadViewModel(
                        observeEntries = { container.readingListRepository.observeAll() },
                        observeBooks = { container.libraryRepository.observeLibrary() },
                        observePendingCount = { container.readingListRepository.observePendingCount() },
                        observeFinishedBookIds = { container.libraryRepository.observeFinishedBookIds() },
                        saveEntry = { draft ->
                            runCatching {
                                container.runInAppScope { container.readingListRepository.save(draft) }
                            }
                        },
                        setNextUp = { id, next ->
                            container.runInAppScope { container.readingListRepository.setNextUp(id, next) }
                        },
                        moveNextUp = { id, up ->
                            container.runInAppScope { container.readingListRepository.moveNextUp(id, up) }
                        },
                        deleteEntry = { id ->
                            container.runInAppScope { container.readingListRepository.delete(id) }
                        },
                        restoreEntry = { id ->
                            container.runInAppScope { container.readingListRepository.restore(id) }
                        },
                        dismissSuggestedBook = { entryId, bookId ->
                            container.runInAppScope {
                                container.readingListRepository.dismissSuggestion(entryId, bookId)
                            }
                        },
                        observeFailures = { container.readingListRepository.observeFailures() },
                        observeLinkSupported = {
                            container.serverFeatures.observeSupports(ServerFeatures.READING_LIST_LINK)
                        },
                        unlinkEntry = { id ->
                            container.runInAppScope { container.readingListRepository.unlink(id) }
                        },
                        markAcquired = { entryId, bookId ->
                            container.runInAppScope {
                                container.readingListRepository.markAcquired(entryId, bookId)
                            }
                        },
                        clearFailure = { entityId ->
                            container.runInAppScope {
                                container.readingListRepository.clearFailure(LibraryWriteKind.ReadingList, entityId)
                            }
                        },
                        lookupIsbn = { isbn -> container.isbnLookup.lookup(isbn) },
                        isOnline = { NetworkStatus.isOnline(container.applicationContext) },
                        onLocalChange = { container.requestCaptureSync() },
                    )
                }

                modelClass.isAssignableFrom(DiscoverViewModel::class.java) -> {
                    DiscoverViewModel(
                        observeSnapshot = { container.discoverRepository.observeSnapshot() },
                        observePreferences = { container.discoverRepository.observePreferences() },
                        observePendingDismissKeys = { container.discoverRepository.observePendingDismissKeys() },
                        observeReadingList = { container.readingListRepository.observeAll() },
                        observeBooks = { container.libraryRepository.observeLibrary() },
                        writePreferences = { patch ->
                            container.runInAppScope { container.discoverRepository.updatePreferences(patch) }
                        },
                        resetPreferencesLocally = {
                            container.runInAppScope { container.discoverRepository.reset() }
                        },
                        refreshRemote = { seed -> container.refreshDiscover(seed) },
                        onPendingChange = { container.requestCaptureSync() },
                        isOnline = { NetworkStatus.isOnline(container.applicationContext) },
                    )
                }

                modelClass.isAssignableFrom(CaptureViewModel::class.java) -> {
                    CaptureViewModel(
                        observeBooks = { container.libraryRepository.observeLibrary() },
                        observeTopics = { container.topicRepository.observeAll() },
                        observePendingBooks = { container.captureRepository.observePendingBooks() },
                        saveQuickNote = { bookId, note, quote, page, source ->
                            container.runInAppScope {
                                container.captureRepository.saveQuickNote(bookId, note, quote, page, source)
                            }
                        },
                        addPaperBook = { draft ->
                            container.runInAppScope {
                                container.captureRepository.addPaperBook(
                                    title = draft.title,
                                    author = draft.author,
                                    isbn = draft.isbn,
                                    subtitle = draft.subtitle,
                                    publisher = draft.publisher,
                                    publishedDate = draft.publishedDate,
                                    pageCount = draft.pageCount,
                                )
                            }
                        },
                        addSharedFileBook = { draft, file ->
                            container.runInAppScope {
                                container.captureRepository.addSharedFileBook(
                                    title = draft.title,
                                    author = draft.author,
                                    isbn = draft.isbn,
                                    subtitle = draft.subtitle,
                                    publisher = draft.publisher,
                                    publishedDate = draft.publishedDate,
                                    pageCount = draft.pageCount,
                                    format = file.kind.format,
                                    mediaType = file.kind.mediaType,
                                    localFilePath = file.stagingPath,
                                    fileName = file.fileName,
                                    contentType = file.kind.contentType,
                                    totalBytes = file.totalBytes,
                                    sha256 = file.sha256,
                                )
                            }
                        },
                        isOnline = { NetworkStatus.isOnline(container.applicationContext) },
                        lookupIsbn = { isbn -> container.isbnLookup.lookup(isbn) },
                        ocrEngine = container.ocrEngine,
                        onLocalChange = {
                            container.requestSync()
                            container.requestCaptureSync()
                        },
                        onBookQueued = { localId ->
                            container.enqueueBookUpload(localId)
                            container.requestCaptureSync()
                        },
                        retryPendingBook = { localId -> container.retryBookUpload(localId) },
                        savedState = savedState,
                        initialText = captureInitialText,
                        initialBookTitle = captureBookTitle,
                        initialBookAuthor = captureBookAuthor,
                        initialBookIsbn = captureBookIsbn,
                        initialBookPublishedDate = captureBookPublishedDate,
                        acquireEntryId = captureAcquireEntryId,
                        onAcquireBook = { entryId, localId ->
                            container.runInAppScope {
                                container.readingListRepository.markAcquired(entryId, localId)
                            }
                        },
                        initialBookId = captureInitialBookId,
                        initialPage = captureInitialPage,
                        initialMode = captureInitialMode,
                        openScannerOnStart = captureOpenScanner,
                    )
                }

                modelClass.isAssignableFrom(SearchViewModel::class.java) -> {
                    SearchViewModel(
                        search = { query -> container.searchRepository.search(query) },
                        observeBooks = { container.libraryRepository.observeLibrary() },
                        recentStore = container.recentSearchStore,
                        savedState = savedState,
                        observeAllTopics = { container.topicRepository.observeAll() },
                        observeCollections = { container.libraryRepository.observeCollections() },
                    )
                }

                modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                    SettingsViewModel(
                        accountFlow = container.accountRepository.observeAccount(),
                        pendingFlow = container.accountRepository.observePendingChanges(),
                        syncStatusFlow = container.syncStatus,
                        launchStateFlow = container.launchState,
                        themeFlow = container.themeStore.themeMode,
                        onSyncNow = { container.requestSync() },
                        onThemeSelect = { container.themeStore.setTheme(it) },
                        onUnpair = { container.unpair() },
                        wifiOnlyFlow = container.downloadPreferences.wifiOnly,
                        onWifiOnlyChange = { container.downloadPreferences.setWifiOnly(it) },
                        skipBackwardFlow = container.playbackPreferencesStore.skipBackwardSeconds,
                        onSkipBackwardChange = { container.playbackPreferencesStore.setSkipBackwardSeconds(it) },
                        skipForwardFlow = container.playbackPreferencesStore.skipForwardSeconds,
                        onSkipForwardChange = { container.playbackPreferencesStore.setSkipForwardSeconds(it) },
                        languageFlow = container.languageStore.language,
                        onLanguageSelect = { container.languageStore.setLanguage(it) },
                        updateStateFlow = container.appUpdateController.state,
                        onCheckForUpdates = { container.appUpdateController.checkForUpdates(manual = true) },
                        onDownloadUpdate = { container.appUpdateController.downloadUpdate(it) },
                        onCancelUpdateDownload = { container.appUpdateController.cancelDownload() },
                        onInstallUpdate = { container.appUpdateController.installUpdate() },
                        onRefreshInstallPermission = { container.appUpdateController.refreshInstallPermission() },
                    )
                }

                else -> {
                    error("Unknown ViewModel: ${modelClass.name}")
                }
            }
        @Suppress("UNCHECKED_CAST")
        return viewModel as T
    }

    /** False when the file cannot be read, is not a book, or cannot be stored. */
    private suspend fun addFileBook(
        container: AppContainer,
        uriText: String,
    ): Boolean {
        val context = container.applicationContext
        val uri = uriText.toUri()
        val staged =
            withContext(Dispatchers.IO) {
                try {
                    stageSharedFile(context, uri, displayNameOf(context.contentResolver, uri))
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            } ?: return false
        val metadata =
            withContext(Dispatchers.IO) {
                BookMetadataReader.read(File(staged.stagingPath), staged.kind)
            }
        val title =
            metadata.title?.takeIf { it.isNotBlank() } ?: BookMetadataReader.titleFromFileName(staged.fileName)
        val author = metadata.author?.takeIf { it.isNotBlank() }
        val localId =
            runCatching {
                container.runInAppScope {
                    container.captureRepository.addSharedFileBook(
                        title = title,
                        author = author,
                        format = staged.kind.format,
                        mediaType = staged.kind.mediaType,
                        localFilePath = staged.stagingPath,
                        fileName = staged.fileName,
                        contentType = staged.kind.contentType,
                        totalBytes = staged.totalBytes,
                        sha256 = staged.sha256,
                    )
                }
            }.getOrNull()
        if (localId == null) {
            withContext(Dispatchers.IO) { File(staged.stagingPath).delete() }
            return false
        }
        container.enqueueBookUpload(localId)
        container.requestCaptureSync()
        return true
    }
}

/** The page of one suggested book, addressed by the route's title and author. */
fun discoverBookViewModelFactory(
    container: AppContainer,
    route: DiscoverBookRoute,
): ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            DiscoverBookViewModel(
                title = route.title,
                author = route.author,
                observeBook = container.discoverRepository::observeBook,
                observeSnapshot = container.discoverRepository::observeSnapshot,
                observeReadingList = { container.readingListRepository.observeAll() },
                observeBooks = { container.libraryRepository.observeLibrary() },
                refreshBook = container::refreshDiscoverBook,
                findCopies = container::findDiscoverCopies,
                importCopy = container::importDiscoverCopy,
                saveReadingListEntry = { draft ->
                    container.runInAppScope { container.readingListRepository.save(draft) }
                },
                dismissPick = { key ->
                    container.runInAppScope { container.discoverRepository.dismiss(key) }
                },
                onPendingChange = { container.requestCaptureSync() },
            )
        }
    }
