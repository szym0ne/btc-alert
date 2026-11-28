package pl.btcalert

import android.content.Context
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

    /** @return cena w walucie użytkownika albo null, gdy nie da się jej ustalić (np. brak kursu NBP). */
    fun process(context: Context, quote: PriceSources.Quote, persist: Boolean, checkAlerts: Boolean): Double? {
        val prefs = Prefs(context)
        val currency = prefs.currency
        val fx = NbpRates.current(context)
        val snapshot = PriceState.applyQuote(quote, fx)
        val price = snapshot.priceIn(currency, fx)?.value
        val error = if (price == null && currency != "usd") noPriceMessage(context, currency) else null
        val updated = PriceState.setPrice(price, currency, error)
        if (persist) prefs.saveLastState(updated)
        if (price != null && checkAlerts) AlertChecker.check(context, prefs, price, currency)
        return price
    }

    /** „Brak kursu NBP…” albo – dla waluty bez przeliczania przez NBP (ARS) – „Brak aktualnej ceny…”. */
    fun noPriceMessage(context: Context, currency: String): String {
        val code = currency.uppercase()
        return if (Currencies.needsNbp(currency)) context.getString(R.string.error_no_fx, code)
        else context.getString(R.string.error_no_price, code)
    }

    /** Jedno sprawdzenie ceny przez REST (tryb okresowy, odświeżenie, zapas). @return true, gdy się udało. */
    suspend fun checkOnce(context: Context, checkAlerts: Boolean): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            val currency = Prefs(context).currency
            if (Currencies.needsNbp(currency)) PriceState.setFx(NbpRates.refreshIfStale(context))
            val quote = PriceSources.fetchRest(listOf(currency))
            process(context, quote, persist = true, checkAlerts = checkAlerts) != null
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
            process(context, quote, persist = true, checkAlerts = prefs.monitoring)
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

/** Porównuje cenę z progami i wysyła alert (jednorazowo, z histerezą). */
object AlertChecker {

    /** 0,5% – zapobiega serii alertów, gdy cena oscyluje wokół progu. */
    private const val HYSTERESIS = 0.005

    @Synchronized
    fun check(context: Context, prefs: Prefs, price: Double, currency: String) {
        val locale = context.appLocale()
        prefs.minPrice?.let { min ->
            if (price <= min) {
                if (prefs.lowArmed) {
                    Notifications.alert(
                        context, Notifications.ID_ALERT_LOW,
                        context.getString(R.string.alert_low_title),
                        context.getString(
                            R.string.alert_text,
                            formatPrice(price, currency, locale, wholeUnits = true),
                            formatPrice(min, currency, locale, wholeUnits = true),
                        ),
                    )
                    prefs.lowArmed = false
                }
            } else if (price > min * (1 + HYSTERESIS)) {
                prefs.lowArmed = true // cena wróciła powyżej progu – alert znowu aktywny
            }
        }
        prefs.maxPrice?.let { max ->
            if (price >= max) {
                if (prefs.highArmed) {
                    Notifications.alert(
                        context, Notifications.ID_ALERT_HIGH,
                        context.getString(R.string.alert_high_title),
                        context.getString(
                            R.string.alert_text,
                            formatPrice(price, currency, locale, wholeUnits = true),
                            formatPrice(max, currency, locale, wholeUnits = true),
                        ),
                    )
                    prefs.highArmed = false
                }
            } else if (price < max * (1 - HYSTERESIS)) {
                prefs.highArmed = true
            }
        }
    }
}
