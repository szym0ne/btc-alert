package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Alerty od 1.1.4 ([AlertLogic]): dźwięki, kolejny alert po usunięciu, „wrócił”, „znowu…” i stan ceny. */
class AlertLogicTest {

    private val min = 350_000.0
    private val max = 400_000.0
    private val t0 = 1_800_000_000_000L
    private val minute = 60_000L

    /** Sprawdzenie ceny dla minimum; [shown] – czy alert jest na liście powiadomień. */
    private fun low(state: AlertState, price: Double, at: Long, shown: Boolean, reminders: Boolean = true) =
        AlertLogic.step(AlertSide.LOW, price, min, state, reminders, at) { shown }

    private fun alerted(at: Long = t0) = low(AlertState(), 349_000.0, at, shown = false).state

    @Test
    fun firstCrossingAlertsWithSound() {
        val d = low(AlertState(), 349_120.0, t0, shown = false)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
        assertEquals(AlertState(armed = false, alertAt = t0, alertPrice = 349_120.0, soundAt = t0), d.state)
    }

    @Test
    fun noNextAlertWhileTheAlertIsOnTheList() {
        val state = alerted()
        val d = low(state, 340_000.0, t0 + 3 * 60 * minute, shown = true)
        assertEquals(AlertPost.NONE, d.post)
        assertEquals(state, d.state)
    }

    @Test
    fun nextAlertAfterRemovalWhenStillOutOfRange() {
        // Alert o 14:00, usunięty o 14:02, sprawdzanie co 5 minut – kolejny o 14:30.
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
        // Na żywo: alert o 8:00, usunięty dopiero o 14:00 – kolejny ok. 14:15, a nie sekundę później.
        val removedAt = t0 + 6 * 60 * minute
        val removed = AlertLogic.removed(alerted(), removedAt)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + 1_000L, shown = false).post)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + 14 * minute, shown = false).post)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, removedAt + 15 * minute, shown = false).post)
    }

    @Test
    fun hourlyChecksBringTheNextAlertAtEveryCheck() {
        // Co godzinę: alert o 14:00 (kilka sekund pobierania ceny), usunięty o 14:10 – kolejny o 15:00.
        val state = alerted(t0 + 5_000L)
        val removed = AlertLogic.removed(state, t0 + 10 * minute)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, t0 + 60 * minute + 1_000L, shown = false).post)
        // Usunięty o 14:55 – o 15:00 minęło dopiero 5 minut od usunięcia, więc kolejny o 16:00.
        val late = AlertLogic.removed(state, t0 + 55 * minute)
        assertEquals(AlertPost.NONE, low(late, 348_000.0, t0 + 60 * minute, shown = false).post)
        assertEquals(AlertPost.STILL, low(late, 348_000.0, t0 + 120 * minute, shown = false).post)
    }

    @Test
    fun unreportedRemovalCountsFromWhenItWasNoticed() {
        // Np. po restarcie telefonu: kwadrans liczy się od sprawdzenia, które zauważyło brak alertu.
        val first = low(alerted(), 348_000.0, t0 + 40 * minute, shown = false)
        assertEquals(AlertPost.NONE, first.post)
        assertEquals(t0 + 40 * minute, first.state.removedAt)
        assertEquals(AlertPost.STILL, low(first.state, 348_000.0, t0 + 55 * minute, shown = false).post)
    }

    @Test
    fun noNextAlertAtOpenOrRefreshChecks() {
        val removed = AlertLogic.removed(alerted(), t0 + minute)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 2 * 60 * minute, shown = false, reminders = false).post)
        // Pierwszy alert przychodzi także przy takim sprawdzeniu.
        assertEquals(AlertPost.ALERT, low(AlertState(), 348_000.0, t0, shown = false, reminders = false).post)
    }

    @Test
    fun dropReturnDropWithoutTouchingTheAlert() {
        val a = low(AlertState(), 349_120.0, t0, shown = false) // 14:05 „spadł” – z dźwiękiem
        assertEquals(AlertPost.ALERT, a.post)
        val band = low(a.state, 351_000.0, t0 + 20 * minute, shown = true) // tylko trochę nad progiem – bez zmian
        assertEquals(AlertPost.NONE, band.post)
        val back = low(band.state, 352_000.0, t0 + 35 * minute, shown = true) // 14:40 „wrócił” – po cichu
        assertEquals(AlertPost.RETURNED, back.post)
        assertFalse(back.sound)
        assertTrue(back.state.armed)
        assertEquals(t0 + 35 * minute, back.state.returnedAt)
        val again = low(back.state, 348_500.0, t0 + 135 * minute, shown = true) // 16:20 „znowu” – ponad 30 minut
        assertEquals(AlertPost.AGAIN, again.post)
        assertTrue(again.sound)
        assertFalse(again.state.armed)
        assertEquals(t0 + 135 * minute, again.state.soundAt)
    }

    @Test
    fun quickSecondDropIsSilent() {
        val a = low(AlertState(), 349_000.0, t0, shown = false)
        val back = low(a.state, 352_000.0, t0 + 10 * minute, shown = true)
        val again = low(back.state, 349_500.0, t0 + 25 * minute, shown = true) // 25 minut po dźwięku
        assertEquals(AlertPost.AGAIN, again.post)
        assertFalse(again.sound)
        assertEquals(t0, again.state.soundAt)
        // Kolejny powrót i spadek ponad 30 minut po ostatnim dźwięku – znowu z dźwiękiem.
        val back2 = low(again.state, 352_500.0, t0 + 35 * minute, shown = true)
        assertTrue(low(back2.state, 349_000.0, t0 + 45 * minute, shown = true).sound)
    }

    @Test
    fun removedReturnedAlertMeansANewAlertNextTime() {
        val a = low(AlertState(), 349_000.0, t0, shown = false)
        val back = low(a.state, 352_000.0, t0 + 10 * minute, shown = false) // usunięty – nie ma czego zmieniać
        assertEquals(AlertPost.NONE, back.post)
        assertTrue(back.state.armed)
        val next = low(back.state, 349_000.0, t0 + 15 * minute, shown = false)
        assertEquals(AlertPost.ALERT, next.post)
        assertTrue(next.sound)
    }

    @Test
    fun afterSavingTheOldAlertIsReplacedByANewOne() {
        // Po „Zapisz” stan jest od nowa (bez powrotu), więc stary alert z listy zastępuje nowy, z dźwiękiem.
        val d = low(AlertState(), 349_000.0, t0, shown = true)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
    }

    @Test
    fun listIsCheckedOnlyWhenNeeded() {
        var asked = 0
        val state = AlertState(armed = false, alertAt = t0)
        AlertLogic.step(AlertSide.LOW, 348_000.0, min, state, true, t0 + 10 * minute) { asked++; true }
        AlertLogic.step(AlertSide.LOW, 351_000.0, min, state, true, t0 + 40 * minute) { asked++; true }
        AlertLogic.step(AlertSide.LOW, 349_000.0, min, AlertState(), true, t0) { asked++; true }
        assertEquals(0, asked)
    }

    @Test
    fun maximumMirrorsMinimum() {
        fun high(state: AlertState, price: Double, at: Long, shown: Boolean) =
            AlertLogic.step(AlertSide.HIGH, price, max, state, true, at) { shown }
        assertEquals(AlertPost.NONE, high(AlertState(), 399_000.0, t0, shown = false).post)
        val a = high(AlertState(), 400_000.0, t0, shown = false)
        assertEquals(AlertPost.ALERT, a.post)
        assertEquals(AlertPost.NONE, high(a.state, 398_500.0, t0 + minute, shown = true).post) // pod progiem, nad 398 000
        assertEquals(AlertPost.RETURNED, high(a.state, 397_900.0, t0 + 2 * minute, shown = true).post)
        assertEquals(398_000.0, AlertLogic.rearmLevel(AlertSide.HIGH, max), 1e-6)
        assertEquals(351_750.0, AlertLogic.rearmLevel(AlertSide.LOW, min), 1e-6)
    }

    @Test
    fun elapsedHasToleranceAndIgnoresClockChanges() {
        assertTrue(AlertLogic.elapsed(t0, 0L, AlertLogic.REPEAT_MS))
        assertFalse(AlertLogic.elapsed(t0 + 28 * minute + 59_999L, t0, AlertLogic.REPEAT_MS))
        assertTrue(AlertLogic.elapsed(t0 + 29 * minute, t0, AlertLogic.REPEAT_MS))
        assertTrue(AlertLogic.elapsed(t0 - minute, t0, AlertLogic.REPEAT_MS)) // zegar cofnięty
    }

    @Test
    fun removalCountsOnlyWhileOutOfRange() {
        assertEquals(AlertState(), AlertLogic.removed(AlertState(), t0))
        val state = AlertState(armed = false, alertAt = t0)
        assertEquals(t0 + minute, AlertLogic.removed(state, t0 + minute).removedAt)
        val known = state.copy(removedAt = t0 + minute)
        assertEquals(known, AlertLogic.removed(known, t0 + 5 * minute)) // pierwszy czas zostaje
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
}
