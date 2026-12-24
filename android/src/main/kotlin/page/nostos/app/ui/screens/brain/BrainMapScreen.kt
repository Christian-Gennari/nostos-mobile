package page.nostos.app.ui.screens.brain

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.R
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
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
import kotlin.math.hypot

private enum class MapColourMode {
    Kind,
    Cluster,
    None,
}

private data class MapCamera(
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
)

private const val MIN_ZOOM = 0.35f
private const val MAX_ZOOM = 4.5f
private const val FOCUS_ZOOM = 1.25f
private const val MIN_HIT_RADIUS_DP = 16f
private const val CAMERA_ANIMATION_MILLIS = 320
private const val LEGEND_NONE_KEY = BrainGraphBuilder.NO_KIND

@OptIn(ExperimentalLayoutApi::class)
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
) {
    val colors = NostosTheme.colors
    val density = LocalDensity.current.density
    val defaultMode = if (state.allTopics.any { it.topic.kindId != null }) MapColourMode.Kind else MapColourMode.Cluster
    var colourChoice by rememberSaveable { mutableStateOf<String?>(null) }
    val colourMode =
        colourChoice
            ?.let { stored -> MapColourMode.entries.firstOrNull { it.name == stored } }
            ?: defaultMode
    var hiddenKinds by remember { mutableStateOf(emptySet<String>()) }
    var selectedNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var kindPickerTopicId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var cameraJob by remember { mutableStateOf<Job?>(null) }
    var camera by remember { mutableStateOf(MapCamera()) }
    var pendingFocusId by remember { mutableStateOf<String?>(null) }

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

    fun focusCameraOn(node: BrainGraphNode) {
        val targetZoom = maxOf(camera.zoom, FOCUS_ZOOM).coerceAtMost(MAX_ZOOM)
        val target =
            MapCamera(
                panX = -node.x * targetZoom * density,
                panY = -node.y * targetZoom * density,
                zoom = targetZoom,
            )
        cameraJob?.cancel()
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
                            panX = start.panX + (target.panX - start.panX) * progress,
                            panY = start.panY + (target.panY - start.panY) * progress,
                            zoom = start.zoom + (target.zoom - start.zoom) * progress,
                        )
                }
            }
    }

    LaunchedEffect(graph, pendingFocusId) {
        val pending = pendingFocusId ?: return@LaunchedEffect
        val node = graph?.nodes?.firstOrNull { it.id == pending } ?: return@LaunchedEffect
        pendingFocusId = null
        focusCameraOn(node)
    }

    Column(modifier = modifier.fillMaxSize().background(colors.background)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen),
        ) {
            MapControlRow(label = stringResource(R.string.brain_map_colour_label)) {
                MapColourMode.entries.forEach { mode ->
                    val label =
                        stringResource(
                            when (mode) {
                                MapColourMode.Kind -> R.string.brain_map_colour_kind
                                MapColourMode.Cluster -> R.string.brain_map_colour_cluster
                                MapColourMode.None -> R.string.brain_map_colour_none
                            },
                        )
                    NostosChip(
                        label = label,
                        selected = colourMode == mode,
                        onClick = { colourChoice = mode.name },
                    )
                }
            }
            MapControlRow(label = stringResource(R.string.brain_map_strength_label)) {
                for (strength in 1..3) {
                    NostosChip(
                        label = stringResource(R.string.brain_map_strength_option, strength),
                        selected = minSharedNotes == strength,
                        onClick = { onStrengthSelect(strength) },
                    )
                }
            }
            if (aroundTopicId != null) {
                val aroundName =
                    state.allTopics
                        .firstOrNull { it.topic.id == aroundTopicId }
                        ?.topic
                        ?.name
                        ?: stringResource(R.string.brain_place_topics)
                MapControlRow(label = stringResource(R.string.brain_map_depth_label)) {
                    for (option in 1..BrainGraphBuilder.MAX_DEPTH) {
                        NostosChip(
                            label = stringResource(R.string.brain_map_depth_option, option),
                            selected = depth == option,
                            onClick = { onDepthSelect(option) },
                        )
                    }
                    NostosChip(
                        label = "${stringResource(R.string.brain_map_scope_around, aroundName)} ×",
                        selected = true,
                        onClick = onClearScope,
                        modifier = Modifier.testTag("brain-map-scope-chip"),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NostosChip(
                    label = stringResource(R.string.brain_map_find),
                    selected = findOpen,
                    onClick = {
                        findOpen = !findOpen
                        if (!findOpen) findQuery = ""
                    },
                    modifier = Modifier.testTag("brain-map-find-chip"),
                )
                if (hiddenKinds.isNotEmpty()) {
                    Spacer(Modifier.padding(start = NostosSpacing.xSmall))
                    NostosChip(
                        label = stringResource(R.string.brain_map_show_all_kinds),
                        selected = false,
                        onClick = { hiddenKinds = emptySet() },
                    )
                }
            }
            if (findOpen) {
                SearchField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    placeholder = stringResource(R.string.brain_map_find_placeholder),
                    modifier = Modifier.testTag("brain-map-find-field"),
                )
                val needle = findQuery.trim().lowercase()
                val matches =
                    state.allTopics
                        .filter { summary ->
                            needle.isEmpty() ||
                                summary.topic.name
                                    .lowercase()
                                    .contains(needle) ||
                                topicNameKey(summary.topic.name).contains(topicNameKey(findQuery))
                        }.take(FIND_RESULT_LIMIT)
                if (matches.isEmpty()) {
                    if (findQuery.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.brain_map_find_no_matches),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        matches.forEach { summary ->
                            NostosChip(
                                label = summary.topic.name,
                                selected = selectedNodeId == summary.topic.id,
                                onClick = {
                                    val id = summary.topic.id
                                    selectedNodeId = id
                                    findOpen = false
                                    findQuery = ""
                                    val node = graph?.nodes?.firstOrNull { it.id == id }
                                    if (node != null) {
                                        focusCameraOn(node)
                                    } else {
                                        pendingFocusId = id
                                    }
                                },
                            )
                        }
                    }
                }
            }
            if (colourMode == MapColourMode.Kind) {
                val legend = mapLegendEntries(state, graph)
                if (legend.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(bottom = NostosSpacing.xSmall),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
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
                            LegendChip(
                                label = label,
                                swatch = topicKindColor(entry.colorKey, colors.isLight),
                                visible = !hidden,
                                onClick = {
                                    hiddenKinds =
                                        if (hidden) {
                                            hiddenKinds - entry.key
                                        } else {
                                            hiddenKinds + entry.key
                                        }
                                },
                            )
                        }
                    }
                }
            }
        }
        val currentGraph = graph
        if (currentGraph == null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.brain_map_loading),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        } else if (currentGraph.nodes.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = NostosSpacing.screen),
                contentAlignment = Alignment.TopCenter,
            ) {
                EmptyState(
                    title = stringResource(R.string.brain_map_empty_title),
                    body = stringResource(R.string.brain_map_empty_body),
                )
            }
        } else {
            val nodesById = remember(currentGraph) { currentGraph.nodes.associateBy { it.id } }
            val fillColors =
                remember(currentGraph, colourMode, colors.isLight) {
                    val lightPalette = TopicKindLightColors
                    val darkPalette = TopicKindDarkColors
                    val palette = if (colors.isLight) lightPalette else darkPalette
                    val none = if (colors.isLight) TopicKindLightNone else TopicKindDarkNone
                    currentGraph.nodes.associate { node ->
                        val color =
                            when (colourMode) {
                                MapColourMode.Kind -> {
                                    topicKindColor(node.kindColorKey, colors.isLight)
                                }

                                MapColourMode.Cluster -> {
                                    palette[node.cluster.mod(palette.size)]
                                }

                                MapColourMode.None -> {
                                    none
                                }
                            }
                        node.id to color
                    }
                }
            val edgeColor = colors.muted
            val maxShared = remember(currentGraph) { currentGraph.edges.maxOfOrNull { it.sharedNotes } ?: 1 }
            val prominentIds =
                remember(currentGraph) {
                    currentGraph.nodes
                        .sortedWith(compareByDescending<BrainGraphNode> { it.noteCount }.thenBy { it.id })
                        .take(maxOf(3, currentGraph.nodes.size / 4))
                        .map { it.id }
                        .toSet() +
                        setOfNotNull(currentGraph.rootId)
                }
            val textMeasurer = rememberTextMeasurer()
            val labelStyle =
                remember(colors.muted) {
                    TextStyle(
                        color = colors.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            val measuredLabels =
                remember(currentGraph, labelStyle, textMeasurer) {
                    currentGraph.nodes.associate { node ->
                        node.id to textMeasurer.measure(node.name, labelStyle)
                    }
                }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .testTag("brain-map-canvas"),
            ) {
                Canvas(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .pointerInputMapCanvas(
                                graph = currentGraph,
                                density = density,
                                camera = { camera },
                                onCameraChange = { camera = it },
                                onCancelAnimation = { cameraJob?.cancel() },
                                onTap = { nodeId -> selectedNodeId = nodeId },
                            ),
                ) {
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val scale = camera.zoom * density
                    withTransform({
                        translate(left = centerX + camera.panX, top = centerY + camera.panY)
                        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                    }) {
                        currentGraph.edges.forEach { edge ->
                            val from = nodesById[edge.fromId] ?: return@forEach
                            val to = nodesById[edge.toId] ?: return@forEach
                            val strength = (edge.sharedNotes.toFloat() / maxShared.toFloat()).coerceIn(0f, 1f)
                            drawLine(
                                color = edgeColor.copy(alpha = 0.18f + 0.34f * strength),
                                start = Offset(from.x, from.y),
                                end = Offset(to.x, to.y),
                                strokeWidth = 1.2f + 2.8f * strength,
                                cap = StrokeCap.Round,
                            )
                        }
                        currentGraph.nodes.forEach { node ->
                            val fill = fillColors[node.id] ?: colors.muted
                            val center = Offset(node.x, node.y)
                            if (node.id == selectedNodeId) {
                                drawCircle(
                                    color = colors.text.copy(alpha = 0.22f),
                                    radius = node.radius + 4f,
                                    center = center,
                                )
                            }
                            drawCircle(
                                color = fill,
                                radius = node.radius,
                                center = center,
                            )
                            if (node.id == selectedNodeId || node.id == currentGraph.rootId) {
                                drawCircle(
                                    color = colors.text,
                                    radius = node.radius + 1.4f,
                                    center = center,
                                    style = Stroke(width = 2f),
                                )
                            }
                        }
                    }
                    val showAllLabels = camera.zoom >= 1.5f
                    currentGraph.nodes.forEach { node ->
                        if (
                            !showAllLabels &&
                            node.id !in prominentIds &&
                            node.id != selectedNodeId &&
                            node.id != currentGraph.rootId
                        ) {
                            return@forEach
                        }
                        val layout = measuredLabels[node.id] ?: return@forEach
                        val sx = centerX + camera.panX + node.x * scale
                        val sy = centerY + camera.panY + node.y * scale
                        val radiusPx = node.radius * scale
                        val topLeft =
                            Offset(
                                x = sx - layout.size.width / 2f,
                                y = sy + radiusPx + 3f * density,
                            )
                        drawText(
                            textLayoutResult = layout,
                            topLeft = topLeft,
                        )
                    }
                }
                val selectedSummary =
                    selectedNodeId?.let { id ->
                        state.allTopics.firstOrNull { it.topic.id == id }
                    }
                if (selectedSummary != null && nodesById.containsKey(selectedSummary.topic.id)) {
                    MapSelectedCard(
                        summary = selectedSummary,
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
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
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

private fun Modifier.pointerInputMapCanvas(
    graph: BrainGraph,
    density: Float,
    camera: () -> MapCamera,
    onCameraChange: (MapCamera) -> Unit,
    onCancelAnimation: () -> Unit,
    onTap: (String?) -> Unit,
): Modifier =
    this
        .then(
            Modifier.pointerInput(graph) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    onCancelAnimation()
                    val current = camera()
                    val newZoom = (current.zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    val factor = newZoom / current.zoom
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val focusX = centroid.x - centerX
                    val focusY = centroid.y - centerY
                    onCameraChange(
                        MapCamera(
                            panX = focusX - (focusX - current.panX) * factor + pan.x,
                            panY = focusY - (focusY - current.panY) * factor + pan.y,
                            zoom = newZoom,
                        ),
                    )
                }
            },
        ).then(
            Modifier.pointerInput(graph) {
                detectTapGestures { offset ->
                    val current = camera()
                    val scale = current.zoom * density
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val gx = (offset.x - centerX - current.panX) / scale
                    val gy = (offset.y - centerY - current.panY) / scale
                    var bestId: String? = null
                    var bestDistance = Float.MAX_VALUE
                    for (node in graph.nodes) {
                        val distance = hypot(gx - node.x, gy - node.y)
                        val hitRadius = maxOf(node.radius, MIN_HIT_RADIUS_DP / current.zoom)
                        if (distance <= hitRadius && distance < bestDistance) {
                            bestId = node.id
                            bestDistance = distance
                        }
                    }
                    onTap(bestId)
                }
            },
        )

@Composable
private fun MapControlRow(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.widthIn(min = NostosSizes.chipHeight + NostosSpacing.xLarge * 2),
            style = NostosType.detailMuted,
            color = colors.lightText,
            maxLines = 1,
        )
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun LegendChip(
    label: String,
    swatch: Color,
    visible: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val state = stringResource(if (visible) R.string.settings_selected else R.string.state_not_selected)
    Box(
        modifier =
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    role = Role.Button
                    this.selected = visible
                    stateDescription = state
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(
                        if (visible) colors.surfaceAlt else Color.Transparent,
                        shape,
                    ).border(
                        NostosSpacing.hairline,
                        if (visible) colors.border else colors.border.copy(alpha = 0.6f),
                        shape,
                    ).padding(
                        horizontal = NostosSizes.chipPaddingHorizontal,
                        vertical = NostosSizes.chipTouchPadding,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.badgeSize)
                        .background(
                            if (visible) swatch else swatch.copy(alpha = 0.35f),
                            RoundedCornerShape(percent = 50),
                        ),
            )
            Text(
                text = label,
                style = NostosType.chipLabel,
                color = if (visible) colors.muted else colors.lightText,
            )
        }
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
            presentKeys.filter { it !in kindsById }.sorted() +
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapSelectedCard(
    summary: BrainTopicSummary,
    state: NotesUiState,
    onClose: () -> Unit,
    onOpenTopic: () -> Unit,
    onMapAround: () -> Unit,
    onKindClick: () -> Unit,
    onSelectCoTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val topic = summary.topic
    val shape = RoundedCornerShape(NostosSizes.corner)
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
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(NostosSpacing.medium)
                .testTag("brain-map-selected-card"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            BrainKindPill(
                kind = summary.kind,
                onClick = onKindClick,
                modifier = Modifier.testTag("brain-map-kind-pill"),
            )
            Text(
                text =
                    pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount) +
                        " · " +
                        pluralStringResource(R.plurals.brain_topic_books_count, summary.bookCount, summary.bookCount),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        if (words.isNotBlank()) {
            Text(
                text = words,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (coTopics.isNotEmpty()) {
            Text(
                text = stringResource(R.string.brain_topic_often_with),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                coTopics.forEach { coTopic ->
                    val clickable = state.allTopics.any { it.topic.id == coTopic.topic.id }
                    Box(
                        modifier =
                            if (clickable) {
                                Modifier.clickable(role = Role.Button) {
                                    onSelectCoTopic(coTopic.topic.id)
                                }
                            } else {
                                Modifier
                            },
                    ) {
                        TopicLabel(
                            name = coTopic.topic.name,
                            kind = coTopic.topic.kind,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                NostosButton(
                    text = stringResource(R.string.brain_map_open_topic),
                    onClick = onOpenTopic,
                    contentPadding =
                        PaddingValues(
                            horizontal = NostosSpacing.small,
                            vertical = NostosSpacing.small,
                        ),
                    modifier = Modifier.testTag("brain-map-open-topic"),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                NostosButton(
                    text = stringResource(R.string.brain_map_around),
                    onClick = onMapAround,
                    style = NostosButtonStyle.Outline,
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

private const val FIND_RESULT_LIMIT = 12
private const val CO_TOPIC_CARD_LIMIT = 4
