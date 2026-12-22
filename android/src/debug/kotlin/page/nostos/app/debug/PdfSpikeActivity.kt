package page.nostos.app.debug

import android.annotation.SuppressLint
import android.content.res.AssetManager
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Debug-only host for spike #7. It runs the same web reference highlights
 * through two routes:
 * - route (d): pdf.js 6.5.1534 (the build ngx-extended-pdf-viewer ships) in
 *   a WebView, with the web app's own PdfAnnotationManager bundle;
 * - route (c): PDFium through io.legere:pdfiumandroid 2.0.3 with a page view
 *   and our own geometry/text selection.
 *
 * Nothing in this file or the debug assets ships in release.
 */
@SuppressLint("SetJavaScriptEnabled")
class PdfSpikeActivity : FragmentActivity() {
    @Volatile
    var resultJson: String? = null
        private set

    private lateinit var container: FrameLayout
    private var webView: WebView? = null
    private var loadError: String? = null
    private var webEnvironment: JSONObject? = null

    private data class Fixture(
        val id: String,
        val file: String,
    )

    private val fixtures =
        listOf(
            Fixture("01-911-commission-report", "01-911-commission-report.pdf"),
            Fixture("02-sidewalk-by-design", "02-sidewalk-by-design.pdf"),
            Fixture("03-synthetic-rotated-crop", "03-synthetic-rotated-crop.pdf"),
        )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = FrameLayout(this)
        setContentView(container)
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
        webView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        webView = null
        super.onDestroy()
    }

    private suspend fun runSpike(): JSONObject {
        val webResults = JSONObject()
        var webOk = true
        for (fixture in fixtures) {
            try {
                ensureWebView()
                val references = readReferences(fixture.id)
                val summary = runWebFixture(fixture, references)
                webResults.put(fixture.id, summary)
                if (!summary.optBoolean("ok")) webOk = false
            } catch (error: Throwable) {
                webOk = false
                webResults.put(fixture.id, failure(error))
            }
        }

        val pdfiumResults = JSONObject()
        var pdfiumOk = true
        val engine = PdfiumSpikeEngine(applicationContext)
        for (fixture in fixtures) {
            try {
                val references = engine.loadReferences(readReferenceDocument(fixture.id))
                val summary = engine.runFixture(fixture.file, references)
                pdfiumResults.put(fixture.id, summary)
                if (!summary.optBoolean("ok")) pdfiumOk = false
            } catch (error: Throwable) {
                pdfiumOk = false
                pdfiumResults.put(fixture.id, failure(error))
            }
        }
        engine.demoBitmap?.let { bitmap ->
            container.addView(
                PdfiumPageView(this, bitmap, engine.demoRects),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        return JSONObject()
            .put("ok", webOk && pdfiumOk)
            .put("webViewEnvironment", webEnvironment ?: JSONObject.NULL)
            .put(
                "routes",
                JSONObject()
                    .put("webview", webResults)
                    .put("pdfium", pdfiumResults),
            )
    }

    private fun readReferenceDocument(fixtureId: String): JSONObject =
        assets.open("reference/$fixtureId.json").bufferedReader().use { JSONObject(it.readText()) }

    private fun readReferences(fixtureId: String): JSONArray = readReferenceDocument(fixtureId).getJSONArray("highlights")

    private fun failure(error: Throwable): JSONObject =
        JSONObject()
            .put("ok", false)
            .put("error", error::class.java.simpleName + ": " + (error.message ?: "").take(300))

    private suspend fun ensureWebView() {
        val active =
            webView ?: WebView(this).also { view ->
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                view.settings.allowFileAccess = false
                view.settings.allowContentAccess = false
                view.webViewClient = HarnessClient(assets) { error -> loadError = error }
                container.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                webView = view
                view.loadUrl(HARNESS_URL)
            }
        val deadline = System.currentTimeMillis() + READY_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val response =
                evaluate(
                    active,
                    "(function(){return {ready: typeof window.PdfSpike === 'object' && " +
                        "typeof window.NostosPdfAnnotation === 'object'};})()",
                )
            val json = parseJsonObject(response)
            if (json != null && json.optBoolean("ready")) {
                val env = awaitEval(active, "PdfSpike.init({ bundle: 'legacy' })")
                if (env.optString("pdfjsVersion").isEmpty()) error("pdf.js version missing")
                webEnvironment = env
                return
            }
            loadError?.let { error("WebView load failed: $it") }
            delay(POLL_MS)
        }
        error("WebView harness did not become ready")
    }

    private suspend fun runWebFixture(
        fixture: Fixture,
        references: JSONArray,
    ): JSONObject {
        val view = webView ?: error("WebView is not ready")
        val refsJson = references.toString()
        val expression =
            "(async () => {" +
                "const opened = await PdfSpike.openDocument({url: '/fixtures/${fixture.file}'});" +
                "const summary = await PdfSpike.runReferences(JSON.parse(" +
                JSONObject.quote(refsJson) +
                "));" +
                "summary.numPages = opened.numPages;" +
                "return summary;" +
                "})()"
        val summary = awaitEval(view, expression)
        val expected = references.length()
        summary.put("ok", summary.optInt("count") == expected && summary.optInt("painted") == expected)
        return summary
    }

    private suspend fun awaitEval(
        view: WebView,
        expression: String,
    ): JSONObject {
        val script =
            "window.__pdfSpikeResult = null;" +
                "(async () => {" +
                "try {" +
                "const value = await ($expression);" +
                "window.__pdfSpikeResult = {ok: true, value: value === undefined ? null : value};" +
                "} catch (error) {" +
                "window.__pdfSpikeResult = {ok: false, error: String((error && error.stack) || error).slice(0, 500)};" +
                "}" +
                "})();"
        view.evaluateJavascript(script, null)
        val deadline = System.currentTimeMillis() + EVAL_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val raw = evaluate(view, "window.__pdfSpikeResult || null")
            val result = parseJsonObject(raw)
            if (result != null) {
                if (!result.optBoolean("ok")) error(result.optString("error").take(300))
                return result.optJSONObject("value") ?: JSONObject()
            }
            delay(POLL_MS)
        }
        error("WebView evaluation timed out")
    }

    private suspend fun evaluate(
        view: WebView,
        script: String,
    ): String? =
        suspendCancellableCoroutine { continuation ->
            view.evaluateJavascript(script) { value ->
                if (continuation.isActive) continuation.resume(value)
            }
        }

    private fun parseJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    // onRenderProcessGone is implemented below; the lint check does not match
    // the Kotlin override inside a private nested class.
    @SuppressLint("MissingOnRenderProcessGone")
    private class HarnessClient(
        private val assets: AssetManager,
        private val onError: (String) -> Unit,
    ) : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            val url: Uri = request.url
            if (url.host != HOST) return null
            val path = url.path?.removePrefix("/") ?: return notFound()
            if (path.contains("..")) return notFound()
            return try {
                val stream = assets.open(path)
                WebResourceResponse(
                    mimeFor(path),
                    if (isText(path)) "utf-8" else null,
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store"),
                    stream,
                )
            } catch (error: IOException) {
                notFound()
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: android.webkit.WebResourceError,
        ) {
            if (request.isForMainFrame) {
                onError(error.description?.toString() ?: "WebView error")
            }
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            onError("WebView render process gone")
            return true
        }

        private fun notFound(): WebResourceResponse =
            WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            )

        private fun mimeFor(path: String): String =
            when {
                path.endsWith(".html") -> "text/html"
                path.endsWith(".css") -> "text/css"
                path.endsWith(".js") || path.endsWith(".mjs") -> "text/javascript"
                path.endsWith(".json") -> "application/json"
                path.endsWith(".pdf") -> "application/pdf"
                path.endsWith(".wasm") -> "application/wasm"
                else -> "application/octet-stream"
            }

        private fun isText(path: String): Boolean =
            path.endsWith(".html") ||
                path.endsWith(".css") ||
                path.endsWith(".js") ||
                path.endsWith(".mjs") ||
                path.endsWith(".json")

        companion object {
            const val HOST = "appassets.androidplatform.net"
        }
    }

    private companion object {
        const val HARNESS_URL = "https://appassets.androidplatform.net/web/harness.html"
        const val READY_TIMEOUT_MS = 30_000L
        const val EVAL_TIMEOUT_MS = 180_000L
        const val POLL_MS = 50L
    }
}
