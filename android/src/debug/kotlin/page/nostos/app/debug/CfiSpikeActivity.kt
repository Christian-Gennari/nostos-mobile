package page.nostos.app.debug

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import java.security.MessageDigest

/**
 * Debug-only host for issue #6: it opens a fixture EPUB in Readium's
 * EpubNavigatorFragment, injects reader/cfi/nostos-cfi.js, resolves web CFIs,
 * creates a Readium decoration and reads the highlighted words back.
 */
@OptIn(ExperimentalReadiumApi::class)
class CfiSpikeActivity : FragmentActivity() {
    @Volatile
    var resultJson: String? = null
        private set

    private var containerId = 0
    private var publication: Publication? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        containerId = View.generateViewId()
        setContentView(FrameLayout(this).apply { id = containerId })
        lifecycleScope.launch {
            val result =
                try {
                    runSpike()
                } catch (error: Throwable) {
                    JSONObject()
                        .put("ok", false)
                        .put("error", error::class.java.simpleName + ": " + (error.message ?: ""))
                }
            resultJson = result.toString()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        publication?.close()
        publication = null
    }

    private suspend fun runSpike(): JSONObject {
        val casesJson =
            withContext(Dispatchers.IO) {
                assets.open("android-cases.json").bufferedReader().use { JSONObject(it.readText()) }
            }
        val cases = casesJson.getJSONArray("cases")
        check(cases.length() > 0) { "No Android cases in android-cases.json" }
        val script =
            withContext(Dispatchers.IO) {
                assets.open("nostos-cfi.js").bufferedReader().use { it.readText() }
            }
        val fixtureName = casesJson.getString("fixture")
        val fixtureFile =
            withContext(Dispatchers.IO) {
                copyAsset(fixtureName, fixtureName)
            }
        val firstCase = cases.getJSONObject(0)
        val chapterSuffix = firstCase.getString("chapterHref").substringAfterLast('/')

        val opened =
            withContext(Dispatchers.IO) {
                openPublication(fixtureFile)
            }
        publication = opened
        val chapterLink =
            opened.readingOrder.firstOrNull {
                it.href.toString().endsWith(chapterSuffix)
            } ?: error("Chapter not found: $chapterSuffix")
        val initialLocator =
            opened.locatorFromLink(chapterLink)
                ?: error("No locator for chapter: $chapterSuffix")

        val navigator =
            attachNavigator(
                publication = opened,
                initialLocator = initialLocator,
            )
        waitForChapter(navigator, chapterSuffix)
        navigator.evaluateJavascript(script)
        waitForScript(navigator)

        val caseResults = JSONArray()
        var allOk = true
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val caseResult = runCase(navigator, case, index)
            caseResults.put(caseResult)
            if (!caseResult.optBoolean("ok")) {
                allOk = false
            }
        }
        return JSONObject()
            .put("ok", allOk)
            .put("fixture", fixtureName)
            .put("cases", caseResults)
    }

    private fun attachNavigator(
        publication: Publication,
        initialLocator: Locator,
    ): EpubNavigatorFragment {
        val factory = EpubNavigatorFactory(publication = publication)
        supportFragmentManager.fragmentFactory =
            factory.createFragmentFactory(
                initialLocator = initialLocator,
                listener =
                    object : EpubNavigatorFragment.Listener {
                        override fun onExternalLinkActivated(url: AbsoluteUrl) = Unit
                    },
            )
        supportFragmentManager
            .beginTransaction()
            .add(containerId, EpubNavigatorFragment::class.java, null, NAVIGATOR_TAG)
            .commitNow()
        return supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as EpubNavigatorFragment
    }

    private suspend fun openPublication(fixtureFile: File): Publication {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(applicationContext.contentResolver, httpClient)
        val opener =
            PublicationOpener(
                DefaultPublicationParser(
                    applicationContext,
                    httpClient,
                    assetRetriever,
                    null,
                ),
            )
        val asset =
            assetRetriever.retrieve(fixtureFile.toUrl(isDirectory = false)).getOrElse {
                error("Could not retrieve fixture: $it")
            }
        return opener.open(asset, allowUserInteraction = false).getOrElse {
            error("Could not open fixture: $it")
        }
    }

    private suspend fun waitForChapter(
        navigator: EpubNavigatorFragment,
        chapterSuffix: String,
    ) {
        val deadline = System.currentTimeMillis() + LOAD_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val response =
                navigator.evaluateJavascript(
                    "(function(){return {ready: document.readyState, " +
                        "readium: !!window.readium, " +
                        "bodyLength: document.body ? document.body.textContent.length : -1};})()",
                )
            val json = parseJsonObject(response)
            val locator = navigator.currentLocator.value
            val href = locator.href.toString()
            if (
                json != null &&
                json.optBoolean("readium") &&
                json.optString("ready") == "complete" &&
                json.optInt("bodyLength") > 0 &&
                href.endsWith(chapterSuffix)
            ) {
                return
            }
            delay(POLL_MS)
        }
        error("Navigator did not load $chapterSuffix in time")
    }

    private suspend fun waitForScript(navigator: EpubNavigatorFragment) {
        val deadline = System.currentTimeMillis() + LOAD_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val json =
                parseJsonObject(
                    navigator.evaluateJavascript(
                        "(function(){return {hasScript: !!window.NostosCfi};})()",
                    ),
                )
            if (json != null && json.optBoolean("hasScript")) {
                return
            }
            delay(POLL_MS)
        }
        error("nostos-cfi.js was not injected")
    }

    private suspend fun runCase(
        navigator: EpubNavigatorFragment,
        case: JSONObject,
        index: Int,
    ): JSONObject {
        val cfi = case.getString("cfi")
        val spineBase = case.getString("spineBase")
        val quoteJson = case.getJSONObject("quote").toString()
        val expectedSha = case.getString("expectedTextSha256")
        val expectedNormalizedSha = case.getString("expectedNormalizedSha256")

        val cfiResolve =
            parseJsonObject(
                navigator.evaluateJavascript(
                    "(function(){" +
                        "var range = window.NostosCfi.rangeFromCfi(" +
                        JSONObject.quote(cfi) +
                        ", document);" +
                        "if (!range) { return {found:false, usedCfi:false}; }" +
                        "window.__nostosSpikeRange = range;" +
                        "return {found:true, usedCfi:true, text:range.toString(), " +
                        "cfiFromRange:window.NostosCfi.cfiFromRange(range, " +
                        JSONObject.quote(spineBase) +
                        ")};" +
                        "})()",
                ),
            )
        var resolved = cfiResolve
        var usedCfi = resolved?.optBoolean("usedCfi") == true
        var textKnown = resolved?.optString("text")?.isNotEmpty() == true
        val cfiMatchesWeb =
            if (usedCfi) {
                resolved?.optString("cfiFromRange") == cfi
            } else {
                false
            }
        var textMatches =
            if (usedCfi && textKnown) {
                sha256(resolved?.getString("text").orEmpty()) == expectedSha
            } else {
                false
            }
        if (!usedCfi || !textMatches) {
            val quoteResolve =
                parseJsonObject(
                    navigator.evaluateJavascript(
                        "(function(){" +
                            "var quote = JSON.parse(" +
                            JSONObject.quote(quoteJson) +
                            ");" +
                            "var range = window.NostosCfi.rangeFromQuote(quote, document);" +
                            "if (!range) { return {found:false, usedCfi:false}; }" +
                            "window.__nostosSpikeRange = range;" +
                            "return {found:true, usedCfi:false, text:range.toString(), " +
                            "cfiFromRange:window.NostosCfi.cfiFromRange(range, " +
                            JSONObject.quote(spineBase) +
                            ")};" +
                            "})()",
                    ),
                )
            if (quoteResolve != null && quoteResolve.optBoolean("found")) {
                resolved = quoteResolve
                usedCfi = false
                textMatches =
                    sha256(quoteResolve.optString("text")) == expectedSha
            } else {
                textMatches = false
            }
        }
        val found = resolved?.optBoolean("found") == true && textMatches
        if (!found) {
            return JSONObject()
                .put("ok", false)
                .put("category", case.getString("category"))
                .put("error", "quote fallback did not resolve the case")
        }

        val select =
            parseJsonObject(
                navigator.evaluateJavascript(
                    "(function(){" +
                        "var range = window.__nostosSpikeRange;" +
                        "if (!range) { return {selected:false}; }" +
                        "var sel = window.getSelection();" +
                        "sel.removeAllRanges();" +
                        "sel.addRange(range);" +
                        "return {selected:!sel.isCollapsed};" +
                        "})()",
                ),
            )
        val selection = navigator.currentSelection()
        navigator.clearSelection()
        val locator = selection?.locator
        val highlight = locator?.text?.highlight ?: ""
        val locatorMatches =
            highlight.isNotEmpty() &&
                sha256(highlight.trim().replace("\n", " ").replace(Regex("\\s\\s+"), " ")) ==
                expectedNormalizedSha

        var decorationOk = false
        var readbackMatches = false
        if (locator != null) {
            val group = "spike-$index"
            navigator.applyDecorations(
                decorations =
                    listOf(
                        Decoration(
                            id = "case-$index",
                            locator = locator,
                            style = Decoration.Style.Highlight(tint = Color.YELLOW),
                        ),
                    ),
                group = group,
            )
            val decoration = waitForDecoration(navigator, group)
            decorationOk = decoration.optInt("itemCount") > 0 && decoration.optInt("lineCount") > 0
            val rangeText = decoration.optString("rangeText")
            readbackMatches = rangeText.isNotEmpty() && sha256(rangeText) == expectedSha
        }
        val ok =
            select?.optBoolean("selected") == true &&
                locatorMatches &&
                decorationOk &&
                readbackMatches &&
                (if (usedCfi) cfiMatchesWeb else true)
        return JSONObject()
            .put("ok", ok)
            .put("category", case.getString("category"))
            .put("usedCfi", usedCfi)
            .put("cfiMatchesWeb", cfiMatchesWeb)
            .put("textMatches", textMatches)
            .put("selected", select?.optBoolean("selected") == true)
            .put("locatorMatches", locatorMatches)
            .put("decorationDrawn", decorationOk)
            .put("readbackMatches", readbackMatches)
    }

    private suspend fun waitForDecoration(
        navigator: EpubNavigatorFragment,
        group: String,
    ): JSONObject {
        val deadline = System.currentTimeMillis() + LOAD_TIMEOUT_MS
        var last = JSONObject()
        while (System.currentTimeMillis() < deadline) {
            val json =
                parseJsonObject(
                    navigator.evaluateJavascript(
                        "(function(){" +
                            "var group = window.readium.getDecorations(" +
                            JSONObject.quote(group) +
                            ");" +
                            "var items = group && group.items ? group.items : [];" +
                            "var first = items.length ? items[0] : null;" +
                            "return {" +
                            "itemCount: items.length," +
                            "containerCount: document.querySelectorAll('[id^=\"r2-decoration-\"]').length," +
                            "lineCount: document.querySelectorAll('[id^=\"r2-decoration-\"] [data-writing-mode]').length," +
                            "rangeText: first && first.range ? first.range.toString() : ''" +
                            "};" +
                            "})()",
                    ),
                )
            if (json != null) {
                last = json
                if (json.optInt("itemCount") > 0 && json.optInt("lineCount") > 0) {
                    return json
                }
            }
            delay(POLL_MS)
        }
        return last
    }

    private fun copyAsset(
        assetPath: String,
        fileName: String,
    ): File {
        val directory = File(filesDir, "cfi-spike").apply { mkdirs() }
        val destination = File(directory, fileName)
        if (destination.exists() && destination.length() > 0L) {
            return destination
        }
        assets.open(assetPath).use { input ->
            destination.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destination
    }

    private fun parseJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") {
            return null
        }
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    private companion object {
        const val NAVIGATOR_TAG = "cfi-spike-navigator"
        const val LOAD_TIMEOUT_MS = 30_000L
        const val POLL_MS = 150L
    }
}
