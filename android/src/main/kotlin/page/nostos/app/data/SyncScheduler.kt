package page.nostos.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import page.nostos.app.NostosApplication
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.sync.SyncResult
import java.util.concurrent.TimeUnit

/** Schedules the periodic background sync that backs up in-app triggers. */
class SyncScheduler(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun ensureScheduled() {
        WorkManager
            .getInstance(appContext)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, buildRequest())
    }

    fun cancel() {
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
    }

    fun buildRequest(): PeriodicWorkRequest {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
        return PeriodicWorkRequestBuilder<SyncWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .addTag(TAG)
            .build()
    }

    companion object {
        const val WORK_NAME = "nostos.sync"
        const val TAG = "nostos-sync"
        const val INTERVAL_HOURS = 6L
    }
}

/** Runs one sync when WorkManager decides the phone is ready. */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? NostosApplication ?: return Result.success()
        val result = app.container.runWorkerSync() ?: return Result.success()
        return when (result) {
            is SyncResult.Success, is SyncResult.SignedOut -> {
                Result.success()
            }

            is SyncResult.Failed -> {
                if (result.error.isRetryable()) Result.retry() else Result.failure()
            }
        }
    }

    private fun NostosError.isRetryable(): Boolean =
        when (this) {
            is NostosError.Offline,
            is NostosError.Timeout,
            is NostosError.RateLimited,
            is NostosError.LocalFailure,
            -> true

            is NostosError.ServerError -> status >= 500

            else -> false
        }
}
