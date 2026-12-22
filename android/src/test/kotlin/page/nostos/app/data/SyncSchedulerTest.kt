package page.nostos.app.data

import android.app.Application
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SyncSchedulerTest {
    private lateinit var context: Application

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @Test
    fun periodicWorkRequestsNetworkAndBatteryNotLowEverySixHours(): Unit =
        runBlocking {
            val scheduler = SyncScheduler(context)
            val request = scheduler.buildRequest()

            @Suppress("RestrictedApi")
            val spec = request.workSpec
            assertEquals(TimeUnit.HOURS.toMillis(6), spec.intervalDuration)
            assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
            assertTrue(spec.constraints.requiresBatteryNotLow())
            assertTrue(SyncScheduler.TAG in request.tags)

            scheduler.ensureScheduled()
            val workManager = WorkManager.getInstance(context)
            val afterFirst = workManager.getWorkInfosForUniqueWork(SyncScheduler.WORK_NAME).get()
            assertEquals(1, afterFirst.size)
            assertEquals(WorkInfo.State.ENQUEUED, afterFirst.single().state)

            // Scheduling again keeps one unique periodic job.
            scheduler.ensureScheduled()
            assertEquals(
                1,
                workManager.getWorkInfosForUniqueWork(SyncScheduler.WORK_NAME).get().size,
            )
            assertEquals(
                WorkInfo.State.ENQUEUED,
                workManager
                    .getWorkInfosForUniqueWork(SyncScheduler.WORK_NAME)
                    .get()
                    .single()
                    .state,
            )

            scheduler.cancel()
            val afterCancel = workManager.getWorkInfosForUniqueWork(SyncScheduler.WORK_NAME).get()
            assertTrue(afterCancel.all { it.state == WorkInfo.State.CANCELLED })
        }

    @Test
    fun workerSucceedsWithoutAPairedApp(): Unit =
        runBlocking {
            val worker = TestListenableWorkerBuilder<SyncWorker>(context).build()
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
        }
}
