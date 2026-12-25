package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.ui.reader.pdf.PdfScrollMode
import page.nostos.app.ui.reader.pdf.PdfViewPreferences
import page.nostos.app.ui.reader.pdf.PdfZoom

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfViewPreferencesStoreTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences("nostos_pdf_view_preferences", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun defaultsAndPerBookRoundTrip() {
        val store = SharedPrefsPdfViewPreferencesStore(app)
        val defaults = store.load("book-a")
        assertEquals(PdfViewPreferences(), defaults)
        assertEquals(0, defaults.rotation)
        assertEquals(PdfZoom.FitWidth, defaults.zoom)
        assertEquals(PdfScrollMode.Scroll, defaults.scrollMode)
        assertNull(defaults.pageInverted)

        val chosen =
            PdfViewPreferences(
                rotation = 270,
                zoom = PdfZoom.Percent(137),
                scrollMode = PdfScrollMode.Page,
                pageInverted = false,
            )
        store.save("book-a", chosen)
        store.save("book-b", PdfViewPreferences(rotation = 90, zoom = PdfZoom.WholePage, pageInverted = true))
        assertEquals(chosen, SharedPrefsPdfViewPreferencesStore(app).load("book-a"))
        assertEquals(
            PdfViewPreferences(
                rotation = 90,
                zoom = PdfZoom.WholePage,
                scrollMode = PdfScrollMode.Scroll,
                pageInverted = true,
            ),
            store.load("book-b"),
        )
    }

    @Test
    fun zoomPresetsParseAndStepLikeTheWeb() {
        assertEquals(PdfZoom.FitWidth, PdfZoom.fromStorage("page-width"))
        assertEquals(PdfZoom.WholePage, PdfZoom.fromStorage("page-fit"))
        assertEquals(PdfZoom.Percent(125), PdfZoom.fromStorage("125"))
        assertEquals(PdfZoom.FitWidth, PdfZoom.fromStorage("garbage"))
        assertEquals(PdfZoom.Percent(100), PdfZoom.fromWire("100"))
        assertEquals(PdfZoom.WholePage, PdfZoom.fromWire("page-fit"))
        assertEquals(null, PdfZoom.fromWire("nonsense"))

        // From a named fit the first step uses the rendered percentage, not a constant.
        assertEquals(PdfZoom.Percent(58), PdfZoom.FitWidth.step(1, 48.0))
        assertEquals(PdfZoom.Percent(38), PdfZoom.FitWidth.step(-1, 48.0))
        assertEquals(PdfZoom.Percent(68), PdfZoom.Percent(58).step(1, 999.0))
        assertEquals(PdfZoom.Percent(400), PdfZoom.Percent(395).step(1, null))
        assertEquals(PdfZoom.Percent(10), PdfZoom.Percent(15).step(-1, null))
        assertEquals(PdfZoom.Percent(110), PdfZoom.FitWidth.step(1, null))
    }

    @Test
    fun rotationNormalisesToQuarterTurns() {
        assertEquals(0, PdfViewPreferences.normaliseRotation(0))
        assertEquals(90, PdfViewPreferences.normaliseRotation(90))
        assertEquals(270, PdfViewPreferences.normaliseRotation(-90))
        assertEquals(0, PdfViewPreferences.normaliseRotation(360))
        assertEquals(90, PdfViewPreferences.normaliseRotation(450))
    }
}
