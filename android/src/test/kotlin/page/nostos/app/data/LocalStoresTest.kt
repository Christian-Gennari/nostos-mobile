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
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalStoresTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences("nostos_preferences", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun libraryChoicesStoreRemembersViewSortAndEveryFilter() {
        val store = SharedPrefsLibraryChoicesStore(app)
        assertEquals(LibraryChoices(), store.load())

        val choices =
            LibraryChoices(
                view = LibraryView.List,
                sort = LibrarySort.Added,
                filter =
                    LibraryFilter(
                        collectionId = "collection-1",
                        type = BookType.Audiobook,
                        status = ReadingStatus.Finished,
                        downloaded = true,
                        favourites = true,
                        unsorted = true,
                        format = LibraryFilter.FORMAT_PDF,
                    ),
            )
        store.save(choices)
        assertEquals(choices, store.load())

        store.save(LibraryChoices(view = LibraryView.Grid, sort = LibrarySort.Title, filter = LibraryFilter()))
        val cleared = store.load()
        assertEquals(LibraryView.Grid, cleared.view)
        assertEquals(LibrarySort.Title, cleared.sort)
        assertNull(cleared.filter.collectionId)
        assertNull(cleared.filter.type)
        assertNull(cleared.filter.status)
        assertNull(cleared.filter.downloaded)
        assertNull(cleared.filter.favourites)
        assertNull(cleared.filter.unsorted)
        assertNull(cleared.filter.format)
    }

    @Test
    fun dailyHighlightStoreKeepsTheChoiceOnlyForThatDay() {
        val store = SharedPrefsDailyHighlightStore(app)
        assertNull(store.chosenId("2026-12-22"))
        store.remember("2026-12-22", "note-1")
        assertEquals("note-1", store.chosenId("2026-12-22"))
        assertNull(store.chosenId("2026-12-23"))
        store.remember("2026-12-23", "note-2")
        assertEquals("note-2", store.chosenId("2026-12-23"))
        assertNull(store.chosenId("2026-12-22"))
    }

    @Test
    fun recentSearchStoreKeepsNewestEightWithoutDuplicatesAndClears() {
        val store = SharedPrefsRecentSearchStore(app)
        assertEquals(emptyList<String>(), store.load())
        store.add("  ")
        assertEquals(emptyList<String>(), store.load())
        store.add("Middlemarch")
        store.add("meditations")
        store.add("MIDDLEMARCH")
        assertEquals(listOf("MIDDLEMARCH", "meditations"), store.load())
        for (index in 1..10) {
            store.add("query $index")
        }
        val recent = store.load()
        assertEquals(8, recent.size)
        assertEquals("query 10", recent.first())
        assertEquals("query 3", recent.last())
        store.clear()
        assertEquals(emptyList<String>(), store.load())
        assertEquals(
            listOf("b", "a"),
            addRecentSearch(listOf("a"), "b"),
        )
    }
}
