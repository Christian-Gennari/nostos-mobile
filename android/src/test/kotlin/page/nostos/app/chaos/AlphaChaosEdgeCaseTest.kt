package page.nostos.app.chaos

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.ServerCheck
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.classifySharedFile
import page.nostos.app.player.parseAudioTimeInput
import page.nostos.app.testing.InMemoryRecentSearchStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.assistant.parseAssistantMarkdown
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.reader.ReadingStartMath
import page.nostos.app.ui.reader.pdf.PdfHighlightCodec
import page.nostos.app.ui.screens.connect.ConnectViewModel
import page.nostos.app.ui.screens.search.SearchViewModel
import page.nostos.app.ui.screens.search.parseSearchQuery
import page.nostos.app.ui.util.matchedWordRanges
import page.nostos.app.ui.util.parseDocument
import page.nostos.app.ui.util.parseTopicMentions
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.repository.SearchResults
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/**
 * Seeded chaotic alpha-user edge-case suite for the Android app layer.
 *
 * Run with a fresh seed anytime:
 *   ./gradlew :android:testDebugUnitTest --tests "*AlphaChaos*" -Dnostos.chaos.seed=20261226
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AlphaChaosEdgeCaseTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val seed: Long = System.getProperty("nostos.chaos.seed")?.toLongOrNull() ?: DEFAULT_SEED

    @Test
    fun persona2_documentParserSurvivesDeepNestingBrokenHtmlAndRandomFuzz() {
        val rng = Random(seed)
        // Adversarial deep nesting that previously triggered StackOverflowError
        val deepInputs =
            listOf(
                "<div>".repeat(2_000) + "deep html" + "</div>".repeat(2_000),
                "<blockquote>".repeat(2_000) + "<p>nested quote</p>" + "</blockquote>".repeat(2_000),
                "<strong>".repeat(2_000) + "bold" + "</strong>".repeat(2_000),
                "> ".repeat(2_000) + "deep markdown quote",
                "**".repeat(1_000) + "bold" + "**".repeat(1_000),
                "[".repeat(1_000) + "link](https://example.com)".repeat(50),
                "<script>alert(1)</script><a href=\"javascript:alert(1)\">x</a><img src=\"data:image/svg+xml,<svg/>\">",
                "<!-- unclosed comment <p>hi</p>",
                "<div a==\"\" b='' / / / >text",
                "&#999999999; &#x110000; &#xD800; &#0; &amp; &nbsp;",
                "| a | b |\n| --- | --- |\n| 1 |\n| 1 | 2 | 3 | 4 |",
                "- ".repeat(200) + "nested list",
            )
        for (input in deepInputs) {
            val blocks = parseDocument(input)
            assertNotNull("seed=$seed parseDocument returned null", blocks)
            parseAssistantMarkdown(input)
            simpleHtmlToText(input)
            parseTopicMentions(input)
        }

        // Seeded random HTML & Markdown fuzz
        val tokens =
            listOf(
                "<p>",
                "</p>",
                "<div>",
                "</div>",
                "<blockquote>",
                "</blockquote>",
                "<a href=\"https://a.test\">",
                "</a>",
                "<ul>",
                "<li>",
                "</li>",
                "</ul>",
                "<table>",
                "<tr>",
                "<td>",
                "<script>",
                "</script>",
                "<!--",
                "-->",
                "**",
                "__",
                "*",
                "_",
                "~~",
                "`",
                "```",
                "> ",
                "# ",
                "- ",
                "1. ",
                "| ",
                "[[",
                "]]",
                "\n",
                " ",
                "text",
                "&#x110000;",
                "&#999999;",
                "\\",
                "[",
                "]",
                "(",
                ")",
                "!",
            )
        repeat(150) {
            val count = rng.nextInt(1, 90)
            val doc = buildString { repeat(count) { append(tokens[rng.nextInt(tokens.size)]) } }
            parseDocument(doc)
            parseAssistantMarkdown(doc)
            simpleHtmlToText(doc)
        }
    }

    @Test
    fun persona2_bookMetadataReaderSurvivesInvalidXmlEntitiesAndUtf16BePdfTitles() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "nostos-chaos-meta-$seed").apply { mkdirs() }
        try {
            // 1. EPUB with out-of-range numeric XML entities (e.g., &#9999999; and &#x110000;)
            // must NOT crash Character.toChars() and lose title/author!
            val epub = File(tempDir, "messy.epub")
            ZipOutputStream(FileOutputStream(epub)).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """<?xml version="1.0"?><container><rootfiles><rootfile full-path="content.opf"/></rootfiles></container>"""
                        .toByteArray(StandardCharsets.UTF_8),
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("content.opf"))
                zip.write(
                    """
                    <package><metadata>
                      <dc:title>Messy &#99999999; &#x110000; Title &amp; Friends</dc:title>
                      <dc:creator>Ada &#xD800; Lovelace</dc:creator>
                    </metadata></package>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                )
                zip.closeEntry()
            }
            val epubMeta = BookMetadataReader.read(epub, SharedFileKind.Epub)
            assertNotNull("EPUB title should not be dropped on invalid XML entity", epubMeta.title)
            assertTrue("Expected title to keep real text, got '${epubMeta.title}'", epubMeta.title!!.contains("Title & Friends"))
            assertNotNull("EPUB author should not be dropped on surrogate XML entity", epubMeta.author)
            assertTrue("Expected author to keep real text, got '${epubMeta.author}'", epubMeta.author!!.contains("Lovelace"))

            // 2. PDF with UTF-16BE BOM literal string (common in Word/Acrobat exports):
            // must decode UTF-16BE cleanly instead of leaving NUL bytes in the title!
            val pdf = File(tempDir, "utf16be.pdf")
            val pdfContent =
                "%PDF-1.7\n1 0 obj\n" +
                    "<< /Title (\\376\\377\\000M\\000o\\000b\\000y\\000-\\000D\\000i\\000c\\000k) " +
                    "/Author (\\376\\377\\000H\\000e\\000r\\000m\\000a\\000n) >>\nendobj\n"
            pdf.writeBytes(pdfContent.toByteArray(StandardCharsets.ISO_8859_1))
            val pdfMeta = BookMetadataReader.read(pdf, SharedFileKind.Pdf)
            assertEquals("Moby-Dick", pdfMeta.title)
            assertEquals("Herman", pdfMeta.author)
            assertFalse("PDF title must never contain NUL bytes", pdfMeta.title.orEmpty().contains('\u0000'))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun persona2_readerStartMathNoticesPdfCodecAndAudioTimeInputSurviveBoundaries() {
        // ReadingStartMath must never emit NaN/Infinity progression
        for (pct in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -10.0, 0.0, 50.0, 100.0, 250.0)) {
            val pos = ReadingStartMath.chapterPositionForPercent(10, pct)
            assertNotNull(pos)
            assertTrue("chapterIndex out of bounds for $pct: $pos", pos!!.chapterIndex in 0..9)
            assertTrue(
                "withinChapter must be finite in [0,1] for $pct: $pos",
                pos.withinChapter.isFinite() && pos.withinChapter in 0.0..1.0,
            )
        }

        // Huge Retry-After must not overflow Int to negative quantity
        val hugeRateLimit = errorHelp(NostosError.RateLimited(retryAfterSeconds = Long.MAX_VALUE))
        assertNotNull(hugeRateLimit.bodyQuantity)
        assertTrue("bodyQuantity overflowed to ${hugeRateLimit.bodyQuantity}", hugeRateLimit.bodyQuantity!! > 0)

        // Weird PDF highlight/position/selection JSON must never throw
        val weirdJson =
            listOf(
                "",
                "null",
                "{}",
                "[]",
                """{"pageNumber":1,"rects":[{"left":NaN}]}""",
                """{"pageNumber":99999999999999999999,"yPercent":1e309}""",
                """{"pageNumber":-5,"yPercent":-1}""",
                "{broken",
            )
        for (raw in weirdJson) {
            PdfHighlightCodec.parse(raw)
            PdfHighlightCodec.parsePosition(raw)
            PdfHighlightCodec.parseSelection(raw)
        }

        // Audio time input fuzz including >99h audiobooks & garbage
        val timeInputs =
            listOf("", "   ", "-5", "abc", "0", "45", "1:05", "105:30:00", "9999999999999999999999", "1:2:3:4", "1e999", "NaN")
        for (input in timeInputs) {
            val parsed = parseAudioTimeInput(input)
            if (parsed != null) {
                assertTrue("parseAudioTimeInput($input)=$parsed must be finite >= 0", parsed.isFinite() && parsed >= 0.0)
            }
        }

        // Search match & query parser fuzz
        val rng = Random(seed + 5)
        repeat(100) {
            val q = listOf("AND", "OR", "NOT", ":books ", ":topics ", "/", "   ", "åäö", "a*b*c")[rng.nextInt(9)]
            parseSearchQuery(q)
            matchedWordRanges("War and Peace — Sverige och Ångermanland", q)
        }

        // Extensionless MIME classification sanity check
        assertEquals(SharedFileKind.Pdf, classifySharedFile("application/pdf", "DocumentWithoutExt"))
        assertEquals(SharedFileKind.Epub, classifySharedFile("application/epub+zip", null))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun persona3_impatientTapperFuzzesSearchAndConnectViewModels() =
        runTest {
            val rng = Random(seed + 20)
            val books = MutableStateFlow(SampleData.summaries)
            val searchVm =
                SearchViewModel(
                    search = { q ->
                        if (q.contains("BOOM")) error("simulated failure")
                        SearchResults(
                            books = SampleData.summaries.filter { it.title.contains(q, ignoreCase = true) },
                            annotations = emptyList(),
                            topics = emptyList(),
                        )
                    },
                    observeBooks = { books },
                    observeEditions = { books },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                )
            val stateCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { searchVm.state.collect {} }
            val queries = listOf("Moby", "WAR AND PEACE", "NOT", "BOOM", "", "@Med", "#Att", "/", "   ", "Middlemarch")
            repeat(80) {
                when (rng.nextInt(5)) {
                    0, 1, 2 -> {
                        searchVm.updateQuery(queries[rng.nextInt(queries.size)])
                    }

                    3 -> {
                        searchVm.recordSearch()
                    }

                    else -> {
                        searchVm.updateQuery("")
                        searchVm.retry()
                    }
                }
                if (rng.nextBoolean()) advanceTimeBy(rng.nextLong(10L, 400L))
                runCurrent()
            }
            searchVm.updateQuery("Middlemarch")
            runCurrent()
            assertFalse(searchVm.state.value.error)
            assertTrue(
                searchVm.state.value.books
                    .any { it.title == "Middlemarch" },
            )

            // Impatient double-tapping on ConnectViewModel
            var calls = 0
            val gateway =
                object : PairingGateway {
                    override suspend fun checkServer(input: String): ServerCheck {
                        calls += 1
                        return if (calls % 2 == 0) {
                            ServerCheck.Ready(ServerOrigin(ServerScheme.Https, "app.nostos.page"), "1.4.2", emptyList())
                        } else {
                            ServerCheck.Failed(NostosError.RateLimited(retryAfterSeconds = Long.MAX_VALUE))
                        }
                    }

                    override suspend fun startPairing(
                        originUrl: String,
                        deviceName: String,
                        devicePublicKey: String,
                    ): PairStartResponse = error("unused")

                    override suspend fun pollPairing(
                        originUrl: String,
                        pairId: String,
                    ): PairPollResponse = error("unused")

                    override fun pairingPublicKey(): String = "a".repeat(64)

                    override suspend fun accountId(
                        originUrl: String,
                        token: String,
                    ): String = error("unused")
                }
            val connectVm =
                ConnectViewModel(
                    gateway = gateway,
                    savedState = SavedStateHandle(),
                    currentSessionOrigin = { null },
                )
            repeat(30) {
                connectVm.updateAddress(listOf("https://app.nostos.page", "[::1:-1]", "", "192.168.1.5:8080")[rng.nextInt(4)])
                connectVm.connectCloud()
                connectVm.submitAddress()
                connectVm.toggleOwnServer()
                runCurrent()
            }
            assertFalse(connectVm.state.value.checking)
            stateCollector.cancel()
        }

    companion object {
        const val DEFAULT_SEED = 0x4E05705L
    }
}
