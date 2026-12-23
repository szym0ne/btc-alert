package pl.btcalert

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log

/** The single place that turns monitoring on / off according to the chosen frequency. */
object MonitorController {
    private const val TAG = "MonitorController"

    /** Starts (or switches) monitoring according to current settings. Called after "Save", after a reboot etc. */
    fun start(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        prefs.monitoring = true
        PriceState.setMonitoring(true)
        AlarmScheduler.cancelAll(app)
        Notifications.liveDismissed = false
        CheckFailures.clear(app)

        val interval = prefs.checkInterval
        if (interval.isLive) {
            AlarmScheduler.scheduleWatchdog(app)
            Notifications.showStatus(app) // ongoing notification right away; the service takes it over when it starts
            try {
                PriceMonitorService.start(app, PriceMonitorService.ACTION_SETTINGS_CHANGED)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start live service now, the watchdog alarm will retry", e)
            }
        } else {
            PriceMonitorService.stop(app)
            PriceState.setStatus(LiveStatus(ConnState.POLLING))
            AlarmScheduler.schedulePoll(app, interval.nextDelayMs())
            Notifications.showStatus(app) // ongoing notification in periodic mode too
            // First check right away, the following ones on schedule.
            app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_POLL))
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        Prefs(app).monitoring = false
        AlarmScheduler.cancelAll(app)
        PriceMonitorService.stop(app)
        Notifications.cancelStatus(app)
        CheckFailures.clear(app)
        PriceState.setMonitoring(false)
        PriceState.setStatus(LiveStatus(ConnState.STOPPED))
    }

    /** After a reboot, an app update or granting the alarm permission. */
    fun restoreIfEnabled(context: Context) {
        if (Prefs(context).monitoring) start(context)
    }

    /** Full restart (e.g. after a language change – new service = new notification texts). */
    fun restart(context: Context) {
        val app = context.applicationContext
        if (!Prefs(app).monitoring) return
        PriceMonitorService.stop(app)
        start(app)
    }

    /** On app open: make sure monitoring still works (e.g. the system killed the service). */
    fun ensureRunning(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (!prefs.monitoring) return
        if (prefs.checkInterval.isLive) {
            AlarmScheduler.scheduleWatchdog(app)
            try {
                PriceMonitorService.start(app, PriceMonitorService.ACTION_HEALTH_CHECK)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start live service", e)
            }
        } else {
            if (scheduleLost(System.currentTimeMillis(), prefs.nextCheckAt, prefs.checkInterval)) {
                // The scheduled alarm was lost (e.g. the app was force-stopped) – schedule again.
                AlarmScheduler.schedulePoll(app, prefs.checkInterval.nextDelayMs())
            }
            Notifications.showStatus(app) // in case the notification disappeared or the system killed its service
        }
    }

    /** After the ongoing notification is turned on / off in the settings. */
    fun applyStatusNotificationSetting(context: Context) {
        Notifications.liveDismissed = false
        Notifications.showStatus(context.applicationContext)
    }

    /**
     * One-off price check: the "Refresh now" button.
     * In periodic mode the next check counts from now (e.g. 13:45 + 2 h = 15:45),
     * as after every check.
     */
    fun refreshNow(context: Context) {
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_REFRESH))
    }

    /**
     * A check every time the app is opened or returned to (periodic modes
     * and monitoring off – in real time the service provides the price). May send an overdue "still…"
     * alert, but does not move the next background check (except [openReplacesScheduled]).
     * At most once a minute, see [openRefreshDue] – e.g. rotating the screen or quickly switching apps
     * does not send more requests.
     */
    fun refreshOnOpen(context: Context) {
        if (!autoRefreshDue()) return
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_OPEN_CHECK))
    }

    /**
     * "Also check after unlocking" (periodic modes, called by [StatusService]): a regular
     * check, the same as a scheduled one – including the "still…" reminder – and the next one counts
     * from now. At most once a minute, shared with the check on app open.
     */
    fun checkOnUnlock(context: Context) {
        if (!autoRefreshDue()) return
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_UNLOCK_CHECK))
    }

    /** Check on app open or after unlocking – at most once a minute. */
    private fun autoRefreshDue(): Boolean {
        val elapsed = SystemClock.elapsedRealtime()
        val due = openRefreshDue(
            now = System.currentTimeMillis(),
            lastCheckAt = PriceState.state.value.updatedAt,
            elapsed = elapsed,
            lastAttemptElapsed = lastAutoRefresh,
        )
        if (due) lastAutoRefresh = elapsed
        return due
    }

    /**
     * Whether to check the price on app open: not if the last successful check ([lastCheckAt],
     * wall clock) or the previous attempt ([lastAttemptElapsed], time since boot)
     * was less than a minute ago. A clock set back by the user (last check "in
     * the future") does not block the check.
     */
    fun openRefreshDue(now: Long, lastCheckAt: Long?, elapsed: Long, lastAttemptElapsed: Long?): Boolean {
        if (lastCheckAt != null && now - lastCheckAt in 0 until OPEN_REFRESH_EVERY_MS) return false
        if (lastAttemptElapsed != null && elapsed - lastAttemptElapsed in 0 until OPEN_REFRESH_EVERY_MS) return false
        return true
    }

    /**
     * Whether the check on app open replaces the scheduled one (the next then counts from
     * opening): less than 5 minutes left until it. Otherwise opening at 13:30 could show
     * "next 13:32". Not for intervals up to 5 minutes – there every opening would move
     * the schedule. An unknown or overdue check ([nextCheckAt] in the past) is replaced too.
     */
    fun openReplacesScheduled(now: Long, nextCheckAt: Long, interval: CheckInterval): Boolean =
        interval.nextDelayMs() > OPEN_REPLACES_MS && nextCheckAt - now < OPEN_REPLACES_MS

    /**
     * Whether the alarm for the check planned at [nextCheckAt] is lost: that time has passed. Or it is further away than
     * the [interval] (since 1.2.10) – planned while the phone's date was ahead by mistake; if that alarm was lost too,
     * nothing would have been checked until that day.
     */
    fun scheduleLost(now: Long, nextCheckAt: Long, interval: CheckInterval): Boolean =
        nextCheckAt - now !in -STALE_SCHEDULE_MS..interval.nextDelayMs() + STALE_SCHEDULE_MS

    /**
     * When (time since boot) the price was last checked on app open
     * or after unlocking. Shared: unlocking and opening the app right after is one
     * request, not two.
     */
    @Volatile
    private var lastAutoRefresh: Long? = null

    private const val OPEN_REFRESH_EVERY_MS = 60_000L
    private const val OPEN_REPLACES_MS = 5 * 60_000L
    private const val STALE_SCHEDULE_MS = 2 * 60_000L
}
