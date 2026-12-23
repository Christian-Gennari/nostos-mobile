package page.nostos.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import page.nostos.app.NostosApplication

/** Schedules persistent background downloads with WorkManager. */
interface DownloadWorkScheduler {
    /** Queues a download for [bookId], with an unmetered constraint when [wifiOnly] is true. */
    fun enqueue(
        bookId: String,
        wifiOnly: Boolean,
    )

    fun cancel(bookId: String)

    fun cancelAll()
}

/** Enqueues one unique WorkManager job per book. */
class WorkManagerDownloadScheduler(
    context: Context,
) : DownloadWorkScheduler {
    private val appContext = context.applicationContext

    override fun enqueue(
        bookId: String,
        wifiOnly: Boolean,
    ) {
        WorkManager
            .getInstance(appContext)
            .enqueueUniqueWork(workName(bookId), ExistingWorkPolicy.REPLACE, buildRequest(bookId, wifiOnly))
    }

    fun buildRequest(
        bookId: String,
        wifiOnly: Boolean,
    ): androidx.work.OneTimeWorkRequest {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
        return OneTimeWorkRequestBuilder<BookDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(Data.Builder().putString(BookDownloadWorker.KEY_BOOK_ID, bookId).build())
            .addTag(TAG)
            .addTag(bookTag(bookId))
            .build()
    }

    override fun cancel(bookId: String) {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(bookId))
    }

    override fun cancelAll() {
        WorkManager.getInstance(appContext).cancelAllWorkByTag(TAG)
    }

    companion object {
        const val TAG = "nostos-download"

        fun workName(bookId: String): String = "nostos.download.$bookId"

        fun bookTag(bookId: String): String = "nostos-download-$bookId"
    }
}

/** Runs one queued book download when WorkManager decides the phone is ready. */
class BookDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val bookId = inputData.getString(KEY_BOOK_ID) ?: return Result.failure()
        val app = applicationContext as? NostosApplication ?: return Result.success()
        val outcome = app.container.runWorkerDownload(bookId) ?: return Result.success()
        return when (outcome) {
            is DownloadOutcome.Done,
            is DownloadOutcome.Paused,
            is DownloadOutcome.Cancelled,
            -> {
                Result.success()
            }

            is DownloadOutcome.WaitingWifi -> {
                Result.retry()
            }

            is DownloadOutcome.Failed -> {
                when (outcome.reason) {
                    page.nostos.shared.repository.LocalFileFailureReasons.OFFLINE,
                    page.nostos.shared.repository.LocalFileFailureReasons.SERVER,
                    page.nostos.shared.repository.LocalFileFailureReasons.OTHER,
                    -> {
                        Result.retry()
                    }

                    else -> {
                        Result.failure()
                    }
                }
            }
        }
    }

    companion object {
        const val KEY_BOOK_ID = "book_id"
    }
}
