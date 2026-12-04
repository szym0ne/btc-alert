package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Alerty ([AlertLogic]): od 1.1.5 bez marginesu – każde przejście przez próg jest zdarzeniem,
 * a serię dźwięków blokują tylko limity 30 minut i kwadransu po usunięciu.
 */
class AlertLogicTest {

    private val min = 350_000.0
    private val max = 400_000.0
    private val t0 = 1_800_000_000_000L
    private val minute = 60_000L
    private val second = 1_000L

    /** Sprawdzenie ceny dla minimum; [shown] – czy alert jest na liście powiadomień. */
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
        // Zrzut z 29.11.2026: alert przy 58 635 USD, minimum 58 640 USD, chwilę później 58 641 USD.
        val a = AlertLogic.step(AlertSide.LOW, 58_635.0, 58_640.0, AlertState(), true, t0) { false }
        val back = AlertLogic.step(AlertSide.LOW, 58_641.0, 58_640.0, a.state, true, t0 + 2 * second) { true }
        assertEquals(AlertPost.RETURNED, back.post)
        assertFalse(back.sound)
        assertTrue(back.state.inRange)
        assertEquals(t0 + 2 * second, back.state.returnedAt)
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
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + second, shown = false).post)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, removedAt + 14 * minute, shown = false).post)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, removedAt + 15 * minute, shown = false).post)
    }

    @Test
    fun hourlyChecksBringTheNextAlertAtEveryCheck() {
        // Co godzinę: alert o 14:00 (kilka sekund pobierania ceny), usunięty o 14:10 – kolejny o 15:00.
        val state = alerted(t0 + 5 * second)
        val removed = AlertLogic.removed(state, t0 + 10 * minute)
        assertEquals(AlertPost.STILL, low(removed, 348_000.0, t0 + 60 * minute + second, shown = false).post)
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
    fun noDelayedAlertAtManualRefresh() {
        val removed = AlertLogic.removed(alerted(), t0 + minute)
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 2 * 60 * minute, shown = false, reminders = false).post)
        // Pierwszy alert przychodzi także przy takim sprawdzeniu.
        assertEquals(AlertPost.ALERT, low(AlertState(), 348_000.0, t0, shown = false, reminders = false).post)
    }

    /**
     * Pixel 6a, 3.12.2026, co 2 h: alert o 9:20, cena cały czas pod minimum, otwarcia o 11:17 i 12:24.
     * Sprawdzenie przy otwarciu przypomina, gdy alert był usunięty – z limitami 30 i 15 minut.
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
        // Niecałe 30 minut po alercie.
        assertEquals(AlertPost.NONE, low(removed, 348_000.0, t0 + 20 * minute, shown = false).post)
        // Usunięty w chwili otwarcia (otwarcie przez dotknięcie alertu).
        val tapped = AlertLogic.removed(alerted(), t0 + 117 * minute)
        assertEquals(AlertPost.NONE, low(tapped, 348_000.0, t0 + 117 * minute, shown = false).post)
        // Nadal na liście.
        assertEquals(AlertPost.NONE, low(alerted(), 348_000.0, t0 + 117 * minute, shown = true).post)
    }

    @Test
    fun dropReturnDropWithoutTouchingTheAlert() {
        val a = low(AlertState(), 349_120.0, t0, shown = false) // 14:05 „spadł” – z dźwiękiem
        assertEquals(AlertPost.ALERT, a.post)
        val back = low(a.state, 350_100.0, t0 + 35 * minute, shown = true) // 14:40 „wrócił” – po cichu
        assertEquals(AlertPost.RETURNED, back.post)
        assertFalse(back.sound)
        assertEquals(t0 + 35 * minute, back.state.returnedAt)
        val again = low(back.state, 348_500.0, t0 + 135 * minute, shown = true) // 16:20 „znowu” – ponad 30 minut
        assertEquals(AlertPost.AGAIN, again.post)
        assertTrue(again.sound)
        assertFalse(again.state.inRange)
        assertEquals(t0 + 135 * minute, again.state.soundAt)
    }

    @Test
    fun hoveringAroundTheThresholdChangesTheListedAlertSilently() {
        // Na żywo cena krąży wokół minimum: alert z listy przełącza się po cichu, dźwięk najwyżej co 30 minut.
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
        // Alert o 14:00, usunięty o 14:40, cena krąży wokół minimum – nowy dopiero kwadrans po usunięciu.
        val removedAt = t0 + 40 * minute
        val removed = AlertLogic.removed(alerted(), removedAt)
        val back = low(removed, 350_010.0, removedAt + second, shown = false)
        assertEquals(AlertPost.NONE, back.post)
        val cross = low(back.state, 349_990.0, removedAt + 2 * second, shown = false)
        assertEquals(AlertPost.NONE, cross.post)
        assertFalse(cross.state.inRange)
        assertEquals(removedAt, cross.state.removedAt)
        assertEquals(AlertPost.NONE, low(cross.state, 349_990.0, removedAt + 14 * minute, shown = false).post)
        // Po kwadransie: cena wracała, więc to nowy spadek, a nie „nadal…”.
        val d = low(cross.state, 349_990.0, removedAt + 15 * minute, shown = false)
        assertEquals(AlertPost.ALERT, d.post)
        assertTrue(d.sound)
    }

    @Test
    fun removedAlertAndQuickSecondDropWaitForThirtyMinutes() {
        val a = low(AlertState(), 349_000.0, t0, shown = false)
        val back = low(a.state, 352_000.0, t0 + 10 * minute, shown = false) // usunięty – nie ma czego zmieniać
        assertEquals(AlertPost.NONE, back.post)
        assertTrue(back.state.inRange)
        assertEquals(t0 + 10 * minute, back.state.removedAt) // brak na liście zauważony przy powrocie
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
        // Po „Zapisz” stan jest od nowa, więc stary alert z listy zastępuje nowy, z dźwiękiem.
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
        assertTrue(AlertLogic.elapsed(t0 - minute, t0, AlertLogic.REPEAT_MS)) // zegar cofnięty
    }

    @Test
    fun removalIsRecordedOnceForAnAlertThatWasSent() {
        assertEquals(AlertState(), AlertLogic.removed(AlertState(), t0)) // alertu jeszcze nie było
        val state = AlertState(inRange = false, alertAt = t0)
        assertEquals(t0 + minute, AlertLogic.removed(state, t0 + minute).removedAt)
        val returned = state.copy(inRange = true, returnedAt = t0 + minute) // usunięte „wrócił”
        assertEquals(t0 + 2 * minute, AlertLogic.removed(returned, t0 + 2 * minute).removedAt)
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

    @Test
    fun alertClearedByRestartComesBack() {
        val bootAt = t0 + 10 * 60 * minute
        val shownBefore = alerted() // alert o t0, na liście, telefon zrestartowany 10 h później
        assertTrue(AlertLogic.clearedByRestart(shownBefore, postedAt = t0, bootAt = bootAt))
        assertTrue(AlertLogic.clearedByRestart(shownBefore, postedAt = 0L, bootAt = bootAt)) // zapis z 1.1.6
        // Usunięty przez użytkownika przed restartem – nie wraca.
        assertFalse(AlertLogic.clearedByRestart(AlertLogic.removed(shownBefore, t0 + minute), t0, bootAt))
        // Wysłany już po uruchomieniu systemu – jest na liście, nic do przywracania.
        assertFalse(AlertLogic.clearedByRestart(shownBefore, postedAt = bootAt + minute, bootAt = bootAt))
        // Alertu nie było (np. po „Zapisz”).
        assertFalse(AlertLogic.clearedByRestart(AlertState(), postedAt = 0L, bootAt = bootAt))
    }

    @Test
    fun restoredAlertShowsWhatWasOnTheList() {
        val alerted = alerted()
        assertEquals(AlertPost.ALERT, AlertLogic.restoredPost(alerted, AlertPost.ALERT))
        assertEquals(AlertPost.STILL, AlertLogic.restoredPost(alerted, AlertPost.STILL))
        assertEquals(AlertPost.AGAIN, AlertLogic.restoredPost(alerted, AlertPost.AGAIN))
        assertEquals(AlertPost.ALERT, AlertLogic.restoredPost(alerted, null)) // zapis z 1.1.6
        val returned = low(alerted, 352_000.0, t0 + 10 * minute, shown = true).state
        assertEquals(AlertPost.RETURNED, AlertLogic.restoredPost(returned, AlertPost.RETURNED))
        assertEquals(AlertPost.RETURNED, AlertLogic.restoredPost(returned, null))
    }

    @Test
    fun hidePriceOnlyBetweenMinAndMax() {
        // „Ukryj cenę między min a max”: zwinięte stałe powiadomienie bez ceny tylko w zakresie.
        assertTrue(AlertLogic.hidesPrice(true, PriceZone.IN_RANGE))
        assertFalse(AlertLogic.hidesPrice(true, PriceZone.BELOW))
        assertFalse(AlertLogic.hidesPrice(true, PriceZone.ABOVE))
        assertFalse(AlertLogic.hidesPrice(true, null)) // ceny jeszcze nie ma
        assertFalse(AlertLogic.hidesPrice(false, PriceZone.IN_RANGE))
    }
}
