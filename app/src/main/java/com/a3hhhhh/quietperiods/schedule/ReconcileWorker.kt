package com.a3hhhhh.quietperiods.schedule

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.a3hhhhh.quietperiods.MainActivity
import com.a3hhhhh.quietperiods.data.TimetableRepository
import com.a3hhhhh.quietperiods.update.Updater
import java.util.concurrent.TimeUnit

/**
 * Safety net only (WorkManager is inexact; minimum period 15 min):
 * re-checks desired-vs-actual DND state, fixing anything an OEM battery
 * killer may have swallowed. Never the primary trigger.
 *
 * Also performs the optional background update *pull* check: when the user
 * has enabled GitHub update checks with a repo configured, it asks GitHub
 * for the latest release (the app's only network call), stores the result,
 * and posts a local notification if a newer tag exists and notification
 * permission was granted. There is no push channel (that would need FCM /
 * Play services), by design.
 */
class ReconcileWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { AlarmScheduler.reconcile(applicationContext) }
        runCatching { pullUpdateCheck(applicationContext) }
        return Result.success()
    }

    private suspend fun pullUpdateCheck(ctx: Context) {
        val repo = TimetableRepository.get(ctx)
        val state = repo.current()
        if (!state.updateCheckEnabled) return
        val normalized = Updater.normalizeRepo(state.updateRepo) ?: return
        val result = Updater.checkForUpdate(normalized)
        val found = (result as? Updater.UpdateCheck.Found)?.info
        repo.update {
            it.copy(
                lastUpdateCheckedMs = System.currentTimeMillis(),
                lastUpdateTag = found?.versionName ?: it.lastUpdateTag,
                lastUpdateUrl = found?.downloadUrl ?: it.lastUpdateUrl
            )
        }
        if (found != null && Updater.isNewerTag(found.versionName, currentVersion(ctx))) {
            notifyUpdateAvailable(ctx, found.versionName)
        }
    }

    private fun currentVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun notifyUpdateAvailable(ctx: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return // stored result still shows in Preferences; just no alert
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel("updates", "Update available", NotificationManager.IMPORTANCE_LOW)
        )
        val openApp = PendingIntent.getActivity(
            ctx,
            2002,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, "updates")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("QuietPeriods update available: $tag")
            .setContentText("Open the app, then Preferences, to download the new release from GitHub.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(2001, notification) }
    }

    companion object {
        private const val UNIQUE_NAME = "quietperiods-reconcile"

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
