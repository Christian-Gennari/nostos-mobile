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
import page.nostos.app.ui.reader.PassageMark

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedPrefsPassageMarkStoreTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences("nostos_reader_passage_marks", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun keepsOneMarkPerBookAndClearsIt() {
        val store = SharedPrefsPassageMarkStore(app)
        assertNull(store.read("book-a"))
        val mark =
            PassageMark(
                format = PassageMark.FORMAT_EPUB,
                start = "epubcfi(/6/2!/4/2/1:0)",
                end = "epubcfi(/6/2!/4/2/1:14)",
                excerpt = "Call me Ishmael.",
                label = "Loomings",
            )
        val pdf =
            PassageMark(
                format = PassageMark.FORMAT_PDF,
                start = "3",
                end = "3",
            )
        store.write("book-a", mark)
        store.write("book-b", pdf)
        assertEquals(mark, SharedPrefsPassageMarkStore(app).read("book-a"))
        assertEquals(pdf, store.read("book-b"))
        store.write("book-a", null)
        assertNull(store.read("book-a"))
        assertEquals(pdf, store.read("book-b"))
    }

    @Test
    fun ignoresCorruptOrUnknownMarks() {
        val store = SharedPrefsPassageMarkStore(app)
        val prefs = app.getSharedPreferences("nostos_reader_passage_marks", Application.MODE_PRIVATE)
        prefs.edit().putString("broken", "{not json").commit()
        prefs
            .edit()
            .putString(
                "wrong-format",
                """{"format":"scroll","start":"a","end":"b","excerpt":"","label":null}""",
            ).commit()
        assertNull(store.read("broken"))
        assertNull(store.read("wrong-format"))
    }
}
