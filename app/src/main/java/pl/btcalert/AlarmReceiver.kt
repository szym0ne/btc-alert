package pl.btcalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Receives alarms and notification actions: the periodic price check, the real-time watchdog,
 * manual refresh, the check on app open and after unlocking (optional), the "Stop" button and
 * swiping away the ongoing notification, in alerts the "Stop monitoring" button
 * and removal of the alert from the list, and with a long interval the quiet repost of listed alerts.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val side = intent.getStringExtra(EXTRA_SIDE)?.let { name -> AlertSide.entries.firstOrNull { it.name == name } }
        val ctx = AppLanguage.wrap(context.applicationContext)
        val awake = keepAwake(ctx)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val started = SystemClock.elapsedRealtime()
                handle(ctx, action, side)
                // HyperOS plays the alert sound from SystemUI only once the notification view is ready. When the
                // phone falls asleep right after the check, the sound waits for the next wakeup (at night 1.5–4
                // minutes late, Poco X6 and Xiaomi Pad, 4.12.2026). So after an alert with sound, with the screen
                // off, stay awake a bit longer – and in this broadcast, because HyperOS switches off the wake locks
                // of an app that does nothing. The check itself is limited to 25 s, and a background broadcast may
                // take 60 s.
                if (Notifications.lastSoundAlertAt >= started && !screenOn(ctx)) delay(SOUND_WAKE_MS)
            } finally {
                awake?.release()
                pending.finish()
            }
        }
    }

    /**
     * Keeps the phone awake from now until released. The alarm does that too, but with one wake lock shared by the
     * alarms of all apps, and HyperOS switches it off when an app it has frozen is among them: in the night of
     * 19/20.12.2026 a Poco X6 fell asleep 0.2 s after two alerts, and their sounds came 27 and 65 s late.
     */
    private fun keepAwake(context: Context): PowerManager.WakeLock? =
        context.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "btcalert:check")
            ?.apply {
                setReferenceCounted(false) // otherwise releasing it after the time limit is an error on Android 8
                acquire(AWAKE_MAX_MS)
            }

    private fun screenOn(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive ?: false

    private suspend fun handle(ctx: Context, action: String, side: AlertSide?) {
        val prefs = Prefs(ctx)
        val interval = prefs.checkInterval
        when (action) {
            ACTION_POLL -> {
                if (!prefs.monitoring || interval.isLive) return
                poll(ctx, interval, reminders = true)
            }

            ACTION_WATCHDOG -> {
                if (!prefs.monitoring || !interval.isLive) return
                AlarmScheduler.scheduleWatchdog(ctx)
                val started = try {
                    // If the service is running, it checks the connection; if the system killed it, it starts again.
                    PriceMonitorService.start(ctx, PriceMonitorService.ACTION_HEALTH_CHECK)
                    true
                } catch (e: Exception) {
                    false
                }
                // Android did not allow starting the service from the background – at least check the price now.
                if (!started) PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = true)
            }

            // "Refresh now" button: in periodic mode this is a full check,
            // so the next one counts from now (e.g. 13:45 + 2 h = 15:45), as after every check.
            // No follow-up "still…" alert – the price is visible on screen then.
            ACTION_REFRESH -> {
                if (prefs.monitoring && !interval.isLive) poll(ctx, interval, reminders = false)
                else PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring, reminders = false)
            }

            // App opened: a check with alerts and the "still…" reminder, but without touching
            // the schedule – opening the app must not postpone background checks. Exception: less than
            // 5 minutes left until the scheduled check – then this check replaces it.
            ACTION_OPEN_CHECK -> {
                if (prefs.monitoring && !interval.isLive) {
                    if (MonitorController.openReplacesScheduled(System.currentTimeMillis(), prefs.nextCheckAt, interval)) {
                        poll(ctx, interval, reminders = true)
                        return
                    }
                    PriceState.setStatus(LiveStatus(ConnState.POLLING))
                    val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = true)
                    if (!ok) CheckFailures.onFailure(ctx, background = false)
                    Notifications.showStatus(ctx) // new price and check time, "next" unchanged
                } else {
                    PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring, reminders = false)
                }
            }

            // "Also check after unlocking": a regular check, the same as a scheduled one (including
            // "still…"), and the next one counts from now.
            ACTION_UNLOCK_CHECK -> {
                if (!prefs.monitoring || interval.isLive || !prefs.checkOnUnlock) return
                poll(ctx, interval, reminders = true)
            }

            // Long interval (since 1.1.13): listed alerts are posted again quietly, unchanged, so that HyperOS
            // does not fold them before the next check ([CheckInterval.KEEP_ALERTS_MS]). No price check and
            // no change to the schedule. With no alert on the list the chain ends – the next alert starts it.
            ACTION_KEEP_ALERTS -> {
                if (!prefs.monitoring || !interval.keepsAlertsListed) return
                if (Notifications.listedAlerts(ctx).isEmpty()) return
                Notifications.repostAlertsSilently(ctx)
                AlarmScheduler.scheduleKeepAlerts(ctx)
            }

            // "Stop" button in the ongoing notification (works in every mode).
            ACTION_STOP -> MonitorController.stop(ctx)

            // "Stop monitoring" button in an alert – the alert disappears, as after tapping it.
            ACTION_ALERT_STOP -> {
                MonitorController.stop(ctx)
                side?.let {
                    Notifications.cancelAlert(ctx, it)
                    AlertChecker.onCancelled(it)
                }
            }

            // Alert swiped away or removed by "Clear all": the 15 minutes until the next alert
            // start now, if the price is still outside the range.
            ACTION_ALERT_REMOVED -> side?.let { AlertChecker.onRemoved(ctx, it) }

            // The user swiped away the ongoing notification – if it is enabled, show it again right away.
            ACTION_STATUS_DISMISSED -> Notifications.onStatusDismissed(ctx)
        }
    }

    /**
     * Periodic check: schedule the next one from now, get the price, refresh the ongoing notification.
     * [reminders] – whether a follow-up "still…" alert may be sent (not after "Refresh now").
     */
    private suspend fun poll(ctx: Context, interval: CheckInterval, reminders: Boolean) {
        // Schedule the next check first – the chain does not break even on an error.
        AlarmScheduler.schedulePoll(ctx, interval.nextDelayMs())
        // The ongoing notification and its service right away, before asking for the price: an alarm gives
        // the app only a moment to start a service from the background (e.g. when its process was killed).
        Notifications.showStatus(ctx)
        PriceState.setStatus(LiveStatus(ConnState.POLLING))
        val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = reminders)
        if (!ok) {
            // No network / server error – try sooner than after the full interval.
            AlarmScheduler.schedulePoll(ctx, minOf(interval.nextDelayMs(), RETRY_MS))
            // "Refresh now" (no reminders) is not a background check.
            CheckFailures.onFailure(ctx, background = reminders)
        }
        Notifications.showStatus(ctx) // new price, time of this check and of the next one
    }

    companion object {
        const val ACTION_POLL = "pl.btcalert.POLL"
        const val ACTION_WATCHDOG = "pl.btcalert.WATCHDOG"
        const val ACTION_REFRESH = "pl.btcalert.REFRESH"
        const val ACTION_OPEN_CHECK = "pl.btcalert.OPEN_CHECK"
        const val ACTION_UNLOCK_CHECK = "pl.btcalert.UNLOCK_CHECK"
        const val ACTION_STOP = "pl.btcalert.STOP_MONITORING"
        const val ACTION_STATUS_DISMISSED = "pl.btcalert.STATUS_DISMISSED"
        const val ACTION_ALERT_STOP = "pl.btcalert.ALERT_STOP"
        const val ACTION_ALERT_REMOVED = "pl.btcalert.ALERT_REMOVED"
        const val ACTION_KEEP_ALERTS = "pl.btcalert.KEEP_ALERTS"

        /** Which threshold the alert action is about ([AlertSide.name]). */
        const val EXTRA_SIDE = "side"
        private const val RETRY_MS = 5 * 60_000L

        /** After an alert with sound, with the screen off: how long the phone stays awake for the sound (HyperOS). */
        private const val SOUND_WAKE_MS = 5_000L

        /** The wake lock ends by itself after the longest time a background broadcast may take. */
        private const val AWAKE_MAX_MS = 60_000L
    }
}
