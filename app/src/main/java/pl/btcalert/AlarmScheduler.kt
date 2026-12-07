package pl.btcalert

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Waking the app up with AlarmManager.
 *
 * Ordinary timers (delay) stop when the phone is in deep sleep with the screen off,
 * so periodic checks and the real-time watchdog use "WAKEUP" alarms,
 * which wake the phone also in Doze. Exact alarms need the "Alarms & reminders"
 * permission – without it we use inexact alarms (Android may delay them).
 */
object AlarmScheduler {
    private const val RC_POLL = 100
    private const val RC_WATCHDOG = 101
    private const val RC_KEEP_ALERTS = 102

    /** How often the watchdog checks that real-time mode works (and resumes it if the system killed it). */
    private const val WATCHDOG_INTERVAL_MS = 15 * 60_000L

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun schedulePoll(context: Context, delayMs: Long) {
        schedule(context, AlarmReceiver.ACTION_POLL, RC_POLL, delayMs)
        val at = System.currentTimeMillis() + delayMs
        Prefs(context).nextCheckAt = at
        PriceState.setNextCheck(at)
    }

    fun scheduleWatchdog(context: Context) {
        schedule(context, AlarmReceiver.ACTION_WATCHDOG, RC_WATCHDOG, WATCHDOG_INTERVAL_MS)
    }

    /**
     * Quiet repost of the listed alerts [CheckInterval.KEEP_ALERTS_MS] from now (since 1.1.13). Every check
     * and every keep-alive moves it, so it fires only between checks of a long interval.
     */
    fun scheduleKeepAlerts(context: Context) {
        schedule(context, AlarmReceiver.ACTION_KEEP_ALERTS, RC_KEEP_ALERTS, CheckInterval.KEEP_ALERTS_MS)
    }

    fun cancelAll(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(pendingIntent(context, AlarmReceiver.ACTION_POLL, RC_POLL))
        am.cancel(pendingIntent(context, AlarmReceiver.ACTION_WATCHDOG, RC_WATCHDOG))
        am.cancel(pendingIntent(context, AlarmReceiver.ACTION_KEEP_ALERTS, RC_KEEP_ALERTS))
        Prefs(context).nextCheckAt = 0L
        PriceState.setNextCheck(0L)
    }

    private fun pendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    @SuppressLint("ScheduleExactAlarm", "MissingPermission")
    private fun schedule(context: Context, action: String, requestCode: Int, delayMs: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(context, action, requestCode)
        val triggerAt = SystemClock.elapsedRealtime() + delayMs
        if (canScheduleExact(context)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                return
            } catch (e: SecurityException) {
                // Permission revoked in the meantime – fall through to an inexact alarm.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
    }
}
