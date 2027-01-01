package page.nostos.app.ui.reader.pdf

import android.annotation.SuppressLint
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/** Commands sent from Compose chrome into the local PDF page. */
interface PdfWebController {
    fun goToPosition(
        pageNumber: Int,
        yPercent: Double,
    )

    fun setHighlights(json: String)

    fun setDark(enabled: Boolean)

    fun setSinglePage(enabled: Boolean)

    fun setRotation(degrees: Int)

    fun setZoom(zoom: PdfZoom)

    fun setPageInverted(enabled: Boolean)

    fun clearSelection()

    /** Lifts the selection, and the handles Android draws over everything, while a sheet covers the page. */
    fun holdSelection(hold: Boolean)

    fun zoomIn()

    fun zoomOut()

    fun fitWidth()

    fun reload()

    fun getPageText(pageNumber: Int)

    fun showReadAloudMark(
        pageNumber: Int,
        rectsJson: String,
        keepInView: Boolean = true,
    )

    fun clearReadAloudMark()
}

private class WebViewPdfController(
    private val webView: WebView,
) : PdfWebController {
    override fun goToPosition(
        pageNumber: Int,
        yPercent: Double,
    ) {
        val y = if (yPercent.isFinite()) yPercent.coerceIn(0.0, 1.0) else 0.0
        call("goToPosition($pageNumber, $y)")
    }

    override fun setHighlights(json: String) {
        call("setHighlights(${JSONObject.quote(json)})")
    }

    override fun setDark(enabled: Boolean) {
        call("setDark($enabled)")
    }

    override fun setSinglePage(enabled: Boolean) {
        call("setSinglePage($enabled)")
    }

    override fun setRotation(degrees: Int) {
        call("setRotation(${PdfViewPreferences.normaliseRotation(degrees)})")
    }

    override fun setZoom(zoom: PdfZoom) {
        val argument =
            when (zoom) {
                PdfZoom.FitWidth -> JSONObject.quote(PdfZoom.JS_FIT_WIDTH)
                PdfZoom.WholePage -> JSONObject.quote(PdfZoom.JS_WHOLE_PAGE)
                is PdfZoom.Percent -> zoom.value.toString()
            }
        call("setZoom($argument)")
    }

    override fun setPageInverted(enabled: Boolean) {
        call("setPageInverted($enabled)")
    }

    override fun clearSelection() {
        call("clearSelection()")
    }

    override fun holdSelection(hold: Boolean) {
        call("holdSelection($hold)")
    }

    override fun zoomIn() {
        call("zoomIn()")
    }

    override fun zoomOut() {
        call("zoomOut()")
    }

    override fun fitWidth() {
        call("fitWidth()")
    }

    override fun reload() {
        webView.reload()
    }

    override fun getPageText(pageNumber: Int) {
        call("getPageText($pageNumber)")
    }

    override fun showReadAloudMark(
        pageNumber: Int,
        rectsJson: String,
        keepInView: Boolean,
    ) {
        call("showReadAloudMark($pageNumber, ${JSONObject.quote(rectsJson)}, $keepInView)")
    }

    override fun clearReadAloudMark() {
        call("clearReadAloudMark()")
    }

    private fun call(method: String) {
        webView.evaluateJavascript("window.NostosPdfReader && window.NostosPdfReader.$method", null)
    }
}

/** Keeps Android's own text menu away, so the Nostos popup is the only one over the words. */
private class PdfPageView(
    context: Context,
) : WebView(context) {
    override fun startActionMode(
        callback: ActionMode.Callback,
        type: Int,
    ): ActionMode? = super.startActionMode(EmptyMenuCallback(callback), type)
}

private class EmptyMenuCallback(
    private val page: ActionMode.Callback,
) : ActionMode.Callback by page {
    override fun onPrepareActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        page.onPrepareActionMode(mode, menu)
        menu.clear()
        return true
    }
}

// onRenderProcessGone is implemented below; lint does not match Kotlin
// overrides inside a private class.
@SuppressLint("MissingOnRenderProcessGone")
private class PdfReaderWebViewClient(
    private val server: PdfAssetServer,
    private val onError: () -> Unit,
) : WebViewClient() {
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse = server.respond(request.url)

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = !server.isLocalUrl(request.url)

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) onError()
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        if (request.isForMainFrame) onError()
    }

    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        onError()
        return true
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createPdfWebView(
    context: Context,
    server: PdfAssetServer,
    bridge: PdfReaderBridge,
    backgroundColor: Int,
    onError: () -> Unit,
): WebView {
    val webView = PdfPageView(context)
    // Without a fixed size the page lays itself out with a height of 0. Chromium then takes
    // every selected word to be off screen and scrolls the book away under the finger.
    webView.layoutParams =
        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    webView.setBackgroundColor(backgroundColor)
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false
    // Without this Android lays the page out with no height, and the reader
    // cannot tell which page is at the reading line.
    webView.layoutParams =
        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    val settings = webView.settings
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = false
    settings.blockNetworkLoads = true
    settings.blockNetworkImage = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(false)
    settings.builtInZoomControls = false
    settings.displayZoomControls = false
    settings.setSupportZoom(false)
    settings.mediaPlaybackRequiresUserGesture = true
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.cacheMode = WebSettings.LOAD_NO_CACHE
    webView.addJavascriptInterface(bridge, BRIDGE_NAME)
    webView.webViewClient = PdfReaderWebViewClient(server, onError)
    webView.webChromeClient =
        object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
        }
    webView.loadUrl(PdfAssetServer.READER_URL)
    return webView
}

/** Hosts the local-only WebView for the PDF reader page. */
@Composable
fun PdfWebView(
    server: PdfAssetServer,
    bridge: PdfReaderBridge,
    backgroundColor: Int,
    onController: (PdfWebController) -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val webView =
        remember(server, bridge, context) {
            createPdfWebView(context, server, bridge, backgroundColor, onError)
        }
    val controller = remember(webView) { WebViewPdfController(webView) }
    LaunchedEffect(controller) {
        onController(controller)
    }
    AndroidView(
        factory = { webView },
        modifier = modifier.fillMaxSize(),
    )
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }
}

private const val BRIDGE_NAME = "NostosPdfBridge"
