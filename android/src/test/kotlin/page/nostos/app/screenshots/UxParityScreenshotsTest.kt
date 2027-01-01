package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestinationBuilder
import androidx.navigation.Navigator
import androidx.navigation.NavigatorProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.navigation.HomeRoute
import page.nostos.app.navigation.NotesRoute
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.assistant.AskNostosAvailability
import page.nostos.app.ui.assistant.AskNostosContext
import page.nostos.app.ui.assistant.AskNostosItem
import page.nostos.app.ui.assistant.AskNostosPanel
import page.nostos.app.ui.assistant.AskNostosUiState
import page.nostos.app.ui.components.AccountDockProfile
import page.nostos.app.ui.components.AccountMenuSheetContent
import page.nostos.app.ui.components.NostosNavigationBar
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.reader.epub.ReaderSheet
import page.nostos.app.ui.screens.brain.BrainGraphBuilder
import page.nostos.app.ui.screens.brain.BrainGraphRequest
import page.nostos.app.ui.screens.brain.BrainMapScreen
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.app.ui.screens.brain.MapColourMode
import page.nostos.app.ui.screens.brain.MapControlsSheetContent
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.protocol.AssistantEvidenceHandleWire
import page.nostos.shared.protocol.AssistantEvidenceReferenceWire
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind
import kotlin.reflect.KClass

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class UxParityScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Scene {
        DockHome,
        AccountSheetCloud,
        AccountSheetCloudUnknown,
        AccountSheetSelfHosted,
        AskEmpty,
        AskConversation,
        BrainNotes,
        BrainTopics,
        BrainMap,
        BrainMapSelected,
        BrainMapControls,
        ReaderChrome,
        ReaderTextSheet,
    }

    private var scene by mutableStateOf(Scene.DockHome)
    private var theme by mutableStateOf(ThemeMode.Light)

    private val cloudAccountProfile =
        AccountDockProfile(
            displayName = "Ada Lovelace",
            email = "ada@example.com",
            planName = "Pro",
            origin = "https://app.nostos.page",
            deviceName = "Pixel 10",
            isCloud = true,
        )

    /** Before the server has said whose account it is. */
    private val unknownCloudAccountProfile =
        cloudAccountProfile.copy(displayName = null, email = null, planName = null)

    private val selfHostedAccountProfile =
        AccountDockProfile(
            origin = "https://books.example.com",
            deviceName = "Pixel 10",
            isCloud = false,
        )

    private val kinds =
        listOf(
            TopicKind(id = "kind-idea", name = "Idea", normalizedName = "IDEA", colorKey = "kind-1", sortOrder = 0),
            TopicKind(id = "kind-person", name = "Person", normalizedName = "PERSON", colorKey = "kind-4", sortOrder = 1),
            TopicKind(id = "kind-craft", name = "Craft", normalizedName = "CRAFT", colorKey = "kind-7", sortOrder = 2),
            TopicKind(id = "kind-place", name = "Place", normalizedName = "PLACE", colorKey = "kind-10", sortOrder = 3),
        )

    private val richTopics =
        listOf(
            Topic("t-attention", "Attention", "ATTN", "Paying attention to what matters.", "kind-idea", "reader"),
            Topic("t-memory", "Memory", "MEM", "How recollection reshapes experience.", "kind-idea", "reader"),
            Topic("t-craft", "Slow reading", "SLOW", "Returning to hard passages slowly.", "kind-craft", "reader"),
            Topic("t-sympathy", "Sympathy", "SYMP", "Seeing another person clearly.", "kind-idea", "reader"),
            Topic("t-eliot", "George Eliot", "ELIOT", null, "kind-person", "reader"),
            Topic("t-aurelius", "Marcus Aurelius", "AURELIUS", null, "kind-person", "reader"),
            Topic("t-silence", "Silence", "SILENCE", "Room between sentences.", "kind-idea", "reader"),
            Topic("t-habit", "Habit", "HABIT", null, "kind-craft", "reader"),
            Topic("t-stoicism", "Stoicism", "STOIC", null, "kind-idea", "reader"),
            Topic("t-middlemarch", "Middlemarch", "MID", null, "kind-place", "reader"),
            Topic("t-notebook", "Marginalia", "MARG", "Writing back to the author.", "kind-craft", "reader"),
            Topic("t-time", "Time", "TIME", null, null, null),
        )

    private val richAnnotations: List<Annotation> =
        listOf(
            note(
                id = "n1",
                bookId = SampleData.MIDDLEMARCH_ID,
                topicIds = listOf("t-attention", "t-sympathy", "t-eliot"),
                content = "Eliot treats attention as a moral act.",
                selectedText = "If we had a keen vision and feeling of all ordinary human life…",
            ),
            note(
                id = "n2",
                bookId = SampleData.MIDDLEMARCH_ID,
                topicIds = listOf("t-sympathy", "t-middlemarch", "t-eliot"),
                content = "Provincial life seen from within.",
                selectedText = null,
            ),
            note(
                id = "n3",
                bookId = SampleData.MEDITATIONS_ID,
                topicIds = listOf("t-attention", "t-stoicism", "t-aurelius", "t-habit"),
                content = "Return to the present moment without resentment.",
                selectedText = "The happiness of your life depends upon the quality of your thoughts.",
            ),
            note(
                id = "n4",
                bookId = SampleData.MEDITATIONS_ID,
                topicIds = listOf("t-stoicism", "t-aurelius", "t-silence"),
                content = "Retreat inward whenever you need stillness.",
                selectedText = null,
            ),
            note(
                id = "n5",
                bookId = SampleData.MOBY_ID,
                topicIds = listOf("t-memory", "t-attention", "t-time"),
                content = "Memory stretches a single voyage across decades.",
                selectedText = null,
            ),
            note(
                id = "n6",
                bookId = SampleData.MOBY_ID,
                topicIds = listOf("t-craft", "t-notebook", "t-attention"),
                content = "Read with a pencil so passages answer each other.",
                selectedText = null,
            ),
            note(
                id = "n7",
                bookId = SampleData.FRANKENSTEIN_ID,
                topicIds = listOf("t-sympathy", "t-memory", "t-silence"),
                content = "Isolation makes silence heavy rather than restful.",
                selectedText = null,
            ),
            note(
                id = "n8",
                bookId = SampleData.MIDDLEMARCH_ID,
                topicIds = listOf("t-craft", "t-habit", "t-notebook"),
                content = "A short note right after finishing a chapter sticks best.",
                selectedText = null,
            ),
            note(
                id = "n9",
                bookId = SampleData.MEDITATIONS_ID,
                topicIds = listOf("t-attention", "t-silence", "t-time"),
                content = "Noticing where the morning goes.",
                selectedText = null,
            ),
            note(
                id = "n10",
                bookId = SampleData.MIDDLEMARCH_ID,
                topicIds = listOf("t-middlemarch", "t-sympathy"),
                content = "Every neighbour carries an unseen history.",
                selectedText = null,
            ),
        )

    private fun note(
        id: String,
        bookId: String,
        topicIds: List<String>,
        content: String,
        selectedText: String?,
    ) = Annotation(
        id = id,
        bookId = bookId,
        kind = if (selectedText != null) AnnotationKind.Passage else AnnotationKind.Note,
        selectedText = selectedText,
        content = content,
        highlightColour = "amber",
        cfiRange = null,
        sourceAnchorKind = "epub_cfi",
        sourceAnchorValue = null,
        contextBefore = null,
        contextAfter = null,
        passageTitle = null,
        passageEnd = null,
        topicIds = topicIds,
        placedState = if (topicIds.isEmpty()) PlacedState.NotPlaced else PlacedState.Placed,
        createdAtMillis = 1_790_000_000_000L,
        updatedAtMillis = 1_790_000_000_000L,
        deletedAtMillis = null,
    )

    private fun richBrainState(place: BrainPlace): NotesUiState {
        val kindMap = kinds.associateBy { it.id }
        val entries =
            richAnnotations.map { ann ->
                val book = SampleData.summaries.firstOrNull { it.id == ann.bookId }
                NoteEntry(
                    annotation = ann,
                    bookTitle = book?.title,
                    author = book?.author,
                    topics =
                        ann.topicIds.mapNotNull { tid ->
                            richTopics.firstOrNull { it.id == tid }?.let { t ->
                                NoteTopic(t.id, t.name, t.kindId?.let(kindMap::get))
                            }
                        },
                )
            }
        val summaries =
            richTopics
                .map { topic ->
                    val matching = entries.filter { it.annotation.topicIds.contains(topic.id) }
                    BrainTopicSummary(
                        topic = topic,
                        kind = topic.kindId?.let(kindMap::get),
                        noteCount = matching.size,
                        bookCount = matching.map { it.annotation.bookId }.distinct().size,
                        updatedAtMillis = matching.maxOfOrNull { it.annotation.updatedAtMillis } ?: 0L,
                    )
                }.sortedByDescending { it.noteCount }
        val groups =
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
                }
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            order = NotesOrder.Newest,
            place = place,
            groups = groups,
            totalNotes = entries.size,
            passagesCount = entries.count { it.annotation.kind == AnnotationKind.Passage },
            unsortedCount = 0,
            allTopics = summaries,
            topicKinds = kinds,
            topics = summaries,
            allEntries = entries,
            topicIdsByName = topicIdsByName(richTopics),
        )
    }

    private fun capture(
        name: String,
        targetScene: Scene,
        targetTheme: ThemeMode,
        waitForTag: String? = null,
    ) {
        composeRule.runOnIdle {
            scene = targetScene
            theme = targetTheme
        }
        composeRule.waitForIdle()
        if (waitForTag != null) {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag(waitForTag).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
        }
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun uxParityScreens() {
        composeRule.setContent {
            TestScreenshotSurface(theme) {
                RenderScene(scene)
            }
        }

        listOf(ThemeMode.Light to "light", ThemeMode.Dark to "dark").forEach { (mode, suffix) ->
            capture("ux-dock-home-$suffix.png", Scene.DockHome, mode)
            capture("ux-account-sheet-$suffix.png", Scene.AccountSheetCloud, mode)
            capture("ux-account-sheet-unknown-$suffix.png", Scene.AccountSheetCloudUnknown, mode)
            capture("ux-account-sheet-selfhosted-$suffix.png", Scene.AccountSheetSelfHosted, mode)
            capture("ux-ask-empty-$suffix.png", Scene.AskEmpty, mode)
            capture("ux-ask-chat-$suffix.png", Scene.AskConversation, mode)
            capture("ux-brain-notes-$suffix.png", Scene.BrainNotes, mode)
            capture("ux-brain-topics-$suffix.png", Scene.BrainTopics, mode)
            capture("ux-brain-map-$suffix.png", Scene.BrainMap, mode, waitForTag = "brain-map-canvas")
            capture("ux-brain-map-selected-$suffix.png", Scene.BrainMapSelected, mode, waitForTag = "brain-map-selected-card")
            capture("ux-brain-map-controls-$suffix.png", Scene.BrainMapControls, mode)
            capture("ux-reader-chrome-$suffix.png", Scene.ReaderChrome, mode)
            capture("ux-reader-text-sheet-$suffix.png", Scene.ReaderTextSheet, mode)
        }
    }

    @Composable
    private fun RenderScene(current: Scene) {
        when (current) {
            Scene.DockHome -> {
                val moby = SampleData.summaries.first { it.id == SampleData.MOBY_ID }
                val middlemarch = SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }
                val meditations = SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID }
                val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
                Column(modifier = Modifier.fillMaxSize()) {
                    HomeScreen(
                        state =
                            HomeUiState(
                                loaded = true,
                                greetingDay = "Tuesday",
                                greetingPart = DayPart.Morning,
                                current = moby.copy(readingStatus = ReadingStatus.Reading, progressPercent = 8.0),
                                openBooks =
                                    listOf(
                                        middlemarch.copy(readingStatus = ReadingStatus.Reading, progressPercent = 31.0),
                                        meditations.copy(readingStatus = ReadingStatus.Reading, progressPercent = 31.0),
                                    ),
                                hasAnyBooks = true,
                                highlight =
                                    HomeHighlight(
                                        annotationId = silence.id,
                                        bookId = silence.bookId,
                                        bookTitle = "Middlemarch",
                                        author = "George Eliot",
                                        quote = silence.selectedText.orEmpty(),
                                        pen = silence.highlightColour,
                                        passage = silence.passageTitle,
                                        monthName = "October",
                                    ),
                            ),
                        onOpenSettings = {},
                        onConnectAgain = {},
                        onRefresh = {},
                        onOpenLibrary = {},
                        onOpenBook = { _, _ -> },
                        onOpenToRead = {},
                        modifier = Modifier.weight(1f),
                    )
                    NostosNavigationBar(
                        currentDestination = navDestinationFor(HomeRoute::class),
                        onSelect = {},
                        askSelected = false,
                        onAskClick = {},
                        accountProfile = cloudAccountProfile,
                        accountSelected = false,
                        onAccountClick = {},
                    )
                }
            }

            Scene.AccountSheetCloud, Scene.AccountSheetCloudUnknown, Scene.AccountSheetSelfHosted -> {
                val profile =
                    when (current) {
                        Scene.AccountSheetCloud -> cloudAccountProfile
                        Scene.AccountSheetCloudUnknown -> unknownCloudAccountProfile
                        else -> selfHostedAccountProfile
                    }
                val colors = NostosTheme.colors
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(colors.background),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(1f))
                        NostosNavigationBar(
                            currentDestination = navDestinationFor(HomeRoute::class),
                            onSelect = {},
                            askSelected = false,
                            onAskClick = {},
                            accountProfile = profile,
                            accountSelected = true,
                            onAccountClick = {},
                        )
                    }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.36f)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                    .background(colors.surface),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .padding(top = 10.dp, bottom = 6.dp)
                                        .size(width = 36.dp, height = 4.dp)
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(colors.border),
                            )
                            AccountMenuSheetContent(
                                profile = profile,
                                onOpenSearch = {},
                                onOpenSettings = {},
                                onOpenDownloads = {},
                                onOpenBilling = {},
                                onOpenFeedback = {},
                                onConnectAgain = {},
                                onSignOut = {},
                            )
                        }
                    }
                }
            }

            Scene.AskEmpty -> {
                AskNostosPanel(
                    state =
                        AskNostosUiState(
                            context = AskNostosContext(route = "home"),
                            availability = AskNostosAvailability.Available,
                        ),
                    onDismiss = {},
                    onSend = { true },
                    onAnswerContinuation = { _, _ -> true },
                    onStop = {},
                    onRetry = {},
                    onNewConversation = {},
                    onRetryAvailability = {},
                    onApplyChangeset = {},
                    onDiscardChangeset = {},
                    onUndoChangeset = {},
                    onEvidenceClick = {},
                    onSourceClick = {},
                )
            }

            Scene.AskConversation -> {
                AskNostosPanel(
                    state =
                        AskNostosUiState(
                            context = AskNostosContext(route = "book", bookId = SampleData.MIDDLEMARCH_ID, bookTitle = "Middlemarch"),
                            availability = AskNostosAvailability.Available,
                            conversationId = "conv-1",
                            items =
                                listOf(
                                    AskNostosItem.User("u1", "How does Eliot connect attention and sympathy in my notes?"),
                                    AskNostosItem.Assistant(
                                        id = "a1",
                                        turnId = "t1",
                                        reply =
                                            "Across your **Middlemarch** notes, Eliot treats attention as the precursor to sympathy:\n\n" +
                                                "- Seeing neighbours from the inside rather than as provincial types.\n" +
                                                "- Noticing ordinary moments before they harden into habit.",
                                        evidence =
                                            listOf(
                                                AssistantEvidenceReferenceWire(
                                                    handle =
                                                        AssistantEvidenceHandleWire(
                                                            kind = "note",
                                                            noteId = SampleData.ANNOTATION_SILENCE,
                                                            bookId = SampleData.MIDDLEMARCH_ID,
                                                        ),
                                                    label = "Middlemarch · Chapter 20",
                                                    excerpt = "Eliot treats attention as a moral act.",
                                                    bookTitle = "Middlemarch",
                                                    bookAuthor = "George Eliot",
                                                ),
                                            ),
                                        isStreaming = false,
                                    ),
                                ),
                        ),
                    onDismiss = {},
                    onSend = { true },
                    onAnswerContinuation = { _, _ -> true },
                    onStop = {},
                    onRetry = {},
                    onNewConversation = {},
                    onRetryAvailability = {},
                    onApplyChangeset = {},
                    onDiscardChangeset = {},
                    onUndoChangeset = {},
                    onEvidenceClick = {},
                    onSourceClick = {},
                )
            }

            Scene.BrainNotes -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    SampleBrainScreen(richBrainState(BrainPlace.All), Modifier.weight(1f))
                    NostosNavigationBar(
                        currentDestination = navDestinationFor(NotesRoute::class),
                        onSelect = {},
                        askSelected = false,
                        onAskClick = {},
                        accountProfile = cloudAccountProfile,
                        accountSelected = false,
                        onAccountClick = {},
                    )
                }
            }

            Scene.BrainTopics -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    SampleBrainScreen(richBrainState(BrainPlace.Topics), Modifier.weight(1f))
                    NostosNavigationBar(
                        currentDestination = navDestinationFor(NotesRoute::class),
                        onSelect = {},
                        askSelected = false,
                        onAskClick = {},
                        accountProfile = cloudAccountProfile,
                        accountSelected = false,
                        onAccountClick = {},
                    )
                }
            }

            Scene.BrainMap -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    SampleBrainScreen(richBrainState(BrainPlace.Map), Modifier.weight(1f))
                    NostosNavigationBar(
                        currentDestination = navDestinationFor(NotesRoute::class),
                        onSelect = {},
                        askSelected = false,
                        onAskClick = {},
                        accountProfile = cloudAccountProfile,
                        accountSelected = false,
                        onAccountClick = {},
                    )
                }
            }

            Scene.BrainMapSelected -> {
                val mapState = richBrainState(BrainPlace.Map)
                Column(modifier = Modifier.fillMaxSize()) {
                    BrainMapScreen(
                        state = mapState,
                        aroundTopicId = null,
                        depth = 1,
                        minSharedNotes = 1,
                        onClearScope = {},
                        onDepthSelect = {},
                        onStrengthSelect = {},
                        onMapAround = {},
                        onOpenTopic = {},
                        onSetTopicKind = { _, _ -> },
                        initialSelectedNodeId = "t-attention",
                        modifier = Modifier.weight(1f),
                    )
                    NostosNavigationBar(
                        currentDestination = navDestinationFor(NotesRoute::class),
                        onSelect = {},
                        askSelected = false,
                        onAskClick = {},
                        accountProfile = cloudAccountProfile,
                        accountSelected = false,
                        onAccountClick = {},
                    )
                }
            }

            Scene.BrainMapControls -> {
                val mapState = richBrainState(BrainPlace.Map)
                val graph =
                    BrainGraphBuilder.build(
                        BrainGraphRequest(
                            topics = mapState.allTopics.map { it.topic },
                            kindById = mapState.topicKinds.associateBy { it.id },
                            annotations = mapState.allEntries.map { it.annotation },
                        ),
                    )
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(NostosTheme.colors.background),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(NostosTheme.colors.surface)
                                .padding(top = 16.dp),
                    ) {
                        MapControlsSheetContent(
                            state = mapState,
                            graph = graph,
                            colourMode = MapColourMode.Kind,
                            minSharedNotes = 1,
                            aroundTopicId = "t-attention",
                            depth = 2,
                            hiddenKinds = setOf("kind-place"),
                            onColourModeSelect = {},
                            onToggleKind = {},
                            onShowAllKinds = {},
                            onStrengthSelect = {},
                            onDepthSelect = {},
                            onClearScope = {},
                            onReset = {},
                            onClose = {},
                        )
                    }
                }
            }

            Scene.ReaderChrome -> {
                val readerState =
                    EpubReaderUiState(
                        bookId = SampleData.MOBY_ID,
                        loading = false,
                        error = false,
                        bookTitle = "Moby-Dick",
                        bookAuthor = "Herman Melville",
                        localPath = "/books/moby.epub",
                        startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 18.0),
                        preferences = ReaderPreferences(),
                        currentHref = "ch1.xhtml",
                        percent = 18.0,
                        chromeVisible = true,
                    )
                EpubReaderOverlay(
                    state = readerState,
                    actions = EpubReaderActions(),
                )
            }

            Scene.ReaderTextSheet -> {
                val readerState =
                    EpubReaderUiState(
                        bookId = SampleData.MOBY_ID,
                        loading = false,
                        error = false,
                        bookTitle = "Moby-Dick",
                        bookAuthor = "Herman Melville",
                        localPath = "/books/moby.epub",
                        startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 18.0),
                        preferences = ReaderPreferences(),
                        currentHref = "ch1.xhtml",
                        percent = 18.0,
                        sheet = ReaderSheet.Text,
                    )
                EpubReaderOverlay(
                    state = readerState,
                    actions = EpubReaderActions(),
                )
            }
        }
    }

    @Navigator.Name("fake")
    private class FakeNavigator : Navigator<NavDestination>() {
        override fun createDestination(): NavDestination = NavDestination(this)
    }

    private fun navDestinationFor(routeClass: KClass<*>): NavDestination {
        val navigator = FakeNavigator()
        val provider = NavigatorProvider().apply { addNavigator(navigator) }
        return NavDestinationBuilder(provider.getNavigator<FakeNavigator>("fake"), routeClass, emptyMap()).build()
    }

    @Composable
    private fun SampleBrainScreen(
        state: NotesUiState,
        modifier: Modifier = Modifier,
    ) {
        BrainScreen(
            state = state,
            onPlaceSelect = {},
            onOrderSelect = {},
            onGroupingSelect = {},
            onBookFilterSelect = {},
            onClearListFilters = {},
            onQueryChange = {},
            onOpenNote = { _, _ -> },
            onEditNote = {},
            onDeleteNote = {},
            onUndoDelete = {},
            onEditTextChange = {},
            onUpdateEditColour = {},
            onApplyEditTopicSuggestion = {},
            onAddEditTopic = {},
            onRemoveEditTopic = {},
            onSaveEdit = {},
            onCancelEdit = {},
            onOpenTopic = {},
            onCloseTopic = {},
            onPlayClip = {},
            onOpenCapture = {},
            onOpenLibrary = {},
            onRetry = {},
            onTopicQueryChange = {},
            onTopicSortSelect = {},
            onTopicKindFilterSelect = {},
            onClearTopicFilters = {},
            onSaveTopicDescription = { _, _ -> },
            onSetTopicKind = { _, _ -> },
            onSelectTopicWith = {},
            onStartTriage = {},
            onTriageToggleTopic = {},
            onTriageAddTopic = {},
            onTriageSaveAndNext = {},
            onTriageSkip = {},
            onTriagePrevious = {},
            onTriageExit = {},
            modifier = modifier,
        )
    }
}
