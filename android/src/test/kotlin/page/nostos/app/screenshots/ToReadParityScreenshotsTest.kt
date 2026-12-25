package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.toread.ToReadAcquireChoice
import page.nostos.app.ui.screens.toread.ToReadAcquireState
import page.nostos.app.ui.screens.toread.ToReadEditState
import page.nostos.app.ui.screens.toread.ToReadEntry
import page.nostos.app.ui.screens.toread.ToReadIsbnMessage
import page.nostos.app.ui.screens.toread.ToReadScreen
import page.nostos.app.ui.screens.toread.ToReadUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingListSuggestedBook

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ToReadParityScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Preview {
        Suggestions,
        EditUnlink,
        Failure,
        Acquire,
        IsbnLookup,
    }

    private var preview by mutableStateOf(Preview.Suggestions)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private val middlemarch = SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }
    private val suggested =
        ReadingListSuggestedBook(
            id = middlemarch.id,
            title = middlemarch.title,
            author = middlemarch.author,
            coverVersion = middlemarch.coverVersion,
        )

    private val suggestionsState =
        ToReadUiState(
            loaded = true,
            nextUp =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "wish-1",
                                title = "The Master and Margarita",
                                author = "Mikhail Bulgakov",
                                notes = "For the devil's ball.",
                                recommendedBy = "Marta",
                                isNextUp = true,
                                nextPosition = 0,
                            ),
                        book = null,
                    ),
                ),
            someday =
                listOf(
                    ToReadEntry(
                        entry =
                            ReadingListEntry(
                                id = "wish-2",
                                title = "Invisible Cities",
                                author = "Italo Calvino",
                                notes = "A book to read slowly.",
                                suggestedBooks = listOf(suggested),
                            ),
                        book = null,
                    ),
                ),
            books = SampleData.summaries,
        )

    private val editUnlinkState =
        suggestionsState.copy(
            editing =
                ToReadEditState(
                    id = "wish-1",
                    title = "The Master and Margarita",
                    author = "Mikhail Bulgakov",
                    notes = "For the devil's ball.",
                    recommendedBy = "Marta",
                    isbn = "9780143127741",
                    nextUp = true,
                    bookId = middlemarch.id,
                    bookTitle = middlemarch.title,
                ),
        )

    private val failureState =
        suggestionsState.copy(
            failures =
                listOf(
                    LibraryWriteFailure(
                        kind = LibraryWriteKind.ReadingList,
                        entityId = "wish-2",
                        status = 409,
                        message = "Could not unlink the library book.",
                        failedAtMillis = SampleData.NOW_MILLIS,
                    ),
                ),
        )

    private val acquireState =
        suggestionsState.copy(
            acquire =
                ToReadAcquireState(
                    entryId = "wish-2",
                    title = "Invisible Cities",
                    author = "Italo Calvino",
                    isbn = "9780143127741",
                    hasReason = true,
                    choices =
                        listOf(
                            ToReadAcquireChoice(
                                id = middlemarch.id,
                                title = middlemarch.title,
                                author = middlemarch.author,
                                coverVersion = middlemarch.coverVersion,
                            ),
                            ToReadAcquireChoice(
                                id = SampleData.MOBY_ID,
                                title = "Moby-Dick",
                                author = "Herman Melville",
                                coverVersion = SampleData.summaries[1].coverVersion,
                            ),
                        ),
                ),
        )

    private val isbnLookupState =
        suggestionsState.copy(
            editing =
                ToReadEditState(
                    id = null,
                    isbn = "9780143127741",
                    lookupMessage = ToReadIsbnMessage.NotFound,
                ),
        )

    @Composable
    private fun ToReadScreenPreview(state: ToReadUiState) {
        ToReadScreen(
            state = state,
            onBack = {},
            onRetry = {},
            onAdd = {},
            onEdit = {},
            onSaveEdit = {},
            onCancelEdit = {},
            onTitleChange = {},
            onAuthorChange = {},
            onNotesChange = {},
            onRecommendedByChange = {},
            onIsbnChange = {},
            onNextUpChange = {},
            onSelectBook = {},
            onToggleNextUp = { _, _ -> },
            onMoveUp = {},
            onMoveDown = {},
            onOpenEntry = {},
            onDelete = {},
            onUndoDelete = {},
        )
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun toReadSuggestionsScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                when (preview) {
                    Preview.Suggestions -> ToReadScreenPreview(suggestionsState)
                    Preview.EditUnlink -> ToReadScreenPreview(editUnlinkState)
                    Preview.Failure -> ToReadScreenPreview(failureState)
                    Preview.Acquire -> ToReadScreenPreview(acquireState)
                    Preview.IsbnLookup -> ToReadScreenPreview(isbnLookupState)
                }
            }
        }
        composeRule.runOnIdle { preview = Preview.Suggestions }
        capture("toread-suggestions-light.png", ThemeMode.Light)
        capture("toread-suggestions-dark.png", ThemeMode.Dark)
        capture("toread-suggestions-200-light.png", ThemeMode.Light, scale = 2f)

        composeRule.runOnIdle { preview = Preview.EditUnlink }
        capture("toread-edit-unlink-light.png", ThemeMode.Light)
        capture("toread-edit-unlink-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { preview = Preview.Failure }
        capture("toread-failure-light.png", ThemeMode.Light)
        capture("toread-failure-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { preview = Preview.Acquire }
        capture("toread-acquire-light.png", ThemeMode.Light)
        capture("toread-acquire-dark.png", ThemeMode.Dark)
        capture("toread-acquire-200-light.png", ThemeMode.Light, scale = 2f)

        composeRule.runOnIdle { preview = Preview.IsbnLookup }
        capture("toread-isbn-lookup-light.png", ThemeMode.Light)
        capture("toread-isbn-lookup-dark.png", ThemeMode.Dark)
    }
}
