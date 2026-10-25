package com.pricealert.dossier.alert

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pricealert.dossier.PriceAlertApp

/** Periodic background price check — the local equivalent of the Worker cron. */
class AlertCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PriceAlertApp ?: return Result.failure()
        return try {
            app.alertEngine.check()
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }
}
