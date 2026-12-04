package pl.btcalert

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/** Stan połączenia / trybu sprawdzania pokazywany w aplikacji i w powiadomieniu. */
enum class ConnState { STOPPED, CONNECTING, LIVE, RECONNECTING, NO_NETWORK, POLLING }

data class LiveStatus(val state: ConnState, val attempt: Int = 0)

fun LiveStatus.label(context: Context): String = when (state) {
    ConnState.STOPPED -> context.getString(R.string.status_stopped)
    ConnState.CONNECTING -> context.getString(R.string.status_connecting)
    ConnState.LIVE -> context.getString(R.string.status_live)
    ConnState.RECONNECTING ->
        if (attempt > 0) context.getString(R.string.status_reconnecting_attempt, attempt)
        else context.getString(R.string.status_reconnecting)
    ConnState.NO_NETWORK -> context.getString(R.string.status_no_network)
    // Tylko pierwsza litera mała („co 5 minut”, „alle 5 Minuten” – niemieckie rzeczowniki zostają wielką).
    ConnState.POLLING -> context.getString(
        R.string.status_polling,
        context.getString(Prefs(context).checkInterval.label).replaceFirstChar { it.lowercase(context.appLocale()) },
    )
}

/** Cena BTC prosto z pary giełdowej (np. BTC/EUR), bez przeliczania. */
data class DirectPrice(val value: Double, val at: Long, val source: PriceSource)

/**
 * Cena do pokazania w danej walucie.
 * [direct] = prosto z giełdy (USD z BTC/USDT, EUR z BTC/EUR…); false = przeliczona z USD po kursie NBP.
 */
data class DisplayPrice(val value: Double, val direct: Boolean, val source: PriceSource, val at: Long)

/** Najstarsza cena z pary waluty, jakiej jeszcze używamy, licząc od ostatniej ceny w USD. */
private const val DIRECT_MAX_LAG_MS = 15 * 60_000L

/**
 * Waluty z parą na Binance (EUR, JPY, MXN, BRL, TRY, ARS): cena prosto z pary, a gdy jej brak
 * albo jest dużo starsza od ceny w USD – przez kurs NBP (poza ARS).
 * Pozostałe (PLN, GBP, CHF, CNY, CAD, AUD, CZK): zawsze z ceny w USD przez kurs NBP.
 */
fun PriceState.Snapshot.priceIn(currency: String, fx: NbpRates.Rates?): DisplayPrice? {
    val info = Currencies.of(currency) ?: return null
    val usd = priceUsd
    val usdAt = updatedAt
    val usdSource = source
    if (currency == "usd") {
        return if (usd != null && usdAt != null && usdSource != null) {
            DisplayPrice(usd, direct = true, source = usdSource, at = usdAt)
        } else null
    }
    val d = direct[currency]
    if (d != null && (usdAt == null || usdAt - d.at <= DIRECT_MAX_LAG_MS)) {
        return DisplayPrice(d.value, direct = true, source = d.source, at = d.at)
    }
    if (info.binanceSymbol != null && !info.nbpFallback) return null
    if (usd == null || usdAt == null || usdSource == null) return null
    return NbpRates.convert(usd, currency, fx)?.let {
        DisplayPrice(it, direct = false, source = usdSource, at = usdAt)
    }
}

/** Stan współdzielony między usługą, alarmami a ekranem (w obrębie procesu aplikacji). */
object PriceState {
    data class Snapshot(
        /** Ostatnia cena BTC w USD (para BTC/USDT na Binance) – podstawa przeliczeń przez NBP. */
        val priceUsd: Double? = null,
        val updatedAt: Long? = null,
        val source: PriceSource? = null,
        /** Ostatnie ceny z par giełdowych (klucz: kod waluty, np. "eur", "jpy"). */
        val direct: Map<String, DirectPrice> = emptyMap(),
        /** Cena w zapisanej walucie [currency] (powiadomienie i alerty). */
        val price: Double? = null,
        val currency: String = "usd",
        val status: LiveStatus = LiveStatus(ConnState.STOPPED),
        val error: String? = null,
        val monitoring: Boolean = false,
        val nextCheckAt: Long = 0L,
        /** Ostatnie nieudane sprawdzenie w trybie okresowym; 0 – ostatnie się udało. */
        val failedAt: Long = 0L,
        val fx: NbpRates.Rates? = null,
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state

    @Volatile
    private var restored = false

    /** Po uruchomieniu procesu wczytuje ostatnio zapisany stan (np. cenę z ostatniego sprawdzenia). */
    fun restore(context: Context) {
        if (restored) return
        restored = true
        val p = Prefs(context)
        _state.update {
            it.copy(
                priceUsd = it.priceUsd ?: p.lastPriceUsd,
                updatedAt = it.updatedAt ?: p.lastUpdatedAt.takeIf { at -> at > 0 },
                source = it.source ?: p.lastSource,
                direct = it.direct.ifEmpty { p.lastDirect },
                price = it.price ?: p.lastPrice?.takeIf { p.lastPriceCurrency == p.currency },
                currency = p.currency,
                monitoring = p.monitoring,
                nextCheckAt = p.nextCheckAt,
                failedAt = p.failures.failedAt,
                fx = it.fx ?: NbpRates.current(context),
                status = when {
                    it.status.state != ConnState.STOPPED -> it.status
                    !p.monitoring -> LiveStatus(ConnState.STOPPED)
                    p.checkInterval.isLive -> LiveStatus(ConnState.CONNECTING)
                    else -> LiveStatus(ConnState.POLLING)
                },
            )
        }
    }

    /** Zapisuje nowe ceny (w USD i/lub z par giełdowych, z jednego źródła) i zwraca nowy stan. */
    fun applyQuote(quote: PriceSources.Quote, fx: NbpRates.Rates?): Snapshot = _state.updateAndGet {
        val now = System.currentTimeMillis()
        it.copy(
            priceUsd = quote.usd ?: it.priceUsd,
            updatedAt = if (quote.usd != null) now else it.updatedAt,
            source = if (quote.usd != null) quote.source else it.source,
            direct = if (quote.direct.isEmpty()) it.direct
            else it.direct + quote.direct.mapValues { (_, value) -> DirectPrice(value, now, quote.source) },
            fx = fx ?: it.fx,
        )
    }

    /** Cena w zapisanej walucie (dla powiadomienia i alertów). */
    fun setPrice(price: Double?, currency: String, error: String?): Snapshot = _state.updateAndGet {
        it.copy(price = price, currency = currency, error = error)
    }

    /** Po zapisaniu innej waluty: cena w nowej walucie od razu, z ostatnich cen. */
    fun onCurrencyChanged(currency: String) = _state.update { s ->
        if (s.currency == currency) s
        else s.copy(currency = currency, price = s.priceIn(currency, s.fx)?.value, error = null)
    }

    fun setStatus(status: LiveStatus) = _state.update { it.copy(status = status) }

    fun setError(message: String) = _state.update { it.copy(error = message) }

    fun setMonitoring(monitoring: Boolean) = _state.update { it.copy(monitoring = monitoring) }

    fun setNextCheck(at: Long) = _state.update { it.copy(nextCheckAt = at) }

    fun setFailedAt(at: Long) = _state.update { it.copy(failedAt = at) }

    fun setFx(fx: NbpRates.Rates?) = _state.update { it.copy(fx = fx ?: it.fx) }
}
