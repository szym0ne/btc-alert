package pl.btcalert

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Wspólna ścieżka dla każdej nowej ceny (z WebSocketu i z REST):
 * zapis ceny w USD i z par giełdowych → cena w walucie użytkownika (z pary albo przez NBP) →
 * sprawdzenie progów alertów.
 */
object PriceProcessor {

    /** Cały jednorazowy pomiar musi zmieścić się w czasie życia BroadcastReceivera. */
    private const val CHECK_TIMEOUT_MS = 25_000L

    /**
     * [reminders] – czy przy tym sprawdzeniu wolno wysłać kolejny alert („nadal…”) po usunięciu
     * poprzedniego: tak w tle (harmonogram, tryb na żywo) i przy otwarciu aplikacji, nie po
     * „Odśwież teraz” i wyborze waluty.
     * @return cena w walucie użytkownika albo null, gdy nie da się jej ustalić (np. brak kursu NBP).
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
        val fx = NbpRates.current(context)
        val snapshot = PriceState.applyQuote(quote, fx)
        val price = snapshot.priceIn(currency, fx)?.value
        val error = if (price == null && currency != "usd") noPriceMessage(context, currency) else null
        val updated = PriceState.setPrice(price, currency, error)
        if (persist) prefs.saveLastState(updated)
        if (price != null && checkAlerts) AlertChecker.check(context, prefs, price, currency, reminders)
        return price
    }

    /** „Brak kursu NBP…” albo – dla waluty bez przeliczania przez NBP (ARS) – „Brak aktualnej ceny…”. */
    fun noPriceMessage(context: Context, currency: String): String {
        val code = currency.uppercase()
        return if (Currencies.needsNbp(currency)) context.getString(R.string.error_no_fx, code)
        else context.getString(R.string.error_no_price, code)
    }

    /** Jedno sprawdzenie ceny przez REST (tryb okresowy, odświeżenie, zapas). @return true, gdy się udało. */
    suspend fun checkOnce(context: Context, checkAlerts: Boolean, reminders: Boolean): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            val currency = Prefs(context).currency
            if (Currencies.needsNbp(currency)) PriceState.setFx(NbpRates.refreshIfStale(context))
            val quote = PriceSources.fetchRest(listOf(currency))
            val ok = process(context, quote, persist = true, checkAlerts = checkAlerts, reminders = reminders) != null
            if (ok) CheckFailures.onSuccess(context)
            ok
        }
    } catch (e: Exception) {
        // Także TimeoutCancellationException – limit czasu ustawiamy sami.
        PriceState.setError(context.getString(R.string.error_fetch, e.message ?: e.javaClass.simpleName))
        false
    }

    /**
     * Świeże ceny dla walut wybieranych na ekranie (pokazanie ceny i przeliczenie progów min/max),
     * także tych jeszcze niezapisanych. Nie wysyła alertów, gdy monitoring jest wyłączony.
     */
    suspend fun refreshForDisplay(context: Context, currencies: Collection<String>): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            val prefs = Prefs(context)
            val all = (currencies + prefs.currency).distinct()
            if (all.any { Currencies.needsNbp(it) }) PriceState.setFx(NbpRates.refreshIfStale(context))
            val quote = PriceSources.fetchRest(all)
            if (process(context, quote, persist = true, checkAlerts = prefs.monitoring, reminders = false) != null) {
                CheckFailures.onSuccess(context)
            }
            // To też sprawdzenie (z alertami): w trybie okresowym następne liczy się od tej chwili,
            // tak jak po każdym innym – „Ostatnie sprawdzenie” i „następne” w powiadomieniu się zgadzają.
            if (prefs.monitoring && !prefs.checkInterval.isLive) {
                AlarmScheduler.schedulePoll(context, prefs.checkInterval.nextDelayMs())
                Notifications.showStatus(context)
            }
            true
        }
    } catch (e: TimeoutCancellationException) {
        false // za długo – przeliczymy z cen, które już mamy
    } catch (e: CancellationException) {
        throw e // użytkownik wybrał już inną walutę
    } catch (e: Exception) {
        false
    }
}

/**
 * Porównuje cenę z progami i wysyła alerty (decyzje w [AlertLogic]): alert przy przejściu przez
 * próg, „nadal…” po usunięciu alertu, gdy cena wciąż jest poza zakresem, a dla alertu, który
 * jest na liście – „wrócił” po powrocie ceny do zakresu i „znowu…” przy kolejnym przejściu.
 */
object AlertChecker {

    /**
     * Kiedy ostatnio sprawdzanie listy powiadomień pokazało alert danego progu
     * ([SystemClock.elapsedRealtime]); 0 – nie pokazało. W trybie na żywo cena przychodzi co
     * sekundę, więc listę sprawdzamy najwyżej raz na [SHOWN_CACHE_MS].
     */
    private val shownSeenAt = LongArray(AlertSide.entries.size)
    private const val SHOWN_CACHE_MS = 60_000L

    @Synchronized
    fun check(context: Context, prefs: Prefs, price: Double, currency: String, reminders: Boolean) {
        if (!prefs.monitoring) return // np. cena z WebSocketu, która przyszła tuż po zatrzymaniu
        val now = System.currentTimeMillis()
        for (side in AlertSide.entries) {
            val threshold = prefs.threshold(side) ?: continue
            // Najpierw alert sprzed restartu telefonu – decyzja niżej ma widzieć go na liście.
            restoreIfClearedByRestart(context, prefs, side, threshold)
            val old = prefs.alertState(side)
            val d = AlertLogic.step(side, price, threshold, old, reminders, now) { isShown(context, side) }
            if (d.state != old) prefs.setAlertState(side, d.state)
            if (d.post != AlertPost.NONE) {
                if (Notifications.priceAlert(context, side, d, old, price, threshold, currency)) {
                    prefs.setAlertPosted(side, d.post, now)
                    shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    /** Po restarcie telefonu (wywołuje [BootReceiver]): przywraca alerty usunięte razem z restartem. */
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
     * Android po restarcie telefonu usuwa wszystkie powiadomienia. Alert, który był wtedy na liście
     * (nikt nie zgłosił jego usunięcia), wraca po cichu z tą samą treścią – inaczej przy długim
     * interwale zniknąłby do następnego sprawdzenia, choć użytkownik go nie usunął.
     * Zwraca true, gdy to był taki alert (przywrócony albo nadal na liście).
     */
    private fun restoreIfClearedByRestart(context: Context, prefs: Prefs, side: AlertSide, threshold: Double): Boolean {
        val s = prefs.alertState(side)
        val now = System.currentTimeMillis()
        val bootAt = now - SystemClock.elapsedRealtime()
        if (!AlertLogic.clearedByRestart(s, prefs.alertPostedAt(side), bootAt)) return false
        if (Notifications.isAlertShown(context, side)) {
            // Jednak jest na liście (np. zegar przestawiony do przodu) – nie sprawdzamy tego ponownie.
            prefs.setAlertPostedAt(side, now)
            shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
            return true
        }
        val alertPrice = s.alertPrice ?: return false
        val post = AlertLogic.restoredPost(s, prefs.alertLastPost(side))
        val d = AlertDecision(s, post, sound = false)
        // Powiadomienia wyłączone – nic się nie pokaże; zapisujemy dopiero udane przywrócenie, więc
        // alert wróci przy pierwszym sprawdzeniu po ich włączeniu.
        if (!Notifications.priceAlert(context, side, d, AlertState(), alertPrice, threshold, prefs.currency, restore = true)) {
            return true
        }
        prefs.setAlertPosted(side, post, now)
        shownSeenAt[side.ordinal] = SystemClock.elapsedRealtime()
        return true
    }

    /** Alert przesunięty albo usunięty przez „Wyczyść wszystko” (powiadomienie daje wtedy znać). */
    @Synchronized
    fun onRemoved(context: Context, side: AlertSide) {
        shownSeenAt[side.ordinal] = 0L
        val prefs = Prefs(context)
        val s = prefs.alertState(side)
        val updated = AlertLogic.removed(s, System.currentTimeMillis())
        if (updated != s) prefs.setAlertState(side, updated)
    }

    /**
     * Przy otwarciu aplikacji: alert, którego nie ma już na liście, też liczy się jako usunięty.
     * Tak jest po jego dotknięciu – wtedy Android nie daje znać o usunięciu. Wyjątek: alert
     * usunięty przez restart telefonu wraca na listę ([restoreIfClearedByRestart]).
     */
    @Synchronized
    fun noteRemoved(context: Context) {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        for (side in AlertSide.entries) {
            val s = prefs.alertState(side)
            if (s.alertAt == 0L || s.removedAt > 0) continue // nie było alertu albo usunięcie już znamy
            val threshold = prefs.threshold(side)
            if (threshold != null && prefs.monitoring && restoreIfClearedByRestart(context, prefs, side, threshold)) continue
            val shown = Notifications.isAlertShown(context, side)
            shownSeenAt[side.ordinal] = if (shown) SystemClock.elapsedRealtime() else 0L
            if (!shown) prefs.setAlertState(side, AlertLogic.removed(s, now))
        }
    }

    /** Przycisk „Zatrzymaj monitoring” usunął alert. */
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
