package pl.btcalert

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ponowne wysłanie stałego powiadomienia przy włączeniu ekranu ([Notifications.statusRefreshDue]). */
class StatusRefreshTest {

    private val now = 50_000_000L // czas od uruchomienia telefonu (ms)

    private fun due(postedAgoMs: Long?) = Notifications.statusRefreshDue(now, postedAgoMs?.let { now - it })

    @Test
    fun refreshesWhenNotPostedInThisProcess() {
        assertTrue(due(null))
    }

    @Test
    fun notMoreOftenThanOnceAnHour() {
        assertFalse(due(0L))
        assertFalse(due(59 * 60_000L + 59_999L))
        assertTrue(due(60 * 60_000L))
        assertTrue(due(8 * 60 * 60_000L)) // cała noc – HyperOS zwija po 6 godzinach
    }

    @Test
    fun postTimeFromTheFutureRefreshes() {
        assertTrue(due(-1L))
    }
}
