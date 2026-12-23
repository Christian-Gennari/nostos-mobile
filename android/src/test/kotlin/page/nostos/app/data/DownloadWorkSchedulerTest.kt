package page.nostos.app.data

import android.app.Application
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.testing.resetDownloadTestEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DownloadWorkSchedulerTest {
    private lateinit var context: Application

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetDownloadTestEnvironment(context)
    }

    @Test
    fun wifiOnlyWorkUsesUnmeteredConstraintAndCancelStopsIt(): Unit =
        runBlocking {
            val scheduler = WorkManagerDownloadScheduler(context)
            val bookId = "019b6f3e-4444-7000-8000-000000000701"
            val wifiRequest = scheduler.buildRequest(bookId, wifiOnly = true)

            @Suppress("RestrictedApi")
            val wifiSpec = wifiRequest.workSpec
            assertEquals(NetworkType.UNMETERED, wifiSpec.constraints.requiredNetworkType)
            assertTrue(WorkManagerDownloadScheduler.TAG in wifiRequest.tags)
            assertTrue(WorkManagerDownloadScheduler.bookTag(bookId) in wifiRequest.tags)

            val cellularRequest = scheduler.buildRequest(bookId, wifiOnly = false)

            @Suppress("RestrictedApi")
            val cellularSpec = cellularRequest.workSpec
            assertEquals(NetworkType.CONNECTED, cellularSpec.constraints.requiredNetworkType)

            scheduler.enqueue(bookId, wifiOnly = true)
            val manager = WorkManager.getInstance(context)
            val workName = WorkManagerDownloadScheduler.workName(bookId)
            val infos = manager.getWorkInfosForUniqueWork(workName).get()
            assertEquals(1, infos.size)
            assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
            assertEquals(NetworkType.UNMETERED, infos.single().constraints.requiredNetworkType)

            scheduler.cancel(bookId)
            val afterCancel = manager.getWorkInfosForUniqueWork(workName).get()
            assertTrue(afterCancel.all { it.state == WorkInfo.State.CANCELLED })
        }

    @Test
    fun workerWithoutBookIdFailsAndWithoutNostosAppSucceeds(): Unit =
        runBlocking {
            val missing =
                TestListenableWorkerBuilder<BookDownloadWorker>(context).build()
            assertEquals(ListenableWorker.Result.failure(), missing.doWork())
            val withId =
                TestListenableWorkerBuilder<BookDownloadWorker>(context)
                    .setInputData(
                        Data
                            .Builder()
                            .putString(BookDownloadWorker.KEY_BOOK_ID, "book-1")
                            .build(),
                    ).build()
            assertEquals(ListenableWorker.Result.success(), withId.doWork())
        }
}
