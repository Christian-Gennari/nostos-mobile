package page.nostos.app.ui.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState

class PdfHighlightCodecTest {
    private val storedRects = listOf(PdfRect(left = 0.0, top = 0.01638, width = 0.25, height = 0.02))

    private fun annotation(
        id: String = "note-1",
        kind: AnnotationKind = AnnotationKind.Passage,
        selectedText: String? = "Stored words from the note",
        content: String = "",
        highlightColour: String? = "amber",
        cfiRange: String? = """{"pageNumber":4,"rects":[{"left":0,"top":0.01638,"width":0.25,"height":0.02}]}""",
        sourceAnchorKind: String = "pdf_page",
        sourceAnchorValue: String? = "4",
    ): Annotation =
        Annotation(
            id = id,
            bookId = "book-1",
            kind = kind,
            selectedText = selectedText,
            content = content,
            highlightColour = highlightColour,
            cfiRange = cfiRange,
            sourceAnchorKind = sourceAnchorKind,
            sourceAnchorValue = sourceAnchorValue,
            contextBefore = "before",
            contextAfter = "after",
            passageTitle = "Chapter 1",
            passageEnd = null,
            topicIds = listOf("topic-1"),
            placedState = PlacedState.Placed,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L,
            deletedAtMillis = null,
        )

    @Test
    fun readsWebHighlightPayloadAndKeepsTheNotesOwnSelectedText() {
        val highlight = PdfHighlightCodec.fromAnnotation(annotation())
        assertEquals("note-1", highlight.id)
        assertEquals(4, highlight.pageNumber)
        assertEquals("amber", highlight.colour)
        assertEquals("Stored words from the note", highlight.selectedText)
        assertEquals("topic-1", highlight.topicIds.single())
        assertTrue(highlight.paintable)
        assertEquals(1, highlight.rects.size)
        assertEquals(0.0, highlight.rects.single().left, 0.0)
        assertEquals(0.01638, highlight.rects.single().top, 0.0)
        assertEquals(0.25, highlight.rects.single().width, 0.0)
        assertEquals(0.02, highlight.rects.single().height, 0.0)
    }

    @Test
    fun highlightRangeJsonMatchesTheWebShapeExactlyAndRoundTrips() {
        val json = PdfHighlightCodec.highlightRangeJson(4, storedRects)
        assertEquals(
            """{"pageNumber":4,"rects":[{"left":0,"top":0.01638,"width":0.25,"height":0.02}]}""",
            json,
        )
        val parsed = PdfHighlightCodec.parse(json)
        assertNotNull(parsed)
        assertEquals(4, parsed?.pageNumber)
        assertNull(parsed?.yPercent)
        assertEquals(storedRects, parsed?.rects)
    }

    @Test
    fun rectRoundingMatchesFiveDecimalFractions() {
        val rounded =
            PdfHighlightCodec.roundRect(
                PdfRect(left = 0.123456789, top = 0.000004, width = 1.999999, height = -0.0),
            )
        assertEquals(0.12346, rounded.left, 0.0)
        assertEquals(0.0, rounded.top, 0.0)
        assertEquals(2.0, rounded.width, 0.0)
        assertEquals(0.0, rounded.height, 0.0)
        assertEquals(0.0, PdfHighlightCodec.round5(Double.NaN), 0.0)
    }

    @Test
    fun positionJsonMatchesTheWebFormatAndParsesBothForms() {
        val zero = PdfHighlightCodec.positionRangeJson(12, 0.0)
        assertEquals("""{"pageNumber":12,"yPercent":0,"rects":[]}""", zero)
        val parsedZero = PdfHighlightCodec.parsePosition(zero)
        assertEquals(PdfPosition(12, 0.0), parsedZero)

        val partial = PdfHighlightCodec.positionRangeJson(5, 0.4)
        assertEquals("""{"pageNumber":5,"yPercent":0.4,"rects":[]}""", partial)
        assertEquals(PdfPosition(5, 0.4), PdfHighlightCodec.parsePosition(partial))

        assertEquals(PdfPosition(9, 0.0), PdfHighlightCodec.parsePosition(" 9 "))
        assertNull(PdfHighlightCodec.parsePosition(""))
        assertNull(PdfHighlightCodec.parsePosition("0"))
        assertNull(PdfHighlightCodec.parsePosition("""{"pageNumber":0,"yPercent":0,"rects":[]}"""))
        assertNull(PdfHighlightCodec.parsePosition("not a location"))
    }

    @Test
    fun pageNoteDraftStoresEmptyRectsWithPageAndNoQuote() {
        val draft = pdfPageNoteDraft("book-1", 12, "A page note", listOf("topic-1"))
        assertEquals(AnnotationKind.Note, draft.kind)
        assertNull(draft.selectedText)
        assertEquals("A page note", draft.content)
        assertNull(draft.highlightColour)
        assertEquals("""{"pageNumber":12,"yPercent":0,"rects":[]}""", draft.cfiRange)
        assertEquals("pdf_page", draft.sourceAnchorKind)
        assertEquals("12", draft.sourceAnchorValue)
        assertEquals(listOf("topic-1"), draft.topicIds)

        val parsed = PdfHighlightCodec.fromAnnotation(annotationFromDraft("n", draft))
        assertEquals(12, parsed.pageNumber)
        assertFalse(parsed.paintable)
        assertTrue(parsed.isPageNote)
        assertTrue(parsed.rects.isEmpty())
        assertNull(parsed.selectedText)
        assertEquals("A page note", parsed.content)
    }

    @Test
    fun highlightDraftStoresSelectionRectsAndTextInWebFormat() {
        val selection =
            PdfSelection(
                pageNumber = 4,
                rects = storedRects,
                selectedText = "Selected words",
                bounds = PdfRect(0.1, 0.5, 0.3, 0.05),
            )
        val draft = pdfHighlightDraft("book-1", selection, "rose", "Why this matters", listOf("topic-1"))
        assertEquals(AnnotationKind.Passage, draft.kind)
        assertEquals("Selected words", draft.selectedText)
        assertEquals("Why this matters", draft.content)
        assertEquals("rose", draft.highlightColour)
        assertEquals(
            """{"pageNumber":4,"rects":[{"left":0,"top":0.01638,"width":0.25,"height":0.02}]}""",
            draft.cfiRange,
        )
        assertEquals("pdf_page", draft.sourceAnchorKind)
        assertEquals("4", draft.sourceAnchorValue)
        assertEquals(listOf("topic-1"), draft.topicIds)
    }

    @Test
    fun colourFallsBackToTheWebPayloadThenSage() {
        val payloadColour =
            annotation(
                highlightColour = null,
                cfiRange = """{"pageNumber":4,"rects":[],"colour":"rose"}""",
            )
        assertEquals("rose", PdfHighlightCodec.fromAnnotation(payloadColour).colour)

        val unknown =
            annotation(
                highlightColour = "purple",
                cfiRange = """{"pageNumber":4,"rects":[],"colour":"also-unknown"}""",
            )
        assertEquals("sage", PdfHighlightCodec.fromAnnotation(unknown).colour)
    }

    @Test
    fun unlocatedAnnotationsStillCarryTheirPageForTheNotesSheet() {
        val pageNote =
            annotation(
                kind = AnnotationKind.Note,
                selectedText = null,
                cfiRange = null,
                sourceAnchorValue = "7",
                highlightColour = null,
            )
        val model = PdfHighlightCodec.fromAnnotation(pageNote)
        assertEquals(7, model.pageNumber)
        assertFalse(model.paintable)
        assertTrue(model.rects.isEmpty())
        assertNull(model.selectedText)

        val unplaced =
            annotation(
                cfiRange = null,
                sourceAnchorKind = "unknown",
                sourceAnchorValue = null,
            )
        val unplacedModel = PdfHighlightCodec.fromAnnotation(unplaced)
        assertNull(unplacedModel.pageNumber)
        assertFalse(unplacedModel.paintable)
        assertEquals("Stored words from the note", unplacedModel.selectedText)
    }

    @Test
    fun parsesSelectionPayloadAndRejectsInvalidSelections() {
        val payload =
            """{"pageNumber":3,"rects":[{"left":0.1,"top":0.2,"width":0.3,"height":0.4}],"selectedText":"Hello","bounds":{"left":0.1,"top":0.5,"width":0.3,"height":0.05}}"""
        val selection = PdfHighlightCodec.parseSelection(payload)
        assertEquals(3, selection?.pageNumber)
        assertEquals("Hello", selection?.selectedText)
        assertEquals(PdfRect(0.1, 0.5, 0.3, 0.05), selection?.bounds)
        assertEquals(0.4, selection?.rects?.single()?.height ?: 0.0, 0.0)

        assertNull(PdfHighlightCodec.parseSelection("""{"pageNumber":3,"rects":[],"selectedText":"Hi"}"""))
        assertNull(
            PdfHighlightCodec.parseSelection("""{"pageNumber":3,"rects":[{"left":0,"top":0,"width":1,"height":1}],"selectedText":"  "}"""),
        )
        assertNull(
            PdfHighlightCodec.parseSelection("""{"pageNumber":0,"rects":[{"left":0,"top":0,"width":1,"height":1}],"selectedText":"Hi"}"""),
        )
        assertNull(PdfHighlightCodec.parseSelection("not json"))
    }

    @Test
    fun parsesFlatOutlineAndDropsInvalidEntries() {
        val outline =
            PdfHighlightCodec.parseOutline(
                """[{"title":" Chapter 1 ","pageNumber":2,"depth":0},{"title":"Section","pageNumber":4,"depth":1},{"title":" ","pageNumber":5,"depth":0},{"title":"Bad","pageNumber":0,"depth":0}]""",
            )
        assertEquals(
            listOf(
                PdfOutlineEntry("Chapter 1", 2, 0),
                PdfOutlineEntry("Section", 4, 1),
            ),
            outline,
        )
        assertTrue(PdfHighlightCodec.parseOutline("").isEmpty())
        assertTrue(PdfHighlightCodec.parseOutline("garbage").isEmpty())
    }

    @Test
    fun paintPayloadNeverCarriesSelectedTextAndInitialStateHasBookUrl() {
        val highlight = PdfHighlightCodec.fromAnnotation(annotation())
        val paintJson = PdfWebPayloads.highlightsJson(listOf(highlight))
        assertTrue(paintJson.contains("\"id\":\"note-1\""))
        assertTrue(paintJson.contains("\"pageNumber\":4"))
        assertTrue(paintJson.contains("\"colour\":\"amber\""))
        assertTrue(paintJson.contains("\"top\":0.01638"))
        assertFalse(paintJson.contains("Stored words"))

        val initial =
            PdfWebPayloads.initialStateJson(
                bookUrl = "/book.pdf",
                initialPage = 4,
                initialYPercent = 0.25,
                dark = true,
                singlePage = false,
                highlights = listOf(highlight),
            )
        assertTrue(initial.contains("\"bookUrl\":\"/book.pdf\""))
        assertTrue(initial.contains("\"initialPage\":4"))
        assertTrue(initial.contains("\"initialYPercent\":0.25"))
        assertTrue(initial.contains("\"dark\":true"))
        assertTrue(initial.contains("\"singlePage\":false"))
        assertTrue(initial.contains("\"highlights\":[{"))
        assertFalse(initial.contains("Stored words"))
    }

    private fun annotationFromDraft(
        id: String,
        draft: page.nostos.shared.repository.AnnotationDraft,
    ): Annotation =
        Annotation(
            id = id,
            bookId = draft.bookId,
            kind = draft.kind,
            selectedText = draft.selectedText,
            content = draft.content,
            highlightColour = draft.highlightColour,
            cfiRange = draft.cfiRange,
            sourceAnchorKind = draft.sourceAnchorKind,
            sourceAnchorValue = draft.sourceAnchorValue,
            contextBefore = draft.contextBefore,
            contextAfter = draft.contextAfter,
            passageTitle = draft.passageTitle,
            passageEnd = draft.passageEnd,
            topicIds = draft.topicIds,
            placedState = PlacedState.Placed,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L,
            deletedAtMillis = null,
        )
}
