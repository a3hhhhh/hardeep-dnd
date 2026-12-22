package com.autodnd.app.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.autodnd.app.data.AppState
import com.autodnd.app.data.ScheduleEngine
import com.autodnd.app.data.TimetableRepository
import com.autodnd.app.dnd.DndController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * One-alarm-at-a-time scheduling: compute the next moment the desired state
 * changes (class/session start or end) and arm a single exact alarm for it.
 * When it fires we apply the new state and arm the following one.
 * This avoids dozens of stale alarms and respects allow-while-idle quotas.
 */
object AlarmScheduler {

    private const val REQUEST_CODE = 1001
    private const val ACTION_FIRE = "com.autodnd.app.ACTION_SCHEDULE_FIRE"

    private fun pendingIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx,
            REQUEST_CODE,
            Intent(ACTION_FIRE).setPackage(ctx.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Recompute + arm (or cancel) the next alarm from the given state. */
    fun reschedule(ctx: Context, state: AppState) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(ctx)
        val next = ScheduleEngine.nextTransition(state, LocalDateTime.now())
        if (next == null) {
            am.cancel(pi)
            return
        }
        val triggerMs = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                // Fallback: never *early*, possibly a few minutes late in Doze.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }.onFailure {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
        }
    }

    /**
     * Full reconcile used by receivers/worker/app edits:
     * drop expired temp sessions, apply desired DND state, then arm the next
     * alarm. Idempotent — safe to call often.
     */
    suspend fun reconcile(ctx: Context) {
        val repo = TimetableRepository.get(ctx)
        var state = repo.current()
        val nowMs = System.currentTimeMillis()
        val cleanedTemp = state.temp?.takeIf { it.endEpochMs > nowMs }
        if (cleanedTemp != state.temp) {
            // Single atomic transaction; use its result — no re-read needed.
            state = repo.updateAndGet { s -> s.copy(temp = cleanedTemp) }
        }
        val desired = ScheduleEngine.desiredAt(state, LocalDateTime.now())
        DndController.applyMode(ctx, desired.mode)
        reschedule(ctx, state)
    }

    fun reconcileAsync(ctx: Context) {
        CoroutineScope(Dispatchers.IO).launch { runCatching { reconcile(ctx) } }
    }

    /** Is exact-alarm permission currently granted? (Android 12+; always true below.) */
    fun canScheduleExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }
}

/** Fires at every class/session start and end. Applies state, arms the next one. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AlarmScheduler.reconcile(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Boot / app update / clock changed / exact-alarm permission changed → reconcile + re-arm. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AlarmScheduler.reconcile(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
