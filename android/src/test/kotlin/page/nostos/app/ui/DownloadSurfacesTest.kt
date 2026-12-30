package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.data.LibraryView
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.book.DownloadFailure
import page.nostos.app.ui.screens.library.CollectionNode
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.auth.AccountState
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DownloadSurfacesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun assertClickablesHaveRole() {
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role) and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
            ).assertCountEquals(0)
    }

    private fun bookState(
        localFile: LocalFileInfo?,
        primaryAction: BookPrimaryAction = BookPrimaryAction.Download,
    ): BookUiState =
        BookUiState(
            loaded = true,
            detail = SampleData.middlemarchDetail.copy(localFile = localFile),
            annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
            topicNames = SampleData.topics.associate { it.id to it.name },
            description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
            primaryAction = primaryAction,
        )

    @Test
    fun bookPageControlsHandlePauseResumeCancelMobileDataAndRemove(): Unit =
        runBlocking {
            val calls = mutableListOf<String>()
            var state by
                mutableStateOf(
                    bookState(
                        localFile = LocalFileInfo(SampleData.MIDDLEMARCH_ID, LocalFileState.WaitingWifi),
                        primaryAction = BookPrimaryAction.Download,
                    ).copy(waitingForWifi = true),
                )
            composeRule.setContent {
                TestScreenshotSurface(themeMode = ThemeMode.Light) {
                    BookScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onDownload = { calls += "download" },
                        onRead = {},
                        onOpenBook = {},
                        onPauseDownload = { calls += "pause" },
                        onResumeDownload = { calls += "resume" },
                        onCancelDownload = { calls += "cancel" },
                        onRemoveDownload = { calls += "remove" },
                        onDownloadOnMobileData = { calls += "mobile" },
                        onOpenDownloads = { calls += "storage" },
                    )
                }
            }
            composeRule
                .onNodeWithText(strings.getString(R.string.book_action_waiting_wifi))
                .assertIsDisplayed()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_action_download_anyway)).performClick()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_action_cancel)).performClick()
            assertEquals(listOf("mobile", "cancel"), calls)

            composeRule.runOnIdle {
                state =
                    bookState(
                        localFile = LocalFileInfo(SampleData.MIDDLEMARCH_ID, LocalFileState.Paused, bytes = 420, totalBytes = 1000),
                    ).copy(paused = true, downloadPercent = 42)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.book_action_resume_download)).performClick()
            assertEquals("resume", calls.last())
            composeRule.onNodeWithText(strings.getString(R.string.book_download_paused, 42)).assertIsDisplayed()

            composeRule.runOnIdle {
                state =
                    bookState(
                        localFile =
                            LocalFileInfo(
                                SampleData.MIDDLEMARCH_ID,
                                LocalFileState.Failed,
                                failureReason = page.nostos.shared.repository.LocalFileFailureReasons.NO_SPACE,
                            ),
                    ).copy(downloadFailure = DownloadFailure.NoSpace)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_no_space)).assertIsDisplayed()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_manage_storage)).performClick()
            assertEquals("storage", calls.last())

            composeRule.runOnIdle {
                state =
                    bookState(
                        localFile = LocalFileInfo(SampleData.MIDDLEMARCH_ID, LocalFileState.Running, bytes = 400, totalBytes = 1000),
                    ).copy(downloading = true, downloadPercent = 40)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_action_pause)).performClick()
            assertEquals("pause", calls.last())
            composeRule.onNodeWithText(strings.getString(R.string.downloads_action_cancel)).performClick()
            assertEquals("cancel", calls.last())

            composeRule.runOnIdle {
                state =
                    bookState(
                        localFile = LocalFileInfo(SampleData.MIDDLEMARCH_ID, LocalFileState.Done, bytes = 2000, totalBytes = 2000),
                        primaryAction = BookPrimaryAction.Read,
                    ).copy(downloaded = true, downloadedBytes = 2000)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(strings.getString(R.string.book_action_read)).assertIsDisplayed()
            composeRule.onNodeWithContentDescription(strings.getString(R.string.book_more_actions)).performClick()
            composeRule.onNodeWithText(strings.getString(R.string.book_download_remove)).performClick()
            composeRule
                .onNodeWithText(strings.getString(R.string.book_remove_download_title))
                .assertIsDisplayed()
            composeRule
                .onAllNodes(hasText(strings.getString(R.string.book_download_remove)))
                .onLast()
                .performClick()
            assertEquals("remove", calls.last())
            assertClickablesHaveRole()
        }

    @Test
    fun libraryCollectionHeaderOffersDownloadRemoveAndDownloadsLink(): Unit =
        runBlocking {
            val downloads = mutableListOf<String>()
            val removals = mutableListOf<String>()
            var openedDownloads = 0
            val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
            val state =
                LibraryUiState(
                    loaded = true,
                    books = books,
                    totalCount = books.size,
                    collections = flattenCollections(SampleData.collections),
                    view = LibraryView.Grid,
                    filter = LibraryFilter(collectionId = SampleData.COLLECTION_CLASSICS),
                    selectedCollection = CollectionNode(SampleData.COLLECTION_CLASSICS, "Classics", null, 0),
                )
            composeRule.setContent {
                TestScreenshotSurface(themeMode = ThemeMode.Light) {
                    LibraryScreen(
                        state = state,
                        onQueryChange = {},
                        onToggleView = {},
                        onToggleOptions = {},
                        onSortSelect = {},
                        onTypeToggle = {},
                        onStatusToggle = {},
                        onDownloadedToggle = {},
                        onCollectionToggle = {},
                        onClearFilters = {},
                        onClearSearchAndFilters = {},
                        onSync = {},
                        onRetry = {},
                        onOpenBook = {},
                        onOpenDownloads = { openedDownloads += 1 },
                        onDownloadCollection = { downloads += it },
                        onRemoveCollectionDownloads = { removals += it },
                    )
                }
            }
            val openMenu = {
                composeRule
                    .onNodeWithContentDescription(strings.getString(R.string.library_more_actions))
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                    .performClick()
            }
            openMenu()
            composeRule.onNodeWithText(strings.getString(R.string.library_open_downloads)).performClick()
            assertEquals(1, openedDownloads)
            openMenu()
            composeRule.onNodeWithText(strings.getString(R.string.library_download_collection)).performClick()
            assertEquals(listOf(SampleData.COLLECTION_CLASSICS), downloads)
            openMenu()
            composeRule.onNodeWithText(strings.getString(R.string.library_remove_collection_downloads)).performClick()
            composeRule
                .onNodeWithText(strings.getString(R.string.downloads_remove_collection_confirm_title, "Classics"))
                .assertIsDisplayed()
            composeRule.onNodeWithText(strings.getString(R.string.downloads_remove_collection_action)).performClick()
            assertEquals(listOf(SampleData.COLLECTION_CLASSICS), removals)
            assertClickablesHaveRole()
        }

    @Test
    fun settingsOffersDownloadsStorageLinkAndWifiOnlyToggle(): Unit =
        runBlocking {
            var openedDownloads = 0
            val wifiChanges = mutableListOf<Boolean>()
            val account =
                AccountInfo(
                    origin = "https://app.nostos.page",
                    deviceName = "Pixel 10",
                    serverVersion = "1.4.2",
                    state = AccountState.SignedIn,
                    pairedAtMillis = 1,
                    lastSyncAtMillis = 2,
                )
            composeRule.setContent {
                TestScreenshotSurface(themeMode = ThemeMode.Light) {
                    SettingsScreen(
                        state = SettingsUiState(account = account, wifiOnlyDownloads = false),
                        onBack = {},
                        onConnectAgain = {},
                        onSyncNow = {},
                        onThemeSelect = {},
                        onUnpairClicked = {},
                        onCancelUnpair = {},
                        onSyncFirst = {},
                        onUnpairAnyway = {},
                        onOpenDownloads = { openedDownloads += 1 },
                        onWifiOnlyChange = { wifiChanges += it },
                    )
                }
            }
            composeRule
                .onNode(hasText(strings.getString(R.string.downloads_wifi_only)) and hasClickAction())
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
                .performScrollTo()
                .performClick()
            assertEquals(listOf(true), wifiChanges)
            composeRule
                .onNodeWithText(strings.getString(R.string.settings_downloads_and_storage))
                .performScrollTo()
                .performClick()
            assertEquals(1, openedDownloads)
            assertClickablesHaveRole()
        }
}
