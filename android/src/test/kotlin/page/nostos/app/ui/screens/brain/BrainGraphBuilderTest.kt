package page.nostos.app.ui.screens.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind
import kotlin.math.hypot
import kotlin.math.sqrt

class BrainGraphBuilderTest {
    private fun topic(
        id: String,
        name: String,
        kindId: String? = null,
    ): Topic =
        Topic(
            id = id,
            name = name,
            normalizedName = name.uppercase(),
            description = null,
            kindId = kindId,
            kindSource =
                if (kindId !=
                    null
                ) {
                    "reader"
                } else {
                    null
                },
        )

    private fun kind(
        id: String,
        name: String,
        colorKey: String,
        sortOrder: Int = 0,
    ): TopicKind = TopicKind(id = id, name = name, normalizedName = name.uppercase(), colorKey = colorKey, sortOrder = sortOrder)

    private fun note(
        id: String,
        topics: List<String>,
        updatedAtMillis: Long = SampleData.DECEMBER_10,
    ): Annotation =
        Annotation(
            id = id,
            bookId = SampleData.MIDDLEMARCH_ID,
            kind = AnnotationKind.Note,
            selectedText = "Quote $id",
            content = "Thought $id",
            highlightColour = "sage",
            cfiRange = null,
            sourceAnchorKind = "unknown",
            sourceAnchorValue = null,
            contextBefore = null,
            contextAfter = null,
            passageTitle = null,
            passageEnd = null,
            topicIds = topics,
            placedState = PlacedState.Unknown,
            createdAtMillis = updatedAtMillis,
            updatedAtMillis = updatedAtMillis,
            deletedAtMillis = null,
        )

    @Test
    fun nodeSizingEdgeWeightsStrengthAndKindFiltering() {
        val a = topic("a", "Alpha", kindId = "k1")
        val b = topic("b", "Beta", kindId = "k1")
        val c = topic("c", "Gamma")
        val kinds = mapOf("k1" to kind("k1", "Person", "kind-1"))
        val notes =
            listOf(
                note("n1", listOf("a", "b")),
                note("n2", listOf("a", "b")),
                note("n3", listOf("a")),
                note("n4", listOf("c")),
                note("deleted", listOf("c"), updatedAtMillis = 0).copy(deletedAtMillis = 5),
            )
        val whole =
            BrainGraphBuilder.build(
                BrainGraphRequest(topics = listOf(a, b, c), kindById = kinds, annotations = notes),
            )
        assertEquals(setOf("a", "b", "c"), whole.nodes.map { it.id }.toSet())
        val nodes = whole.nodes.associateBy { it.id }
        assertEquals(3, nodes.getValue("a").noteCount)
        assertEquals(2, nodes.getValue("b").noteCount)
        assertEquals(1, nodes.getValue("c").noteCount)
        assertEquals(5f * sqrt(3f), nodes.getValue("a").radius, 0.0001f)
        assertEquals(5f * sqrt(2f), nodes.getValue("b").radius, 0.0001f)
        assertEquals(5f, nodes.getValue("c").radius, 0.0001f)
        assertTrue(nodes.getValue("a").radius > nodes.getValue("b").radius)
        assertEquals(1, whole.edges.size)
        val edge = whole.edges.single()
        assertEquals(setOf("a", "b"), setOf(edge.fromId, edge.toId))
        assertEquals(2, edge.sharedNotes)
        assertEquals(2f, edge.weight, 0.0001f)
        assertEquals("kind-1", nodes.getValue("a").kindColorKey)
        assertEquals(null, nodes.getValue("c").kindColorKey)

        val strong =
            BrainGraphBuilder.build(
                BrainGraphRequest(topics = listOf(a, b, c), annotations = notes, minSharedNotes = 3),
            )
        assertTrue(strong.edges.isEmpty())

        val noUntyped =
            BrainGraphBuilder.build(
                BrainGraphRequest(
                    topics = listOf(a, b, c),
                    kindById = kinds,
                    annotations = notes,
                    hiddenKindIds = setOf(BrainGraphBuilder.NO_KIND),
                ),
            )
        assertEquals(setOf("a", "b"), noUntyped.nodes.map { it.id }.toSet())
        assertTrue(noUntyped.edges.none { it.fromId == "c" || it.toId == "c" })

        val noPerson =
            BrainGraphBuilder.build(
                BrainGraphRequest(
                    topics = listOf(a, b, c),
                    kindById = kinds,
                    annotations = notes,
                    hiddenKindIds = setOf("k1"),
                ),
            )
        assertEquals(setOf("c"), noPerson.nodes.map { it.id }.toSet())

        val capped =
            BrainGraphBuilder.build(
                BrainGraphRequest(topics = listOf(a, b, c), annotations = notes, maxNodes = 2),
            )
        assertEquals(setOf("a", "b"), capped.nodes.map { it.id }.toSet())
    }

    @Test
    fun localMapScopesByDepthAndKeepsRootWhenItsKindIsHidden() {
        val r = topic("r", "Root", kindId = "k1")
        val a = topic("a", "One", kindId = "k1")
        val b = topic("b", "Two", kindId = "k2")
        val c = topic("c", "Three", kindId = "k2")
        val d = topic("d", "Island", kindId = "k2")
        val kinds =
            mapOf(
                "k1" to kind("k1", "Person", "kind-1"),
                "k2" to kind("k2", "Place", "kind-2"),
            )
        val notes =
            listOf(
                note("n1", listOf("r", "a")),
                note("n2", listOf("a", "b")),
                note("n3", listOf("b", "c")),
                note("n4", listOf("d")),
            )
        val topics = listOf(r, a, b, c, d)

        fun map(
            depth: Int,
            hidden: Set<String> = emptySet(),
            minShared: Int = 1,
        ): BrainGraph =
            BrainGraphBuilder.build(
                BrainGraphRequest(
                    topics = topics,
                    kindById = kinds,
                    annotations = notes,
                    aroundTopicId = "r",
                    depth = depth,
                    hiddenKindIds = hidden,
                    minSharedNotes = minShared,
                ),
            )

        val depth1 = map(depth = 1)
        assertEquals(setOf("r", "a"), depth1.nodes.map { it.id }.toSet())
        assertEquals("r", depth1.rootId)
        assertEquals("r", depth1.aroundTopicId)
        val rootNode = depth1.nodes.first { it.id == "r" }
        assertEquals(0f, rootNode.x, 0.0001f)
        assertEquals(0f, rootNode.y, 0.0001f)
        assertEquals(0, rootNode.hop)
        assertTrue(depth1.nodes.first { it.id == "a" }.hop == 1)

        val depth2 = map(depth = 2)
        assertEquals(setOf("r", "a", "b"), depth2.nodes.map { it.id }.toSet())
        assertEquals(2, depth2.nodes.first { it.id == "b" }.hop)

        val depth3 = map(depth = 3)
        assertEquals(setOf("r", "a", "b", "c"), depth3.nodes.map { it.id }.toSet())
        assertTrue(depth3.nodes.none { it.id == "d" })
        val radiusOf = { graph: BrainGraph, id: String -> graph.nodes.first { it.id == id }.let { kotlin.math.hypot(it.x, it.y) } }
        assertTrue(radiusOf(depth3, "a") < radiusOf(depth3, "b"))
        assertTrue(radiusOf(depth3, "b") < radiusOf(depth3, "c"))
        assertTrue(depth3.nodes.first { it.id == "r" }.x == 0f)
        assertTrue(depth3.nodes.first { it.id == "r" }.y == 0f)

        // Hiding a kind never shortens a path, and the root stays even when hidden.
        val hiddenIntermediate = map(depth = 2, hidden = setOf("k1"))
        assertEquals(setOf("r", "b"), hiddenIntermediate.nodes.map { it.id }.toSet())
        assertTrue(hiddenIntermediate.edges.none { it.fromId == "a" || it.toId == "a" })
        val hiddenRoot = map(depth = 1, hidden = setOf("k1"))
        assertEquals(setOf("r"), hiddenRoot.nodes.map { it.id }.toSet())
        assertEquals("r", hiddenRoot.rootId)

        val strongOnly = map(depth = 3, minShared = 2)
        assertEquals(setOf("r"), strongOnly.nodes.map { it.id }.toSet())
        assertTrue(strongOnly.edges.isEmpty())
    }

    @Test
    fun clustersGroupConnectedTopicsAndStayDeterministic() {
        val a = topic("a", "Alpha")
        val b = topic("b", "Beta")
        val c = topic("c", "Gamma")
        val d = topic("d", "Delta")
        val e = topic("e", "Epsilon")
        val notes =
            listOf(
                note("n1", listOf("a", "b")),
                note("n2", listOf("a", "b")),
                note("n3", listOf("a", "b")),
                note("n4", listOf("c", "d")),
                note("n5", listOf("c", "d")),
                note("n6", listOf("e")),
            )
        val request =
            BrainGraphRequest(
                topics = listOf(a, b, c, d, e),
                annotations = notes,
                iterations = 30,
            )
        val graph = BrainGraphBuilder.build(request)
        val byId = graph.nodes.associateBy { it.id }
        assertEquals(byId.getValue("a").cluster, byId.getValue("b").cluster)
        assertEquals(byId.getValue("c").cluster, byId.getValue("d").cluster)
        assertNotEquals(byId.getValue("a").cluster, byId.getValue("c").cluster)
        assertNotEquals(byId.getValue("a").cluster, byId.getValue("e").cluster)
        assertEquals(3, graph.clusterCount)

        val again = BrainGraphBuilder.build(request)
        assertEquals(graph.nodes, again.nodes)
        assertEquals(graph.edges, again.edges)
        assertEquals(graph.clusterCount, again.clusterCount)
        assertEquals(BrainGraphBuilder.signature(request), BrainGraphBuilder.signature(request.copy()))
        assertNotEquals(BrainGraphBuilder.signature(request), BrainGraphBuilder.signature(request.copy(minSharedNotes = 2)))
        assertNotEquals(BrainGraphBuilder.signature(request), BrainGraphBuilder.signature(request.copy(iterations = 40)))
    }

    @Test
    fun layoutIsFiniteForManyTopics() {
        val topics = (0 until 24).map { topic("t$it", "Topic $it") }
        val notes =
            (0 until 80).map { index ->
                val first = index % topics.size
                val second = (index * 7 + 3) % topics.size
                val third = (index * 3 + 5) % topics.size
                note("n$index", listOf(topics[first].id, topics[second].id, topics[third].id).distinct())
            }
        val request = BrainGraphRequest(topics = topics, annotations = notes, iterations = 40)
        val graph = BrainGraphBuilder.build(request)
        assertTrue(graph.nodes.isNotEmpty())
        assertTrue(graph.nodes.all { it.x.isFinite() && it.y.isFinite() && it.radius.isFinite() })
        assertTrue(graph.nodes.all { it.x in -1000f..1000f && it.y in -1000f..1000f })
        assertEquals(graph.nodes, BrainGraphBuilder.build(request).nodes)
    }

    @Test
    fun largeGraphExpandsLayoutAndSeparatesNodes() {
        val topics = (0 until 120).map { topic("t$it", "Topic $it") }
        val notes =
            buildList {
                // 6 interconnected clusters of 20 topics with dense hubs
                for (cluster in 0 until 6) {
                    val base = cluster * 20
                    for (i in 0 until 20) {
                        val hub = topics[base + (i % 3)].id
                        val member = topics[base + i].id
                        val next = topics[base + ((i + 1) % 20)].id
                        add(note("c-$cluster-$i", listOf(hub, member, next).distinct()))
                    }
                    // Bridge to next cluster
                    val bridgeA = topics[base].id
                    val bridgeB = topics[((cluster + 1) % 6) * 20].id
                    add(note("bridge-$cluster", listOf(bridgeA, bridgeB)))
                }
            }
        val request = BrainGraphRequest(topics = topics, annotations = notes, iterations = 60)
        val graph = BrainGraphBuilder.build(request)
        assertEquals(120, graph.nodes.size)
        assertTrue(graph.nodes.all { it.x.isFinite() && it.y.isFinite() })
        assertTrue(graph.nodes.all { it.x in -1000f..1000f && it.y in -1000f..1000f })

        val maxRadius = graph.nodes.maxOf { hypot(it.x, it.y) }
        assertTrue("Expected large graph to expand beyond small-map 170f radius, got $maxRadius", maxRadius > 400f)

        // Verify zero node circles physically overlap
        for (i in graph.nodes.indices) {
            val a = graph.nodes[i]
            val ra = a.radius.coerceIn(BrainGraphBuilder.MIN_DISPLAY_RADIUS, BrainGraphBuilder.MAX_DISPLAY_RADIUS)
            for (j in i + 1 until graph.nodes.size) {
                val b = graph.nodes[j]
                val rb = b.radius.coerceIn(BrainGraphBuilder.MIN_DISPLAY_RADIUS, BrainGraphBuilder.MAX_DISPLAY_RADIUS)
                val dist = hypot(a.x - b.x, a.y - b.y)
                assertTrue(
                    "Nodes ${a.id} and ${b.id} overlap (dist=$dist, radii=${ra + rb})",
                    dist >= ra + rb + 4f,
                )
            }
        }
        assertEquals(graph.nodes, BrainGraphBuilder.build(request).nodes)
    }

    @Test
    fun localMapExpandsDenseRingToAvoidOverlapAndKeepsHopOrder() {
        val root = topic("root", "Hub")
        val hop1 = (0 until 24).map { topic("h1-$it", "Neighbor $it") }
        val hop2 = (0 until 12).map { topic("h2-$it", "Outer $it") }
        val notes =
            buildList {
                hop1.forEachIndexed { index, neighbor ->
                    add(note("n1-$index", listOf(root.id, neighbor.id)))
                }
                hop2.forEachIndexed { index, outer ->
                    add(note("n2-$index", listOf(hop1[index * 2].id, outer.id)))
                }
            }
        val graph =
            BrainGraphBuilder.build(
                BrainGraphRequest(
                    topics = listOf(root) + hop1 + hop2,
                    annotations = notes,
                    aroundTopicId = root.id,
                    depth = 2,
                ),
            )
        val hop1Nodes = graph.nodes.filter { it.hop == 1 }
        val hop2Nodes = graph.nodes.filter { it.hop == 2 }
        assertEquals(24, hop1Nodes.size)
        assertEquals(12, hop2Nodes.size)

        // Hop 1 nodes must not overlap around the ring
        for (i in hop1Nodes.indices) {
            val a = hop1Nodes[i]
            val ra = a.radius.coerceIn(BrainGraphBuilder.MIN_DISPLAY_RADIUS, BrainGraphBuilder.MAX_DISPLAY_RADIUS)
            for (j in i + 1 until hop1Nodes.size) {
                val b = hop1Nodes[j]
                val rb = b.radius.coerceIn(BrainGraphBuilder.MIN_DISPLAY_RADIUS, BrainGraphBuilder.MAX_DISPLAY_RADIUS)
                val dist = hypot(a.x - b.x, a.y - b.y)
                assertTrue("Dense hop-1 ring nodes overlap: dist=$dist, sum=${ra + rb}", dist >= ra + rb + 4f)
            }
        }
        val r1 = hypot(hop1Nodes.first().x, hop1Nodes.first().y)
        val r2 = hypot(hop2Nodes.first().x, hop2Nodes.first().y)
        assertTrue("Expected hop 2 ($r2) strictly outside hop 1 ($r1)", r2 > r1)
    }
}
