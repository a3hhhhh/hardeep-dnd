package com.autodnd.app.dnd

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.autodnd.app.data.DndMode

/**
 * Thin wrapper around NotificationManager's Zen (Do Not Disturb) API.
 *
 * NOTE (Android 15+, targetSdk 35+): setInterruptionFilter no longer changes the
 * *global* DND state; it toggles an implicit AutomaticZenRule owned by this app.
 * Turning "off" (FILTER_ALL) removes only our rule — it will not undo DND the
 * user set from Quick Settings or another app. That is by design (AOSP).
 */
object DndController {

    private fun manager(ctx: Context): NotificationManager? =
        ctx.getSystemService(NotificationManager::class.java)

    fun hasAccess(ctx: Context): Boolean =
        manager(ctx)?.isNotificationPolicyAccessGranted == true

    /** Sends the user to the system page where they grant DND access to this app. */
    fun requestAccess(ctx: Context): Boolean = runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    /**
     * Apply a mode. null = back to normal (our rule off).
     * Returns false (without throwing) when permission is missing.
     */
    fun applyMode(ctx: Context, mode: DndMode?): Boolean {
        val nm = manager(ctx) ?: return false
        if (!nm.isNotificationPolicyAccessGranted) return false
        return runCatching {
            nm.setInterruptionFilter(
                when (mode) {
                    DndMode.FULL -> NotificationManager.INTERRUPTION_FILTER_NONE
                    DndMode.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    null -> NotificationManager.INTERRUPTION_FILTER_ALL
                }
            )
            true
        }.getOrDefault(false)
    }

    fun currentFilter(ctx: Context): Int =
        manager(ctx)?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_UNKNOWN

    fun filterLabel(filter: Int): String = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> "Normal (off)"
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Priority only"
        NotificationManager.INTERRUPTION_FILTER_NONE -> "Full DND (silent)"
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms only"
        else -> "Unknown"
    }

    data class ZenRuleInfo(
        val ownerPackage: String,
        val name: String,
        val enabled: Boolean,
        val filterLabel: String,
        val isOurs: Boolean
    )

    data class DndScan(
        val accessGranted: Boolean,
        val currentFilter: Int,
        val currentLabel: String,
        val rules: List<ZenRuleInfo>
    )

    /**
     * Read-only scan of every automatic Zen rule on the device (ours, Quick
     * Settings/manual implicit rules, Samsung Modes, OxygenOS schedules,
     * Bedtime, other apps). We can enumerate them for diagnostics, but the
     * API only lets an app remove/update rules it owns — nobody can cancel
     * another app's/user's rule. Hence: detect + explain, never force-off.
     */
    fun scan(ctx: Context): DndScan {
        val nm = manager(ctx)
        val rules = runCatching {
            nm?.automaticZenRules.orEmpty().values.map { rule ->
                ZenRuleInfo(
                    ownerPackage = rule.owner?.packageName ?: "?",
                    name = rule.name?.takeIf { it.isNotBlank() } ?: "(unnamed rule)",
                    enabled = rule.isEnabled,
                    filterLabel = filterLabel(rule.interruptionFilter),
                    isOurs = rule.owner?.packageName == ctx.packageName
                )
            }
        }.getOrDefault(emptyList())
        val current = currentFilter(ctx)
        return DndScan(
            accessGranted = hasAccess(ctx),
            currentFilter = current,
            currentLabel = filterLabel(current),
            rules = rules.sortedWith(compareBy({ !it.isOurs }, { it.ownerPackage }, { it.name }))
        )
    }
}
