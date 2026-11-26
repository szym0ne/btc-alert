package pl.btcalert

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Budzenie aplikacji przez AlarmManager.
 *
 * Zwykłe timery (delay) stoją, gdy telefon głęboko śpi przy wygaszonym ekranie,
 * dlatego okresowe sprawdzenia i strażnik trybu na żywo używają alarmów "WAKEUP",
 * które budzą telefon także w trybie Doze. Dokładne alarmy wymagają uprawnienia
 * „Alarmy i przypomnienia” – bez niego używamy alarmów niedokładnych (Android może je opóźniać).
 */
object AlarmScheduler {
    private const val RC_POLL = 100
    private const val RC_WATCHDOG = 101

    /** Co tyle strażnik sprawdza, czy tryb na żywo działa (i wznawia go, jeśli system go zamknął). */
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

    fun cancelAll(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(pendingIntent(context, AlarmReceiver.ACTION_POLL, RC_POLL))
        am.cancel(pendingIntent(context, AlarmReceiver.ACTION_WATCHDOG, RC_WATCHDOG))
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
                // Uprawnienie cofnięte w międzyczasie – niżej alarm niedokładny.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
    }
}
