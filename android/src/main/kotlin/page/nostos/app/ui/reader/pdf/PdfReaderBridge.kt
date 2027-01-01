package page.nostos.app.ui.reader.pdf

import android.webkit.JavascriptInterface

/**
 * Events from the local PDF reader page. The page only ever runs bundled
 * assets; every call is data from the local document, never a command to the
 * app beyond opening a highlight or reporting a selection.
 */
interface PdfReaderBridgeHost {
    fun initialStateJson(): String

    fun onDocumentReady(numPages: Int)

    fun onOutline(json: String)

    fun onPositionChanged(
        pageNumber: Int,
        yPercent: Double,
        numPages: Int,
        programmatic: Boolean = false,
    )

    fun onSelectionChanged(payload: String)

    fun onSelectionMoving()

    fun onSelectionCleared()

    fun onCrossPageSelection(
        firstPage: Int,
        lastPage: Int,
        text: String,
    )

    fun onHighlightTapped(id: String)

    fun onViewStateChanged(json: String)

    fun onPageText(
        pageNumber: Int,
        json: String,
    )

    fun onError(message: String)
}

/** The `@JavascriptInterface` object exposed to the local reader page. */
class PdfReaderBridge(
    private val host: PdfReaderBridgeHost,
) {
    @JavascriptInterface
    fun getInitialState(): String = host.initialStateJson()

    @JavascriptInterface
    fun onDocumentReady(numPages: Int) = host.onDocumentReady(numPages)

    @JavascriptInterface
    fun onOutline(json: String) = host.onOutline(json)

    @JavascriptInterface
    fun onPositionChanged(
        pageNumber: Int,
        yPercent: Double,
        numPages: Int,
        programmatic: Boolean,
    ) = host.onPositionChanged(pageNumber, yPercent, numPages, programmatic)

    @JavascriptInterface
    fun onPositionChanged(
        pageNumber: Int,
        yPercent: Double,
        numPages: Int,
    ) = host.onPositionChanged(pageNumber, yPercent, numPages, false)

    @JavascriptInterface
    fun onSelectionChanged(payload: String) = host.onSelectionChanged(payload)

    @JavascriptInterface
    fun onSelectionMoving() = host.onSelectionMoving()

    @JavascriptInterface
    fun onSelectionCleared() = host.onSelectionCleared()

    @JavascriptInterface
    fun onCrossPageSelection(
        firstPage: Int,
        lastPage: Int,
        text: String,
    ) = host.onCrossPageSelection(firstPage, lastPage, text)

    @JavascriptInterface
    fun onHighlightTapped(id: String) = host.onHighlightTapped(id)

    @JavascriptInterface
    fun onViewStateChanged(json: String) = host.onViewStateChanged(json)

    @JavascriptInterface
    fun onPageText(
        pageNumber: Int,
        json: String,
    ) = host.onPageText(pageNumber, json)

    @JavascriptInterface
    fun onError(message: String) = host.onError(message)
}
