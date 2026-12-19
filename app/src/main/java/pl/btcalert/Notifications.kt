package pl.btcalert

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicLongArray

object Notifications {
    const val CHANNEL_MONITOR = "monitor"
    const val CHANNEL_ALERT = "price_alert"

    /** Ongoing notification of the real-time mode – belongs to the foreground service. */
    const val ID_LIVE = 1

    /**
     * Ongoing notification of periodic modes – belongs to [StatusService], which only holds it.
     * When Android does not allow starting the service, the same notification is an ordinary one.
     */
    const val ID_PERIODIC = 2

    const val ID_ALERT_LOW = 100
    const val ID_ALERT_HIGH = 101

    /** Silent "Couldn't check the price" – only without the ongoing notification. */
    const val ID_CHECK_FAILED = 102

    /** 0 until 1.1.14. The number is new, because Android keeps the flags of an existing PendingIntent – see [openAppIntent]. */
    private const val RC_OPEN = 3
    private const val RC_STOP = 1
    private const val RC_DISMISSED = 2

    /** Buttons and removal of alerts: + [AlertSide.ordinal], so that minimum and maximum have their own. */
    private const val RC_ALERT_STOP = 10
    private const val RC_ALERT_REMOVED = 20

    /** Creates the channels (or updates their names after a language change). */
    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR, context.getString(R.string.channel_monitor_name), NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_monitor_desc)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERT, context.getString(R.string.channel_alert_name), NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_alert_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
            }
        )
    }

    /** Opens the main screen that is already there, closing the chart above it – never a second copy. */
    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, RC_OPEN,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun receiverIntent(context: Context, action: String, requestCode: Int, side: AlertSide? = null): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action).apply {
                if (side != null) putExtra(AlarmReceiver.EXTRA_SIDE, side.name)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /**
     * Silent ongoing notification – shared by all modes. The title shows the price state:
     * "📉 BTC below your minimum", "📈 BTC above your maximum", and in range "BTC Alert active".
     * With "Hide the price between min and max" the collapsed notification in range shows only the mode
     * ("Every 5 minutes"), and the price only when expanded.
     */
    fun status(context: Context): Notification {
        val prefs = Prefs(context)
        val text = statusText(context)
        val zone = currentZone(context)
        val title = when (zone) {
            PriceZone.BELOW -> R.string.notif_title_below
            PriceZone.ABOVE -> R.string.notif_title_above
            else -> R.string.notif_ongoing_title
        }
        val collapsed = if (AlertLogic.hidesPrice(prefs.hidePriceInRange, zone)) {
            statusMode(context, prefs.checkInterval, PriceState.state.value, prefs.checkOnUnlock)
        } else {
            text.substringBefore('\n')
        }
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(context.getString(title))
            .setContentText(collapsed)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context))
            // Android 14+ allows swiping away any notification – it is shown again right away then.
            .setDeleteIntent(receiverIntent(context, AlarmReceiver.ACTION_STATUS_DISMISSED, RC_DISMISSED))
            .addAction(0, context.getString(R.string.action_stop), receiverIntent(context, AlarmReceiver.ACTION_STOP, RC_STOP))
            .build()
    }

    /**
     * Text of the ongoing notification, e.g.:
     *  BTC: 385,412 PLN · Real time
     *  BTC: 385,412 PLN · Every 5 minutes
     *  Checked 14:05 · next 14:10   (after an error: Checked 14:05 · failed 14:10 · next 14:15)
     *  min 350,000 PLN · max 400,000 PLN
     * Amounts without decimals – easier to read (the main screen shows them in full).
     */
    fun statusText(context: Context): String {
        val prefs = Prefs(context)
        val s = PriceState.state.value
        val locale = context.appLocale()
        val currency = prefs.currency
        val interval = prefs.checkInterval

        val price = currentPrice(prefs, s)
        val priceText = price?.let { formatPrice(it, currency, locale, wholeUnits = true) } ?: "—"
        val mode = statusMode(context, interval, s, prefs.checkOnUnlock)
        val lines = mutableListOf(context.getString(R.string.notif_price_line, priceText, mode))

        if (!interval.isLive) {
            val last = s.updatedAt ?: prefs.lastUpdatedAt.takeIf { it > 0 }
            val next = prefs.nextCheckAt.takeIf { it > 0 }
            val failed = prefs.failures.failedAt.takeIf { it > 0 }
            val parts = listOfNotNull(
                last?.let { context.getString(R.string.notif_last_check, formatTime(it, locale, withSeconds = false)) },
                failed?.let { context.getString(R.string.notif_check_failed, formatTime(it, locale, withSeconds = false)) },
                next?.let { context.getString(R.string.notif_next_check, formatTime(it, locale, withSeconds = false)) },
            )
            lines += if (last == null && failed == null) context.getString(R.string.notif_fetching) else parts.joinToString(" · ")
        }

        val range = listOfNotNull(
            prefs.minPrice?.let { context.getString(R.string.range_min, formatPrice(it, currency, locale, wholeUnits = true)) },
            prefs.maxPrice?.let { context.getString(R.string.range_max, formatPrice(it, currency, locale, wholeUnits = true)) },
        ).joinToString(" · ")
        if (range.isNotEmpty()) lines += range
        return lines.joinToString("\n")
    }

    /**
     * Mode in the ongoing notification: the interval ("Every 5 minutes"), "Real time" or connection state.
     * With "Also check after unlocking" ([unlockCheck]) a padlock is added: "Every hour + 🔓".
     */
    private fun statusMode(context: Context, interval: CheckInterval, s: PriceState.Snapshot, unlockCheck: Boolean): String =
        when {
            !interval.isLive -> context.getString(interval.label) + if (unlockCheck) UNLOCK_MARK else ""
            s.status.state == ConnState.LIVE -> context.getString(R.string.notif_mode_live)
            else -> s.status.label(context) // e.g. "Reconnecting… (attempt 2)"
        }

    /** " + 🔓" (open padlock) – added to the interval when the price is also checked after unlocking. */
    private const val UNLOCK_MARK = " + 🔓"

    /** Price in the saved currency: the current one or from the last check. */
    private fun currentPrice(prefs: Prefs, s: PriceState.Snapshot): Double? = when {
        s.price != null && s.currency == prefs.currency -> s.price
        prefs.lastPriceCurrency == prefs.currency -> prefs.lastPrice
        else -> null
    }

    /** Price position relative to the thresholds – title of the ongoing notification. */
    fun currentZone(context: Context): PriceZone? {
        val prefs = Prefs(context)
        return AlertLogic.zone(currentPrice(prefs, PriceState.state.value), prefs.minPrice, prefs.maxPrice)
    }

    /**
     * The user turned off the ongoing notification and swiped away the real-time one –
     * it is not shown again until monitoring is started anew.
     */
    @Volatile
    var liveDismissed = false

    /**
     * This many ms after unlocking ([android.content.Intent.ACTION_USER_PRESENT]) the services post
     * the ongoing notification again, with unchanged text.
     *
     * HyperOS 3 (Xiaomi) folds older notifications into "unimportant" when the lock screen goes away,
     * including those of services (tested 2026-11-29: tablet unused overnight).
     * Any update after the folding brings the notification back to the list, while one posted before
     * unlocking does not help. 2 s of margin, because folding and `USER_PRESENT` are milliseconds apart
     * and their order may depend on the way of unlocking. Screen Time does the same.
     */
    const val REPOST_AFTER_UNLOCK_MS = 2_000L

    /**
     * Shows / refreshes the ongoing notification for the current mode (or removes it
     * when monitoring is off).
     *
     * In periodic modes [StatusService] takes the notification over (it is started here if not
     * running), so the system does not remove it when it kills the app in the background.
     *
     * Turned off in settings: in periodic modes there is none at all (nor the service). In real time
     * Android requires a notification for a service running in the background – it stays, but does not
     * return after being swiped away. Only the user can minimize it in the channel settings (the system
     * raises the importance of service notifications that the app set to "minimal").
     */
    @SuppressLint("MissingPermission")
    fun showStatus(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.monitoring) {
            cancelStatus(context)
            return
        }
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) {
            StatusService.stop(context) // notifications are not visible anyway
            return
        }
        ensureChannels(context)
        val enabled = prefs.statusNotificationEnabled
        if (prefs.checkInterval.isLive) {
            StatusService.stop(context) // the real-time notification belongs to its own service
            nm.cancel(ID_PERIODIC)
            if (enabled || !liveDismissed) nm.notify(ID_LIVE, status(context))
        } else {
            nm.cancel(ID_LIVE)
            if (enabled) {
                nm.cancel(ID_CHECK_FAILED) // the error is visible in the ongoing notification
                // Current text right away. A running service keeps it as its own (same id).
                nm.notify(ID_PERIODIC, status(context))
                StatusService.ensureStarted(context)
            } else {
                StatusService.stop(context)
                nm.cancel(ID_PERIODIC)
            }
        }
    }

    /** The user swiped away the ongoing notification. */
    fun onStatusDismissed(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.monitoring) return
        if (prefs.statusNotificationEnabled) {
            showStatus(context) // enabled – show it again right away
        } else {
            liveDismissed = true
        }
    }

    fun cancelLive(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_LIVE)
    }

    fun cancelStatus(context: Context) {
        StatusService.stop(context) // a service notification cannot be removed with cancel() alone
        val nm = NotificationManagerCompat.from(context)
        nm.cancel(ID_LIVE)
        nm.cancel(ID_PERIODIC)
    }

    /**
     * Threshold alert – always with the same id, so it replaces the previous one:
     *  📉 BTC dropped to your minimum! · Price: 349,120 PLN (threshold: 350,000 PLN)
     *  📉 BTC is still below your minimum · Price: …       (after the alert was removed)
     *  ↩️ BTC is back above your minimum · Alert at 14:05 (349,120 PLN), back at 14:40
     *  📉 BTC dropped to your minimum again! · Price: … · Earlier: alert at 14:05, back at 14:40
     * Sound according to [AlertDecision.sound]: a new notification always, "back" never, "again…" at most
     * every 30 minutes. Only a notification that is on the list changes without sound
     * (`setOnlyAlertOnce`). Removal from the list is reported by [AlarmReceiver.ACTION_ALERT_REMOVED].
     * Later checks refresh it quietly ([refreshAlert]).
     */
    fun priceAlert(
        context: Context,
        side: AlertSide,
        d: AlertDecision,
        old: AlertState,
        price: Double,
        threshold: Double,
        currency: String,
        restore: Boolean = false,
    ): Boolean {
        // "again…": also the previous alert and return – shows that the price came back in the meantime.
        val earlier = if (d.post == AlertPost.AGAIN && old.alertAt > 0 && old.returnedAt > 0) {
            longArrayOf(old.alertAt, old.returnedAt)
        } else null
        // Restoring after a reboot posts a new notification, so setOnlyAlertOnce does not silence it.
        // Own group without a summary and with GROUP_ALERT_SUMMARY – that is how setSilent() works, only
        // without the common "silent" group, which already holds the ongoing notification.
        val group = if (restore) GROUP_RESTORED + side.name else null
        val posted = postAlert(context, side, d.post, d.state, price, threshold, currency, d.sound, earlier, group)
        if (posted && d.sound && !restore) lastSoundAlertAt = SystemClock.elapsedRealtime()
        return posted
    }

    /**
     * The alert on the list quietly gets the price and time of this check (since 1.1.12). The header shows
     * when the price was last checked, and the time of the alert moves into the text:
     *  📉 BTC dropped to your minimum! · 23:47: 349,120 PLN (threshold: 350,000 PLN) · Now: 344,500 PLN (13:07)
     *  ↩️ BTC is back above your minimum · Alert at 23:47 (349,120 PLN), back at 01:15 · Now: 352,000 PLN (13:07)
     * Until 1.1.11 an alert from the night said "13 h" in the morning, as if the app had done nothing since.
     * Each update also brings back an alert folded by HyperOS 3 ([repostAlert]).
     * [listed] – the alert now on the list: "Earlier: …" of "again…" and the group are taken from it.
     */
    fun refreshAlert(
        context: Context,
        side: AlertSide,
        post: AlertPost,
        s: AlertState,
        threshold: Double,
        currency: String,
        price: Double,
        checkedAt: Long,
        listed: Notification,
    ): Boolean {
        val alertPrice = s.alertPrice ?: return false
        val earlier = listed.extras.getLongArray(EXTRA_EARLIER)?.takeIf { post == AlertPost.AGAIN && it.size == 2 }
        return postAlert(
            context, side, post, s, alertPrice, threshold, currency, sound = false, earlier, listed.group,
            nowPrice = price, checkedAt = checkedAt,
        )
    }

    /**
     * Builds and posts the alert. [price] – the price in the alert line (at the alert), [earlier] – the previous
     * alert and return of "again…", [group] – see [priceAlert]. [nowPrice] and [checkedAt] – a refresh:
     * the header shows [checkedAt], the alert line gets its time and a "Now: …" line is added.
     */
    @SuppressLint("MissingPermission")
    private fun postAlert(
        context: Context,
        side: AlertSide,
        post: AlertPost,
        s: AlertState,
        price: Double,
        threshold: Double,
        currency: String,
        sound: Boolean,
        earlier: LongArray?,
        group: String?,
        nowPrice: Double? = null,
        checkedAt: Long = 0L,
    ): Boolean {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false // nothing would be shown – the caller may try later
        val locale = context.appLocale()
        fun money(v: Double) = formatPrice(v, currency, locale, wholeUnits = true)
        fun time(t: Long) = formatTime(t, locale, withSeconds = false)
        val low = side == AlertSide.LOW
        val title = when (post) {
            AlertPost.STILL -> if (low) R.string.alert_low_still_title else R.string.alert_high_still_title
            AlertPost.RETURNED -> if (low) R.string.alert_low_returned_title else R.string.alert_high_returned_title
            AlertPost.AGAIN -> if (low) R.string.alert_low_again_title else R.string.alert_high_again_title
            else -> if (low) R.string.alert_low_title else R.string.alert_high_title
        }
        val alertPrice = s.alertPrice
        val text = when {
            post == AlertPost.RETURNED && s.alertAt > 0 && alertPrice != null ->
                context.getString(R.string.alert_returned_text, time(s.alertAt), money(alertPrice), time(s.returnedAt))
            nowPrice != null && s.alertAt > 0 ->
                context.getString(R.string.alert_at_text, time(s.alertAt), money(price), money(threshold))
            else -> context.getString(R.string.alert_text, money(price), money(threshold))
        }
        val lines = listOfNotNull(
            text,
            earlier?.let { context.getString(R.string.alert_earlier_text, time(it[0]), time(it[1])) },
            nowPrice?.let { context.getString(R.string.alert_now_text, money(it), time(checkedAt)) },
        )
        val b = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setWhen(
                when {
                    nowPrice != null -> checkedAt
                    post == AlertPost.RETURNED -> s.returnedAt
                    else -> s.alertAt
                }
            )
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setOnlyAlertOnce(!sound)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .setDeleteIntent(receiverIntent(context, AlarmReceiver.ACTION_ALERT_REMOVED, RC_ALERT_REMOVED + side.ordinal, side))
            .addAction(
                0, context.getString(R.string.main_stop),
                receiverIntent(context, AlarmReceiver.ACTION_ALERT_STOP, RC_ALERT_STOP + side.ordinal, side),
            )
        if (lines.size > 1) b.setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
        // Kept in the notification, so that a refresh shows "Earlier: …" again.
        if (earlier != null) b.addExtras(Bundle().apply { putLongArray(EXTRA_EARLIER, earlier) })
        if (group != null) {
            b.setGroup(group)
            b.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        }
        alertPostedAt.set(side.ordinal, System.currentTimeMillis())
        nm.notify(side.notificationId, b.build())
        return true
    }

    /**
     * When the app last posted each alert (System.currentTimeMillis, just before posting; 0 – not yet in this
     * process). For a moment after posting, the list still shows the previous version – [repostAlert] does not
     * post such an older version again over the new one.
     */
    private val alertPostedAt = AtomicLongArray(AlertSide.entries.size)

    /** Previous alert and return of "again…" ([LongArray] of 2) – in the notification's extras. */
    private const val EXTRA_EARLIER = "pl.btcalert.earlier"

    /**
     * When the last alert with sound was posted ([SystemClock.elapsedRealtime]; 0 – none yet in this process).
     * [AlarmReceiver] then keeps the phone awake a little longer, so that HyperOS plays the sound right away.
     */
    @Volatile
    var lastSoundAlertAt = 0L
        private set

    private const val GROUP_RESTORED = "pl.btcalert.restored_"

    /**
     * After unlocking (services) and on app open: listed alerts are posted again quietly, with unchanged text.
     * HyperOS 3 folds older notifications on unlock – alerts too, e.g. from the night – and any update after
     * the folding brings them back ([REPOST_AFTER_UNLOCK_MS]). Without a running service (periodic mode without
     * the ongoing notification) this happens at the next check ([refreshAlert]), when the app is opened and, with
     * a long interval, every 4 hours between checks ([AlarmReceiver.ACTION_KEEP_ALERTS], since 1.1.13).
     */
    fun repostAlertsSilently(context: Context) {
        for ((side, sbn) in listedAlerts(context)) repostAlert(context, side, sbn)
    }

    /**
     * The same alert again – the same object with [Notification.FLAG_ONLY_ALERT_ONCE], so without sound.
     * Not when the app has posted it since this version ([alertPostedAt]) – the newer one brings it back anyway.
     */
    @SuppressLint("MissingPermission")
    fun repostAlert(context: Context, side: AlertSide, sbn: StatusBarNotification) {
        if (sbn.postTime < alertPostedAt.get(side.ordinal)) return
        val n = sbn.notification
        n.flags = n.flags or Notification.FLAG_ONLY_ALERT_ONCE
        alertPostedAt.set(side.ordinal, System.currentTimeMillis())
        context.getSystemService(NotificationManager::class.java).notify(side.notificationId, n)
    }

    /** Alerts on the notification list now, also those folded by HyperOS; empty when the list cannot be read. */
    fun listedAlerts(context: Context): Map<AlertSide, StatusBarNotification> = try {
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .mapNotNull { sbn -> AlertSide.entries.firstOrNull { it.notificationId == sbn.id }?.let { it to sbn } }
            .toMap()
    } catch (e: Exception) {
        emptyMap()
    }

    /**
     * Series of failed checks ([FailureLogic]) without the ongoing notification: a silent notification.
     * @return false when notifications are turned off.
     */
    @SuppressLint("MissingPermission")
    fun checkFailed(context: Context, s: FailureState): Boolean {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        val locale = context.appLocale()
        fun time(t: Long) = formatTime(t, locale, withSeconds = false)
        val text = context.getString(R.string.check_failed_text, time(s.firstAt), time(Prefs(context).nextCheckAt))
        nm.notify(
            ID_CHECK_FAILED,
            NotificationCompat.Builder(context, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_stat_btc)
                .setContentTitle(context.getString(R.string.check_failed_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openAppIntent(context))
                .build()
        )
        return true
    }

    /**
     * Next failure in the series (since 1.1.11): the notification still on the list gets the new time of the
     * next attempt, quietly. Once removed, it does not come back until the next series.
     */
    fun refreshCheckFailed(context: Context, s: FailureState) {
        val shown = try {
            context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == ID_CHECK_FAILED }
        } catch (e: Exception) {
            false
        }
        if (shown) checkFailed(context, s)
    }

    fun cancelCheckFailed(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_CHECK_FAILED)
    }

    /**
     * Without the ongoing notification: quietly adds "Last check failed…" to listed alerts
     * ([failedAt]) or removes the note after a successful check (null).
     */
    @SuppressLint("MissingPermission")
    fun markAlerts(context: Context, failedAt: Long?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val active = try {
            nm.activeNotifications
        } catch (e: Exception) {
            return
        }
        for (sbn in active) {
            if (sbn.id != ID_ALERT_LOW && sbn.id != ID_ALERT_HIGH) continue
            val extras = sbn.notification.extras
            val marked = extras.getCharSequence(EXTRA_BASE_TEXT)
            if (failedAt == null && marked == null) continue
            val base = marked
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: continue
            val b = Notification.Builder.recoverBuilder(context, sbn.notification)
            if (failedAt == null) {
                b.setStyle(Notification.BigTextStyle().bigText(base))
            } else {
                val time = formatTime(failedAt, context.appLocale(), withSeconds = false)
                b.setStyle(Notification.BigTextStyle().bigText("$base\n" + context.getString(R.string.alert_check_failed, time)))
            }
            // The base text goes straight into the built notification: build() puts the recovered extras over
            // the builder's own, so until 1.1.11 removing it from the builder did nothing.
            val n = b.setOnlyAlertOnce(true).build()
            if (failedAt == null) n.extras.remove(EXTRA_BASE_TEXT) else n.extras.putCharSequence(EXTRA_BASE_TEXT, base)
            nm.notify(sbn.tag, sbn.id, n)
        }
    }

    /** Alert text without the note about a failed check. */
    private const val EXTRA_BASE_TEXT = "pl.btcalert.base_text"

    /** Whether this threshold's alert is on the notification list now. */
    fun isAlertShown(context: Context, side: AlertSide): Boolean = try {
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == side.notificationId }
    } catch (e: Exception) {
        true // unknown – safer not to send another alert
    }

    fun cancelAlert(context: Context, side: AlertSide) {
        NotificationManagerCompat.from(context).cancel(side.notificationId)
    }
}
