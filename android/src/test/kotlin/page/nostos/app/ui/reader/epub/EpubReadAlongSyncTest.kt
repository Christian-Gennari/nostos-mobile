package page.nostos.app.ui.reader.epub

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.readalong.ReadAlongPresentResult
import page.nostos.shared.protocol.SyncMapCueDto

private class FakeEpubReadAlongSyncHost(
    private val chapters: Int = 2,
    var spine: Int = 0,
    var visibleOffset: Int? = 0,
    var prose: String? = null,
    var progressPercentValue: Double? = null,
) : EpubReadAlongSyncHost {
    data class Mark(
        val spine: Int,
        val start: Int,
        val length: Int,
        val turnPage: Boolean,
    )

    val displayed = mutableListOf<Int>()
    val marks = mutableListOf<Mark>()
    var cleared = 0
    var displayGate: CompletableDeferred<Unit>? = null
    var nextSpanResult: EpubSpanResult = EpubSpanResult.Visible

    override fun currentSpineIndex(): Int = spine

    override suspend fun displaySection(index: Int): Boolean {
        displayGate?.await()
        if (index !in 0 until chapters) return false
        spine = index
        displayed += index
        return true
    }

    override suspend fun showSpan(
        spineIndex: Int,
        start: Int,
        length: Int,
        turnPage: Boolean,
    ): EpubSpanResult {
        if (nextSpanResult == EpubSpanResult.Failed) return EpubSpanResult.Failed
        marks += Mark(spineIndex, start, length, turnPage)
        return nextSpanResult
    }

    override fun clearMark() {
        cleared++
    }

    override suspend fun visibleProseOffset(): Int? = visibleOffset

    override suspend fun currentProse(): String? = prose

    override fun progressPercent(): Double? = progressPercentValue
}

private fun cue(
    startMs: Long = 1_000,
    endMs: Long = 4_000,
    spine: Int = 0,
    startOffset: Int = 0,
    endOffset: Int = 16,
) = SyncMapCueDto(
    startMs = startMs,
    endMs = endMs,
    spineIndex = spine,
    resourceHref = "ch$spine.xhtml",
    startOffset = startOffset,
    endOffset = endOffset,
    globalStartOffset = startOffset,
    globalEndOffset = endOffset,
    confidence = 0.97,
)

@OptIn(ExperimentalCoroutinesApi::class)
class EpubReadAlongSyncTest {
    @Test
    fun highlightsTheActiveSentenceAndTurnsPagesAcrossChapters() =
        runTest {
            val host = FakeEpubReadAlongSyncHost(chapters = 2)
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)

            sync.presentCue(cue(spine = 0, startOffset = 0, endOffset = 16), followPage = true)
            assertTrue(host.displayed.isEmpty())
            assertEquals(FakeEpubReadAlongSyncHost.Mark(0, 0, 16, true), host.marks.last())

            // The same cue is not painted twice.
            sync.presentCue(cue(spine = 0, startOffset = 0, endOffset = 16), followPage = true)
            assertEquals(1, host.marks.size)

            // A new sentence on the same chapter is shown and may turn a page.
            sync.presentCue(
                cue(startMs = 4_200, endMs = 9_000, spine = 0, startOffset = 17, endOffset = 56),
                followPage = true,
            )
            assertEquals(FakeEpubReadAlongSyncHost.Mark(0, 17, 39, true), host.marks.last())

            // Sentence in chapter 2 switches section first, then marks it.
            sync.presentCue(
                cue(startMs = 10_000, endMs = 14_000, spine = 1, startOffset = 0, endOffset = 30),
                followPage = true,
            )
            assertEquals(listOf(1), host.displayed)
            assertEquals(FakeEpubReadAlongSyncHost.Mark(1, 0, 30, true), host.marks.last())

            // A null cue clears the mark.
            val beforeClear = host.cleared
            sync.presentCue(null, followPage = true)
            assertTrue(host.cleared > beforeClear)

            val beforeEnd = host.cleared
            sync.end()
            assertTrue(host.cleared > beforeEnd)
        }

    @Test
    fun detachedNeverSwitchesChaptersAndClearsOffChapterMarks() =
        runTest {
            val host = FakeEpubReadAlongSyncHost(chapters = 2, visibleOffset = 0)
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)

            sync.presentCue(cue(spine = 0, startOffset = 0, endOffset = 16), followPage = false)
            assertEquals(FakeEpubReadAlongSyncHost.Mark(0, 0, 16, false), host.marks.last())

            val beforeClear = host.cleared
            sync.presentCue(
                cue(startMs = 20_000, endMs = 25_000, spine = 1, startOffset = 0, endOffset = 10),
                followPage = false,
            )
            assertTrue(host.displayed.isEmpty())
            assertTrue(host.cleared > beforeClear)
            assertEquals(1, host.marks.size)
        }

    @Test
    fun presentCueCoalescesWhileASectionIsStillOpening() =
        runTest {
            val host = FakeEpubReadAlongSyncHost(chapters = 2)
            val gate = CompletableDeferred<Unit>()
            host.displayGate = gate
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)

            val first =
                async {
                    sync.presentCue(cue(spine = 1, startOffset = 0, endOffset = 10), followPage = true)
                }
            runCurrent()
            val latest = cue(startMs = 8_000, endMs = 9_000, spine = 1, startOffset = 10, endOffset = 20)
            sync.presentCue(latest, followPage = true)
            gate.complete(Unit)
            first.await()

            assertEquals(listOf(1), host.displayed)
            assertEquals(FakeEpubReadAlongSyncHost.Mark(1, 10, 10, true), host.marks.last())
        }

    @Test
    fun cueAtVisiblePagePicksTheCueAtTheVisibleOffset() =
        awaitTest {
            val cues =
                listOf(
                    cue(startMs = 1_000, endMs = 3_000, spine = 0, startOffset = 0, endOffset = 16),
                    cue(startMs = 3_500, endMs = 7_000, spine = 0, startOffset = 17, endOffset = 56),
                    cue(startMs = 8_000, endMs = 9_000, spine = 1, startOffset = 0, endOffset = 10),
                )
            val host = FakeEpubReadAlongSyncHost(visibleOffset = 0)
            val sync = EpubReadAlongSync(host, "epub-1")
            assertEquals(1_000L, sync.cueAtVisiblePage(cues)?.startMs)

            host.visibleOffset = 20
            assertEquals(3_500L, sync.cueAtVisiblePage(cues)?.startMs)

            host.visibleOffset = 500
            assertEquals(3_500L, sync.cueAtVisiblePage(cues)?.startMs)

            host.visibleOffset = null
            assertEquals(1_000L, sync.cueAtVisiblePage(cues)?.startMs)

            host.spine = 1
            assertEquals(8_000L, sync.cueAtVisiblePage(cues)?.startMs)

            host.spine = 3
            assertNull(sync.cueAtVisiblePage(cues))
            assertNull(sync.cueAtVisiblePage(emptyList()))
        }

    @Test
    fun hasReadableTextRequiresAVisibleOffset() =
        awaitTest {
            val host = FakeEpubReadAlongSyncHost(visibleOffset = 12)
            val sync = EpubReadAlongSync(host, "epub-1")
            assertTrue(sync.hasReadableText())
            host.visibleOffset = null
            assertFalse(sync.hasReadableText())
            assertEquals("epub-1", sync.textBookId())
            assertTrue(sync.canSyncText())
        }

    @Test
    fun visibleExcerptStartsAtTheVisibleOffsetAndCutsCleanlyAt800Chars() =
        awaitTest {
            val longProse = "Opening. " + "word ".repeat(400).trimEnd()
            val host =
                FakeEpubReadAlongSyncHost(
                    visibleOffset = longProse.indexOf("word"),
                    prose = longProse,
                )
            val sync = EpubReadAlongSync(host, "epub-1")
            val excerpt = sync.visibleExcerpt()
            assertTrue(excerpt != null)
            assertTrue(excerpt!!.length <= 800)
            assertTrue(excerpt.startsWith("word"))
            assertFalse(excerpt.endsWith("wor"))

            host.visibleOffset = null
            assertNull(sync.visibleExcerpt())
            host.visibleOffset = 9
            host.prose = null
            assertNull(sync.visibleExcerpt())
        }

    @Test
    fun progressPercentIsClampedWhenTheHostKnowsIt() =
        awaitTest {
            val host = FakeEpubReadAlongSyncHost(progressPercentValue = 42.5)
            val sync = EpubReadAlongSync(host, "epub-1")
            assertEquals(42.5, sync.progressPercent() ?: 0.0, 0.001)
            host.progressPercentValue = 150.0
            assertEquals(100.0, sync.progressPercent() ?: 0.0, 0.001)
            host.progressPercentValue = null
            assertNull(sync.progressPercent())
        }

    @Test
    fun deactivatingClearsTheMark() =
        awaitTest {
            val host = FakeEpubReadAlongSyncHost()
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)
            sync.presentCue(cue(), followPage = true)
            val before = host.cleared
            sync.setActive(false)
            assertTrue(host.cleared > before)
            sync.presentCue(cue(startMs = 5_000, endMs = 6_000), followPage = true)
            assertEquals(1, host.marks.size)
        }

    @Test
    fun failedShowSpanIsNotCachedAndRetriesOnSameCue() =
        awaitTest {
            val host = FakeEpubReadAlongSyncHost()
            host.nextSpanResult = EpubSpanResult.Failed
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)

            val first = sync.presentCue(cue(), followPage = true)
            assertEquals(ReadAlongPresentResult.Failed, first)
            assertTrue(host.marks.isEmpty())

            host.nextSpanResult = EpubSpanResult.Visible
            val second = sync.presentCue(cue(), followPage = true)
            assertEquals(ReadAlongPresentResult.PresentedVisible, second)
            assertEquals(1, host.marks.size)
        }

    @Test
    fun detachedCueOnVisiblePageReportsPresentedVisibleForAutoReattach() =
        awaitTest {
            val host = FakeEpubReadAlongSyncHost(spine = 0)
            host.nextSpanResult = EpubSpanResult.Visible
            val sync = EpubReadAlongSync(host, "epub-1")
            sync.setActive(true)

            val result = sync.presentCue(cue(spine = 0), followPage = false)
            assertEquals(ReadAlongPresentResult.PresentedVisible, result)
            assertEquals(1, host.marks.size)
            assertFalse(host.marks.single().turnPage)
        }

    private fun awaitTest(block: suspend kotlinx.coroutines.test.TestScope.() -> Unit) = runTest { block() }
}
