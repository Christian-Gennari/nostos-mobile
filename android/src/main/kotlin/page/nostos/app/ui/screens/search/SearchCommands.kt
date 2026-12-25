package page.nostos.app.ui.screens.search

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import page.nostos.app.R
import java.text.Normalizer
import java.util.Locale

/** The local command palette actions the app can run. */
enum class SearchCommandId {
    AddBook,
    CaptureThought,
    SwitchTheme,
    GoHome,
    GoLibrary,
    GoBrain,
    GoToRead,
    GoSettings,
    GoDownloads,
}

/** One command's resource ids. */
data class SearchCommandSpec(
    val id: SearchCommandId,
    @StringRes val labelRes: Int,
    @StringRes val subRes: Int,
    @StringRes val keywordsRes: Int,
    @DrawableRes val iconRes: Int,
)

/** One command with its words resolved for matching and display. */
data class SearchCommandEntry(
    val id: SearchCommandId,
    val label: String,
    val sub: String,
    val keywords: String,
    @DrawableRes val iconRes: Int,
)

/** Commands in the web palette's order, limited to what this app can do. */
fun searchCommandSpecs(
    darkTheme: Boolean,
    assistantAvailable: Boolean,
): List<SearchCommandSpec> {
    val specs = mutableListOf<SearchCommandSpec>()
    specs +=
        SearchCommandSpec(
            id = SearchCommandId.AddBook,
            labelRes = R.string.search_command_add_book,
            subRes = R.string.search_command_add_book_sub,
            keywordsRes = R.string.search_command_add_book_keywords,
            iconRes = R.drawable.ic_plus,
        )
    if (assistantAvailable) {
        specs +=
            SearchCommandSpec(
                id = SearchCommandId.CaptureThought,
                labelRes = R.string.search_command_capture,
                subRes = R.string.search_command_capture_sub,
                keywordsRes = R.string.search_command_capture_keywords,
                iconRes = R.drawable.ic_sparkle,
            )
    }
    specs +=
        SearchCommandSpec(
            id = SearchCommandId.SwitchTheme,
            labelRes = if (darkTheme) R.string.search_command_theme_light else R.string.search_command_theme_dark,
            subRes = R.string.search_command_theme_sub,
            keywordsRes = R.string.search_command_theme_keywords,
            iconRes = if (darkTheme) R.drawable.ic_sun else R.drawable.ic_moon,
        )
    specs +=
        listOf(
            SearchCommandSpec(
                id = SearchCommandId.GoHome,
                labelRes = R.string.nav_home,
                subRes = R.string.search_command_home_sub,
                keywordsRes = R.string.search_command_home_keywords,
                iconRes = R.drawable.ic_home,
            ),
            SearchCommandSpec(
                id = SearchCommandId.GoLibrary,
                labelRes = R.string.nav_library,
                subRes = R.string.search_command_library_sub,
                keywordsRes = R.string.search_command_library_keywords,
                iconRes = R.drawable.ic_library,
            ),
            SearchCommandSpec(
                id = SearchCommandId.GoBrain,
                labelRes = R.string.nav_notes,
                subRes = R.string.search_command_brain_sub,
                keywordsRes = R.string.search_command_brain_keywords,
                iconRes = R.drawable.ic_brain,
            ),
            SearchCommandSpec(
                id = SearchCommandId.GoToRead,
                labelRes = R.string.toread_title,
                subRes = R.string.search_command_toread_sub,
                keywordsRes = R.string.search_command_toread_keywords,
                iconRes = R.drawable.ic_notebook,
            ),
            SearchCommandSpec(
                id = SearchCommandId.GoSettings,
                labelRes = R.string.settings_title,
                subRes = R.string.search_command_settings_sub,
                keywordsRes = R.string.search_command_settings_keywords,
                iconRes = R.drawable.ic_settings,
            ),
            SearchCommandSpec(
                id = SearchCommandId.GoDownloads,
                labelRes = R.string.search_command_downloads,
                subRes = R.string.search_command_downloads_sub,
                keywordsRes = R.string.search_command_downloads_keywords,
                iconRes = R.drawable.ic_download,
            ),
        )
    return specs
}

/** Filters commands by the typed term over their label, subtitle and keywords. */
fun matchSearchCommands(
    term: String,
    commands: List<SearchCommandEntry>,
): List<SearchCommandEntry> {
    val needle = foldSearchText(term).trim()
    if (needle.isEmpty()) return commands
    return commands.filter { command ->
        foldSearchText("${command.label} ${command.sub} ${command.keywords}").contains(needle)
    }
}

/** Case and diacritic folding for local matching ("karlek" finds "kärlek"). */
internal fun foldSearchText(text: String): String =
    Normalizer
        .normalize(text, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)

private val COMBINING_MARKS = Regex("\\p{M}+")
