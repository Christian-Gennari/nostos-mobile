package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.discover.DiscoverBookScreen
import page.nostos.app.ui.discover.DiscoverBookUiState
import page.nostos.app.ui.discover.DiscoverCopies
import page.nostos.app.ui.discover.DiscoverPickUi
import page.nostos.app.ui.discover.DiscoverScreen
import page.nostos.app.ui.discover.DiscoverUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.DiscoverBook
import page.nostos.shared.repository.DiscoverCollectionOption
import page.nostos.shared.repository.DiscoverCopy
import page.nostos.shared.repository.DiscoverMention
import page.nostos.shared.repository.DiscoverOwnedBook
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverSection

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DiscoverScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val isOpen = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Shown")
    private val isClosed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Hidden")

    private var list by mutableStateOf<DiscoverUiState?>(null)
    private var book by mutableStateOf<DiscoverBookUiState?>(null)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private fun pick(
        title: String,
        author: String,
        year: String,
        pages: Int,
        why: String,
        description: String,
    ) = DiscoverPick(
        key = "$author|$title",
        title = title,
        author = author,
        publishedDate = year,
        lengthLabel = "$pages pages",
        why = why,
        description = description,
    )

    private val lead =
        pick(
            "The Stones of Venice",
            "John Ruskin",
            "1851",
            512,
            "Cited in 4 of your books, among them Hopes and Fears for Art and The Craft of Building.",
            "A study of Venetian architecture that becomes an argument about work: the marks of the maker " +
                "matter more than a perfect finish.",
        ).copy(
            quote =
                "Everything we know about pleasure in labour, we learned first from Ruskin and his chapter on the Gothic.",
            quoteFrom = "Hopes and Fears for Art",
        )

    private val main =
        DiscoverUiState(
            loaded = true,
            spotlight = DiscoverPickUi(lead),
            sections =
                listOf(
                    DiscoverSection(
                        id = "cited",
                        title = "",
                        picks =
                            listOf(
                                pick(
                                    "Walden",
                                    "Henry David Thoreau",
                                    "1854",
                                    352,
                                    "Cited in 3 of your books, among them News from Nowhere and Nature.",
                                    "Two years in a cabin by a pond, written as an experiment in how little a life needs.",
                                ),
                                pick(
                                    "Past and Present",
                                    "Thomas Carlyle",
                                    "1843",
                                    320,
                                    "Cited in Hopes and Fears for Art and Unto This Last.",
                                    "A medieval monastery held up against the industrial England of its own day.",
                                ),
                            ),
                    ),
                    DiscoverSection(
                        id = "topic:Craft",
                        title = "",
                        picks =
                            listOf(
                                pick(
                                    "The Nature of Gothic",
                                    "John Ruskin",
                                    "1853",
                                    96,
                                    "Cited in The Craft of Building.",
                                    "The chapter that William Morris printed on its own.",
                                ),
                            ),
                    ),
                    DiscoverSection(
                        id = "authors",
                        title = "",
                        picks =
                            listOf(
                                pick(
                                    "Cranford",
                                    "Elizabeth Gaskell",
                                    "1853",
                                    192,
                                    "You finished North and South.",
                                    "Small economies and large loyalties in a country town run by women.",
                                ),
                            ),
                    ),
                ),
            collections =
                listOf(
                    DiscoverCollectionOption(id = "craft", name = "Craft", bookCount = 9),
                    DiscoverCollectionOption(id = "novels", name = "Novels", bookCount = 20),
                    DiscoverCollectionOption(id = "textbooks", name = "Textbooks", bookCount = 6),
                ),
            excludedCollectionIds = listOf("textbooks"),
            dismissedCount = 2,
        )

    private val page =
        DiscoverBookUiState(
            title = lead.title,
            author = lead.author,
            ui = DiscoverPickUi(lead),
            book =
                DiscoverBook(
                    pick = lead,
                    description =
                        "A study of Venetian architecture in three volumes. Ruskin follows the city from its Byzantine " +
                            "beginnings to the Renaissance and judges each age by how it treated the people who built it.",
                    descriptionSource = "Wikipedia",
                    sourceUrl = "https://en.wikipedia.org/wiki/The_Stones_of_Venice_(book)",
                    notes =
                        listOf(
                            DiscoverMention(
                                bookId = "b1",
                                bookTitle = "The Craft of Building",
                                text = "Read Ruskin on Gothic next. An honest mistake is worth more than a copied perfection.",
                                noteId = "n1",
                            ),
                        ),
                    passages =
                        listOf(
                            DiscoverMention(
                                bookId = "b2",
                                bookTitle = "Hopes and Fears for Art",
                                text = lead.quote.orEmpty(),
                                location = "p. 41",
                            ),
                        ),
                    citedIn = listOf(DiscoverMention("b3", "Unto This Last", "", "p. 212")),
                    sameAuthor = listOf(DiscoverOwnedBook("b3", "Unto This Last")),
                ),
        )

    private fun show(
        name: String,
        list: DiscoverUiState? = null,
        book: DiscoverBookUiState? = null,
        scale: Float = 1f,
        themes: List<ThemeMode> = listOf(ThemeMode.Light, ThemeMode.Dark),
        scroll: () -> Unit = {},
    ) {
        themes.forEach { mode ->
            composeRule.runOnIdle {
                this.list = list
                this.book = book
                theme = mode
                fontScale = scale
            }
            composeRule.waitForIdle()
            scroll()
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("screenshots/$name-${mode.name.lowercase()}.png")
        }
    }

    @Test
    fun discoverScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                list?.let { DiscoverScreen(it, {}, {}, {}, {}, {}, {}, {}, {}) }
                book?.let { DiscoverBookScreen(it, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
            }
        }
        val light = listOf(ThemeMode.Light)

        show("discover", main)
        show("discover-200", main, scale = 2f, themes = light)
        show("discover-reading", DiscoverUiState(refreshing = true, booksRead = 24, booksTotal = 62))
        show("discover-offline", DiscoverUiState(stale = true))
        show("discover-empty", main.copy(spotlight = null, sections = emptyList()))
        show("discover-end", main) {
            composeRule.onNodeWithTag("discover-list").performScrollToNode(hasText("Show other books"))
        }
        show("discover-collections", main.copy(collectionsOpen = true))

        show("discover-book", book = page)
        show("discover-book-200", book = page, scale = 2f, themes = light)
        show("discover-book-about", book = page) {
            composeRule.onNodeWithTag("discover-mentions").performScrollTo()
        }
        composeRule
            .onNodeWithTag("discover-mentions")
            .assert(isClosed)
            .performClick()
            .assert(isOpen)
        show("discover-book-mentions", book = page) {
            composeRule.onNodeWithText("Unto This Last, p. 212").performScrollTo()
        }
        show("discover-book-older-server", book = page.copy(book = null, notOnServer = true))
        show("discover-book-offline", book = page.copy(book = null, unavailable = true))
        show(
            "discover-book-saved",
            book = page.copy(ui = page.ui.copy(inToRead = true), copies = DiscoverCopies.NoneFree),
        )
        show(
            "discover-book-copies",
            book =
                page.copy(
                    copies =
                        DiscoverCopies.Found(
                            listOf(
                                DiscoverCopy("gutenberg", "Project Gutenberg", "1", lead.title, false, "EPUB"),
                                DiscoverCopy("librivox", "LibriVox", "2", lead.title, true, "Audiobook · 11 h"),
                            ),
                        ),
                ),
        )
    }
}
