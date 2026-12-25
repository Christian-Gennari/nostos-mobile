package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import page.nostos.app.ui.screens.documents.DocumentPickerDone
import page.nostos.app.ui.screens.documents.DocumentPickerError
import page.nostos.app.ui.screens.documents.DocumentPickerSheetContent
import page.nostos.app.ui.screens.documents.DocumentPickerUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentPickerScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(DocumentPickerUiState())

    private fun doc(
        id: String,
        name: String,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Document,
        parentId = null,
        updatedAt = "2026-12-25T10:00:00Z",
        updatedAtMillis = 1_790_000_000_000L,
        content = null,
        contentUpdatedAt = null,
    )

    private fun baseState() =
        DocumentPickerUiState(
            loading = false,
            noteCount = 2,
            documents = listOf(doc("doc-alpha", "Alpha draft"), doc("doc-beta", "Beta notes")),
            filtered = listOf(doc("doc-alpha", "Alpha draft"), doc("doc-beta", "Beta notes")),
        )

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state = state,
                        onQueryChange = {},
                        onChooseNew = {},
                        onChooseExisting = {},
                        onNewTitleChange = {},
                        onOpenAfterChange = {},
                        onConfirm = {},
                        onCancel = {},
                        onRetryLoad = {},
                        onDone = {},
                    )
                }
            }
        }
    }

    private fun capture(
        name: String,
        next: DocumentPickerUiState,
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
    fun documentPickerStates() {
        setContent()
        val base = baseState()
        capture("document-picker-light.png", base, ThemeMode.Light)
        capture("document-picker-dark.png", base, ThemeMode.Dark)
        capture("document-picker-200-light.png", base, ThemeMode.Light, scale = 2f)

        val newMode = base.copy(newDocument = true, newTitle = "New essay", selectedId = null)
        capture("document-picker-new-light.png", newMode, ThemeMode.Light)

        val empty =
            DocumentPickerUiState(
                loading = false,
                noteCount = 1,
                documents = emptyList(),
                filtered = emptyList(),
                newDocument = true,
            )
        capture("document-picker-empty-dark.png", empty, ThemeMode.Dark)

        val busy =
            base.copy(
                selectedId = "doc-alpha",
                newDocument = false,
                openAfter = true,
                busy = true,
            )
        capture("document-picker-busy-light.png", busy, ThemeMode.Light)

        val done =
            base.copy(
                selectedId = "doc-alpha",
                done =
                    DocumentPickerDone(
                        writingId = "doc-alpha",
                        writingName = "Alpha draft",
                        addedCount = 2,
                        alreadyCount = 1,
                        failedCount = 0,
                    ),
            )
        capture("document-picker-done-light.png", done, ThemeMode.Light)

        val partial =
            done.copy(
                done =
                    DocumentPickerDone(
                        writingId = "doc-alpha",
                        writingName = "Alpha draft",
                        addedCount = 1,
                        alreadyCount = 1,
                        failedCount = 1,
                    ),
            )
        capture("document-picker-done-partial-dark.png", partial, ThemeMode.Dark)

        val failed =
            base.copy(
                selectedId = "doc-alpha",
                error = DocumentPickerError.KeepFailed,
            )
        capture("document-picker-action-error-dark.png", failed, ThemeMode.Dark)

        val loadError =
            DocumentPickerUiState(
                loading = false,
                loadError = true,
                noteCount = 2,
            )
        capture("document-picker-load-error-light.png", loadError, ThemeMode.Light)
    }
}
