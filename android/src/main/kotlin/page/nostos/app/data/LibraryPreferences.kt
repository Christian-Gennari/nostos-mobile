package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus

/** How the library shows the books. */
enum class LibraryView {
    Grid,
    List,
}

/** The library choices the phone remembers between visits. */
data class LibraryChoices(
    val view: LibraryView = LibraryView.Grid,
    val sort: LibrarySort = LibrarySort.Recent,
    val filter: LibraryFilter = LibraryFilter(),
)

/** Local storage for [LibraryChoices]; never synced to a server. */
interface LibraryChoicesStore {
    fun load(): LibraryChoices

    fun save(choices: LibraryChoices)
}

/** Remembers the library view, sort and filters in private preferences. */
class SharedPrefsLibraryChoicesStore(
    context: Context,
) : LibraryChoicesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): LibraryChoices {
        val view = LibraryView.entries.firstOrNull { it.name == prefs.getString(KEY_VIEW, null) } ?: LibraryView.Grid
        val sort = LibrarySort.entries.firstOrNull { it.name == prefs.getString(KEY_SORT, null) } ?: LibrarySort.Recent
        val filter =
            LibraryFilter(
                collectionId = prefs.getString(KEY_COLLECTION, null),
                type = prefs.getString(KEY_TYPE, null)?.let { stored -> BookType.entries.firstOrNull { it.name == stored } },
                status =
                    prefs.getString(KEY_STATUS, null)?.let { stored ->
                        ReadingStatus.entries.firstOrNull { it.name == stored }
                    },
                downloaded = if (prefs.contains(KEY_DOWNLOADED)) prefs.getBoolean(KEY_DOWNLOADED, false) else null,
                favourites = if (prefs.contains(KEY_FAVOURITES)) prefs.getBoolean(KEY_FAVOURITES, false) else null,
                unsorted = if (prefs.contains(KEY_UNSORTED)) prefs.getBoolean(KEY_UNSORTED, false) else null,
                format = prefs.getString(KEY_FORMAT, null),
            )
        return LibraryChoices(view = view, sort = sort, filter = filter)
    }

    override fun save(choices: LibraryChoices) {
        prefs.edit {
            putString(KEY_VIEW, choices.view.name)
            putString(KEY_SORT, choices.sort.name)
            putString(KEY_COLLECTION, choices.filter.collectionId)
            putString(KEY_TYPE, choices.filter.type?.name)
            putString(KEY_STATUS, choices.filter.status?.name)
            putBooleanOrRemove(KEY_FAVOURITES, choices.filter.favourites)
            putBooleanOrRemove(KEY_UNSORTED, choices.filter.unsorted)
            putString(KEY_FORMAT, choices.filter.format)
            val downloaded = choices.filter.downloaded
            if (downloaded == null) {
                remove(KEY_DOWNLOADED)
            } else {
                putBoolean(KEY_DOWNLOADED, downloaded)
            }
        }
    }

    private fun android.content.SharedPreferences.Editor.putBooleanOrRemove(
        key: String,
        value: Boolean?,
    ) {
        if (value == null) {
            remove(key)
        } else {
            putBoolean(key, value)
        }
    }

    private companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_VIEW = "library_view"
        const val KEY_SORT = "library_sort"
        const val KEY_COLLECTION = "library_filter_collection"
        const val KEY_TYPE = "library_filter_type"
        const val KEY_STATUS = "library_filter_status"
        const val KEY_DOWNLOADED = "library_filter_downloaded"
        const val KEY_FAVOURITES = "library_filter_favourites"
        const val KEY_UNSORTED = "library_filter_unsorted"
        const val KEY_FORMAT = "library_filter_format"
    }
}
