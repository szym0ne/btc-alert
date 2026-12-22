package pl.btcalert

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Common path for every new price (from the WebSocket and from REST):
 * save the USD and pair prices → price in the user's currency (from a pair or at the ECB rate) →
 * check the alert thresholds.
 */
object PriceProcessor {

    /** The whole one-off check must fit in the lifetime of a BroadcastReceiver. */
    private const val CHECK_TIMEOUT_MS = 25_000L

    /**
     * [reminders] – whether this check may send another alert ("still…") after the previous one was
     * removed: yes in the background (schedule, real time) and when the app is opened, not after
     * "Refresh now" or a currency change.
     * @return price in the user's currency or null if it cannot be determined (e.g. no ECB rate).
     */
    fun process(
        context: Context,
        quote: PriceSources.Quote,
        persist: Boolean,
        checkAlerts: Boolean,
        reminders: Boolean,
    ): Double? {
        val prefs = Prefs(context)
        val currency = prefs.currency
        val fx = FxRates.current(context)
        val snapshot = PriceState.applyQuote(quote, fx)
        val price = snapshot.priceIn(currency, fx)?.value
        val error = if (price == null && currency != "usd") noPriceMessage(context, currency) else null
        val updated = PriceState.setPrice(price, currency, error)
        if (persist) prefs.saveLastState(updated)
        if (price != null) {
            // A successful check. Notes about failed checks go away before the alerts are checked: for a moment
            // after posting, the notification list still shows the previous version of an alert, so removing
            // a note after the alert's refresh would post its older text over the new one.
            CheckFailures.onSuccess(context)
            if (checkAlerts) AlertChecker.check(context, prefs, price, currency, reminders)
        }
        return price
    }

    /** "No ECB rate…" or – for a currency not converted at the ECB rate (ARS) – "No current price…". */
    fun noPriceMessage(context: Context, currency: String): String {
        val code = currency.uppercase()
        return if (Currencies.needsFx(currency)) context.getString(R.string.error_no_fx, code)
        else context.getString(R.string.error_no_price, code)
    }

    /** One price check through REST (periodic mode, refresh, backup). @return true on success. */
    suspend fun checkOnce(context: Context, checkAlerts: Boolean, reminders: Boolean): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            val currency = Prefs(context).currency
            if (Currencies.needsFx(currency)) PriceState.setFx(FxRates.refreshIfStale(context))
            val quote = PriceSources.fetchRest(listOf(currency))
            process(context, quote, persist = true, checkAlerts = checkAlerts, reminders = reminders) != null
        }
    } catch (e: Exception) {
        // Also TimeoutCancellationException – we set the time limit ourselves.
        PriceState.setError(fetchErrorMessage(context, e))
        false
    }

    /** The error under the price: "No internet…" when no source could be resolved, otherwise the error's own text. */
    fun fetchErrorMessage(context: Context, e: Exception): String =
        if (e is NoInternetException) context.getString(R.string.error_no_internet)
        else context.getString(R.string.error_fetch, e.message ?: e.javaClass.simpleName)

    /**
     * Fresh prices for currencies picked on screen (showing the price and converting min/max),
     * including ones not saved yet. Sends no alerts when monitoring is off.
     */
    suspend fun refreshForDisplay(context: Context, currencies: Collection<String>): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            val prefs = Prefs(context)
            val all = (currencies + prefs.currency).distinct()
            if (all.any { Currencies.needsFx(it) }) PriceState.setFx(FxRates.refreshIfStale(context))
            val quote = PriceSources.fetchRest(all)
            process(context, quote, persist = true, checkAlerts = prefs.monitoring, reminders = false)
            // This is a check too (with alerts): in periodic mode the next one counts from now,
            // as after any other – the last check and "next" in the notification match.
            if (prefs.monitoring && !prefs.checkInterval.isLive) {
                AlarmScheduler.schedulePoll(context, prefs.checkInterval.nextDelayMs())
                Notifications.showStatus(context)
            }
            true
        }
    } catch (e: TimeoutCancellationException) {
        false // took too long – convert from the prices we already have
    } catch (e: CancellationException) {
        throw e // the user has already picked another currency
    } catch (e: Exception) {
        false
    }
}

/**
 * Compares the price with the thresholds and sends alerts (decisions in [AlertLogic]): an alert on
 * crossing, "still…" after the alert was removed and the price is still outside the range, and for
 * an alert on the list – "back" when the price returns to the range and "again…" on another crossing.
 */
object AlertChecker {

    /**
     * When checking the notification list last showed the threshold's alert
     * ([SystemClock.elapsedRealtime]); 0 – it did not. In real time the price comes every
     * second, so the list is checked at most once per [SHOWN_CACHE_MS].
     */
    private val shownSeenAt = LongArray(AlertSide.entries.size)
    private const val SHOWN_CACHE_MS = 60_000L

    /** Last refresh of the listed alerts or last alert ([SystemClock.elapsedRealtime]) – see [AlertLogic.refreshDue]. */
    private var refreshedAt = 0L

    @Synchronized
    fun check(context: Context, prefs: Prefs, price: Double, currency: String, reminders: Boolean) {
        if (!prefs.monitoring) return // e.g. a WebSocket price that arrived right after stopping
        val now = System.currentTimeMillis()
        val posted = BooleanArray(AlertSide.entries.size)
        for (side in AlertSide.entries) {
            val threshold = prefs.threshold(side) ?: continue
            // First the alert from before a reboot – the decision below should see it on the list.
            restoreIfClearedByRestart(context, prefs, side, threshold)
            val old = prefs.alertState(side)
            val d = AlertLogic.step(side, price, threshold, old, reminders, now) { isShown(context, side) }
            if (d.state != old) prefs.setAlertState(side, d.state)
            if (d.post != AlertPost.NONE) {
                if (Notifications.priceAlert(context, side, d, old, price, threshold, currency)) {
                    prefs.setAlertPosted(side, d.post, now)
                    shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
                    posted[side.ordinal] = true
                }
            }
        }
        refreshListed(context, prefs, price, currency, now, posted)
        // Long interval: the next quiet repost 4 h after this check (also when the app was opened).
        if (prefs.checkInterval.keepsAlertsListed &&
            (posted.any { it } || Notifications.listedAlerts(context).isNotEmpty())
        ) {
            AlarmScheduler.scheduleKeepAlerts(context)
        }
    }

    /**
     * Alerts on the list quietly get the price and time of this check ([Notifications.refreshAlert]), which also
     * brings back an alert folded by HyperOS 3. Not the alert posted at this check: HyperOS plays its sound only
     * once the notification view is ready, and an update right after it could swallow the sound. An alert that
     * does not match the saved state (e.g. from before "Save") is only posted again, unchanged.
     */
    private fun refreshListed(context: Context, prefs: Prefs, price: Double, currency: String, now: Long, posted: BooleanArray) {
        val elapsed = SystemClock.elapsedRealtime()
        val due = AlertLogic.refreshDue(prefs.checkInterval.isLive, elapsed, refreshedAt)
        if (due || posted.any { it }) refreshedAt = elapsed
        if (!due) return
        for ((side, listed) in Notifications.listedAlerts(context)) {
            if (posted[side.ordinal]) continue
            val s = prefs.alertState(side)
            val threshold = prefs.threshold(side)
            val refreshed = threshold != null && s.alertAt > 0 && Notifications.refreshAlert(
                context, side, AlertLogic.restoredPost(s, prefs.alertLastPost(side)), s, threshold, currency, price, now,
                listed.notification,
            )
            if (!refreshed) Notifications.repostAlert(context, side, listed)
            shownSeenAt[side.ordinal] = elapsed
        }
    }

    /** After a reboot (called by [BootReceiver]): restores alerts removed by the reboot. */
    @Synchronized
    fun restoreAfterRestart(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.monitoring) return
        for (side in AlertSide.entries) {
            val threshold = prefs.threshold(side) ?: continue
            restoreIfClearedByRestart(context, prefs, side, threshold)
        }
    }

    /**
     * Android removes all notifications on reboot. An alert that was on the list then
     * (nobody reported its removal) comes back quietly with the same text – otherwise with a long
     * interval it would vanish until the next check although the user did not remove it.
     * Returns true if it was such an alert (restored or still on the list).
     */
    private fun restoreIfClearedByRestart(context: Context, prefs: Prefs, side: AlertSide, threshold: Double): Boolean {
        val s = prefs.alertState(side)
        val now = System.currentTimeMillis()
        val bootAt = now - SystemClock.elapsedRealtime()
        if (!AlertLogic.clearedByRestart(s, prefs.alertPostedAt(side), bootAt)) return false
        if (Notifications.isAlertShown(context, side)) {
            // It is on the list after all (e.g. the clock was moved forward) – do not check this again.
            prefs.setAlertPostedAt(side, now)
            shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
            return true
        }
        val alertPrice = s.alertPrice ?: return false
        val post = AlertLogic.restoredPost(s, prefs.alertLastPost(side))
        val d = AlertDecision(s, post, sound = false)
        // Notifications are off – nothing would be shown; only a successful restore is recorded, so
        // the alert comes back at the first check after they are turned on.
        if (!Notifications.priceAlert(context, side, d, AlertState(), alertPrice, threshold, prefs.currency, restore = true)) {
            return true
        }
        prefs.setAlertPosted(side, post, now)
        shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
        return true
    }

    /** Alert swiped away or removed by "Clear all" (the notification reports it then). */
    @Synchronized
    fun onRemoved(context: Context, side: AlertSide) {
        shownSeenAt[side.ordinal] = 0L
        val prefs = Prefs(context)
        val s = prefs.alertState(side)
        val updated = AlertLogic.removed(s, System.currentTimeMillis())
        if (updated != s) prefs.setAlertState(side, updated)
    }

    /**
     * On app open: an alert no longer on the list counts as removed too.
     * That happens after tapping it – Android does not report the removal then. Exception: an alert
     * removed by a reboot returns to the list ([restoreIfClearedByRestart]).
     */
    @Synchronized
    fun noteRemoved(context: Context) {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        for (side in AlertSide.entries) {
            val s = prefs.alertState(side)
            if (s.alertAt == 0L || s.removedAt > 0) continue // there was no alert or its removal is already known
            val threshold = prefs.threshold(side)
            if (threshold != null && prefs.monitoring && restoreIfClearedByRestart(context, prefs, side, threshold)) continue
            val shown = Notifications.isAlertShown(context, side)
            shownSeenAt[side.ordinal] = if (shown) SystemClock.elapsedRealtime() else 0L
            if (!shown) prefs.setAlertState(side, AlertLogic.removed(s, now))
        }
    }

    /**
     * "Save": the alerts of the previous thresholds leave the list (since 1.2.5), [apply] writes the new thresholds and
     * settings, and both alerts start anew. Under the lock of [check]: a check in between could post an alert for the
     * old thresholds that nothing would remove, or the removal could take away its fresh alert for the new ones.
     */
    @Synchronized
    fun save(context: Context, prefs: Prefs, apply: () -> Unit) {
        for (side in AlertSide.entries) Notifications.cancelAlert(context, side)
        apply()
        prefs.resetAlerts()
    }

    /** The "Stop monitoring" button removed the alert. */
    @Synchronized
    fun onCancelled(side: AlertSide) {
        shownSeenAt[side.ordinal] = 0L
    }

    private fun isShown(context: Context, side: AlertSide): Boolean {
        val elapsed = SystemClock.elapsedRealtime()
        val seen = shownSeenAt[side.ordinal]
        if (seen > 0 && elapsed - seen in 0 until SHOWN_CACHE_MS) return true
        val shown = Notifications.isAlertShown(context, side)
        shownSeenAt[side.ordinal] = if (shown) elapsed else 0L
        return shown
    }
}
