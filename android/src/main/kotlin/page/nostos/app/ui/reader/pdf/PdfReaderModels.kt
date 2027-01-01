package page.nostos.app.ui.reader.pdf

import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import page.nostos.app.R
import page.nostos.app.ui.assistant.AskNostosContext
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import java.util.Locale
import kotlin.math.abs

/** One highlight rectangle as fractions of a page's displayed text-layer box (top-left origin). */
@Serializable
data class PdfRect(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
)

/** The JSON stored in a PDF annotation's `cfiRange` or a reading position's locator. */
@Serializable
data class PdfLocationPayload(
    val pageNumber: Int? = null,
    val yPercent: Double? = null,
    val rects: List<PdfRect> = emptyList(),
    val colour: String? = null,
)

/** A reading position in physical 1-based PDF page plus a fraction down the page. */
data class PdfPosition(
    val pageNumber: Int,
    val yPercent: Double = 0.0,
) {
    fun locator(): String = PdfHighlightCodec.positionRangeJson(pageNumber, yPercent)

    fun isSame(other: PdfPosition?): Boolean = other != null && other.pageNumber == pageNumber && abs(other.yPercent - yPercent) < 0.001
}

/**
 * The exact web-Rect capture and storage format shared with the Nostos web
 * reader (PdfAnnotationManager / pdf-annotation-manager.ts). Rects are merged
 * per line and rounded with five decimal places; selected text lives in its
 * own annotation field and is never rebuilt from rectangles.
 */
object PdfHighlightCodec {
    const val SOURCE_ANCHOR_KIND = "pdf_page"
    const val DEFAULT_COLOUR = "sage"

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    /** Rounds a fraction the way JavaScript's `Number(value.toFixed(5))` does. */
    fun round5(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = String.format(Locale.ROOT, "%.5f", value).toDouble()
        return if (rounded == 0.0) 0.0 else rounded
    }

    fun roundRect(rect: PdfRect): PdfRect =
        PdfRect(
            left = round5(rect.left),
            top = round5(rect.top),
            width = round5(rect.width),
            height = round5(rect.height),
        )

    /** Parses a stored `cfiRange` / locator JSON payload, or null when absent or malformed. */
    fun parse(cfiRange: String?): PdfLocationPayload? {
        val raw = cfiRange?.trim().orEmpty()
        if (!raw.startsWith("{")) return null
        return runCatching { json.decodeFromString<PdfLocationPayload>(raw) }.getOrNull()
    }

    /** A stored highlight's exact web format: `{"pageNumber":N,"rects":[...]}`. */
    fun highlightRangeJson(
        pageNumber: Int,
        rects: List<PdfRect>,
    ): String =
        buildJsonObject {
            put("pageNumber", pageNumber)
            put("rects", JsonArray(rects.map { rectJson(roundRect(it)) }))
        }.toString()

    /** A position or page note's exact web format: `{"pageNumber":N,"yPercent":Y,"rects":[]}`. */
    fun positionRangeJson(
        pageNumber: Int,
        yPercent: Double,
    ): String =
        buildJsonObject {
            put("pageNumber", pageNumber)
            put("yPercent", numberJson(round5(yPercent)))
            put("rects", JsonArray(emptyList()))
        }.toString()

    /** Parses a progress locator into page and y fraction; plain page numbers also work. */
    fun parsePosition(locator: String?): PdfPosition? {
        val raw = locator?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (!raw.startsWith("{")) {
            val page = raw.toIntOrNull() ?: return null
            return page.takeIf { it > 0 }?.let { PdfPosition(it, 0.0) }
        }
        val payload = parse(raw) ?: return null
        val page = payload.pageNumber?.takeIf { it > 0 } ?: return null
        return PdfPosition(page, (payload.yPercent ?: 0.0).coerceIn(0.0, 1.0))
    }

    fun parseSelection(jsonText: String?): PdfSelection? {
        val raw = jsonText?.trim().orEmpty()
        if (raw.isEmpty() || !raw.startsWith("{")) return null
        val payload =
            runCatching { json.decodeFromString<PdfSelectionPayload>(raw) }.getOrNull() ?: return null
        if (payload.pageNumber <= 0 || payload.selectedText.isBlank() || payload.rects.isEmpty()) {
            return null
        }
        return PdfSelection(
            pageNumber = payload.pageNumber,
            rects = payload.rects,
            selectedText = payload.selectedText,
            bounds = payload.bounds,
        )
    }

    fun parseOutline(jsonText: String?): List<PdfOutlineEntry> {
        val raw = jsonText?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        val entries =
            runCatching { json.decodeFromString<List<PdfOutlineEntry>>(raw) }.getOrDefault(emptyList())
        return entries
            .mapNotNull { entry ->
                val title = entry.title.trim()
                if (title.isEmpty() || entry.pageNumber <= 0) {
                    null
                } else {
                    entry.copy(title = title, depth = entry.depth.coerceAtLeast(0))
                }
            }
    }

    /** Builds the display model for a saved annotation, keeping its own selected text. */
    fun fromAnnotation(annotation: Annotation): PdfHighlight {
        val payload = parse(annotation.cfiRange)
        val fallbackPage =
            annotation.sourceAnchorValue
                ?.trim()
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
        val pageNumber = payload?.pageNumber?.takeIf { it > 0 } ?: fallbackPage
        val colour =
            normaliseColour(annotation.highlightColour)
                ?: normaliseColour(payload?.colour)
                ?: DEFAULT_COLOUR
        return PdfHighlight(
            annotation = annotation,
            pageNumber = pageNumber,
            yPercent = (payload?.yPercent ?: 0.0).coerceIn(0.0, 1.0),
            rects = payload?.rects.orEmpty(),
            colour = colour,
        )
    }

    private fun normaliseColour(value: String?): String? {
        val lower = value?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when (lower) {
            "sage", "amber", "blue", "rose" -> lower
            "sky" -> "blue"
            else -> null
        }
    }

    private fun rectJson(rect: PdfRect): JsonObject =
        buildJsonObject {
            put("left", numberJson(rect.left))
            put("top", numberJson(rect.top))
            put("width", numberJson(rect.width))
            put("height", numberJson(rect.height))
        }

    private fun numberJson(value: Double): JsonPrimitive =
        if (value.isFinite() && value == value.toLong().toDouble() && abs(value) < 1e15) {
            JsonPrimitive(value.toLong())
        } else {
            JsonPrimitive(if (value.isFinite()) value else 0.0)
        }
}

/** A captured same-page selection reported by the WebView. */
data class PdfSelection(
    val pageNumber: Int,
    val rects: List<PdfRect>,
    val selectedText: String,
    /** Where the words are on screen, as fractions of the page view. */
    val bounds: PdfRect? = null,
)

@Serializable
data class PdfSelectionPayload(
    val pageNumber: Int,
    val rects: List<PdfRect> = emptyList(),
    val selectedText: String = "",
    val bounds: PdfRect? = null,
)

/** One entry of the PDF outline, flattened with its nesting depth. */
@Serializable
data class PdfOutlineEntry(
    val title: String,
    val pageNumber: Int,
    val depth: Int = 0,
)

/** The four Nostos highlight pens, in the web app's order. The blue pen is shown as Sky. */
enum class PdfPen(
    val id: String,
    @StringRes val label: Int,
) {
    Sage("sage", R.string.pdf_pen_sage),
    Amber("amber", R.string.pdf_pen_amber),
    Sky("blue", R.string.pdf_pen_sky),
    Rose("rose", R.string.pdf_pen_rose),
    ;

    companion object {
        val DEFAULT_ID: String = Sage.id

        fun fromId(value: String?): PdfPen =
            when (value?.trim()?.lowercase(Locale.ROOT)) {
                "amber" -> Amber
                "sage" -> Sage
                "blue", "sky" -> Sky
                "rose" -> Rose
                else -> Sage
            }

        fun normalise(value: String?): String = fromId(value).id
    }
}

/** A saved PDF highlight, page note or quote as the reader paints and lists it. */
data class PdfHighlight(
    val annotation: Annotation,
    val pageNumber: Int?,
    val yPercent: Double,
    val rects: List<PdfRect>,
    val colour: String,
) {
    val id: String get() = annotation.id
    val selectedText: String? get() = annotation.selectedText
    val content: String get() = annotation.content
    val kind: AnnotationKind get() = annotation.kind
    val topicIds: List<String> get() = annotation.topicIds
    val createdAtMillis: Long get() = annotation.createdAtMillis
    val updatedAtMillis: Long get() = annotation.updatedAtMillis
    val paintable: Boolean get() = pageNumber != null && rects.isNotEmpty()
    val noted: Boolean get() = annotation.content.isNotBlank() || annotation.topicIds.isNotEmpty()
    val isPageNote: Boolean get() = selectedText.isNullOrBlank() && rects.isEmpty()
}

/** A selection's position inside its page, used to jump to a highlight. */
fun PdfHighlight.jumpYPercent(): Double {
    if (yPercent > 0.0) return yPercent.coerceIn(0.0, 1.0)
    return (rects.minOfOrNull { it.top } ?: 0.0).coerceIn(0.0, 1.0)
}

/** Builds a new passage draft exactly in the web reader's PDF highlight format. */
fun pdfHighlightDraft(
    bookId: String,
    selection: PdfSelection,
    colour: String,
    content: String,
    topicIds: List<String>,
): AnnotationDraft =
    AnnotationDraft(
        bookId = bookId,
        kind = AnnotationKind.Passage,
        selectedText = selection.selectedText,
        content = content,
        highlightColour = PdfPen.normalise(colour),
        cfiRange = PdfHighlightCodec.highlightRangeJson(selection.pageNumber, selection.rects),
        sourceAnchorKind = PdfHighlightCodec.SOURCE_ANCHOR_KIND,
        sourceAnchorValue = selection.pageNumber.toString(),
        topicIds = topicIds,
    )

/** The Ask Nostos context for the open PDF, carrying its book, page and selected words. */
fun pdfAskNostosContext(state: PdfReaderUiState): AskNostosContext {
    val selection = state.selection
    return AskNostosContext(
        surface = "reader",
        route = "/reader/${state.bookId}",
        bookId = state.bookId,
        bookTitle = state.title.trim().takeIf { it.isNotEmpty() },
        bookFormat = "pdf",
        readerType = "pdf",
        pdfPage = selection?.pageNumber ?: state.currentPage.coerceAtLeast(1),
        selectedText = selection?.selectedText,
    )
}

/** Builds a page note draft with no located geometry (`{pageNumber, yPercent: 0, rects: []}`). */
fun pdfPageNoteDraft(
    bookId: String,
    pageNumber: Int,
    content: String,
    topicIds: List<String>,
): AnnotationDraft =
    AnnotationDraft(
        bookId = bookId,
        kind = AnnotationKind.Note,
        selectedText = null,
        content = content,
        highlightColour = null,
        cfiRange = PdfHighlightCodec.positionRangeJson(pageNumber, 0.0),
        sourceAnchorKind = PdfHighlightCodec.SOURCE_ANCHOR_KIND,
        sourceAnchorValue = pageNumber.toString(),
        topicIds = topicIds,
    )

/** Builds a full edit draft for an existing annotation, preserving its anchor and quote. */
fun pdfEditDraft(
    annotation: Annotation,
    content: String,
    colour: String?,
    topicIds: List<String>,
): AnnotationDraft =
    AnnotationDraft(
        id = annotation.id,
        bookId = annotation.bookId,
        kind = annotation.kind,
        selectedText = annotation.selectedText,
        content = content,
        highlightColour = colour,
        cfiRange = annotation.cfiRange,
        sourceAnchorKind = annotation.sourceAnchorKind,
        sourceAnchorValue = annotation.sourceAnchorValue,
        contextBefore = annotation.contextBefore,
        contextAfter = annotation.contextAfter,
        passageTitle = annotation.passageTitle,
        passageEnd = annotation.passageEnd,
        topicIds = topicIds,
    )

/** How many pen swatches, suggestions and pages the reader chrome shows. */
object PdfWebPayloads {
    /** JSON sent to the page so saved highlights paint from their stored fractional rects. */
    fun highlightsJson(highlights: List<PdfHighlight>): String = highlightsArray(highlights).toString()

    private fun highlightsArray(highlights: List<PdfHighlight>): JsonArray =
        buildJsonArray {
            highlights.forEach { highlight ->
                val page = highlight.pageNumber ?: return@forEach
                if (highlight.rects.isEmpty()) return@forEach
                add(
                    buildJsonObject {
                        put("id", highlight.id)
                        put("pageNumber", page)
                        put("colour", highlight.colour)
                        put("noted", highlight.noted)
                        put(
                            "rects",
                            buildJsonArray {
                                highlight.rects.forEach { rect ->
                                    add(
                                        buildJsonObject {
                                            put("left", rect.left)
                                            put("top", rect.top)
                                            put("width", rect.width)
                                            put("height", rect.height)
                                        },
                                    )
                                }
                            },
                        )
                    },
                )
            }
        }

    /** Initial state read synchronously by the WebView payload bridge at boot. */
    fun initialStateJson(
        bookUrl: String,
        initialPage: Int,
        initialYPercent: Double,
        dark: Boolean,
        singlePage: Boolean,
        highlights: List<PdfHighlight>,
        zoom: String = PdfZoom.JS_FIT_WIDTH,
        rotation: Int = 0,
        pageInverted: Boolean = true,
    ): String =
        buildJsonObject {
            put("bookUrl", bookUrl)
            put("initialPage", initialPage)
            put("initialYPercent", PdfHighlightCodec.round5(initialYPercent))
            put("dark", dark)
            put("singlePage", singlePage)
            put("highlights", highlightsArray(highlights))
            put("rotation", PdfViewPreferences.normaliseRotation(rotation))
            put("pageInverted", pageInverted)
            val numericZoom = zoom.trim().toIntOrNull()
            if (numericZoom != null) put("zoom", numericZoom) else put("zoom", zoom)
        }.toString()
}
