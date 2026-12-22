package com.autodnd.app.schedule

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Safety net only (WorkManager is inexact; minimum period 15 min):
 * re-checks desired-vs-actual state, fixing anything a
 * battery killer / OEM freeze may have swallowed. Never the primary trigger.
 */
class ReconcileWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { AlarmScheduler.reconcile(applicationContext) }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "autodnd-reconcile"

        fun enqueuePeriodic(ctx: Context) {
            val request = PeriodicWorkRequestBuilder<ReconcileWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
