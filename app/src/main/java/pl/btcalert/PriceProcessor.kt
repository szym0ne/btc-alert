package pl.btcalert

import android.content.Context
import kotlinx.coroutines.withTimeout

/**
 * Wspólna ścieżka dla każdej nowej ceny (z WebSocketu i z REST):
 * zapis ceny w USD / EUR → cena w walucie użytkownika (EUR z BTC/EUR, PLN przez NBP) →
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
        val error = if (price == null && currency != "usd") {
            context.getString(R.string.error_no_fx, currency.uppercase())
        } else null
        val updated = PriceState.setPrice(price, currency, error)
        if (persist) prefs.saveLastState(updated)
        if (price != null && checkAlerts) AlertChecker.check(context, prefs, price, currency)
        return price
    }

    /** Jedno sprawdzenie ceny przez REST (tryb okresowy, odświeżenie ręczne, zapas). @return true, gdy się udało. */
    suspend fun checkOnce(context: Context, checkAlerts: Boolean): Boolean = try {
        withTimeout(CHECK_TIMEOUT_MS) {
            if (Prefs(context).currency != "usd") {
                PriceState.setFx(NbpRates.refreshIfStale(context))
            }
            val quote = PriceSources.fetchRest()
            process(context, quote, persist = true, checkAlerts = checkAlerts) != null
        }
    } catch (e: Exception) {
        // Także TimeoutCancellationException – limit czasu ustawiamy sami.
        PriceState.setError(context.getString(R.string.error_fetch, e.message ?: e.javaClass.simpleName))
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
                            formatPrice(price, currency, locale), formatPrice(min, currency, locale),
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
                            formatPrice(price, currency, locale), formatPrice(max, currency, locale),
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
