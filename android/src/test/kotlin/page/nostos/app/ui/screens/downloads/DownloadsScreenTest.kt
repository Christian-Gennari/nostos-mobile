package page.nostos.app.ui.screens.downloads

import android.app.Application
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DownloadsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun book(
        id: String,
        title: String,
        state: LocalFileState,
        bytes: Long = 100L,
        total: Long? = 200L,
        needsRefresh: Boolean = false,
        failureReason: String? = null,
    ): DownloadedBook =
        DownloadedBook(
            bookId = id,
            title = title,
            author = "George Eliot",
            coverVersion = null,
            type = BookType.Ebook,
            format = "epub",
            file =
                LocalFileInfo(
                    bookId = id,
                    state = state,
                    bytes = bytes,
                    totalBytes = total,
                    needsRefresh = needsRefresh,
                    failureReason = failureReason,
                ),
        )

    private fun setScreen(
        stateProvider: () -> DownloadsUiState,
        onWifiOnlyChange: (Boolean) -> Unit = {},
        onDownload: (String) -> Unit = {},
        onPause: (String) -> Unit = {},
        onResume: (String) -> Unit = {},
        onCancel: (String) -> Unit = {},
        onDownloadAnyway: (String) -> Unit = {},
        onRemove: (String) -> Unit = {},
        onRequestClearAll: () -> Unit = {},
        onRequestRemoveCollection: (String, String) -> Unit = { _, _ -> },
        onConfirmPrompt: () -> Unit = {},
        onCancelPrompt: () -> Unit = {},
    ) {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                DownloadsScreen(
                    state = stateProvider(),
                    onBack = {},
                    onWifiOnlyChange = onWifiOnlyChange,
                    onDownload = onDownload,
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onDownloadAnyway = onDownloadAnyway,
                    onRemove = onRemove,
                    onRequestClearAll = onRequestClearAll,
                    onRequestRemoveCollection = onRequestRemoveCollection,
                    onConfirmPrompt = onConfirmPrompt,
                    onCancelPrompt = onCancelPrompt,
                )
            }
        }
    }

    private fun assertClickablesHaveRole() {
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role),
            ).assertCountEquals(0)
    }

    @Test
    fun showsStorageSummaryWifiToggleAndDownloadedBooks(): Unit =
        runBlocking {
            var wifiChanges = mutableListOf<Boolean>()
            var removed = mutableListOf<String>()
            var clearRequests = 0
            val state =
                DownloadsUiState(
                    loaded = true,
                    downloaded =
                        listOf(
                            book("done-1", "Middlemarch", LocalFileState.Done, bytes = 1_500_000, total = 1_500_000),
                            book("done-2", "Moby-Dick", LocalFileState.Done, bytes = 900_000, total = 900_000),
                        ),
                    downloadedCount = 2,
                    totalBytesUsed = 2_400_000,
                    freeBytes = 5_000_000,
                    wifiOnly = true,
                )
            setScreen(
                stateProvider = { state },
                onWifiOnlyChange = { wifiChanges += it },
                onRemove = { removed += it },
                onRequestClearAll = { clearRequests += 1 },
            )
            composeRule.onNodeWithText(strings.getString(R.string.downloads_title)).assertIsDisplayed()
            composeRule
                .onNodeWithText(
                    strings.getString(
                        R.string.downloads_summary_used,
                        Formatter.formatShortFileSize(strings, 2_400_000),
                    ),
                ).assertIsDisplayed()
            composeRule
                .onNodeWithText(
                    strings.resources.getQuantityString(R.plurals.downloads_summary_count, 2, 2),
                ).assertIsDisplayed()
            composeRule
                .onNodeWithText(
                    strings.getString(
                        R.string.downloads_summary_free,
                        Formatter.formatShortFileSize(strings, 5_000_000),
                    ),
                ).assertIsDisplayed()
            composeRule
                .onNode(hasText(strings.getString(R.string.downloads_wifi_only)) and hasClickAction())
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
                .performClick()
            assertEquals(listOf(false), wifiChanges)

            composeRule
                .onNode(hasText("Middlemarch") and hasAnyAncestor(hasTestTag("downloaded-book-done-1")))
                .assertIsDisplayed()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_remove_download)) and
                        hasAnyAncestor(hasTestTag("downloaded-book-done-1")),
                ).performClick()
            assertEquals(listOf("done-1"), removed)

            composeRule
                .onNode(hasText(strings.getString(R.string.downloads_clear_all)) and hasClickAction())
                .performClick()
            assertEquals(1, clearRequests)
            assertClickablesHaveRole()
        }

    @Test
    fun activeDownloadRowsOfferPauseResumeCancelAndMobileDataOverride(): Unit =
        runBlocking {
            val pausedCalls = mutableListOf<String>()
            val cancelCalls = mutableListOf<String>()
            var state by
                mutableStateOf(
                    DownloadsUiState(
                        loaded = true,
                        active =
                            listOf(
                                book("running", "Running Book", LocalFileState.Running, bytes = 1_000_000, total = 2_000_000),
                            ),
                    ),
                )
            setScreen(
                stateProvider = { state },
                onPause = { pausedCalls += it },
                onResume = { pausedCalls += "resume:$it" },
                onCancel = { cancelCalls += it },
            )
            composeRule
                .onNode(
                    hasText(
                        strings.getString(
                            R.string.downloads_progress_percent,
                            50,
                            Formatter.formatShortFileSize(strings, 1_000_000),
                            Formatter.formatShortFileSize(strings, 2_000_000),
                        ),
                        substring = true,
                    ),
                ).assertIsDisplayed()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_pause)) and
                        hasAnyAncestor(hasTestTag("download-item-running")),
                ).performClick()
            assertEquals(listOf("running"), pausedCalls)
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_cancel)) and
                        hasAnyAncestor(hasTestTag("download-item-running")),
                ).performClick()
            assertEquals(listOf("running"), cancelCalls)

            composeRule.runOnIdle {
                state =
                    DownloadsUiState(
                        loaded = true,
                        active = listOf(book("paused", "Paused Book", LocalFileState.Paused, bytes = 500, total = 1000)),
                    )
            }
            composeRule.waitForIdle()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_resume)) and
                        hasAnyAncestor(hasTestTag("download-item-paused")),
                ).performScrollTo()
                .performClick()
            assertEquals(listOf("running", "resume:paused"), pausedCalls)

            var anywayCalls = mutableListOf<String>()
            composeRule.runOnIdle {
                state =
                    DownloadsUiState(
                        loaded = true,
                        active = listOf(book("waiting", "Waiting Book", LocalFileState.WaitingWifi, bytes = 0, total = 1000)),
                    )
            }
            composeRule.waitForIdle()
            // Re-set content for the override callback list through a fresh rule screen is
            // covered by the ViewModel wiring test; the waiting notice and button text show here.
            composeRule.onNodeWithText(strings.getString(R.string.downloads_waiting_wifi_notice)).assertIsDisplayed()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_download_anyway)) and
                        hasAnyAncestor(hasTestTag("download-item-waiting")),
                ).assertIsDisplayed()
            assertClickablesHaveRole()
        }

    @Test
    fun waitingWifiOverrideAndFailedNoSpaceReportCallbacks(): Unit =
        runBlocking {
            var anyway = mutableListOf<String>()
            var resumed = mutableListOf<String>()
            var state by
                mutableStateOf(
                    DownloadsUiState(
                        loaded = true,
                        active = listOf(book("waiting", "Waiting Book", LocalFileState.WaitingWifi, bytes = 0, total = 1000)),
                    ),
                )
            setScreen(
                stateProvider = { state },
                onDownloadAnyway = { anyway += it },
                onResume = { resumed += it },
            )
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_action_download_anyway)) and
                        hasAnyAncestor(hasTestTag("download-item-waiting")),
                ).performClick()
            assertEquals(listOf("waiting"), anyway)

            composeRule.runOnIdle {
                state =
                    DownloadsUiState(
                        loaded = true,
                        active =
                            listOf(
                                book(
                                    "failed",
                                    "Failed Book",
                                    LocalFileState.Failed,
                                    bytes = 0,
                                    total = 1000,
                                    failureReason = LocalFileFailureReasons.NO_SPACE,
                                ),
                            ),
                    )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_no_space)).performScrollTo().assertIsDisplayed()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.action_try_again)) and
                        hasAnyAncestor(hasTestTag("download-item-failed")),
                ).performScrollTo()
                .performClick()
            assertEquals(listOf("failed"), resumed)
            assertClickablesHaveRole()
        }

    @Test
    fun collectionRemovalAsksForConfirmationAndEmptyStateShowsGuidance(): Unit =
        runBlocking {
            var collectionRequests = mutableListOf<Pair<String, String>>()
            var confirmed = 0
            var cancelled = 0
            var state by
                mutableStateOf(
                    DownloadsUiState(
                        loaded = true,
                        downloaded = listOf(book("done-1", "Middlemarch", LocalFileState.Done)),
                        downloadedCount = 1,
                        collections = listOf(DownloadCollectionSummary("c1", "Classics", 1)),
                    ),
                )
            setScreen(
                stateProvider = { state },
                onRequestRemoveCollection = { id, name -> collectionRequests += id to name },
                onConfirmPrompt = { confirmed += 1 },
                onCancelPrompt = { cancelled += 1 },
            )
            composeRule.onNodeWithText("Classics").performScrollTo().assertIsDisplayed()
            composeRule
                .onNodeWithText(strings.getString(R.string.downloads_remove_collection_action))
                .performScrollTo()
                .performClick()
            assertEquals(listOf("c1" to "Classics"), collectionRequests)

            composeRule.runOnIdle {
                state =
                    state.copy(
                        prompt = DownloadsPrompt.RemoveCollection("c1", "Classics"),
                    )
            }
            composeRule.waitForIdle()
            composeRule
                .onNodeWithText(strings.getString(R.string.downloads_remove_collection_confirm_title, "Classics"))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule
                .onNode(
                    hasText(strings.getString(R.string.downloads_remove_collection_action)) and
                        hasAnyAncestor(hasTestTag("downloads-prompt")),
                ).performScrollTo()
                .performClick()
            assertEquals(1, confirmed)
            composeRule
                .onNodeWithText(strings.getString(R.string.action_cancel))
                .performScrollTo()
                .performClick()
            assertEquals(1, cancelled)

            composeRule.runOnIdle {
                state =
                    state.copy(
                        downloaded = emptyList(),
                        downloadedCount = 0,
                        collections = emptyList(),
                        prompt = DownloadsPrompt.ClearAll,
                    )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_empty_title)).performScrollTo().assertIsDisplayed()
            composeRule
                .onNodeWithText(strings.getString(R.string.downloads_clear_confirm_title))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule
                .onAllNodesWithText(strings.getString(R.string.downloads_clear_confirm_action))
                .assertCountEquals(1)
            assertTrue(
                composeRule
                    .onAllNodesWithText(
                        strings.getString(R.string.downloads_clear_confirm_title),
                    ).fetchSemanticsNodes()
                    .isNotEmpty(),
            )
        }
}
