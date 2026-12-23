package page.nostos.app.ui.screens.home

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.app.testing.InMemoryDailyHighlightStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.dayKey
import page.nostos.app.ui.util.stableIndex
import page.nostos.shared.repository.HomeDesk
import page.nostos.shared.sync.SyncStatus
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture(
        clock: Long = SampleData.FIXED_NOW,
    ) {
        var now = clock
        val launch = MutableStateFlow<LaunchState>(LaunchState.Home(null))
        val status = MutableStateFlow(SyncStatus(running = false))
        val desk = MutableStateFlow(SampleData.desk)
        val count = MutableStateFlow(SampleData.summaries.size)
        val highlights = MutableStateFlow(SampleData.annotations)
        val books = MutableStateFlow(SampleData.summaries)
        val store = InMemoryDailyHighlightStore()
        var refreshes = 0
        var queriedMonthStart: Long? = null

        fun create(): HomeViewModel =
            HomeViewModel(
                launchState = launch,
                syncStatus = status,
                deskFlow = desk,
                bookCountFlow = count,
                observeHighlightsBefore = { monthStart ->
                    queriedMonthStart = monthStart
                    highlights
                },
                booksFlow = books,
                highlightStore = store,
                onRefresh = { refreshes += 1 },
                clock = { now },
                zone = ZoneOffset.UTC,
                localeProvider = { Locale.US },
            )
    }

    @Test
    fun mapsDeskHeaderHighlightAndKeepsTheSameHighlightForTheWholeDay(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals("Tuesday", state.greetingDay)
            assertEquals(DayPart.Evening, state.greetingPart)
            assertEquals(SampleData.desk.current?.id, state.current?.id)
            assertEquals(SampleData.desk.open.map { it.id }, state.openBooks.map { it.id })
            assertTrue(state.hasAnyBooks)
            assertEquals(
                "2026-12-01T00:00:00Z".let {
                    java.time.Instant
                        .parse(it)
                        .toEpochMilli()
                },
                fixture.queriedMonthStart,
            )
            val first = state.highlight!!
            assertEquals(first.annotationId, fixture.store.id)
            assertEquals("2026-12-22", fixture.store.day)
            assertTrue(first.monthName == "October" || first.monthName == "November")
            assertEquals("Moby-Dick", first.bookTitle)
            assertEquals("Herman Melville", first.author)
            assertTrue(first.quote.isNotBlank())

            // Another state emission on the same day keeps the same highlight.
            fixture.status.value = SyncStatus(running = true)
            runCurrent()
            assertEquals(
                first.annotationId,
                viewModel.state.value.highlight
                    ?.annotationId,
            )

            // The stored choice wins over a fresh hash.
            fixture.store.remember("2026-12-22", SampleData.ANNOTATION_ISHMAEL)
            fixture.desk.value = SampleData.desk.copy(open = emptyList())
            runCurrent()
            assertEquals(
                SampleData.ANNOTATION_ISHMAEL,
                viewModel.state.value.highlight
                    ?.annotationId,
            )
        }

    @Test
    fun picksAHighlightFromTheEarlierMonthsAndChangesItOnANewDay(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val older =
                SampleData.annotations.filter {
                    it.createdAtMillis <
                        java.time.Instant
                            .parse("2026-12-01T00:00:00Z")
                            .toEpochMilli()
                }
            fixture.highlights.value = older
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val dayOne = dayKey(fixture.now, ZoneOffset.UTC)
            val expected = older[stableIndex(dayOne, older.size)].id
            assertEquals(
                expected,
                viewModel.state.value.highlight
                    ?.annotationId,
            )

            fixture.now += 24 * 60 * 60 * 1000L
            fixture.status.value = SyncStatus(running = false, lastSuccessAtMillis = 1)
            runCurrent()
            val dayTwo = dayKey(fixture.now, ZoneOffset.UTC)
            assertEquals(
                older[stableIndex(dayTwo, older.size)].id,
                viewModel.state.value.highlight
                    ?.annotationId,
            )
            assertEquals(dayTwo, fixture.store.day)
        }

    @Test
    fun recomputesGreetingDayPartAndMonthWhenTimeMovesOrTheAppReturns(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val elevenFiftyNine =
                java.time.Instant
                    .parse("2026-12-22T11:59:00Z")
                    .toEpochMilli()
            val fixture = Fixture(clock = elevenFiftyNine)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(DayPart.Morning, viewModel.state.value.greetingPart)
            assertEquals(
                "2026-12-01T00:00:00Z",
                java.time.Instant
                    .ofEpochMilli(fixture.queriedMonthStart!!)
                    .toString(),
            )

            fixture.now =
                java.time.Instant
                    .parse("2026-12-22T12:00:00Z")
                    .toEpochMilli()
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(DayPart.Afternoon, viewModel.state.value.greetingPart)

            fixture.now =
                java.time.Instant
                    .parse("2027-01-01T09:00:00Z")
                    .toEpochMilli()
            viewModel.onAppForeground()
            runCurrent()
            assertEquals("Friday", viewModel.state.value.greetingDay)
            assertEquals(DayPart.Morning, viewModel.state.value.greetingPart)
            assertEquals(
                "2027-01-01T00:00:00Z",
                java.time.Instant
                    .ofEpochMilli(fixture.queriedMonthStart!!)
                    .toString(),
            )
            assertEquals("2027-01-01", fixture.store.day)
        }

    @Test
    fun mapsFirstRunAndNothingOpenStatesSeparately(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.desk.value = HomeDesk(current = null, open = emptyList())
            fixture.count.value = 0
            fixture.highlights.value = emptyList()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.loaded)
            assertFalse(viewModel.state.value.hasAnyBooks)
            assertNull(viewModel.state.value.current)
            assertNull(viewModel.state.value.highlight)

            fixture.count.value = 3
            runCurrent()
            assertTrue(viewModel.state.value.hasAnyBooks)
            assertNull(viewModel.state.value.current)
        }

    @Test
    fun mapsReconnectAndPullRefreshSpinnerLikeBefore(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.launch.value = LaunchState.Home(ReconnectReason.SignedOutByServer)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(ReconnectReason.SignedOutByServer, viewModel.state.value.reconnect)
            assertFalse(viewModel.state.value.refreshing)

            fixture.status.value = SyncStatus(running = true)
            runCurrent()
            assertTrue(viewModel.state.value.syncing)
            assertFalse("background sync must not show the pull spinner", viewModel.state.value.refreshing)

            fixture.status.value = SyncStatus(running = false)
            runCurrent()
            viewModel.refresh()
            runCurrent()
            assertEquals(1, fixture.refreshes)
            assertFalse(viewModel.state.value.refreshing)
            fixture.status.value = SyncStatus(running = true)
            runCurrent()
            assertTrue("pull spinner shows while the pulled sync runs", viewModel.state.value.refreshing)
            fixture.status.value = SyncStatus(running = false)
            runCurrent()
            assertFalse("pull spinner clears when the sync ends", viewModel.state.value.refreshing)

            fixture.launch.value = LaunchState.Home(ReconnectReason.KeyUnavailable)
            runCurrent()
            assertEquals(ReconnectReason.KeyUnavailable, viewModel.state.value.reconnect)
        }

    @Test
    fun loadingAppearsOnlyAfter300MsAndAnErrorOffersRetry(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val never = MutableSharedFlow<HomeDesk>()
            val viewModel =
                HomeViewModel(
                    launchState = MutableStateFlow(LaunchState.Home(null)),
                    syncStatus = MutableStateFlow(SyncStatus()),
                    deskFlow = never,
                    bookCountFlow = MutableStateFlow(0),
                    observeHighlightsBefore = { MutableStateFlow(emptyList()) },
                    booksFlow = MutableStateFlow(emptyList()),
                    highlightStore = InMemoryDailyHighlightStore(),
                    onRefresh = {},
                    clock = { SampleData.FIXED_NOW },
                    zone = ZoneOffset.UTC,
                    localeProvider = { Locale.US },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertFalse(viewModel.state.value.loaded)
            assertFalse(viewModel.state.value.loading)
            advanceTimeBy(299)
            runCurrent()
            assertFalse(viewModel.state.value.loading)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(viewModel.state.value.loading)

            var attempts = 0
            val failing =
                HomeViewModel(
                    launchState = MutableStateFlow(LaunchState.Home(null)),
                    syncStatus = MutableStateFlow(SyncStatus()),
                    deskFlow =
                        flow {
                            attempts += 1
                            throw IllegalStateException("database closed")
                        },
                    bookCountFlow = MutableStateFlow(0),
                    observeHighlightsBefore = { MutableStateFlow(emptyList()) },
                    booksFlow = MutableStateFlow(emptyList()),
                    highlightStore = InMemoryDailyHighlightStore(),
                    onRefresh = {},
                    clock = { SampleData.FIXED_NOW },
                    zone = ZoneOffset.UTC,
                    localeProvider = { Locale.US },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { failing.state.collect {} }
            runCurrent()
            assertTrue(failing.state.value.error)
            failing.retry()
            runCurrent()
            assertEquals(2, attempts)
            assertTrue(failing.state.value.error)
        }
}
