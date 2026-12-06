package pl.btcalert

import android.content.Context

/** Failed price checks since the last successful one (stored in [Prefs] to survive the app being killed). */
data class FailureState(
    /** Last failed check of any kind (System.currentTimeMillis); 0 – the last one succeeded. */
    val failedAt: Long = 0L,
    /** First failed background check in a row; 0 – none. */
    val firstAt: Long = 0L,
    /** How many background checks in a row failed. */
    val count: Int = 0,
    /**
     * The "Couldn't check the price" notification was already shown: later failures only update the time of the
     * next attempt in it, and after removal it does not return.
     */
    val notified: Boolean = false,
)

/** Decisions about failed checks – without Android, so that they can be unit tested. */
object FailureLogic {
    const val NOTIFY_COUNT = 3

    /** With "every minute" three attempts take 2 minutes (e.g. an elevator) – hence also at least 10 minutes. */
    const val NOTIFY_AFTER_MS = 10 * 60_000L

    /** [background] – a background check; opening the app and "Refresh now" do not count. */
    fun failed(s: FailureState, now: Long, background: Boolean): FailureState =
        if (!background) s.copy(failedAt = now)
        else s.copy(failedAt = now, firstAt = if (s.firstAt > 0) s.firstAt else now, count = s.count + 1)

    /** Separate notification: after 3 failed background attempts and 10 minutes, once per series. */
    fun shouldNotify(s: FailureState): Boolean =
        !s.notified && s.count >= NOTIFY_COUNT && s.failedAt - s.firstAt >= NOTIFY_AFTER_MS

    /** After the notification: each further failure (also when opening the app) updates its "next attempt". */
    fun shouldRefresh(s: FailureState): Boolean = s.notified
}

/**
 * Records check results in periodic modes and shows the error: on the main screen and in the ongoing
 * notification. When the ongoing notification is off – a note in the listed alert and a separate silent
 * notification after a series of failed attempts.
 */
object CheckFailures {

    @Synchronized
    fun onSuccess(context: Context) {
        val prefs = Prefs(context)
        if (prefs.failures == FailureState()) return
        clear(context)
        Notifications.markAlerts(context, null)
    }

    /** Settings changed or monitoring stopped – no trace of previous errors. */
    @Synchronized
    fun clear(context: Context) {
        Prefs(context).failures = FailureState()
        PriceState.setFailedAt(0L)
        Notifications.cancelCheckFailed(context)
    }

    /** Called after the next attempt is scheduled, to show its time. */
    @Synchronized
    fun onFailure(context: Context, background: Boolean) {
        val prefs = Prefs(context)
        if (!prefs.monitoring || prefs.checkInterval.isLive) return
        var s = FailureLogic.failed(prefs.failures, System.currentTimeMillis(), background)
        if (!prefs.statusNotificationEnabled) {
            Notifications.markAlerts(context, s.failedAt)
            if (FailureLogic.shouldNotify(s)) {
                if (Notifications.checkFailed(context, s)) s = s.copy(notified = true)
            } else if (FailureLogic.shouldRefresh(s)) {
                Notifications.refreshCheckFailed(context, s) // new "next attempt" – only if still on the list
            }
        }
        prefs.failures = s
        PriceState.setFailedAt(s.failedAt)
    }
}
