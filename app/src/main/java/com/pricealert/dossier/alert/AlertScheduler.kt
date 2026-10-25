package com.pricealert.dossier.alert

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Keeps one unique periodic price-check worker, rescheduled when the interval changes. */
object AlertScheduler {

    private const val WORK_NAME = "pa_alert_check"

    fun enqueue(context: Context, intervalMinutes: Int) {
        val constrained = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<AlertCheckWorker>(
            intervalMinutes.toLong().coerceIn(15, 180),
            TimeUnit.MINUTES,
        ).setConstraints(constrained).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
