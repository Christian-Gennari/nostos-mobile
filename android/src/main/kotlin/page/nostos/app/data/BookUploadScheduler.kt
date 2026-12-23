package page.nostos.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import page.nostos.app.NostosApplication
import page.nostos.shared.sync.CaptureStepOutcome

/** Schedules book creation and resumable file uploads with WorkManager. */
interface BookUploadScheduler {
    /** Queues one pending book row; safe to call again when it is already queued. */
    fun enqueue(localId: String)

    fun cancel(localId: String)

    fun cancelAll()
}

/** Enqueues one unique WorkManager job per pending book. */
class WorkManagerBookUploadScheduler(
    context: Context,
) : BookUploadScheduler {
    private val appContext = context.applicationContext

    override fun enqueue(localId: String) {
        WorkManager
            .getInstance(appContext)
            .enqueueUniqueWork(workName(localId), ExistingWorkPolicy.KEEP, buildRequest(localId))
    }

    fun buildRequest(localId: String): OneTimeWorkRequest {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        return OneTimeWorkRequestBuilder<BookUploadWorker>()
            .setConstraints(constraints)
            .setInputData(Data.Builder().putString(BookUploadWorker.KEY_LOCAL_ID, localId).build())
            .addTag(TAG)
            .addTag(bookTag(localId))
            .build()
    }

    override fun cancel(localId: String) {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(localId))
    }

    override fun cancelAll() {
        WorkManager.getInstance(appContext).cancelAllWorkByTag(TAG)
    }

    companion object {
        const val TAG = "nostos-book-upload"

        fun workName(localId: String): String = "nostos.bookupload.$localId"

        fun bookTag(localId: String): String = "nostos-bookupload-$localId"
    }
}

/** Creates the server book and sends its resumable file upload when online. */
class BookUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val localId = inputData.getString(KEY_LOCAL_ID) ?: return Result.failure()
        val app = applicationContext as? NostosApplication ?: return Result.success()
        return when (app.container.runBookUpload(localId)) {
            null, CaptureStepOutcome.Done -> Result.success()
            CaptureStepOutcome.Retry -> Result.retry()
            CaptureStepOutcome.Failed -> Result.failure()
        }
    }

    companion object {
        const val KEY_LOCAL_ID = "local_id"
    }
}
