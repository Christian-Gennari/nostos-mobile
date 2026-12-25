package page.nostos.app.screenshots

import android.app.Application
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
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.documents.DocumentsScreen
import page.nostos.app.ui.screens.documents.DocumentsUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(DocumentsUiState(loaded = true))

    private fun folder(
        id: String,
        name: String,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Folder,
        parentId = null,
        updatedAt = "2026-12-20T10:00:00Z",
        updatedAtMillis = 1_790_000_000_000L,
        content = null,
        contentUpdatedAt = null,
    )

    private fun document(
        id: String,
        name: String,
        millis: Long,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Document,
        parentId = null,
        updatedAt = "2026-12-20T10:00:00Z",
        updatedAtMillis = millis,
        content = null,
        contentUpdatedAt = null,
    )

    private fun sampleList() =
        DocumentsUiState(
            loaded = true,
            folders = listOf(folder("f1", "Essays"), folder("f2", "Reading notes")),
            documents =
                listOf(
                    document("d1", "The quiet essay", 1_790_100_000_000L),
                    document("d2", "Notes on attention", 1_790_000_000_000L),
                    document("d3", "A longer document title that wraps when the text is large", 1_789_900_000_000L),
                ),
            hasAny = true,
        )

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                DocumentsScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = {},
                    onDismissFailure = {},
                )
            }
        }
    }

    private fun capture(
        name: String,
        next: DocumentsUiState,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            state = next
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun documentListStates() {
        setContent()
        capture("documents-list-light.png", sampleList(), ThemeMode.Light)
        capture("documents-list-dark.png", sampleList(), ThemeMode.Dark)
        capture("documents-list-200-light.png", sampleList(), ThemeMode.Light, scale = 2f)

        val folder =
            sampleList().copy(
                folderId = "f1",
                folderName = "Essays",
                folders = emptyList(),
                documents = listOf(document("d4", "Nested draft", 1_790_050_000_000L)),
                hasAny = true,
            )
        capture("documents-folder-dark.png", folder, ThemeMode.Dark)

        val noMatches =
            sampleList().copy(
                query = "nothing",
                searching = true,
                folders = emptyList(),
                documents = emptyList(),
            )
        capture("documents-no-matches-light.png", noMatches, ThemeMode.Light)

        val empty =
            sampleList().copy(
                folders = emptyList(),
                documents = emptyList(),
                hasAny = false,
            )
        capture("documents-empty-dark.png", empty, ThemeMode.Dark)

        val offline =
            DocumentsUiState(
                loaded = true,
                offline = true,
                pendingCount = 1,
                failures =
                    listOf(
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.Writing,
                            entityId = "d1/n1",
                            status = 404,
                            message = "writing not found",
                            failedAtMillis = 10,
                        ),
                    ),
                folders = sampleList().folders,
                documents = sampleList().documents,
                hasAny = true,
            )
        capture("documents-offline-light.png", offline, ThemeMode.Light)

        val offlineEmpty =
            DocumentsUiState(
                loaded = true,
                offline = true,
                hasAny = false,
            )
        capture("documents-offline-empty-dark.png", offlineEmpty, ThemeMode.Dark)
    }
}
