package page.nostos.app.ui.screens.brain

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.R
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.screens.notes.BrainCoTopic
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.TopicKindDarkColors
import page.nostos.app.ui.theme.TopicKindDarkNone
import page.nostos.app.ui.theme.TopicKindLightColors
import page.nostos.app.ui.theme.TopicKindLightNone
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.topicNameKey
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

internal enum class MapColourMode {
    Kind,
    Cluster,
    None,
}

internal data class MapCamera(
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
)

internal data class MapGraphBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
)

private data class IndexedGraphEdge(
    val fromIndex: Int,
    val toIndex: Int,
    val fromId: String,
    val toId: String,
    val strength: Float,
)

private const val MIN_ZOOM_DEFAULT = 0.30f
private const val MIN_ZOOM_FLOOR = 0.14f
private const val MAX_ZOOM = 8.0f
private const val MAX_AUTO_FIT_ZOOM = 1.65f
private const val FOCUS_ZOOM = 1.45f
private const val DOUBLE_TAP_ZOOM = 1.85f
private const val DOUBLE_TAP_ZOOM_STEP = 2.0f
private const val RAIL_ZOOM_STEP = 1.6f
private const val MIN_HIT_RADIUS_DP = 24f
private const val HIT_SLOP_EXTRA_DP = 6f
private const val MIN_NODE_RADIUS = BrainGraphBuilder.MIN_DISPLAY_RADIUS
private const val MAX_NODE_RADIUS = BrainGraphBuilder.MAX_DISPLAY_RADIUS
private const val MIN_SCREEN_NODE_RADIUS_DP = 3.5f
private const val MAX_SCREEN_NODE_RADIUS_DP = 26f
private const val DENSE_EDGE_THRESHOLD = 160
private const val EDGE_LOD_MIN_ZOOM = 0.35f
private const val EDGE_LOD_FULL_ZOOM = 0.95f
private const val MAX_VISIBLE_LABELS = 28
private const val MIN_FLING_VELOCITY_DP = 120f
private const val FLING_FRICTION_MULTIPLIER = 2.4f
private const val CAMERA_ANIMATION_MILLIS = 260
private const val LEGEND_NONE_KEY = BrainGraphBuilder.NO_KIND
private const val FIND_RESULT_LIMIT = 20
private const val CO_TOPIC_CARD_LIMIT = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrainMapScreen(
    state: NotesUiState,
    aroundTopicId: String?,
    depth: Int,
    minSharedNotes: Int,
    onClearScope: () -> Unit,
    onDepthSelect: (Int) -> Unit,
    onStrengthSelect: (Int) -> Unit,
    onMapAround: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onSetTopicKind: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
    focusMode: Boolean = false,
    onToggleFocusMode: () -> Unit = {},
    initialSelectedNodeId: String? = null,
) {
    val colors = NostosTheme.colors
    val density = LocalDensity.current.density
    val defaultMode = if (state.allTopics.any { it.topic.kindId != null }) MapColourMode.Kind else MapColourMode.Cluster
    var colourChoice by rememberSaveable { mutableStateOf<String?>(null) }
    val colourMode =
        colourChoice
            ?.let { stored -> MapColourMode.entries.firstOrNull { it.name == stored } }
            ?: defaultMode
    var hiddenKindsList by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val hiddenKinds = remember(hiddenKindsList) { hiddenKindsList.toSet() }
    var selectedNodeId by rememberSaveable { mutableStateOf(initialSelectedNodeId) }
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var controlsOpen by rememberSaveable { mutableStateOf(false) }
    var kindPickerTopicId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var cameraJob by remember { mutableStateOf<Job?>(null) }
    var camera by remember { mutableStateOf(MapCamera()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var lastFittedSignature by remember { mutableStateOf<String?>(null) }
    var pendingFocusId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = findOpen || selectedNodeId != null || focusMode) {
        when {
            findOpen -> {
                findOpen = false
                findQuery = ""
            }

            selectedNodeId != null -> {
                selectedNodeId = null
            }

            focusMode -> {
                onToggleFocusMode()
            }
        }
    }

    val request =
        remember(
            state.allTopics,
            state.allEntries,
            state.topicKinds,
            minSharedNotes,
            aroundTopicId,
            depth,
            hiddenKinds,
        ) {
            BrainGraphRequest(
                topics = state.allTopics.map { it.topic },
                kindById = state.topicKinds.associateBy { it.id },
                annotations = state.allEntries.map { it.annotation },
                minSharedNotes = minSharedNotes,
                aroundTopicId = aroundTopicId,
                depth = depth,
                hiddenKindIds = hiddenKinds,
            )
        }
    val signature = remember(request) { BrainGraphBuilder.signature(request) }
    val graph by
        produceState<BrainGraph?>(initialValue = null, signature) {
            value = withContext(Dispatchers.Default) { BrainGraphBuilder.build(request) }
        }

    val currentGraph = graph
    val nodesById = remember(currentGraph) { currentGraph?.nodes?.associateBy { it.id }.orEmpty() }
    val graphBounds = remember(currentGraph) { currentGraph?.let(::computeGraphBounds) }
    val fitCamera =
        remember(currentGraph, graphBounds, canvasSize, density) {
            if (currentGraph != null && graphBounds != null) {
                computeFitCamera(currentGraph, graphBounds, canvasSize, density)
            } else {
                MapCamera()
            }
        }
    val minZoom = remember(fitCamera) { computeMinZoom(fitCamera.zoom) }

    fun clampCurrent(target: MapCamera): MapCamera {
        val bounds = graphBounds ?: return target.copy(zoom = target.zoom.coerceIn(minZoom, MAX_ZOOM))
        return clampMapCamera(
            camera = target,
            bounds = bounds,
            canvasSize = canvasSize,
            density = density,
            minZoom = minZoom,
        )
    }

    fun animateCameraTo(target: MapCamera) {
        cameraJob?.cancel()
        val clampedTarget = clampCurrent(target)
        val start = camera
        cameraJob =
            scope.launch {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = CAMERA_ANIMATION_MILLIS),
                ) { progress, _ ->
                    camera =
                        MapCamera(
                            panX = start.panX + (clampedTarget.panX - start.panX) * progress,
                            panY = start.panY + (clampedTarget.panY - start.panY) * progress,
                            zoom = start.zoom + (clampedTarget.zoom - start.zoom) * progress,
                        )
                }
            }
    }

    fun flingCamera(velocity: Offset) {
        val bounds = graphBounds ?: return
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return
        cameraJob?.cancel()
        val startPan = Offset(camera.panX, camera.panY)
        val startZoom = camera.zoom
        cameraJob =
            scope.launch {
                var previous = startPan
                AnimationState(
                    typeConverter = Offset.VectorConverter,
                    initialValue = startPan,
                    initialVelocity = velocity,
                ).animateDecay(
                    animationSpec = exponentialDecay(frictionMultiplier = FLING_FRICTION_MULTIPLIER),
                ) {
                    val clamped =
                        clampMapCamera(
                            camera = MapCamera(panX = value.x, panY = value.y, zoom = startZoom),
                            bounds = bounds,
                            canvasSize = canvasSize,
                            density = density,
                            minZoom = minZoom,
                        )
                    camera = clamped
                    val applied = Offset(clamped.panX, clamped.panY)
                    val hitBound = abs(clamped.panX - value.x) > 1f && abs(clamped.panY - value.y) > 1f
                    if (hitBound && (applied - previous).getDistance() < 0.5f) {
                        cancelAnimation()
                    }
                    previous = applied
                }
            }
    }

    fun fitCameraToGraph(
        targetGraph: BrainGraph,
        animated: Boolean,
    ) {
        val bounds = computeGraphBounds(targetGraph)
        val target = computeFitCamera(targetGraph, bounds, canvasSize, density)
        if (animated) {
            animateCameraTo(target)
        } else {
            cameraJob?.cancel()
            camera = target
        }
    }

    fun focusCameraOn(
        node: BrainGraphNode,
        minTargetZoom: Float = FOCUS_ZOOM,
        cardOffset: Boolean = true,
    ) {
        val targetZoom = maxOf(camera.zoom, minTargetZoom).coerceAtMost(MAX_ZOOM)
        val verticalOffsetPx = if (cardOffset) -56f * density else 0f
        val target =
            MapCamera(
                panX = -node.x * targetZoom * density,
                panY = verticalOffsetPx - node.y * targetZoom * density,
                zoom = targetZoom,
            )
        animateCameraTo(target)
    }

    fun zoomAroundOffset(
        targetZoom: Float,
        anchorOffset: Offset,
    ) {
        val bounds = graphBounds ?: return
        val target =
            zoomCameraAround(
                current = camera,
                targetZoom = targetZoom,
                anchorOffset = anchorOffset,
                canvasSize = canvasSize,
                bounds = bounds,
                density = density,
                minZoom = minZoom,
            )
        animateCameraTo(target)
    }

    LaunchedEffect(graph, signature, canvasSize) {
        val current = graph ?: return@LaunchedEffect
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@LaunchedEffect
        if (lastFittedSignature != signature) {
            lastFittedSignature = signature
            if (pendingFocusId == null) {
                fitCameraToGraph(current, animated = false)
            }
        }
    }

    LaunchedEffect(graph, pendingFocusId) {
        val pending = pendingFocusId ?: return@LaunchedEffect
        val node = graph?.nodes?.firstOrNull { it.id == pending } ?: return@LaunchedEffect
        pendingFocusId = null
        focusCameraOn(node)
    }
    val selectedSummary =
        selectedNodeId?.let { id ->
            if (nodesById.containsKey(id)) {
                state.allTopics.firstOrNull { it.topic.id == id }
            } else {
                null
            }
        }
    val hasActiveControls = hiddenKinds.isNotEmpty() || minSharedNotes > 1 || aroundTopicId != null
    val fillColors =
        remember(currentGraph, colourMode, colors.isLight) {
            val palette = if (colors.isLight) TopicKindLightColors else TopicKindDarkColors
            val none = if (colors.isLight) TopicKindLightNone else TopicKindDarkNone
            currentGraph
                ?.nodes
                ?.associate { node ->
                    val color =
                        when (colourMode) {
                            MapColourMode.Kind -> topicKindColor(node.kindColorKey, colors.isLight)
                            MapColourMode.Cluster -> palette[node.cluster.mod(palette.size)]
                            MapColourMode.None -> none
                        }
                    node.id to color
                }.orEmpty()
        }

    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
        when {
            currentGraph == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.brain_map_loading),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                }
            }

            currentGraph.nodes.isEmpty() -> {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.xScreen),
                    contentAlignment = Alignment.Center,
                ) {
                    if (hasActiveControls) {
                        EmptyState(
                            title = stringResource(R.string.brain_map_all_hidden_title),
                            body = stringResource(R.string.brain_map_all_hidden_body),
                        ) {
                            NostosButton(
                                text = stringResource(R.string.brain_map_show_all),
                                onClick = {
                                    hiddenKindsList = emptyList()
                                    if (minSharedNotes != 1) onStrengthSelect(1)
                                    if (aroundTopicId != null) onClearScope()
                                    lastFittedSignature = null
                                },
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    } else {
                        EmptyState(
                            title = stringResource(R.string.brain_map_empty_title),
                            body = stringResource(R.string.brain_map_empty_body),
                        )
                    }
                }
            }

            else -> {
                val activeSelectedId = selectedSummary?.topic?.id
                val neighborIds =
                    remember(currentGraph, activeSelectedId) {
                        if (activeSelectedId == null) {
                            emptySet()
                        } else {
                            buildSet {
                                currentGraph.edges.forEach { edge ->
                                    if (edge.fromId == activeSelectedId) add(edge.toId)
                                    if (edge.toId == activeSelectedId) add(edge.fromId)
                                }
                            }
                        }
                    }
                val maxShared = remember(currentGraph) { currentGraph.edges.maxOfOrNull { it.sharedNotes } ?: 1 }
                val nodeIndexById =
                    remember(currentGraph) {
                        currentGraph.nodes.withIndex().associate { (index, node) -> node.id to index }
                    }
                val indexedEdges =
                    remember(currentGraph, nodeIndexById, maxShared) {
                        val denom = maxShared.toFloat().coerceAtLeast(1f)
                        currentGraph.edges.mapNotNull { edge ->
                            val fromIndex = nodeIndexById[edge.fromId] ?: return@mapNotNull null
                            val toIndex = nodeIndexById[edge.toId] ?: return@mapNotNull null
                            IndexedGraphEdge(
                                fromIndex = fromIndex,
                                toIndex = toIndex,
                                fromId = edge.fromId,
                                toId = edge.toId,
                                strength = (edge.sharedNotes.toFloat() / denom).coerceIn(0f, 1f),
                            )
                        }
                    }
                val orderedNodeIndices =
                    remember(currentGraph, activeSelectedId, neighborIds) {
                        val indices = currentGraph.nodes.indices.toList()
                        if (activeSelectedId != null) {
                            indices.sortedBy { index ->
                                val node = currentGraph.nodes[index]
                                when {
                                    node.id == activeSelectedId -> 2
                                    node.id in neighborIds || node.id == currentGraph.rootId -> 1
                                    else -> 0
                                }
                            }
                        } else {
                            indices
                        }
                    }
                val labelPriorityIndices =
                    remember(currentGraph, activeSelectedId, neighborIds) {
                        currentGraph.nodes.indices.sortedWith(
                            compareBy<Int>(
                                { index ->
                                    val node = currentGraph.nodes[index]
                                    when {
                                        node.id == activeSelectedId -> 0
                                        node.id == currentGraph.rootId -> 1
                                        node.id in neighborIds -> 2
                                        else -> 3
                                    }
                                },
                            ).thenByDescending { currentGraph.nodes[it].noteCount }
                                .thenBy { currentGraph.nodes[it].id },
                        )
                    }
                val textMeasurer = rememberTextMeasurer()
                val labelMaxWidthPx = (132f * density).roundToInt()
                val labelStyle =
                    MaterialTheme.typography.labelMedium.copy(color = colors.muted)
                val highlightedLabelStyle =
                    MaterialTheme.typography.labelMedium.copy(
                        color = colors.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                val dimmedLabelStyle =
                    MaterialTheme.typography.labelMedium.copy(
                        color = colors.muted.copy(alpha = if (colors.isLight) 0.38f else 0.50f),
                        fontWeight = FontWeight.Normal,
                    )
                val measuredLabels =
                    remember(currentGraph, labelStyle, highlightedLabelStyle, dimmedLabelStyle, textMeasurer, labelMaxWidthPx) {
                        val constraints = Constraints(maxWidth = labelMaxWidthPx)
                        MeasuredLabelSet(
                            normal =
                                currentGraph.nodes.associate { node ->
                                    node.id to
                                        textMeasurer.measure(
                                            text = node.name,
                                            style = labelStyle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            constraints = constraints,
                                        )
                                },
                            highlighted =
                                currentGraph.nodes.associate { node ->
                                    node.id to
                                        textMeasurer.measure(
                                            text = node.name,
                                            style = highlightedLabelStyle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            constraints = constraints,
                                        )
                                },
                            dimmed =
                                currentGraph.nodes.associate { node ->
                                    node.id to
                                        textMeasurer.measure(
                                            text = node.name,
                                            style = dimmedLabelStyle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            constraints = constraints,
                                        )
                                },
                        )
                    }
                val edgeColor = colors.muted
                val isLightTheme = colors.isLight
                val accentColor = colors.accent
                val bgColor = colors.background
                val surfaceColor = colors.surface
                val borderColor = colors.border
                val textColor = colors.text

                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .onSizeChanged { canvasSize = it }
                            .testTag("brain-map-canvas"),
                ) {
                    val activeBounds = graphBounds ?: computeGraphBounds(currentGraph)
                    Canvas(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .pointerInputMapCanvas(
                                    graph = currentGraph,
                                    bounds = activeBounds,
                                    density = density,
                                    minZoom = { minZoom },
                                    camera = { camera },
                                    onCameraChange = { camera = it },
                                    onCancelAnimation = { cameraJob?.cancel() },
                                    onFling = { velocity -> flingCamera(velocity) },
                                    onTap = { nodeId ->
                                        if (findOpen) {
                                            findOpen = false
                                            findQuery = ""
                                        }
                                        selectedNodeId = nodeId
                                    },
                                    onDoubleTap = { nodeId, offset ->
                                        val node = nodeId?.let(nodesById::get)
                                        if (node != null) {
                                            selectedNodeId = node.id
                                            focusCameraOn(node, minTargetZoom = DOUBLE_TAP_ZOOM)
                                        } else if (camera.zoom < DOUBLE_TAP_ZOOM - 0.1f) {
                                            zoomAroundOffset(
                                                targetZoom = (camera.zoom * DOUBLE_TAP_ZOOM_STEP).coerceAtMost(MAX_ZOOM),
                                                anchorOffset = offset,
                                            )
                                        } else {
                                            fitCameraToGraph(currentGraph, animated = true)
                                        }
                                    },
                                ),
                    ) {
                        val centerX = size.width / 2f
                        val centerY = size.height / 2f
                        val scale = camera.zoom * density
                        val hasSelection = activeSelectedId != null
                        val nodes = currentGraph.nodes
                        val nodeCount = nodes.size
                        val screenX = FloatArray(nodeCount)
                        val screenY = FloatArray(nodeCount)
                        val screenR = FloatArray(nodeCount)
                        val visibleIndices = IntArray(nodeCount)
                        var visibleCount = 0
                        val cullMargin = 36f * density
                        for (index in 0 until nodeCount) {
                            val node = nodes[index]
                            val sx = centerX + camera.panX + node.x * scale
                            val sy = centerY + camera.panY + node.y * scale
                            val sr = nodeScreenRadiusPx(node, camera.zoom, density)
                            screenX[index] = sx
                            screenY[index] = sy
                            screenR[index] = sr
                            if (sx + sr >= -cullMargin &&
                                sx - sr <= size.width + cullMargin &&
                                sy + sr >= -cullMargin &&
                                sy - sr <= size.height + cullMargin
                            ) {
                                visibleIndices[visibleCount++] = index
                            }
                        }

                        // Edges: viewport-culled with overview LOD for dense graphs, incident edges on top
                        val totalEdges = indexedEdges.size
                        val lodProgress =
                            if (!hasSelection && totalEdges > DENSE_EDGE_THRESHOLD && camera.zoom < EDGE_LOD_FULL_ZOOM) {
                                ((camera.zoom - EDGE_LOD_MIN_ZOOM) / (EDGE_LOD_FULL_ZOOM - EDGE_LOD_MIN_ZOOM))
                                    .coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                        val backgroundEdgeLimit =
                            if (lodProgress < 1f) {
                                (DENSE_EDGE_THRESHOLD + ((totalEdges - DENSE_EDGE_THRESHOLD) * lodProgress))
                                    .roundToInt()
                                    .coerceIn(DENSE_EDGE_THRESHOLD, totalEdges)
                            } else {
                                totalEdges
                            }
                        val overviewAlphaScale = 0.50f + 0.50f * lodProgress
                        val dimmedEdgeColor = edgeColor.copy(alpha = if (isLightTheme) 0.06f else 0.11f)
                        val incidentEdges = if (hasSelection) mutableListOf<IndexedGraphEdge>() else null

                        for (edgeIndex in 0 until totalEdges) {
                            val edge = indexedEdges[edgeIndex]
                            val incident =
                                hasSelection &&
                                    (edge.fromId == activeSelectedId || edge.toId == activeSelectedId)
                            if (incident) {
                                incidentEdges?.add(edge)
                                continue
                            }
                            if (edgeIndex >= backgroundEdgeLimit) continue
                            val x1 = screenX[edge.fromIndex]
                            val y1 = screenY[edge.fromIndex]
                            val x2 = screenX[edge.toIndex]
                            val y2 = screenY[edge.toIndex]
                            if (max(x1, x2) < -cullMargin ||
                                min(x1, x2) > size.width + cullMargin ||
                                max(y1, y2) < -cullMargin ||
                                min(y1, y2) > size.height + cullMargin
                            ) {
                                continue
                            }
                            val color =
                                if (hasSelection) {
                                    dimmedEdgeColor
                                } else {
                                    val baseAlpha =
                                        if (isLightTheme) {
                                            0.16f + 0.30f * edge.strength
                                        } else {
                                            0.24f + 0.34f * edge.strength
                                        }
                                    edgeColor.copy(alpha = baseAlpha * overviewAlphaScale)
                                }
                            drawLine(
                                color = color,
                                start = Offset(x1, y1),
                                end = Offset(x2, y2),
                                strokeWidth = (0.75f + 1.35f * edge.strength) * density,
                                cap = StrokeCap.Round,
                            )
                        }

                        incidentEdges?.forEach { edge ->
                            val x1 = screenX[edge.fromIndex]
                            val y1 = screenY[edge.fromIndex]
                            val x2 = screenX[edge.toIndex]
                            val y2 = screenY[edge.toIndex]
                            if (max(x1, x2) < -cullMargin ||
                                min(x1, x2) > size.width + cullMargin ||
                                max(y1, y2) < -cullMargin ||
                                min(y1, y2) > size.height + cullMargin
                            ) {
                                return@forEach
                            }
                            val alpha =
                                if (isLightTheme) {
                                    0.48f + 0.38f * edge.strength
                                } else {
                                    0.56f + 0.36f * edge.strength
                                }
                            drawLine(
                                color = accentColor.copy(alpha = alpha),
                                start = Offset(x1, y1),
                                end = Offset(x2, y2),
                                strokeWidth = (1.5f + 2.0f * edge.strength) * density,
                                cap = StrokeCap.Round,
                            )
                        }

                        // Nodes (dimmed first, then highlighted/selected on top) in screen pixels
                        val haloExtra = 2.0f * density
                        val selectedGlowExtra = 6.0f * density
                        val selectedStroke = Stroke(width = 2.0f * density)
                        val rootStroke = Stroke(width = 1.6f * density)
                        orderedNodeIndices.forEach { index ->
                            val node = nodes[index]
                            val sx = screenX[index]
                            val sy = screenY[index]
                            val r = screenR[index]
                            val drawExtent = r + selectedGlowExtra
                            if (sx + drawExtent < 0f ||
                                sx - drawExtent > size.width ||
                                sy + drawExtent < 0f ||
                                sy - drawExtent > size.height
                            ) {
                                return@forEach
                            }
                            val fill = fillColors[node.id] ?: colors.muted
                            val center = Offset(sx, sy)
                            val isSelected = node.id == activeSelectedId
                            val isRoot = node.id == currentGraph.rootId
                            val isNeighbor = node.id in neighborIds
                            val alpha = if (hasSelection && !isSelected && !isNeighbor && !isRoot) 0.26f else 1f

                            // Crisp background halo separates nodes from edges
                            drawCircle(
                                color = bgColor,
                                radius = r + haloExtra,
                                center = center,
                            )
                            if (isSelected) {
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.22f),
                                    radius = r + selectedGlowExtra,
                                    center = center,
                                )
                            }
                            drawCircle(
                                color = fill.copy(alpha = alpha),
                                radius = r,
                                center = center,
                            )
                            if (isSelected) {
                                drawCircle(
                                    color = textColor,
                                    radius = r + 1.6f * density,
                                    center = center,
                                    style = selectedStroke,
                                )
                            } else if (isRoot) {
                                drawCircle(
                                    color = textColor.copy(alpha = 0.85f),
                                    radius = r + 1.4f * density,
                                    center = center,
                                    style = rootStroke,
                                )
                            }
                        }

                        // Collision-culled screen-space labels with subtle backdrop pills
                        val placedRects = ArrayList<Rect>(MAX_VISIBLE_LABELS)
                        val padH = 5f * density
                        val padV = 2f * density
                        val collisionMargin = 4f * density
                        val nodeCollisionPad = 2f * density
                        val cornerRadius = CornerRadius(NostosSizes.segmentOptionCorner.toPx())
                        val labelStroke = Stroke(width = 1f * density)

                        for (index in labelPriorityIndices) {
                            val node = nodes[index]
                            val isSelected = node.id == activeSelectedId
                            if (placedRects.size >= MAX_VISIBLE_LABELS && !isSelected) break
                            val isRoot = node.id == currentGraph.rootId
                            val isNeighbor = node.id in neighborIds
                            if (hasSelection && !isSelected && !isNeighbor && !isRoot && camera.zoom < 1.6f) {
                                continue
                            }
                            val sx = screenX[index]
                            val sy = screenY[index]
                            val outOfBounds =
                                sx < -60f * density ||
                                    sx > size.width + 60f * density ||
                                    sy < -40f * density ||
                                    sy > size.height + 40f * density
                            if (outOfBounds) continue
                            val layout =
                                when {
                                    isSelected || isRoot -> measuredLabels.highlighted[node.id]
                                    hasSelection && !isNeighbor -> measuredLabels.dimmed[node.id]
                                    else -> measuredLabels.normal[node.id]
                                } ?: continue
                            val radiusPx = screenR[index]
                            val textX = sx - layout.size.width / 2f
                            val belowY = sy + radiusPx + 4f * density
                            val aboveY = sy - radiusPx - 4f * density - layout.size.height

                            fun rectFor(y: Float): Rect =
                                Rect(
                                    left = textX - padH,
                                    top = y - padV,
                                    right = textX + layout.size.width + padH,
                                    bottom = y + layout.size.height + padV,
                                )

                            fun collides(rect: Rect): Boolean {
                                val inflatedLeft = rect.left - collisionMargin
                                val inflatedTop = rect.top - collisionMargin
                                val inflatedRight = rect.right + collisionMargin
                                val inflatedBottom = rect.bottom + collisionMargin
                                for (pIndex in 0 until placedRects.size) {
                                    val placed = placedRects[pIndex]
                                    if (placed.left < inflatedRight &&
                                        placed.right > inflatedLeft &&
                                        placed.top < inflatedBottom &&
                                        placed.bottom > inflatedTop
                                    ) {
                                        return true
                                    }
                                }
                                for (vIndex in 0 until visibleCount) {
                                    val otherIndex = visibleIndices[vIndex]
                                    if (otherIndex == index) continue
                                    val nr = screenR[otherIndex] + nodeCollisionPad
                                    val ox = screenX[otherIndex]
                                    val oy = screenY[otherIndex]
                                    if (ox - nr < rect.right &&
                                        ox + nr > rect.left &&
                                        oy - nr < rect.bottom &&
                                        oy + nr > rect.top
                                    ) {
                                        return true
                                    }
                                }
                                return false
                            }

                            val belowRect = rectFor(belowY)
                            val aboveRect = rectFor(aboveY)
                            val chosen =
                                when {
                                    !collides(belowRect) -> belowY to belowRect
                                    !collides(aboveRect) -> aboveY to aboveRect
                                    isSelected -> belowY to belowRect
                                    else -> null
                                } ?: continue
                            val (textY, pillRect) = chosen
                            placedRects += pillRect

                            drawRoundRect(
                                color = if (isSelected) surfaceColor.copy(alpha = 0.94f) else bgColor.copy(alpha = 0.84f),
                                topLeft = Offset(pillRect.left, pillRect.top),
                                size = Size(pillRect.width, pillRect.height),
                                cornerRadius = cornerRadius,
                            )
                            if (isSelected) {
                                drawRoundRect(
                                    color = borderColor,
                                    topLeft = Offset(pillRect.left, pillRect.top),
                                    size = Size(pillRect.width, pillRect.height),
                                    cornerRadius = cornerRadius,
                                    style = labelStroke,
                                )
                            }
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(textX, textY),
                            )
                        }
                    }
                }
            }
        }

        // Top floating overlay: search bar OR active filter pills + search icon
        if (findOpen) {
            val mappedTopics =
                remember(state.allTopics, nodesById) {
                    state.allTopics.filter { it.topic.id in nodesById }
                }
            MapFloatingSearchOverlay(
                query = findQuery,
                onQueryChange = { findQuery = it },
                topics = mappedTopics,
                fillColors = fillColors,
                selectedNodeId = selectedNodeId,
                onSelectTopic = { id ->
                    selectedNodeId = id
                    findOpen = false
                    findQuery = ""
                    val node = nodesById[id]
                    if (node != null) {
                        focusCameraOn(node)
                    } else {
                        pendingFocusId = id
                    }
                },
                onClose = {
                    findOpen = false
                    findQuery = ""
                },
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
            )
        } else {
            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                Row(
                    modifier =
                        Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (aroundTopicId != null) {
                        val aroundName =
                            state.allTopics
                                .firstOrNull { it.topic.id == aroundTopicId }
                                ?.topic
                                ?.name
                                ?: stringResource(R.string.brain_place_topics)
                        FloatingStatusPill(
                            label = stringResource(R.string.brain_map_scope_around, aroundName),
                            emphasized = true,
                            removable = true,
                            onClick = onClearScope,
                            modifier = Modifier.testTag("brain-map-scope-chip"),
                        )
                    }
                    if (hiddenKinds.isNotEmpty()) {
                        val hiddenLabel =
                            pluralStringResource(R.plurals.brain_map_hidden_kinds, hiddenKinds.size, hiddenKinds.size)
                        val showAllLabel = stringResource(R.string.brain_map_show_all)
                        FloatingStatusPill(
                            label = "$hiddenLabel · $showAllLabel",
                            emphasized = false,
                            onClick = { hiddenKindsList = emptyList() },
                        )
                    }
                }
                FloatingCircleIconButton(
                    iconRes = R.drawable.ic_search,
                    contentDescription = stringResource(R.string.brain_map_find),
                    onClick = { findOpen = true },
                    modifier = Modifier.testTag("brain-map-find-chip"),
                )
            }
        }

        // Bottom HUD or selected node card
        if (selectedSummary != null) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                val selectedNode = nodesById[selectedSummary.topic.id]
                Row(
                    modifier = Modifier.padding(end = NostosSpacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (focusMode) {
                        FloatingCircleIconButton(
                            iconRes = R.drawable.ic_focus_exit,
                            contentDescription = stringResource(R.string.brain_map_focus_exit),
                            onClick = onToggleFocusMode,
                        )
                    }
                    if (selectedNode != null) {
                        FloatingCircleIconButton(
                            iconRes = R.drawable.ic_crosshair,
                            contentDescription = stringResource(R.string.brain_map_center_selection),
                            onClick = { focusCameraOn(selectedNode) },
                        )
                    }
                }
                MapSelectedCard(
                    summary = selectedSummary,
                    nodeColor =
                        fillColors[selectedSummary.topic.id]
                            ?: topicKindColor(selectedSummary.kind?.colorKey, colors.isLight),
                    isCurrentScope = selectedSummary.topic.id == aroundTopicId,
                    state = state,
                    onClose = { selectedNodeId = null },
                    onOpenTopic = { onOpenTopic(selectedSummary.topic.id) },
                    onMapAround = {
                        selectedNodeId = null
                        onMapAround(selectedSummary.topic.id)
                    },
                    onKindClick = { kindPickerTopicId = selectedSummary.topic.id },
                    onSelectCoTopic = { topicId ->
                        val node = nodesById[topicId]
                        if (node != null) {
                            selectedNodeId = topicId
                            focusCameraOn(node)
                        }
                    },
                )
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.medium),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val viewportCenter = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                MapCameraRail(
                    focusMode = focusMode,
                    canFit = currentGraph != null && currentGraph.nodes.isNotEmpty(),
                    canZoomOut = camera.zoom > minZoom + 0.01f,
                    canZoomIn = camera.zoom < MAX_ZOOM - 0.01f,
                    onZoomOut = {
                        zoomAroundOffset(
                            targetZoom = (camera.zoom / RAIL_ZOOM_STEP).coerceAtLeast(minZoom),
                            anchorOffset = viewportCenter,
                        )
                    },
                    onZoomIn = {
                        zoomAroundOffset(
                            targetZoom = (camera.zoom * RAIL_ZOOM_STEP).coerceAtMost(MAX_ZOOM),
                            anchorOffset = viewportCenter,
                        )
                    },
                    onFit = {
                        currentGraph?.let { fitCameraToGraph(it, animated = true) }
                    },
                    onToggleFocusMode = onToggleFocusMode,
                    hasActiveFilters = hasActiveControls,
                    onOpenControls = { controlsOpen = true },
                )
            }
        }
    }

    val resetMap = {
        val filtersChanged =
            hiddenKindsList.isNotEmpty() || minSharedNotes != 1 || aroundTopicId != null
        selectedNodeId = null
        hiddenKindsList = emptyList()
        if (minSharedNotes != 1) onStrengthSelect(1)
        if (aroundTopicId != null) onClearScope()
        if (filtersChanged) {
            lastFittedSignature = null
        } else {
            currentGraph?.let { fitCameraToGraph(it, animated = true) }
        }
    }
    if (controlsOpen) {
        NostosSheet(onDismissRequest = { controlsOpen = false }) {
            MapControlsSheetContent(
                state = state,
                graph = currentGraph,
                colourMode = colourMode,
                minSharedNotes = minSharedNotes,
                aroundTopicId = aroundTopicId,
                depth = depth,
                hiddenKinds = hiddenKinds,
                onColourModeSelect = { colourChoice = it.name },
                onToggleKind = { key ->
                    hiddenKindsList =
                        if (key in hiddenKindsList) hiddenKindsList - key else hiddenKindsList + key
                },
                onShowAllKinds = { hiddenKindsList = emptyList() },
                onStrengthSelect = onStrengthSelect,
                onDepthSelect = onDepthSelect,
                onClearScope = {
                    onClearScope()
                    controlsOpen = false
                },
                onReset = {
                    resetMap()
                    controlsOpen = false
                },
                onClose = { controlsOpen = false },
            )
        }
    }

    kindPickerTopicId?.let { topicId ->
        val current = state.allTopics.firstOrNull { it.topic.id == topicId }
        BrainKindPickerSheet(
            kinds = state.topicKinds,
            selectedKindId = current?.topic?.kindId,
            onSelect = { kindId ->
                onSetTopicKind(topicId, kindId)
                kindPickerTopicId = null
            },
            onDismiss = { kindPickerTopicId = null },
        )
    }
}

private data class MeasuredLabelSet(
    val normal: Map<String, androidx.compose.ui.text.TextLayoutResult>,
    val highlighted: Map<String, androidx.compose.ui.text.TextLayoutResult>,
    val dimmed: Map<String, androidx.compose.ui.text.TextLayoutResult>,
)

private fun displayRadius(node: BrainGraphNode): Float = node.radius.coerceIn(MIN_NODE_RADIUS, MAX_NODE_RADIUS)

internal fun nodeScreenRadiusPx(
    node: BrainGraphNode,
    zoom: Float,
    density: Float,
): Float {
    val base = displayRadius(node)
    val safeZoom = zoom.coerceAtLeast(MIN_ZOOM_FLOOR)
    val zoomFactor = if (safeZoom >= 1f) safeZoom.pow(0.45f) else safeZoom.pow(0.62f)
    return (base * zoomFactor * density).coerceIn(
        MIN_SCREEN_NODE_RADIUS_DP * density,
        MAX_SCREEN_NODE_RADIUS_DP * density,
    )
}

internal fun computeGraphBounds(graph: BrainGraph): MapGraphBounds {
    if (graph.nodes.isEmpty()) {
        return MapGraphBounds(-60f, 60f, -60f, 60f)
    }
    var minX = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (node in graph.nodes) {
        val r = displayRadius(node)
        minX = min(minX, node.x - r - 20f)
        maxX = max(maxX, node.x + r + 20f)
        minY = min(minY, node.y - r - 12f)
        maxY = max(maxY, node.y + r + 24f)
    }
    return MapGraphBounds(minX = minX, maxX = maxX, minY = minY, maxY = maxY)
}

internal fun computeMinZoom(fitZoom: Float): Float = min(MIN_ZOOM_DEFAULT, fitZoom * 0.72f).coerceAtLeast(MIN_ZOOM_FLOOR)

internal fun computeFitCamera(
    graph: BrainGraph,
    bounds: MapGraphBounds,
    canvasSize: IntSize,
    density: Float,
): MapCamera {
    if (graph.nodes.isEmpty() || canvasSize.width <= 0 || canvasSize.height <= 0) {
        return MapCamera()
    }
    val padHorizontal = 24f * density
    val padTop = 64f * density
    val padBottom = 88f * density
    val graphW = max(bounds.maxX - bounds.minX, 60f)
    val graphH = max(bounds.maxY - bounds.minY, 60f)
    val availW = max(canvasSize.width - padHorizontal * 2f, 120f)
    val availH = max(canvasSize.height - padTop - padBottom, 120f)
    val zoom =
        min(
            availW / (graphW * density),
            availH / (graphH * density),
        ).coerceIn(MIN_ZOOM_FLOOR, MAX_AUTO_FIT_ZOOM)
    val midX = (bounds.minX + bounds.maxX) / 2f
    val midY = (bounds.minY + bounds.maxY) / 2f
    val targetCenterOffsetY = (padTop - padBottom) / 2f
    return MapCamera(
        panX = -midX * zoom * density,
        panY = targetCenterOffsetY - midY * zoom * density,
        zoom = zoom,
    )
}

internal fun clampMapCamera(
    camera: MapCamera,
    bounds: MapGraphBounds,
    canvasSize: IntSize,
    density: Float,
    minZoom: Float,
): MapCamera {
    val zoom = camera.zoom.coerceIn(minZoom, MAX_ZOOM)
    if (canvasSize.width <= 0 || canvasSize.height <= 0) {
        return camera.copy(zoom = zoom)
    }
    val scale = zoom * density
    val marginX = canvasSize.width * 0.22f
    val marginY = canvasSize.height * 0.28f
    val minPanX = -bounds.maxX * scale - marginX
    val maxPanX = -bounds.minX * scale + marginX
    val minPanY = -bounds.maxY * scale - marginY
    val maxPanY = -bounds.minY * scale + marginY
    return MapCamera(
        panX = if (minPanX <= maxPanX) camera.panX.coerceIn(minPanX, maxPanX) else (minPanX + maxPanX) / 2f,
        panY = if (minPanY <= maxPanY) camera.panY.coerceIn(minPanY, maxPanY) else (minPanY + maxPanY) / 2f,
        zoom = zoom,
    )
}

internal fun zoomCameraAround(
    current: MapCamera,
    targetZoom: Float,
    anchorOffset: Offset,
    canvasSize: IntSize,
    bounds: MapGraphBounds,
    density: Float,
    minZoom: Float,
): MapCamera {
    val clampedZoom = targetZoom.coerceIn(minZoom, MAX_ZOOM)
    val factor = clampedZoom / current.zoom.coerceAtLeast(MIN_ZOOM_FLOOR)
    val focusX = anchorOffset.x - canvasSize.width / 2f
    val focusY = anchorOffset.y - canvasSize.height / 2f
    return clampMapCamera(
        camera =
            MapCamera(
                panX = focusX - (focusX - current.panX) * factor,
                panY = focusY - (focusY - current.panY) * factor,
                zoom = clampedZoom,
            ),
        bounds = bounds,
        canvasSize = canvasSize,
        density = density,
        minZoom = minZoom,
    )
}

private fun Modifier.pointerInputMapCanvas(
    graph: BrainGraph,
    bounds: MapGraphBounds,
    density: Float,
    minZoom: () -> Float,
    camera: () -> MapCamera,
    onCameraChange: (MapCamera) -> Unit,
    onCancelAnimation: () -> Unit,
    onFling: (Offset) -> Unit,
    onTap: (String?) -> Unit,
    onDoubleTap: (String?, Offset) -> Unit,
): Modifier =
    this
        .then(
            Modifier.pointerInput(graph, bounds) {
                val touchSlop = viewConfiguration.touchSlop
                val minFlingVelocityPx = MIN_FLING_VELOCITY_DP * density
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onCancelAnimation()
                    val velocityTracker = VelocityTracker()
                    var zoomAccum = 1f
                    var panAccum = Offset.Zero
                    var pastTouchSlop = false
                    var wasMultiTouch = false
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (canceled) break
                        val pressedChanges = event.changes.filter { it.pressed }
                        if (pressedChanges.size > 1) {
                            wasMultiTouch = true
                            velocityTracker.resetTracking()
                        }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = false)
                        if (!pastTouchSlop) {
                            zoomAccum *= zoomChange
                            panAccum += panChange
                            val centroidSize = event.calculateCentroidSize(useCurrent = false)
                            val zoomMotion = abs(1f - zoomAccum) * centroidSize
                            val panMotion = panAccum.getDistance()
                            if (zoomMotion > touchSlop || panMotion > touchSlop) {
                                pastTouchSlop = true
                            }
                        }
                        if (pastTouchSlop) {
                            if (pressedChanges.size == 1 && !wasMultiTouch) {
                                val pointer = pressedChanges[0]
                                velocityTracker.addPosition(pointer.uptimeMillis, pointer.position)
                            }
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val current = camera()
                                val floorZoom = minZoom()
                                val newZoom = (current.zoom * zoomChange).coerceIn(floorZoom, MAX_ZOOM)
                                val factor = newZoom / current.zoom.coerceAtLeast(MIN_ZOOM_FLOOR)
                                val focusX = centroid.x - size.width / 2f
                                val focusY = centroid.y - size.height / 2f
                                val updated =
                                    clampMapCamera(
                                        camera =
                                            MapCamera(
                                                panX = focusX - (focusX - current.panX) * factor + panChange.x,
                                                panY = focusY - (focusY - current.panY) * factor + panChange.y,
                                                zoom = newZoom,
                                            ),
                                        bounds = bounds,
                                        canvasSize = size,
                                        density = density,
                                        minZoom = floorZoom,
                                    )
                                onCameraChange(updated)
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (pastTouchSlop && !wasMultiTouch) {
                        val velocity = velocityTracker.calculateVelocity()
                        if (hypot(velocity.x, velocity.y) > minFlingVelocityPx) {
                            onFling(Offset(velocity.x, velocity.y))
                        }
                    }
                }
            },
        ).then(
            Modifier.pointerInput(graph) {
                fun hitTest(offset: Offset): String? {
                    val current = camera()
                    val scale = current.zoom * density
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val minHitPx = MIN_HIT_RADIUS_DP * density
                    val extraSlopPx = HIT_SLOP_EXTRA_DP * density
                    var bestId: String? = null
                    var bestDistance = Float.MAX_VALUE
                    for (node in graph.nodes) {
                        val sx = centerX + current.panX + node.x * scale
                        val sy = centerY + current.panY + node.y * scale
                        val distance = hypot(offset.x - sx, offset.y - sy)
                        val hitRadius = maxOf(nodeScreenRadiusPx(node, current.zoom, density) + extraSlopPx, minHitPx)
                        if (distance <= hitRadius && distance < bestDistance) {
                            bestId = node.id
                            bestDistance = distance
                        }
                    }
                    return bestId
                }

                detectTapGestures(
                    onTap = { offset -> onTap(hitTest(offset)) },
                    onDoubleTap = { offset -> onDoubleTap(hitTest(offset), offset) },
                )
            },
        )

@Composable
private fun FloatingStatusPill(
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    removable: Boolean = false,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val contentColor = if (emphasized) colors.accent else colors.text
    val borderColor = if (emphasized) colors.accent else colors.dockBorder
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = shape,
            color = colors.dockSurface,
            shadowElevation = NostosSizes.coverElevation,
            modifier = Modifier.border(NostosSpacing.hairline, borderColor, shape),
        ) {
            Row(
                modifier =
                    Modifier
                        .heightIn(min = NostosSizes.chipHeight)
                        .padding(
                            horizontal = NostosSizes.chipPaddingHorizontal,
                            vertical = NostosSizes.chipTouchPadding,
                        ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                Text(
                    text = label,
                    style = NostosType.chipLabel,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (removable) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(NostosSizes.chipCloseIcon),
                        tint = contentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingCircleIconButton(
    @androidx.annotation.DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.dockSurface,
            shadowElevation = NostosSizes.coverElevation,
            modifier =
                Modifier
                    .size(NostosSizes.buttonHeight)
                    .border(NostosSpacing.hairline, colors.dockBorder, CircleShape),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                    tint = colors.text,
                )
            }
        }
    }
}

@Composable
private fun MapCameraRail(
    focusMode: Boolean,
    canFit: Boolean,
    canZoomOut: Boolean,
    canZoomIn: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    onToggleFocusMode: () -> Unit,
    hasActiveFilters: Boolean,
    onOpenControls: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        shape = shape,
        color = colors.dockSurface,
        shadowElevation = NostosSizes.coverElevation,
        modifier = Modifier.border(NostosSpacing.hairline, colors.dockBorder, shape),
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(horizontal = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                RailIconAction(
                    iconRes = R.drawable.ic_filter,
                    contentDescription = stringResource(R.string.brain_map_controls),
                    onClick = onOpenControls,
                    modifier = Modifier.testTag("brain-map-controls-button"),
                )
                if (hasActiveFilters) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(NostosSpacing.small)
                                .size(NostosSizes.badgeSize)
                                .background(colors.accent, CircleShape),
                    )
                }
            }
            if (canFit) {
                RailIconAction(
                    iconRes = R.drawable.ic_minus,
                    contentDescription = stringResource(R.string.brain_map_zoom_out),
                    enabled = canZoomOut,
                    onClick = onZoomOut,
                    modifier = Modifier.testTag("brain-map-zoom-out"),
                )
                RailIconAction(
                    iconRes = R.drawable.ic_plus,
                    contentDescription = stringResource(R.string.brain_map_zoom_in),
                    enabled = canZoomIn,
                    onClick = onZoomIn,
                    modifier = Modifier.testTag("brain-map-zoom-in"),
                )
                RailIconAction(
                    iconRes = R.drawable.ic_fit_view,
                    contentDescription = stringResource(R.string.brain_map_fit),
                    onClick = onFit,
                    modifier = Modifier.testTag("brain-map-fit"),
                )
            }
            RailIconAction(
                iconRes = if (focusMode) R.drawable.ic_focus_exit else R.drawable.ic_focus_enter,
                contentDescription =
                    stringResource(
                        if (focusMode) R.string.brain_map_focus_exit else R.string.brain_map_focus_enter,
                    ),
                highlighted = focusMode,
                onClick = onToggleFocusMode,
            )
        }
    }
}

@Composable
private fun RailIconAction(
    @androidx.annotation.DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint =
                when {
                    !enabled -> colors.lightText
                    highlighted -> colors.accent
                    else -> colors.text
                },
        )
    }
}

@Composable
private fun MapFloatingSearchOverlay(
    query: String,
    onQueryChange: (String) -> Unit,
    topics: List<BrainTopicSummary>,
    fillColors: Map<String, Color>,
    selectedNodeId: String?,
    onSelectTopic: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    val needle = query.trim().lowercase()
    val matches =
        remember(topics, needle, query) {
            topics
                .filter { summary ->
                    needle.isEmpty() ||
                        summary.topic.name
                            .lowercase()
                            .contains(needle) ||
                        topicNameKey(summary.topic.name).contains(topicNameKey(query))
                }.take(FIND_RESULT_LIMIT)
        }
    Surface(
        shape = shape,
        color = colors.surface,
        shadowElevation = NostosSizes.menuShadow,
        modifier = modifier.border(NostosSpacing.hairline, colors.border, shape),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(NostosSpacing.small)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                SearchField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = stringResource(R.string.brain_map_find_placeholder),
                    modifier = Modifier.weight(1f).testTag("brain-map-find-field"),
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.brain_map_selected_close),
                    onClick = onClose,
                    tint = colors.muted,
                )
            }
            if (matches.isEmpty()) {
                if (query.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.brain_map_find_no_matches),
                        modifier = Modifier.padding(horizontal = NostosSpacing.small, vertical = NostosSpacing.medium),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                }
            } else {
                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = NostosSizes.touchTarget * 4)
                            .padding(top = NostosSpacing.xSmall),
                ) {
                    items(items = matches, key = { it.topic.id }) { summary ->
                        val isSelected = summary.topic.id == selectedNodeId
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = NostosSizes.touchTarget)
                                    .clip(RoundedCornerShape(NostosSizes.corner))
                                    .background(if (isSelected) colors.surfaceAlt else Color.Transparent)
                                    .clickable(role = Role.Button) { onSelectTopic(summary.topic.id) }
                                    .padding(horizontal = NostosSpacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(NostosSizes.badgeSize)
                                        .background(
                                            fillColors[summary.topic.id]
                                                ?: topicKindColor(summary.kind?.colorKey, colors.isLight),
                                            CircleShape,
                                        ),
                            )
                            Text(
                                text = summary.topic.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount),
                                style = NostosType.detailMuted,
                                color = colors.lightText,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapControlsSheetContent(
    state: NotesUiState,
    graph: BrainGraph?,
    colourMode: MapColourMode,
    minSharedNotes: Int,
    aroundTopicId: String?,
    depth: Int,
    hiddenKinds: Set<String>,
    onColourModeSelect: (MapColourMode) -> Unit,
    onToggleKind: (String) -> Unit,
    onShowAllKinds: () -> Unit,
    onStrengthSelect: (Int) -> Unit,
    onDepthSelect: (Int) -> Unit,
    onClearScope: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val totalActiveTopics = remember(state.allTopics) { state.allTopics.count { it.noteCount > 0 } }
    val drawnCount = graph?.nodes?.size ?: 0
    val legend = remember(state, graph) { mapLegendEntries(state, graph) }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = NostosSpacing.screen)
                .padding(bottom = NostosSpacing.large),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.brain_map_controls_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.brain_map_showing_count,
                            totalActiveTopics,
                            drawnCount,
                            totalActiveTopics,
                        ),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.reader_close),
                onClick = onClose,
                tint = colors.muted,
            )
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.small))

        // Colour mode segmented control
        Text(
            text = stringResource(R.string.brain_map_colour_label),
            style = NostosType.sectionLabel,
            color = colors.text,
            modifier = Modifier.padding(top = NostosSpacing.medium, bottom = NostosSpacing.small),
        )
        NostosSegmented(
            options =
                listOf(
                    MapColourMode.Kind to stringResource(R.string.brain_map_colour_kind),
                    MapColourMode.Cluster to stringResource(R.string.brain_map_colour_cluster),
                    MapColourMode.None to stringResource(R.string.brain_map_colour_none),
                ),
            selected = colourMode,
            onSelect = onColourModeSelect,
        )

        // Kinds filter chips
        if (colourMode == MapColourMode.Kind && legend.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.large, bottom = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.brain_map_kinds_label),
                    style = NostosType.sectionLabel,
                    color = colors.text,
                    modifier = Modifier.weight(1f),
                )
                if (hiddenKinds.isNotEmpty()) {
                    NostosTextAction(
                        text = stringResource(R.string.brain_map_show_all),
                        onClick = onShowAllKinds,
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                legend.forEach { entry ->
                    val hidden = entry.key in hiddenKinds
                    val count = if (hidden) entry.totalTopics else entry.drawnTopics
                    val label =
                        if (entry.key == LEGEND_NONE_KEY) {
                            stringResource(R.string.brain_map_legend_no_kind, count)
                        } else {
                            stringResource(R.string.brain_map_legend_kind, entry.label, count)
                        }
                    NostosChip(
                        label = label,
                        selected = !hidden,
                        onClick = { onToggleKind(entry.key) },
                        swatchBackground = topicKindColor(entry.colorKey, colors.isLight),
                    )
                }
            }
        }

        // Link strength segmented control
        Text(
            text = stringResource(R.string.brain_map_strength_label),
            style = NostosType.sectionLabel,
            color = colors.text,
            modifier = Modifier.padding(top = NostosSpacing.large, bottom = NostosSpacing.small),
        )
        NostosSegmented(
            options =
                (1..3).map { strength ->
                    strength to stringResource(R.string.brain_map_strength_option, strength)
                },
            selected = minSharedNotes,
            onSelect = onStrengthSelect,
        )

        // Depth & scope clear when scoped around a topic
        if (aroundTopicId != null) {
            Text(
                text = stringResource(R.string.brain_map_depth_label),
                style = NostosType.sectionLabel,
                color = colors.text,
                modifier = Modifier.padding(top = NostosSpacing.large, bottom = NostosSpacing.small),
            )
            NostosSegmented(
                options =
                    (1..BrainGraphBuilder.MAX_DEPTH).map { option ->
                        option to stringResource(R.string.brain_map_depth_option, option)
                    },
                selected = depth,
                onSelect = onDepthSelect,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosButton(
                text = stringResource(R.string.brain_map_clear_scope),
                onClick = onClearScope,
                style = NostosButtonStyle.Outline,
            )
        }
        NostosListAction(
            text = stringResource(R.string.brain_map_reset),
            onClick = onReset,
            painter = painterResource(R.drawable.ic_reset),
            modifier = Modifier.padding(top = NostosSpacing.small).testTag("brain-map-reset"),
        )
    }
}

private data class MapLegendEntry(
    val key: String,
    val label: String,
    val colorKey: String?,
    val totalTopics: Int,
    val drawnTopics: Int,
)

private fun mapLegendEntries(
    state: NotesUiState,
    graph: BrainGraph?,
): List<MapLegendEntry> {
    val active = state.allTopics.filter { it.noteCount > 0 }
    if (active.isEmpty()) return emptyList()
    val kindsById = state.topicKinds.associateBy { it.id }
    val presentKeys = active.map { it.topic.kindId ?: BrainGraphBuilder.NO_KIND }.toSet()
    val orderedKeys =
        state.topicKinds
            .sortedBy { it.sortOrder }
            .map { it.id }
            .filter { it in presentKeys } +
            presentKeys.filter { it !in kindsById && it != BrainGraphBuilder.NO_KIND }.sorted() +
            listOfNotNull(BrainGraphBuilder.NO_KIND.takeIf { it in presentKeys })
    return orderedKeys.distinct().map { key ->
        val kind = kindsById[key]
        MapLegendEntry(
            key = key,
            label = kind?.name ?: key,
            colorKey = kind?.colorKey,
            totalTopics = active.count { (it.topic.kindId ?: BrainGraphBuilder.NO_KIND) == key },
            drawnTopics =
                graph
                    ?.nodes
                    ?.count { (it.kindId ?: BrainGraphBuilder.NO_KIND) == key }
                    ?: 0,
        )
    }
}

@Composable
private fun MapSelectedCard(
    summary: BrainTopicSummary,
    state: NotesUiState,
    nodeColor: Color,
    isCurrentScope: Boolean,
    onClose: () -> Unit,
    onOpenTopic: () -> Unit,
    onMapAround: () -> Unit,
    onKindClick: () -> Unit,
    onSelectCoTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val topic = summary.topic
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    val coTopics =
        remember(state.allEntries, topic.id) {
            coOccurringTopics(topic.id, state.allEntries, state.allTopics)
        }
    val snippet =
        remember(state.allEntries, topic.id) {
            state.allEntries
                .filter { it.annotation.topicIds.contains(topic.id) }
                .sortedWith(
                    compareByDescending<NoteEntry> { it.annotation.updatedAtMillis }
                        .thenBy { it.annotation.id },
                ).firstOrNull()
                ?.let { entry ->
                    entry.annotation.content.takeIf { it.isNotBlank() }
                        ?: entry.annotation.selectedText?.takeIf { it.isNotBlank() }
                }.orEmpty()
        }
    val words = topic.description?.takeIf { it.isNotBlank() } ?: snippet
    Surface(
        shape = shape,
        color = colors.surface,
        shadowElevation = NostosSizes.menuShadow,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small)
                .border(NostosSpacing.hairline, colors.border, shape)
                .testTag("brain-map-selected-card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(NostosSpacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(NostosSizes.badgeSize)
                            .background(nodeColor, CircleShape),
                )
                Spacer(Modifier.width(NostosSpacing.small))
                Text(
                    text = topic.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.brain_map_selected_close),
                    onClick = onClose,
                    tint = colors.muted,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
            ) {
                BrainKindPill(
                    kind = summary.kind,
                    onClick = onKindClick,
                    modifier = Modifier.testTag("brain-map-kind-pill"),
                )
                val notesCountText =
                    pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount)
                val booksCountText =
                    pluralStringResource(R.plurals.brain_topic_books_count, summary.bookCount, summary.bookCount)
                Text(
                    text = stringResource(R.string.book_meta_join, notesCountText, booksCountText),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (words.isNotBlank()) {
                Text(
                    text = words,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (coTopics.isNotEmpty()) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = NostosSpacing.small)
                            .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    coTopics.forEach { coTopic ->
                        val clickable = state.allTopics.any { it.topic.id == coTopic.topic.id }
                        TopicLabel(
                            name = coTopic.topic.name,
                            kind = coTopic.topic.kind,
                            onClick = if (clickable) ({ onSelectCoTopic(coTopic.topic.id) }) else null,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(if (isCurrentScope) 1f else 0.88f)) {
                    NostosButton(
                        text = stringResource(R.string.brain_map_open_topic),
                        onClick = onOpenTopic,
                        leadingIcon = painterResource(R.drawable.ic_book),
                        maxLines = 1,
                        contentPadding =
                            PaddingValues(
                                horizontal = NostosSpacing.small,
                                vertical = NostosSpacing.small,
                            ),
                        modifier = Modifier.testTag("brain-map-open-topic"),
                    )
                }
                if (!isCurrentScope) {
                    Box(modifier = Modifier.weight(1.12f)) {
                        NostosButton(
                            text = stringResource(R.string.brain_map_around),
                            onClick = onMapAround,
                            style = NostosButtonStyle.Outline,
                            leadingIcon = painterResource(R.drawable.ic_graph),
                            maxLines = 1,
                            contentPadding =
                                PaddingValues(
                                    horizontal = NostosSpacing.small,
                                    vertical = NostosSpacing.small,
                                ),
                            modifier = Modifier.testTag("brain-map-around-this"),
                        )
                    }
                }
            }
        }
    }
}

private fun coOccurringTopics(
    topicId: String,
    entries: List<NoteEntry>,
    allTopics: List<BrainTopicSummary>,
): List<BrainCoTopic> {
    val byId = allTopics.associateBy { it.topic.id }
    val counts = mutableMapOf<String, Int>()
    for (entry in entries) {
        if (!entry.annotation.topicIds.contains(topicId)) continue
        for (id in entry.annotation.topicIds.distinct()) {
            if (id != topicId) counts[id] = (counts[id] ?: 0) + 1
        }
    }
    return counts
        .mapNotNull { (id, shared) ->
            val other = byId[id] ?: return@mapNotNull null
            BrainCoTopic(
                topic = NoteTopic(other.topic.id, other.topic.name, other.kind),
                sharedNotes = shared,
            )
        }.sortedWith(
            compareByDescending<BrainCoTopic> { it.sharedNotes }
                .thenBy { topicNameKey(it.topic.name) },
        ).take(CO_TOPIC_CARD_LIMIT)
}
