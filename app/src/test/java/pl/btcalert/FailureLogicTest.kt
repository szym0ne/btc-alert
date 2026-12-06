package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Failed price checks: when the separate notification comes. */
class FailureLogicTest {

    private val t0 = 1_800_000_000_000L
    private val minute = 60_000L

    private fun failures(vararg minutes: Int, background: Boolean = true) =
        minutes.fold(FailureState()) { s, m -> FailureLogic.failed(s, t0 + m * minute, background) }

    @Test
    fun notifiesAfterThreeFailuresFiveMinutesApart() {
        assertFalse(FailureLogic.shouldNotify(failures(0)))
        assertFalse(FailureLogic.shouldNotify(failures(0, 5)))
        assertTrue(FailureLogic.shouldNotify(failures(0, 5, 10)))
    }

    @Test
    fun oneMinuteIntervalWaitsTenMinutes() {
        assertFalse(FailureLogic.shouldNotify(failures(0, 1, 2)))
        assertFalse(FailureLogic.shouldNotify(failures(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)))
        assertTrue(FailureLogic.shouldNotify(failures(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10)))
    }

    @Test
    fun onceUntilASuccess() {
        val s = failures(0, 5, 10).copy(notified = true)
        assertFalse(FailureLogic.shouldNotify(FailureLogic.failed(s, t0 + 15 * minute, true)))
    }

    @Test
    fun afterTheNotificationFurtherFailuresRefreshIt() {
        assertFalse(FailureLogic.shouldRefresh(failures(0, 5, 10))) // not shown yet – notify, not refresh
        val next = FailureLogic.failed(failures(0, 5, 10).copy(notified = true), t0 + 15 * minute, true)
        assertTrue(FailureLogic.shouldRefresh(next))
        assertEquals(t0, next.firstAt) // "failing since" stays the same
        assertTrue(FailureLogic.shouldRefresh(FailureLogic.failed(next, t0 + 17 * minute, false))) // app opened
    }

    @Test
    fun openingTheAppDoesNotCount() {
        val s = failures(0, 5, 10, background = false)
        assertEquals(FailureState(failedAt = t0 + 10 * minute), s)
        assertFalse(FailureLogic.shouldNotify(s))
    }

    @Test
    fun clockSetBackDoesNotNotify() {
        val s = failures(0, 5).let { FailureLogic.failed(it, t0 - 60 * minute, true) }
        assertFalse(FailureLogic.shouldNotify(s))
    }
}
