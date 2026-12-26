package page.nostos.app.ui.screens.brain

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.book.allBookFeatures
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-mdpi", application = Application::class)
class BrainMapNavigationAndOverflowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    private fun makeAnnotation(
        id: String,
        topicIds: List<String>,
        timestamp: Long,
    ): Annotation =
        Annotation(
            id = id,
            bookId = SampleData.MIDDLEMARCH_ID,
            kind = AnnotationKind.Note,
            selectedText = "Quote $id",
            content = "Note $id",
            highlightColour = "sage",
            cfiRange = null,
            sourceAnchorKind = "unknown",
            sourceAnchorValue = null,
            contextBefore = null,
            contextAfter = null,
            passageTitle = null,
            passageEnd = null,
            topicIds = topicIds,
            placedState = PlacedState.Unknown,
            createdAtMillis = timestamp,
            updatedAtMillis = timestamp,
            deletedAtMillis = null,
        )

    private fun buildDenseNotesState(topicCount: Int = 120): NotesUiState {
        val kinds =
            listOf("Person", "Concept", "Place", "Theme", "Book").mapIndexed { index, name ->
                TopicKind(
                    id = "kind-$index",
                    name = name,
                    normalizedName = name.uppercase(),
                    colorKey = "kind-${index + 1}",
                    sortOrder = index,
                )
            }
        val topics =
            (0 until topicCount).map { index ->
                val kindId = kinds[index % kinds.size].id
                Topic(
                    id = "t-$index",
                    name = "Topic $index",
                    normalizedName = "TOPIC $index",
                    description = null,
                    kindId = kindId,
                    kindSource = "reader",
                )
            }
        val entries =
            buildList {
                val clusterSize = 20
                val clusters = maxOf(1, topicCount / clusterSize)
                for (c in 0 until clusters) {
                    val base = c * clusterSize
                    val size = minOf(clusterSize, topicCount - base)
                    for (i in 0 until size) {
                        val ids =
                            listOf(
                                topics[base + (i % minOf(3, size))].id,
                                topics[base + i].id,
                                topics[base + ((i + 1) % size)].id,
                            ).distinct()
                        val annotation =
                            makeAnnotation(
                                id = "a-$c-$i",
                                topicIds = ids,
                                timestamp = SampleData.DECEMBER_10 + c * 100L + i,
                            )
                        add(
                            NoteEntry(
                                annotation = annotation,
                                bookTitle = "Middlemarch",
                                author = "George Eliot",
                                topics =
                                    ids.map { id ->
                                        val topic = topics.first { it.id == id }
                                        NoteTopic(topic.id, topic.name, kinds.firstOrNull { it.id == topic.kindId })
                                    },
                            ),
                        )
                    }
                    if (clusters > 1) {
                        val bridgeIds = listOf(topics[base].id, topics[((c + 1) % clusters) * clusterSize].id)
                        val bridgeAnnotation =
                            makeAnnotation(
                                id = "bridge-$c",
                                topicIds = bridgeIds,
                                timestamp = SampleData.DECEMBER_10 + 50_000L + c,
                            )
                        add(
                            NoteEntry(
                                annotation = bridgeAnnotation,
                                bookTitle = "Middlemarch",
                                author = "George Eliot",
                                topics =
                                    bridgeIds.map { id ->
                                        val topic = topics.first { it.id == id }
                                        NoteTopic(topic.id, topic.name, kinds.firstOrNull { it.id == topic.kindId })
                                    },
                            ),
                        )
                    }
                }
            }
        val summaries =
            topics.map { topic ->
                val count = entries.count { topic.id in it.annotation.topicIds }
                BrainTopicSummary(
                    topic = topic,
                    kind = kinds.firstOrNull { it.id == topic.kindId },
                    noteCount = count,
                    bookCount = 1,
                    updatedAtMillis = SampleData.DECEMBER_10,
                )
            }
        return NotesUiState(
            place = BrainPlace.Map,
            allEntries = entries,
            allTopics = summaries,
            topics = summaries,
            topicKinds = kinds,
            loaded = true,
        )
    }

    @Test
    fun denseGraphFitZoomAndClampingKeepMapNavigable() {
        val state = buildDenseNotesState(topicCount = 150)
        val graph =
            BrainGraphBuilder.build(
                BrainGraphRequest(
                    topics = state.allTopics.map { it.topic },
                    kindById = state.topicKinds.associateBy { it.id },
                    annotations = state.allEntries.map { it.annotation },
                ),
            )
        val bounds = computeGraphBounds(graph)
        val canvasSize = IntSize(width = 720, height = 1300)
        val density = 2f
        val fit = computeFitCamera(graph, bounds, canvasSize, density)
        val minZoom = computeMinZoom(fit.zoom)

        assertTrue("Expected fit zoom to shrink below old 0.35f floor for 150 nodes on 360dp screen, got ${fit.zoom}", fit.zoom < 0.35f)
        assertTrue("Expected minZoom <= fitZoom", minZoom <= fit.zoom)

        // All nodes must fit inside the viewport under the fit camera
        val scale = fit.zoom * density
        val centerX = canvasSize.width / 2f
        val centerY = canvasSize.height / 2f
        for (node in graph.nodes) {
            val sx = centerX + fit.panX + node.x * scale
            val sy = centerY + fit.panY + node.y * scale
            assertTrue("Node ${node.id} x=$sx out of bounds [0, ${canvasSize.width}]", sx in 0f..canvasSize.width.toFloat())
            assertTrue("Node ${node.id} y=$sy out of bounds [0, ${canvasSize.height}]", sy in 0f..canvasSize.height.toFloat())
        }

        // Pan clamping keeps the graph reachable even after an extreme pan
        val clamped = clampMapCamera(MapCamera(panX = 1_000_000f, panY = -1_000_000f, zoom = 2f), bounds, canvasSize, density, minZoom)
        assertTrue("Clamped panX should be bounded, got ${clamped.panX}", clamped.panX < 50_000f)
        assertTrue("Clamped panY should be bounded, got ${clamped.panY}", clamped.panY > -50_000f)

        // Sub-linear node radius scaling opens up screen-space gaps as you zoom in
        val sampleNode = graph.nodes.first()
        val worldGap = 40f
        val gapRatioOverview = (worldGap * 0.3f * density) / (2f * nodeScreenRadiusPx(sampleNode, 0.3f, density))
        val gapRatioMid = (worldGap * 1.0f * density) / (2f * nodeScreenRadiusPx(sampleNode, 1.0f, density))
        val gapRatioClose = (worldGap * 3.0f * density) / (2f * nodeScreenRadiusPx(sampleNode, 3.0f, density))
        assertTrue(
            "Zooming in should expand relative space between nodes ($gapRatioOverview < $gapRatioMid < $gapRatioClose)",
            gapRatioOverview < gapRatioMid && gapRatioMid < gapRatioClose,
        )

        // Zooming around an off-center anchor keeps that world point under the anchor
        val anchor = Offset(220f, 380f)
        val zoomed =
            zoomCameraAround(
                current = fit,
                targetZoom = fit.zoom * 2.5f,
                anchorOffset = anchor,
                canvasSize = canvasSize,
                bounds = bounds,
                density = density,
                minZoom = minZoom,
            )
        val worldBeforeX = (anchor.x - centerX - fit.panX) / (fit.zoom * density)
        val worldBeforeY = (anchor.y - centerY - fit.panY) / (fit.zoom * density)
        val worldAfterX = (anchor.x - centerX - zoomed.panX) / (zoomed.zoom * density)
        val worldAfterY = (anchor.y - centerY - zoomed.panY) / (zoomed.zoom * density)
        assertEquals(worldBeforeX, worldAfterX, 1.5f)
        assertEquals(worldBeforeY, worldAfterY, 1.5f)
    }

    @Test
    fun denseMapRendersZoomButtonsAndRespondsToTaps() {
        val state = buildDenseNotesState(topicCount = 120)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainMapScreen(
                    state = state,
                    aroundTopicId = null,
                    depth = 1,
                    minSharedNotes = 1,
                    onClearScope = {},
                    onDepthSelect = {},
                    onStrengthSelect = {},
                    onMapAround = {},
                    onOpenTopic = {},
                    onSetTopicKind = { _, _ -> },
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("brain-map-canvas").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("brain-map-canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-map-zoom-in").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-map-zoom-out").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-map-fit").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun brainTopRightOverflowButtonAlignsNearRightEdgeWithoutOverlap() {
        val screenWidth = 412.dp
        val brainState = buildDenseNotesState(topicCount = 12)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainScreen(
                    state = brainState,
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
                )
            }
        }
        composeRule.waitForIdle()
        val brainMenuBounds = composeRule.onNodeWithTag("brain-menu").getUnclippedBoundsInRoot()
        val brainPlusBounds = composeRule.onNodeWithTag("brain-capture").getUnclippedBoundsInRoot()
        assertTrue(
            "Brain overflow right edge (${brainMenuBounds.right}) should be near right edge ($screenWidth)",
            brainMenuBounds.right in (screenWidth - 8.dp)..screenWidth,
        )
        assertTrue("Brain overflow width should be >= 48dp", brainMenuBounds.right - brainMenuBounds.left >= 48.dp)
        assertTrue("Brain + and overflow buttons must not overlap", brainPlusBounds.right <= brainMenuBounds.left + 1.dp)
    }

    @Test
    fun bookTopRightOverflowButtonAlignsNearRightEdge() {
        val screenWidth = 412.dp
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state =
                        BookUiState(
                            loaded = true,
                            detail = SampleData.middlemarchDetail,
                            primaryAction = BookPrimaryAction.Download,
                            features = allBookFeatures(),
                        ),
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                )
            }
        }
        composeRule.waitForIdle()
        val moreBounds =
            composeRule
                .onNodeWithContentDescription(app.getString(R.string.book_more_actions))
                .getUnclippedBoundsInRoot()
        assertTrue(
            "Book overflow right edge (${moreBounds.right}) should be near right edge ($screenWidth)",
            moreBounds.right in (screenWidth - 8.dp)..screenWidth,
        )
        assertTrue("Book overflow touch target width should be >= 48dp", moreBounds.right - moreBounds.left >= 48.dp)
    }

    @Test
    fun libraryTopRightOverflowButtonAlignsNearRightEdge() {
        val screenWidth = 412.dp
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                LibraryScreen(
                    state =
                        LibraryUiState(
                            books = SampleData.summaries,
                            loaded = true,
                        ),
                    onQueryChange = {},
                    onToggleView = {},
                    onToggleOptions = {},
                    onSortSelect = {},
                    onTypeToggle = {},
                    onStatusToggle = {},
                    onDownloadedToggle = {},
                    onCollectionToggle = {},
                    onClearFilters = {},
                    onClearSearchAndFilters = {},
                    onSync = {},
                    onRetry = {},
                    onOpenBook = {},
                )
            }
        }
        composeRule.waitForIdle()
        val menuBounds = composeRule.onNodeWithTag("library-toolbar-menu").getUnclippedBoundsInRoot()
        val addBounds = composeRule.onNodeWithTag("library-add-book").getUnclippedBoundsInRoot()
        assertTrue(
            "Library overflow right edge (${menuBounds.right}) should be near right edge ($screenWidth)",
            menuBounds.right in (screenWidth - 8.dp)..screenWidth,
        )
        assertTrue("Library overflow touch target width should be >= 48dp", menuBounds.right - menuBounds.left >= 48.dp)
        assertTrue("Library + and overflow buttons must not overlap", addBounds.right <= menuBounds.left + 1.dp)
    }
}
