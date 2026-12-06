package pl.btcalert

/** The minimum ([LOW]) or maximum ([HIGH]) threshold. Each has its own alert notification. */
enum class AlertSide(val notificationId: Int) {
    LOW(Notifications.ID_ALERT_LOW),
    HIGH(Notifications.ID_ALERT_HIGH),
}

/** Alert state of one threshold (stored in [Prefs]). */
data class AlertState(
    /**
     * true – at the last check the price was in range (or has not been checked yet);
     * false – it was at the threshold or beyond it. Crossing the threshold is a change of this value.
     */
    val inRange: Boolean = true,
    /** Last alert: "dropped…", "still…" or "again…" (System.currentTimeMillis); 0 – none or unknown. */
    val alertAt: Long = 0L,
    /** Price at the last alert – for "back": "Alert at 14:05 (349,120 PLN)…". */
    val alertPrice: Double? = null,
    /** Last alert with sound. */
    val soundAt: Long = 0L,
    /** When the alert left the notification list; 0 – it is on the list or we do not know yet. */
    val removedAt: Long = 0L,
    /** Last return of the price to the range; 0 – none since the thresholds were saved. */
    val returnedAt: Long = 0L,
)

/** What to show in the alert notification. */
enum class AlertPost {
    NONE,

    /** Crossing the threshold: "📉 BTC dropped to your minimum!". */
    ALERT,

    /** Alert removed from the list, price still outside the range: "📉 BTC is still below your minimum". */
    STILL,

    /** Return to the range – changes the alert on the list: "↩️ BTC is back above your minimum". */
    RETURNED,

    /** Crossing again while "back" is still on the list: "📉 BTC dropped to your minimum again!". */
    AGAIN,
}

/** New threshold state, what to show and whether with sound. */
data class AlertDecision(val state: AlertState, val post: AlertPost, val sound: Boolean)

/** Where the price is relative to the thresholds – title of the ongoing notification. */
enum class PriceZone { BELOW, IN_RANGE, ABOVE }

/**
 * Alert decisions – without Android, so that they can be unit tested.
 *
 * No margin since 1.1.5: an event is every crossing of the threshold noticed at
 * a price check. Only time limits prevent a series of sounds: sound at most every 30 minutes,
 * and a new notification at the earliest 15 minutes after the previous one was removed.
 */
object AlertLogic {

    /** New notification at the earliest 30 minutes after the previous alert; same for the "again…" sound. */
    const val REPEAT_MS = 30 * 60_000L

    /** New notification at the earliest 15 minutes after the previous one was removed. */
    const val AFTER_REMOVAL_MS = 15 * 60_000L

    /**
     * Allowance for the time it takes to get the price (up to 25 s): with checks every 5, 10 or 30 minutes
     * the check "30 minutes after the alert" may be a few seconds early – without the allowance the alert
     * would come only at the next one.
     */
    const val TOLERANCE_MS = 60_000L

    /** The price dropped to the minimum or rose to the maximum (is at the threshold or beyond it). */
    fun crossed(side: AlertSide, price: Double, threshold: Double): Boolean =
        if (side == AlertSide.LOW) price <= threshold else price >= threshold

    /**
     * Whether at least [period] has passed since [since] (with [TOLERANCE_MS] allowance). No time (0) or
     * a time "in the future" (clock set back by the user) does not block anything.
     */
    fun elapsed(now: Long, since: Long, period: Long): Boolean =
        since <= 0 || now - since !in 0 until period - TOLERANCE_MS

    /**
     * "Hide the price between min and max": whether the collapsed ongoing notification shows only the mode,
     * without the price. Only in range – below min, above max and when unknown, the price is visible.
     */
    fun hidesPrice(setting: Boolean, zone: PriceZone?): Boolean = setting && zone == PriceZone.IN_RANGE

    /** Price position relative to the thresholds, straight from the price, like alerts; null – price unknown. */
    fun zone(price: Double?, min: Double?, max: Double?): PriceZone? = when {
        price == null -> null
        min != null && price <= min -> PriceZone.BELOW
        max != null && price >= max -> PriceZone.ABOVE
        else -> PriceZone.IN_RANGE
    }

    /**
     * Title of the price card on the main screen (since 1.1.11): the same state as the ongoing notification's
     * title, from the saved thresholds. Only while monitoring and when the card shows the saved currency –
     * the thresholds are in it. null – the card keeps "Current price".
     */
    fun cardZone(
        monitoring: Boolean,
        shownCurrency: String,
        savedCurrency: String,
        price: Double?,
        min: Double?,
        max: Double?,
    ): PriceZone? = if (!monitoring || shownCurrency != savedCurrency) null else zone(price, min, max)

    /**
     * One price check for one threshold.
     *
     * [reminders] – whether a notification delayed by the limits ("still…") may be sent: yes at
     * background checks (schedule, real time) and when the app is opened, not after "Refresh now"
     * or a currency change (the price is visible then). The first alert, "back" and "again…" come
     * at every check.
     *
     * [shown] – whether this threshold's alert is on the notification list now. Called only when
     * the decision depends on it.
     */
    fun step(
        side: AlertSide,
        price: Double,
        threshold: Double,
        state: AlertState,
        reminders: Boolean,
        now: Long,
        shown: () -> Boolean,
    ): AlertDecision {
        if (!crossed(side, price, threshold)) {
            if (state.inRange) return none(state)
            // Back in range: the alert on the list quietly changes to "back".
            if (shown()) {
                return AlertDecision(state.copy(inRange = true, returnedAt = now), AlertPost.RETURNED, sound = false)
            }
            // The alert is not on the list – from now on we know it was removed (if we did not know before).
            return none(state.copy(inRange = true, returnedAt = now, removedAt = noticedRemoval(state, now)))
        }
        if (state.inRange) {
            // The price has crossed the threshold since the previous check.
            if (state.alertAt == 0L) return alert(state, price, now, AlertPost.ALERT) // the first one or after "Save"
            if (shown()) {
                // "back" is still on the list – it changes to "again…", with sound at most every 30 minutes.
                val sound = elapsed(now, state.soundAt, REPEAT_MS)
                val next = state.copy(
                    inRange = false,
                    alertAt = now,
                    alertPrice = price,
                    soundAt = if (sound) now else state.soundAt,
                )
                return AlertDecision(next, AlertPost.AGAIN, sound)
            }
            // Previous alert removed: a new one right away if the limits allow it. Otherwise it waits (below) –
            // without this a price hovering around the threshold would give a new sound alert right after removal.
            val beyond = state.copy(inRange = false)
            if (mayPostNew(beyond, now)) return alert(beyond, price, now, AlertPost.ALERT)
            return none(beyond.copy(removedAt = if (state.removedAt > 0) state.removedAt else now))
        }
        // The price is still outside the range. Another notification only if the previous one left the list.
        if (!reminders || !elapsed(now, state.alertAt, REPEAT_MS)) return none(state)
        if (shown()) return none(state.copy(removedAt = 0L))
        val noticed = state.copy(removedAt = noticedRemoval(state, now))
        if (!mayPostNew(noticed, now)) return none(noticed)
        // If the price returned to the range after the previous alert, this is a new drop, not "still…".
        val post = if (state.returnedAt > state.alertAt) AlertPost.ALERT else AlertPost.STILL
        return alert(noticed, price, now, post)
    }

    /**
     * Whether the alert disappeared because of a reboot, not the user: Android removes all
     * notifications on reboot. That is the case when the alert was last posted ([postedAt]; 0 – unknown,
     * then the time of the alert or return) before the system started ([bootAt]) and nobody
     * reported its removal. Such an alert comes back quietly with the same text ([restoredPost]).
     */
    fun clearedByRestart(state: AlertState, postedAt: Long, bootAt: Long): Boolean {
        if (state.alertAt <= 0 || state.removedAt != 0L) return false
        val posted = if (postedAt > 0) postedAt else maxOf(state.alertAt, state.returnedAt)
        return posted < bootAt
    }

    /**
     * What a restored or refreshed alert shows: "back" if the price returned after the last alert,
     * otherwise the same as before (the reboot or this check).
     */
    fun restoredPost(state: AlertState, lastPost: AlertPost?): AlertPost = when {
        state.inRange && state.returnedAt > state.alertAt -> AlertPost.RETURNED
        lastPost == AlertPost.STILL || lastPost == AlertPost.AGAIN -> lastPost
        else -> AlertPost.ALERT
    }

    /** In real time the price comes every second – the alert on the list gets it at most this often. */
    const val REFRESH_MS = 60_000L

    /**
     * Whether alerts on the list should get the price of this check (since 1.1.12): in periodic modes at every
     * check, in real time ([live]) at most once per [REFRESH_MS] since the previous refresh or alert
     * ([refreshedAt], [android.os.SystemClock.elapsedRealtime]; 0 – none yet in this process).
     */
    fun refreshDue(live: Boolean, elapsed: Long, refreshedAt: Long): Boolean =
        !live || refreshedAt <= 0 || elapsed - refreshedAt !in 0 until REFRESH_MS

    /**
     * The alert left the list: swiped away, "Clear all" or tapped. From now on the 15 minutes
     * until this threshold's next notification are counted. The first noticed time counts.
     */
    fun removed(state: AlertState, now: Long): AlertState =
        if (state.alertAt > 0 && state.removedAt == 0L) state.copy(removedAt = now) else state

    /** 30 minutes since the previous alert and 15 minutes since removal (if known) have passed. */
    private fun mayPostNew(state: AlertState, now: Long): Boolean =
        elapsed(now, state.alertAt, REPEAT_MS) &&
            (state.removedAt <= 0 || now - state.removedAt !in 0 until AFTER_REMOVAL_MS)

    /** Removal time: the known one or – if there was an alert and nobody told us – this moment. */
    private fun noticedRemoval(state: AlertState, now: Long): Long =
        if (state.removedAt > 0 || state.alertAt == 0L) state.removedAt else now

    /** New notification – always with sound (the caller checks the limits). */
    private fun alert(state: AlertState, price: Double, now: Long, post: AlertPost) = AlertDecision(
        state.copy(inRange = false, alertAt = now, alertPrice = price, soundAt = now, removedAt = 0L),
        post,
        sound = true,
    )

    private fun none(state: AlertState) = AlertDecision(state, AlertPost.NONE, sound = false)
}
