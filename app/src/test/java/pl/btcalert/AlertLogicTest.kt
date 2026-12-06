package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Alerts ([AlertLogic]): no margin since 1.1.5 – every threshold crossing is an event,
 * and only the limits of 30 minutes and 15 minutes after removal prevent a series of sounds.
 */
class AlertLogicTest {

    private val min = 350_000.0
    private val max = 400_000.0
    private val t0 = 1_800_000_000_000L
    private val minute = 60_000L
    private val second = 1_000L

    /** A price check for the minimum; [shown] – whether the alert is on the notification list. */
    private fun low(state: AlertState, price: Double, at: Long, shown: Boolean, reminders: Boolean = true) =
        AlertLogic.step(AlertSide.LOW, price, min, state, reminders, at) { shown }

    private fun alerted(at: Long = t0) = low(AlertState(), 349_000.0, at, shown = false).state

    @Test
    fun firstCrossingAlertsWithSound() {
        val d = low(AlertState(), 349_120.0, t0, shown = false)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
        assertEquals(AlertState(inRange = false, alertAt = t0, alertPrice = 349_120.0, soundAt = t0), d.state)
    }

    @Test
    fun thresholdItselfCountsAsCrossed() {
        assertEquals(AlertPost.ALERT, low(AlertState(), 350_000.0, t0, shown = false).post)
        assertEquals(AlertPost.NONE, low(AlertState(), 350_000.01, t0, shown = false).post)
    }

    @Test
    fun noNextAlertWhileTheAlertIsOnTheList() {
        val state = alerted()
        val d = low(state, 340_000.0, t0 + 3 * 60 * minute, shown = true)
        assertEquals(AlertPost.NONE, d.post)
        assertEquals(state, d.state)
    }

    @Test
    fun returnsRightAboveTheMinimum() {
        // Screenshot from 2026-11-29: alert at 58,635 USD, minimum 58,640 USD, a moment later 58,641 USD.
        val a = AlertLogic.step(AlertSide.LOW, 58_635.0, 58_640.0, AlertState(), true, t0) { false }
        val back = AlertLogic.step(AlertSide.LOW, 58_641.0, 58_640.0, a.state, true, t0 + 2 * second) { true }
        assertEquals(AlertPost.RETURNED, back.post)
        assertFalse(back.sound)
        assertTrue(back.state.inRange)
        assertEquals(t0 + 2 * second, back.state.returnedAt)
    }

    @Test
    fun nextAlertAfterRemovalWhenStillOutOfRange() {
        // Alert at 14:00, removed at 14:02, checks every 5 minutes – the next one at 14:30.
        val removed = AlertLogic.removed(alerted(), t0 + 2 * minute)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 25 * minute, shown = false).post)
        val d = low(removed, 348_000.0, t0 + 30 * minute, shown = false)
        assertEquals(AlertPost.STILL, d.post)
        assertTrue(d.sound)
        assertEquals(t0 + 30 * minute, d.state.alertAt)
        assertEquals(0L, d.state.removedAt)
    }

    @Test
    fun notRightAfterRemovingAnOldAlert() {
        // Real time: alert at 8:00, removed only at 14:00 – the next one around 14:15, not a second later.
        val removedAt = t0 + 6 * 60 * minute
        val removed = AlertLogic.removed(alerted(), removedAt)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + second, shown = false).post)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + 14 * minute, shown = false).post)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, removedAt + 15 * minute, shown = false).post)
    }

    @Test
    fun hourlyChecksBringTheNextAlertAtEveryCheck() {
        // Every hour: alert at 14:00 (a few seconds to get the price), removed at 14:10 – next at 15:00.
        val state = alerted(t0 + 5 * second)
        val removed = AlertLogic.removed(state, t0 + 10 * minute)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, t0 + 60 * minute + second, shown = false).post)
        // Removed at 14:55 – at 15:00 only 5 minutes passed since removal, so the next one at 16:00.
        val late = AlertLogic.removed(state, t0 + 55 * minute)
        assertEquals(AlertPost.NONE, low(late, 348_000.0, t0 + 60 * minute, shown = false).post)
        assertEquals(AlertPost.STILL, low(late, 348_000.0, t0 + 120 * minute, shown = false).post)
    }

    @Test
    fun unreportedRemovalCountsFromWhenItWasNoticed() {
        // E.g. after a reboot: the 15 minutes count from the check that noticed the missing alert.
        val first = low(alerted(), 348_000.0, t0 + 40 * minute, shown = false)
        assertEquals(AlertPost.NONE, first.post)
        assertEquals(t0 + 40 * minute, first.state.removedAt)
        assertEquals(AlertPost.STILL, low(first.state, 348_000.0, t0 + 55 * minute, shown = false).post)
    }

    @Test
    fun noDelayedAlertAtManualRefresh() {
        val removed = AlertLogic.removed(alerted(), t0 + minute)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 2 * 60 * minute, shown = false, reminders = false).post)
        // The first alert comes at such a check too.
        assertEquals(AlertPost.ALERT, low(AlertState(), 348_000.0, t0, shown = false, reminders = false).post)
    }

    /**
     * Pixel 6a, 2026-12-03, every 2 h: alert at 9:20, price below minimum all along, opened at 11:17 and 12:24.
     * The check on app open reminds if the alert was removed – with the 30 and 15 minute limits.
     */
    @Test
    fun openingTheAppRemindsWhenThePreviousAlertWasRemoved() {
        val removed = AlertLogic.removed(alerted(), t0 + 10 * minute)
        val at1117 = low(removed, 348_000.0, t0 + 117 * minute, shown = false)
        assertEquals(AlertPost.STILL, at1117.post)
        assertTrue(at1117.sound)
        val removedAgain = AlertLogic.removed(at1117.state, t0 + 118 * minute)
        assertEquals(AlertPost.STILL, low(removedAgain, 347_000.0, t0 + 184 * minute, shown = false).post)
    }

    @Test
    fun openingTheAppKeepsTheLimits() {
        val removed = AlertLogic.removed(alerted(), t0 + minute)
        // Less than 30 minutes after the alert.
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 20 * minute, shown = false).post)
        // Removed at the moment of opening (opened by tapping the alert).
        val tapped = AlertLogic.removed(alerted(), t0 + 117 * minute)
        assertEquals(AlertPost.NONE, low(tapped, 348_000.0, t0 + 117 * minute, shown = false).post)
        // Still on the list.
        assertEquals(AlertPost.NONE, low(alerted(), 348_000.0, t0 + 117 * minute, shown = true).post)
    }

    @Test
    fun dropReturnDropWithoutTouchingTheAlert() {
        val a = low(AlertState(), 349_120.0, t0, shown = false) // 14:05 "dropped" – with sound
        assertEquals(AlertPost.ALERT, a.post)
        val back = low(a.state, 350_100.0, t0 + 35 * minute, shown = true) // 14:40 "back" – silently
        assertEquals(AlertPost.RETURNED, back.post)
        assertFalse(back.sound)
        assertEquals(t0 + 35 * minute, back.state.returnedAt)
        val again = low(back.state, 348_500.0, t0 + 135 * minute, shown = true) // 16:20 "again" – over 30 minutes
        assertEquals(AlertPost.AGAIN, again.post)
        assertTrue(again.sound)
        assertFalse(again.state.inRange)
        assertEquals(t0 + 135 * minute, again.state.soundAt)
    }

    @Test
    fun hoveringAroundTheThresholdChangesTheListedAlertSilently() {
        // In real time the price hovers around the minimum: the listed alert switches silently, sound at most every 30 minutes.
        var s = low(AlertState(), 349_990.0, t0, shown = false).state
        var at = t0
        repeat(10) {
            at += 3 * second
            val back = low(s, 350_010.0, at, shown = true)
            assertEquals(AlertPost.RETURNED, back.post)
            assertFalse(back.sound)
            at += 3 * second
            val again = low(back.state, 349_990.0, at, shown = true)
            assertEquals(AlertPost.AGAIN, again.post)
            assertFalse(again.sound)
            s = again.state
        }
        val back = low(s, 350_010.0, t0 + 31 * minute, shown = true).state
        assertTrue(low(back, 349_990.0, t0 + 31 * minute + 3 * second, shown = true).sound)
    }

    @Test
    fun hoveringAfterRemovalWaitsForTheLimits() {
        // Alert at 14:00, removed at 14:40, price hovers around the minimum – a new one only 15 minutes after removal.
        val removedAt = t0 + 40 * minute
        val removed = AlertLogic.removed(alerted(), removedAt)
        val back = low(removed, 350_010.0, removedAt + second, shown = false)
        assertEquals(AlertPost.NONE, back.post)
        val cross = low(back.state, 349_990.0, removedAt + 2 * second, shown = false)
        assertEquals(AlertPost.NONE, cross.post)
        assertFalse(cross.state.inRange)
        assertEquals(removedAt, cross.state.removedAt)
        assertEquals(AlertPost.NONE, low(cross.state, 349_990.0, removedAt + 14 * minute, shown = false).post)
        // After 15 minutes: the price had returned, so it is a new drop, not "still…".
        val d = low(cross.state, 349_990.0, removedAt + 15 * minute, shown = false)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
    }

    @Test
    fun removedAlertAndQuickSecondDropWaitForThirtyMinutes() {
        val a = low(AlertState(), 349_000.0, t0, shown = false)
        val back = low(a.state, 352_000.0, t0 + 10 * minute, shown = false) // removed – nothing to change
        assertEquals(AlertPost.NONE, back.post)
        assertTrue(back.state.inRange)
        assertEquals(t0 + 10 * minute, back.state.removedAt) // absence from the list noticed at the return
        assertEquals(AlertPost.NONE, low(back.state, 349_000.0, t0 + 15 * minute, shown = false).post)
        val later = low(back.state, 349_000.0, t0 + 15 * minute, shown = false).state
        assertEquals(AlertPost.ALERT, low(later, 349_000.0, t0 + 30 * minute, shown = false).post)
    }

    @Test
    fun newDropLongAfterAReturnAlertsAtOnce() {
        val removed = AlertLogic.removed(alerted(), t0 + 5 * minute)
        val back = low(removed, 352_000.0, t0 + 10 * minute, shown = false).state
        val d = low(back, 349_000.0, t0 + 5 * 60 * minute, shown = false, reminders = false)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
        assertEquals(0L, d.state.removedAt)
    }

    @Test
    fun afterSavingTheOldAlertIsReplacedByANewOne() {
        // After "Save" the state starts anew, so a new alert with sound replaces the old one on the list.
        val d = low(AlertState(), 349_000.0, t0, shown = true)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
    }

    @Test
    fun listIsCheckedOnlyWhenNeeded() {
        var asked = 0
        val alerted = AlertState(inRange = false, alertAt = t0, soundAt = t0)
        AlertLogic.step(AlertSide.LOW, 348_000.0, min, alerted, true, t0 + 10 * minute) { asked++; true }
        AlertLogic.step(AlertSide.LOW, 351_000.0, min, AlertState(), true, t0) { asked++; true }
        AlertLogic.step(AlertSide.LOW, 349_000.0, min, AlertState(), true, t0) { asked++; true }
        assertEquals(0, asked)
    }

    @Test
    fun maximumMirrorsMinimum() {
        fun high(state: AlertState, price: Double, at: Long, shown: Boolean) =
            AlertLogic.step(AlertSide.HIGH, price, max, state, true, at) { shown }
        assertEquals(AlertPost.NONE, high(AlertState(), 399_999.0, t0, shown = false).post)
        val a = high(AlertState(), 400_000.0, t0, shown = false)
        assertEquals(AlertPost.ALERT, a.post)
        assertEquals(AlertPost.NONE, high(a.state, 400_500.0, t0 + minute, shown = true).post)
        val back = high(a.state, 399_990.0, t0 + 2 * minute, shown = true)
        assertEquals(AlertPost.RETURNED, back.post)
        assertEquals(AlertPost.AGAIN, high(back.state, 400_010.0, t0 + 3 * minute, shown = true).post)
    }

    @Test
    fun elapsedHasToleranceAndIgnoresClockChanges() {
        assertTrue(AlertLogic.elapsed(t0, 0L, AlertLogic.REPEAT_MS))
        assertFalse(AlertLogic.elapsed(t0 + 28 * minute + 59_999L, t0, AlertLogic.REPEAT_MS))
        assertTrue(AlertLogic.elapsed(t0 + 29 * minute, t0, AlertLogic.REPEAT_MS))
        assertTrue(AlertLogic.elapsed(t0 - minute, t0, AlertLogic.REPEAT_MS)) // clock set back
    }

    @Test
    fun removalIsRecordedOnceForAnAlertThatWasSent() {
        assertEquals(AlertState(), AlertLogic.removed(AlertState(), t0)) // no alert yet
        val state = AlertState(inRange = false, alertAt = t0)
        assertEquals(t0 + minute, AlertLogic.removed(state, t0 + minute).removedAt)
        val returned = state.copy(inRange = true, returnedAt = t0 + minute) // "back" removed
        assertEquals(t0 + 2 * minute, AlertLogic.removed(returned, t0 + 2 * minute).removedAt)
        val known = state.copy(removedAt = t0 + minute)
        assertEquals(known, AlertLogic.removed(known, t0 + 5 * minute)) // the first time stays
    }

    @Test
    fun zoneForTheOngoingNotificationTitle() {
        assertNull(AlertLogic.zone(null, min, max))
        assertEquals(PriceZone.BELOW, AlertLogic.zone(350_000.0, min, max))
        assertEquals(PriceZone.IN_RANGE, AlertLogic.zone(350_000.01, min, max))
        assertEquals(PriceZone.ABOVE, AlertLogic.zone(400_000.0, min, max))
        assertEquals(PriceZone.IN_RANGE, AlertLogic.zone(300_000.0, null, max))
        assertEquals(PriceZone.IN_RANGE, AlertLogic.zone(500_000.0, min, null))
    }

    @Test
    fun cardZoneOnlyWhileMonitoringInTheSavedCurrency() {
        assertEquals(PriceZone.BELOW, AlertLogic.cardZone(true, "pln", "pln", 350_000.0, min, max))
        assertEquals(PriceZone.ABOVE, AlertLogic.cardZone(true, "pln", "pln", 400_000.0, min, max))
        assertEquals(PriceZone.IN_RANGE, AlertLogic.cardZone(true, "pln", "pln", 375_000.0, min, max))
        assertNull(AlertLogic.cardZone(false, "pln", "pln", 340_000.0, min, max)) // monitoring stopped
        assertNull(AlertLogic.cardZone(true, "eur", "pln", 340_000.0, min, max)) // other currency picked, not saved
        assertNull(AlertLogic.cardZone(true, "pln", "pln", null, min, max)) // no price yet
    }

    @Test
    fun alertClearedByRestartComesBack() {
        val bootAt = t0 + 10 * 60 * minute
        val shownBefore = alerted() // alert at t0, on the list, phone rebooted 10 h later
        assertTrue(AlertLogic.clearedByRestart(shownBefore, postedAt = t0, bootAt = bootAt))
        assertTrue(AlertLogic.clearedByRestart(shownBefore, postedAt = 0L, bootAt = bootAt)) // saved by 1.1.6
        // Removed by the user before the reboot – does not come back.
        assertFalse(AlertLogic.clearedByRestart(AlertLogic.removed(shownBefore, t0 + minute), t0, bootAt))
        // Posted after the system started – it is on the list, nothing to restore.
        assertFalse(AlertLogic.clearedByRestart(shownBefore, postedAt = bootAt + minute, bootAt = bootAt))
        // There was no alert (e.g. after "Save").
        assertFalse(AlertLogic.clearedByRestart(AlertState(), postedAt = 0L, bootAt = bootAt))
    }

    @Test
    fun restoredAlertShowsWhatWasOnTheList() {
        val alerted = alerted()
        assertEquals(AlertPost.ALERT, AlertLogic.restoredPost(alerted, AlertPost.ALERT))
        assertEquals(AlertPost.STILL, AlertLogic.restoredPost(alerted, AlertPost.STILL))
        assertEquals(AlertPost.AGAIN, AlertLogic.restoredPost(alerted, AlertPost.AGAIN))
        assertEquals(AlertPost.ALERT, AlertLogic.restoredPost(alerted, null)) // saved by 1.1.6
        val returned = low(alerted, 352_000.0, t0 + 10 * minute, shown = true).state
        assertEquals(AlertPost.RETURNED, AlertLogic.restoredPost(returned, AlertPost.RETURNED))
        assertEquals(AlertPost.RETURNED, AlertLogic.restoredPost(returned, null))
    }

    @Test
    fun listedAlertGetsThePriceOfEveryPeriodicCheck() {
        // Since 1.1.12 the header of the alert on the list shows the last check, not the alert from hours ago.
        val e0 = 5 * minute
        assertTrue(AlertLogic.refreshDue(live = false, elapsed = e0, refreshedAt = 0L))
        assertTrue(AlertLogic.refreshDue(live = false, elapsed = e0 + second, refreshedAt = e0)) // e.g. "Refresh now"
    }

    @Test
    fun realTimeRefreshesListedAlertAtMostOnceAMinute() {
        val e0 = 5 * minute
        assertTrue(AlertLogic.refreshDue(live = true, elapsed = e0, refreshedAt = 0L)) // first price in this process
        assertFalse(AlertLogic.refreshDue(live = true, elapsed = e0 + second, refreshedAt = e0))
        assertFalse(AlertLogic.refreshDue(live = true, elapsed = e0 + 59 * second, refreshedAt = e0))
        assertTrue(AlertLogic.refreshDue(live = true, elapsed = e0 + minute, refreshedAt = e0))
    }

    @Test
    fun hidePriceOnlyBetweenMinAndMax() {
        // "Hide the price between min and max": collapsed ongoing notification without the price only in range.
        assertTrue(AlertLogic.hidesPrice(true, PriceZone.IN_RANGE))
        assertFalse(AlertLogic.hidesPrice(true, PriceZone.BELOW))
        assertFalse(AlertLogic.hidesPrice(true, PriceZone.ABOVE))
        assertFalse(AlertLogic.hidesPrice(true, null)) // no price yet
        assertFalse(AlertLogic.hidesPrice(false, PriceZone.IN_RANGE))
    }
}
