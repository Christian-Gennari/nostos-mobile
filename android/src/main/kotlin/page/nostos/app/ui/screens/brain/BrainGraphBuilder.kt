package page.nostos.app.ui.screens.brain

import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** One topic drawn on the Brain map. */
data class BrainGraphNode(
    val id: String,
    val name: String,
    val noteCount: Int,
    val kindId: String?,
    val kindColorKey: String?,
    val kindName: String?,
    val cluster: Int,
    val x: Float,
    val y: Float,
    val radius: Float,
    /** Distance from the scoped root in a local map; 0 on the whole map and for the root. */
    val hop: Int = 0,
)

/** One co-occurrence link between two visible topics. */
data class BrainGraphEdge(
    val fromId: String,
    val toId: String,
    val sharedNotes: Int,
    /** Shared-note count as a usable numeric weight. */
    val weight: Float,
)

/** The deterministic graph the map screen paints. */
data class BrainGraph(
    val nodes: List<BrainGraphNode>,
    val edges: List<BrainGraphEdge>,
    val rootId: String? = null,
    val aroundTopicId: String? = null,
    val depth: Int = 0,
    val minSharedNotes: Int = 1,
    val hiddenKindIds: Set<String> = emptySet(),
    val clusterCount: Int = 0,
)

/** Everything the graph depends on, so the map can cache by signature. */
data class BrainGraphRequest(
    val topics: List<Topic>,
    val kindById: Map<String, TopicKind> = emptyMap(),
    val annotations: List<Annotation>,
    val minSharedNotes: Int = 1,
    val aroundTopicId: String? = null,
    val depth: Int = 1,
    val hiddenKindIds: Set<String> = emptySet(),
    val maxNodes: Int = BrainGraphBuilder.MAX_NODES,
    val iterations: Int = BrainGraphBuilder.DEFAULT_ITERATIONS,
)

/**
 * Builds the topic co-occurrence graph for the Brain map. Everything is pure
 * and deterministic: callers may run [build] off the main thread and cache the
 * result by [signature].
 */
object BrainGraphBuilder {
    const val NO_KIND = "none"
    const val MAX_NODES = 150
    const val MIN_NODES = 1
    const val DEFAULT_ITERATIONS = 90
    const val MAX_DEPTH = 3
    const val NODE_RADIUS_SCALE = 5f
    internal const val MIN_DISPLAY_RADIUS = 7f
    internal const val MAX_DISPLAY_RADIUS = 20f

    private const val RING_STEP = 56f
    private const val RING_ARC_SPACING = 34f
    private const val WHOLE_MAP_EXTENT = 170f
    private const val WHOLE_MAP_REFERENCE_NODES = 12f
    private const val MAX_WHOLE_MAP_EXTENT = 720f
    private const val MAX_FINAL_COORD = 900f
    private const val MIN_NODE_GAP = 14f
    private const val OVERLAP_PASSES = 24
    private const val IDEAL_DISTANCE = 70f
    private const val GOLDEN_ANGLE = 2.3999632f
    private const val LABEL_PROPAGATION_ROUNDS = 20

    private data class PairKey(
        val first: String,
        val second: String,
    )

    data class TopicStats(
        val noteCount: Int,
        val updatedAtMillis: Long,
    )

    private data class Candidate(
        val id: String,
        val name: String,
        val noteCount: Int,
        val kindId: String?,
        val kindColorKey: String?,
        val kindName: String?,
    ) {
        val kindKey: String
            get() = kindId ?: NO_KIND
    }

    fun build(request: BrainGraphRequest): BrainGraph {
        val minShared = request.minSharedNotes.coerceAtLeast(1)
        val hidden = request.hiddenKindIds.toSet()
        val depth = request.depth.coerceIn(1, MAX_DEPTH)
        val maxNodes = request.maxNodes.coerceIn(MIN_NODES, 500)
        val iterations = request.iterations.coerceIn(10, 200)
        val stats = topicStats(request.topics, request.annotations)
        val shared = sharedCounts(request.topics, request.annotations)
        val candidates =
            request.topics
                .mapNotNull { topic ->
                    val noteCount = stats[topic.id]?.noteCount ?: 0
                    if (noteCount <= 0) return@mapNotNull null
                    val kind = topic.kindId?.let(request.kindById::get)
                    Candidate(
                        id = topic.id,
                        name = topic.name,
                        noteCount = noteCount,
                        kindId = topic.kindId,
                        kindColorKey = kind?.colorKey,
                        kindName = kind?.name,
                    )
                }.sortedWith(nodeOrder())

        val rootTopic = request.aroundTopicId?.let { id -> request.topics.firstOrNull { it.id == id } }
        val rootKind = rootTopic?.kindId?.let(request.kindById::get)
        val rootCandidate =
            rootTopic?.let { topic ->
                Candidate(
                    id = topic.id,
                    name = topic.name,
                    noteCount = stats[topic.id]?.noteCount ?: 0,
                    kindId = topic.kindId,
                    kindColorKey = rootKind?.colorKey,
                    kindName = rootKind?.name,
                )
            }

        val rootId = rootCandidate?.id
        val local = rootCandidate != null
        val scoped: List<Pair<Candidate, Int>>
        val edgesForScope: List<Triple<Candidate, Candidate, Int>>
        if (rootCandidate != null) {
            val root = rootCandidate
            val allById = (candidates + root).associateBy { it.id }
            val adjacency = adjacencyMap(allById.keys, shared, minShared)
            val hops = hopDistances(root.id, adjacency, depth)
            val inScope =
                candidates
                    .filter { candidate -> (hops[candidate.id] ?: Int.MAX_VALUE) <= depth }
                    .map { it to (hops[it.id] ?: 1) }
                    .toMutableList()
            if (inScope.none { it.first.id == root.id }) {
                inScope += root to 0
            }
            val visible =
                inScope
                    .filter { (candidate, _) -> candidate.id == root.id || candidate.kindKey !in hidden }
                    .sortedWith(localScopeOrder())
                    .take(maxNodes)
                    .toMutableList()
            if (visible.none { it.first.id == root.id }) {
                visible += root to 0
            }
            scoped = visible
            val visibleIds = visible.map { it.first.id }.toSet()
            edgesForScope =
                shared
                    .filter { (pair, count) ->
                        count >= minShared &&
                            pair.first in visibleIds &&
                            pair.second in visibleIds
                    }.mapNotNull { (pair, count) ->
                        val first = allById[pair.first] ?: return@mapNotNull null
                        val second = allById[pair.second] ?: return@mapNotNull null
                        Triple(first, second, count)
                    }
        } else {
            val visible =
                candidates
                    .filter { candidate -> candidate.kindKey !in hidden }
                    .sortedWith(nodeOrder())
                    .take(maxNodes)
            scoped = visible.map { it to 0 }
            val visibleIds = visible.map { it.id }.toSet()
            val byId = visible.associateBy { it.id }
            edgesForScope =
                shared
                    .filter { (pair, count) ->
                        count >= minShared &&
                            pair.first in visibleIds &&
                            pair.second in visibleIds
                    }.mapNotNull { (pair, count) ->
                        val first = byId[pair.first] ?: return@mapNotNull null
                        val second = byId[pair.second] ?: return@mapNotNull null
                        Triple(first, second, count)
                    }
        }

        val ordered = scoped
        val clusters = clusterAssignment(ordered.map { it.first.id }, edgesForScope)
        val positions =
            if (local) {
                layoutLocal(ordered, edgesForScope, rootId)
            } else {
                layoutWhole(ordered.map { it.first }, edgesForScope, iterations)
            }
        val nodes =
            ordered.mapIndexed { index, (candidate, hop) ->
                val (positionX, positionY) = positions[index]
                BrainGraphNode(
                    id = candidate.id,
                    name = candidate.name,
                    noteCount = candidate.noteCount,
                    kindId = candidate.kindId,
                    kindColorKey = candidate.kindColorKey,
                    kindName = candidate.kindName,
                    cluster = clusters[index],
                    x = positionX,
                    y = positionY,
                    radius = NODE_RADIUS_SCALE * sqrt(candidate.noteCount.coerceAtLeast(1).toFloat()),
                    hop = hop,
                )
            }
        val edges =
            edgesForScope
                .map { (first, second, count) ->
                    val ids = listOf(first.id, second.id).sorted()
                    BrainGraphEdge(
                        fromId = ids[0],
                        toId = ids[1],
                        sharedNotes = count,
                        weight = count.toFloat(),
                    )
                }.sortedWith(compareByDescending<BrainGraphEdge> { it.sharedNotes }.thenBy { it.fromId }.thenBy { it.toId })
        return BrainGraph(
            nodes = nodes,
            edges = edges,
            rootId = if (local) rootId else null,
            aroundTopicId = if (local) rootId else null,
            depth = if (local) depth else 0,
            minSharedNotes = minShared,
            hiddenKindIds = hidden,
            clusterCount = (nodes.maxOfOrNull { it.cluster } ?: -1) + 1,
        )
    }

    /** Stable cache key for [build]. */
    fun signature(request: BrainGraphRequest): String =
        buildString {
            append("min=").append(request.minSharedNotes.coerceAtLeast(1))
            append("|around=").append(request.aroundTopicId.orEmpty())
            append("|depth=").append(request.depth.coerceIn(1, MAX_DEPTH))
            append("|hidden=").append(request.hiddenKindIds.sorted().joinToString(","))
            append("|max=").append(request.maxNodes.coerceIn(MIN_NODES, 500))
            append("|iter=").append(request.iterations.coerceIn(10, 200))
            append("|kinds=")
            request.kindById.values.sortedBy { it.id }.forEach { kind ->
                append(kind.id)
                    .append(':')
                    .append(kind.name)
                    .append(':')
                    .append(kind.colorKey)
                    .append(';')
            }
            append("|topics=")
            request.topics.sortedBy { it.id }.forEach { topic ->
                append(topic.id)
                    .append(':')
                    .append(topic.name)
                    .append(':')
                    .append(topic.kindId.orEmpty())
                    .append(';')
            }
            append("|notes=")
            request.annotations
                .filter { it.deletedAtMillis == null }
                .sortedBy { it.id }
                .forEach { annotation ->
                    append(annotation.id)
                        .append(':')
                        .append(
                            annotation.topicIds
                                .distinct()
                                .sorted()
                                .joinToString(","),
                        ).append(';')
                }
        }

    /** Note counts and newest update per topic, for the topic list and graph legend. */
    fun topicStats(
        topics: List<Topic>,
        annotations: List<Annotation>,
    ): Map<String, TopicStats> {
        val known = topics.map { it.id }.toSet()
        val result = mutableMapOf<String, TopicStats>()
        for (annotation in annotations) {
            if (annotation.deletedAtMillis != null) continue
            for (topicId in annotation.topicIds.distinct()) {
                if (topicId !in known) continue
                val current = result[topicId]
                result[topicId] =
                    TopicStats(
                        noteCount = (current?.noteCount ?: 0) + 1,
                        updatedAtMillis = max(current?.updatedAtMillis ?: 0L, annotation.updatedAtMillis),
                    )
            }
        }
        return result
    }

    private fun nodeOrder(): Comparator<Candidate> =
        compareByDescending<Candidate> { it.noteCount }
            .thenBy { topicNameKey(it.name) }
            .thenBy { it.id }

    private fun localScopeOrder(): Comparator<Pair<Candidate, Int>> =
        compareBy<Pair<Candidate, Int>> { it.second }
            .thenByDescending { it.first.noteCount }
            .thenBy { topicNameKey(it.first.name) }
            .thenBy { it.first.id }

    private fun sharedCounts(
        topics: List<Topic>,
        annotations: List<Annotation>,
    ): Map<PairKey, Int> {
        val known = topics.map { it.id }.toSet()
        val result = mutableMapOf<PairKey, Int>()
        for (annotation in annotations) {
            if (annotation.deletedAtMillis != null) continue
            val ids =
                annotation.topicIds
                    .filter { it in known }
                    .distinct()
                    .sorted()
            if (ids.size < 2) continue
            for (first in 0 until ids.size - 1) {
                for (second in first + 1 until ids.size) {
                    val pair = PairKey(ids[first], ids[second])
                    result[pair] = (result[pair] ?: 0) + 1
                }
            }
        }
        return result
    }

    private fun adjacencyMap(
        ids: Set<String>,
        shared: Map<PairKey, Int>,
        minShared: Int,
    ): Map<String, List<Pair<String, Int>>> {
        val result = ids.associateWith { mutableListOf<Pair<String, Int>>() }.toMutableMap()
        for ((pair, count) in shared) {
            if (count < minShared) continue
            if (pair.first !in ids || pair.second !in ids) continue
            result.getOrPut(pair.first) { mutableListOf() } += pair.second to count
            result.getOrPut(pair.second) { mutableListOf() } += pair.first to count
        }
        return result.mapValues { (_, list) ->
            list.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
        }
    }

    private fun hopDistances(
        rootId: String,
        adjacency: Map<String, List<Pair<String, Int>>>,
        maxDepth: Int,
    ): Map<String, Int> {
        val hops = mutableMapOf(rootId to 0)
        var frontier = listOf(rootId)
        var depth = 0
        while (frontier.isNotEmpty() && depth < maxDepth) {
            val next = mutableListOf<String>()
            for (id in frontier) {
                for ((neighbor, _) in adjacency[id].orEmpty()) {
                    if (neighbor !in hops) {
                        hops[neighbor] = depth + 1
                        next += neighbor
                    }
                }
            }
            frontier = next.sorted()
            depth += 1
        }
        return hops
    }

    private fun clusterAssignment(
        ids: List<String>,
        edges: List<Triple<Candidate, Candidate, Int>>,
    ): IntArray {
        if (ids.isEmpty()) return IntArray(0)
        val indexById = ids.withIndex().associate { (index, id) -> id to index }
        val labels = IntArray(ids.size) { it }
        val weights = Array(ids.size) { mutableListOf<Pair<Int, Float>>() }
        for ((first, second, count) in edges) {
            val a = indexById[first.id] ?: continue
            val b = indexById[second.id] ?: continue
            weights[a] += b to count.toFloat()
            weights[b] += a to count.toFloat()
        }
        for (round in 0 until LABEL_PROPAGATION_ROUNDS) {
            var changed = false
            for (index in ids.indices) {
                val neighbors = weights[index]
                if (neighbors.isEmpty()) continue
                val totals = mutableMapOf<Int, Float>()
                for ((neighbor, weight) in neighbors) {
                    val label = labels[neighbor]
                    totals[label] = (totals[label] ?: 0f) + weight
                }
                val best =
                    totals.entries
                        .sortedWith(
                            compareByDescending<Map.Entry<Int, Float>> { it.value }
                                .thenBy { it.key },
                        ).firstOrNull()
                        ?: continue
                if (best.key != labels[index]) {
                    labels[index] = best.key
                    changed = true
                }
            }
            if (!changed) break
        }
        val normalized = mutableMapOf<Int, Int>()
        val result = IntArray(ids.size)
        for (index in ids.indices) {
            result[index] = normalized.getOrPut(labels[index]) { normalized.size }
        }
        return result
    }

    private fun layoutWhole(
        nodes: List<Candidate>,
        edges: List<Triple<Candidate, Candidate, Int>>,
        iterations: Int,
    ): List<Pair<Float, Float>> {
        val count = nodes.size
        if (count == 0) return emptyList()
        if (count == 1) return listOf(0f to 0f)
        val indexById = nodes.withIndex().associate { (index, node) -> node.id to index }
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        for (index in 0 until count) {
            val angle = index * GOLDEN_ANGLE
            val radius = 18f * sqrt(index + 1f)
            xs[index] = cos(angle) * radius + sin(index * 12.9898f) * 2f
            ys[index] = sin(angle) * radius + cos(index * 78.233f) * 2f
        }
        val maxShared = edges.maxOfOrNull { it.third }?.toFloat()?.coerceAtLeast(1f) ?: 1f
        val weightedEdges =
            edges.mapNotNull { (first, second, shared) ->
                val a = indexById[first.id] ?: return@mapNotNull null
                val b = indexById[second.id] ?: return@mapNotNull null
                Triple(a, b, 0.5f + 0.75f * (shared / maxShared))
            }
        val dx = FloatArray(count)
        val dy = FloatArray(count)
        val k = IDEAL_DISTANCE
        val kSquared = k * k
        for (iteration in 0 until iterations) {
            dx.fill(0f)
            dy.fill(0f)
            for (i in 0 until count) {
                for (j in i + 1 until count) {
                    var deltaX = xs[i] - xs[j]
                    var deltaY = ys[i] - ys[j]
                    var distance = hypot(deltaX, deltaY)
                    if (distance < 0.001f) {
                        deltaX = (i - j).coerceAtLeast(1) * 0.01f
                        deltaY = 0.01f
                        distance = 0.01f
                    }
                    val force = kSquared / distance
                    val ux = deltaX / distance
                    val uy = deltaY / distance
                    dx[i] += ux * force
                    dy[i] += uy * force
                    dx[j] -= ux * force
                    dy[j] -= uy * force
                }
            }
            for ((a, b, factor) in weightedEdges) {
                val deltaX = xs[a] - xs[b]
                val deltaY = ys[a] - ys[b]
                val distance = hypot(deltaX, deltaY).coerceAtLeast(0.001f)
                val force = (distance * distance / k) * factor
                val ux = deltaX / distance
                val uy = deltaY / distance
                dx[a] -= ux * force
                dy[a] -= uy * force
                dx[b] += ux * force
                dy[b] += uy * force
            }
            val progress = if (iterations <= 1) 1f else iteration.toFloat() / (iterations - 1)
            val temperature = 55f * (1f - progress) + 1.5f
            for (i in 0 until count) {
                dx[i] -= xs[i] * 0.12f
                dy[i] -= ys[i] * 0.12f
                val length = hypot(dx[i], dy[i])
                if (length > temperature) {
                    val scale = temperature / length
                    dx[i] *= scale
                    dy[i] *= scale
                }
                xs[i] += dx[i]
                ys[i] += dy[i]
                if (!xs[i].isFinite() || !ys[i].isFinite()) {
                    xs[i] = 0f
                    ys[i] = 0f
                }
            }
        }
        var meanX = 0f
        var meanY = 0f
        for (i in 0 until count) {
            meanX += xs[i]
            meanY += ys[i]
        }
        meanX /= count
        meanY /= count
        for (i in 0 until count) {
            xs[i] -= meanX
            ys[i] -= meanY
        }
        val targetExtent =
            (WHOLE_MAP_EXTENT * sqrt(count / WHOLE_MAP_REFERENCE_NODES).coerceAtLeast(1f))
                .coerceAtMost(MAX_WHOLE_MAP_EXTENT)
        var maxExtent = 0f
        for (i in 0 until count) {
            maxExtent = max(maxExtent, hypot(xs[i], ys[i]))
        }
        if (maxExtent > 0.001f) {
            val scale = targetExtent / maxExtent
            for (i in 0 until count) {
                xs[i] *= scale
                ys[i] *= scale
            }
        }
        val displayRadii = FloatArray(count) { index -> displayRadiusFor(nodes[index].noteCount) }
        resolveOverlaps(xs = xs, ys = ys, radii = displayRadii)
        recenterAndBound(xs = xs, ys = ys)
        return List(count) { index ->
            val x = if (xs[index].isFinite()) xs[index] else 0f
            val y = if (ys[index].isFinite()) ys[index] else 0f
            x to y
        }
    }

    private fun displayRadiusFor(noteCount: Int): Float =
        (NODE_RADIUS_SCALE * sqrt(noteCount.coerceAtLeast(1).toFloat()))
            .coerceIn(MIN_DISPLAY_RADIUS, MAX_DISPLAY_RADIUS)

    private fun resolveOverlaps(
        xs: FloatArray,
        ys: FloatArray,
        radii: FloatArray,
    ) {
        val count = xs.size
        for (pass in 0 until OVERLAP_PASSES) {
            var moved = false
            for (i in 0 until count) {
                for (j in i + 1 until count) {
                    var deltaX = xs[i] - xs[j]
                    var deltaY = ys[i] - ys[j]
                    var distance = hypot(deltaX, deltaY)
                    val minDistance = radii[i] + radii[j] + MIN_NODE_GAP
                    if (distance >= minDistance) continue
                    moved = true
                    if (distance < 0.001f) {
                        val angle = (i * GOLDEN_ANGLE) + (j * 0.37f)
                        deltaX = cos(angle)
                        deltaY = sin(angle)
                        distance = 1f
                    }
                    val push = (minDistance - distance) * 0.52f
                    val ux = deltaX / distance
                    val uy = deltaY / distance
                    xs[i] += ux * push
                    ys[i] += uy * push
                    xs[j] -= ux * push
                    ys[j] -= uy * push
                }
            }
            if (!moved) break
        }
    }

    private fun recenterAndBound(
        xs: FloatArray,
        ys: FloatArray,
    ) {
        val count = xs.size
        if (count == 0) return
        var meanX = 0f
        var meanY = 0f
        for (i in 0 until count) {
            meanX += xs[i]
            meanY += ys[i]
        }
        meanX /= count
        meanY /= count
        var maxCoord = 0f
        for (i in 0 until count) {
            xs[i] -= meanX
            ys[i] -= meanY
            maxCoord = max(maxCoord, max(abs(xs[i]), abs(ys[i])))
        }
        if (maxCoord > MAX_FINAL_COORD) {
            val scale = MAX_FINAL_COORD / maxCoord
            for (i in 0 until count) {
                xs[i] *= scale
                ys[i] *= scale
            }
        }
    }

    private fun layoutLocal(
        nodes: List<Pair<Candidate, Int>>,
        edges: List<Triple<Candidate, Candidate, Int>>,
        rootId: String?,
    ): List<Pair<Float, Float>> {
        if (nodes.isEmpty()) return emptyList()
        val weightsById = mutableMapOf<String, MutableList<Pair<String, Int>>>()
        for ((first, second, count) in edges) {
            weightsById.getOrPut(first.id) { mutableListOf() } += second.id to count
            weightsById.getOrPut(second.id) { mutableListOf() } += first.id to count
        }
        val angles = mutableMapOf<String, Float>()
        val positions = mutableMapOf<String, Pair<Float, Float>>()
        val root = nodes.firstOrNull { it.first.id == rootId } ?: nodes.firstOrNull { it.second == 0 }
        if (root != null) {
            angles[root.first.id] = -PI.toFloat() / 2f
            positions[root.first.id] = 0f to 0f
        }
        val byHop = nodes.filter { it !== root }.groupBy { it.second }.toSortedMap()
        var previousRadius = 0f
        for ((hop, ring) in byHop) {
            val baseRadius = hop.coerceAtLeast(1) * RING_STEP
            val circumferenceRadius =
                if (ring.size <= 1) {
                    0f
                } else {
                    var totalArc = 0f
                    for ((candidate, _) in ring) {
                        val diameter = 2f * displayRadiusFor(candidate.noteCount) + MIN_NODE_GAP
                        totalArc += max(RING_ARC_SPACING, diameter)
                    }
                    totalArc / (2f * PI.toFloat())
                }
            val radius = max(max(baseRadius, previousRadius + RING_STEP), circumferenceRadius)
            previousRadius = radius
            val ordered =
                ring.sortedWith(
                    compareBy<Pair<Candidate, Int>> { (candidate, _) ->
                        parentAngle(candidate.id, angles = angles, weights = weightsById)
                    }.thenBy { topicNameKey(it.first.name) }.thenBy { it.first.id },
                )
            val count = ordered.size
            for ((index, item) in ordered.withIndex()) {
                val angle = -PI.toFloat() / 2f + (2f * PI.toFloat() * index) / count
                angles[item.first.id] = angle
                positions[item.first.id] = cos(angle) * radius to sin(angle) * radius
            }
        }
        return nodes.map { (candidate, _) ->
            val position = positions[candidate.id] ?: (0f to 0f)
            if (position.first.isFinite() && position.second.isFinite()) {
                position.first to position.second
            } else {
                0f to 0f
            }
        }
    }

    private fun parentAngle(
        id: String,
        angles: Map<String, Float>,
        weights: Map<String, List<Pair<String, Int>>>,
    ): Float {
        val parent =
            weights[id]
                .orEmpty()
                .filter { (neighbor, _) -> neighbor != id && neighbor in angles }
                .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
                .firstOrNull()
        return parent?.let { angles[it.first] } ?: (-PI.toFloat() / 2f)
    }
}
