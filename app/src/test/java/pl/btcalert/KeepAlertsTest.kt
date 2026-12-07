package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quiet repost of listed alerts between checks of a long interval ([CheckInterval.keepsAlertsListed]). */
class KeepAlertsTest {

    private val hour = 60 * 60_000L

    @Test
    fun repostComesWellBeforeHyperOsFolds() {
        // HyperOS folds 6 h after an update; at least 2 h of margin for its alarm grid and inexact alarms.
        assertEquals(4 * hour, CheckInterval.KEEP_ALERTS_MS)
        assertTrue(6 * hour - CheckInterval.KEEP_ALERTS_MS >= 2 * hour)
    }

    @Test
    fun onlyIntervalsLongerThanTheRepost() {
        val keep = CheckInterval.entries.filter { it.keepsAlertsListed }
        assertEquals(
            listOf(CheckInterval.HOUR_8, CheckInterval.DAY_1, CheckInterval.DAY_3, CheckInterval.WEEK_1),
            keep,
        )
    }

    @Test
    fun notInRealTimeNorUpToFourHours() {
        assertFalse(CheckInterval.LIVE.keepsAlertsListed)
        assertFalse(CheckInterval.MIN_5.keepsAlertsListed)
        assertFalse(CheckInterval.HOUR_2.keepsAlertsListed)
        assertFalse(CheckInterval.HOUR_4.keepsAlertsListed) // checks every 4 h refresh the alerts themselves
    }
}
