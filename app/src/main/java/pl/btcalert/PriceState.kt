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
    ConnState.POLLING -> context.getString(
        R.string.status_polling,
        context.getString(Prefs(context).checkInterval.label).lowercase(context.appLocale()),
    )
}

/**
 * Cena do pokazania w danej walucie.
 * [direct] = prosto z giełdy (USD z BTC/USDT, EUR z BTC/EUR); false = przeliczona z USD po kursie NBP.
 */
data class DisplayPrice(val value: Double, val direct: Boolean, val source: PriceSource, val at: Long)

/** Najstarsza cena BTC/EUR, jakiej jeszcze używamy, licząc od ostatniej ceny w USD. */
private const val EUR_MAX_LAG_MS = 5 * 60_000L

/**
 * EUR: prosto z pary BTC/EUR, a gdy jej brak (albo jest dużo starsza od ceny w USD) – przez kurs NBP.
 * PLN: zawsze z ceny w USD przez kurs NBP.
 */
fun PriceState.Snapshot.priceIn(currency: String, fx: NbpRates.Rates?): DisplayPrice? {
    val usd = priceUsd
    val usdAt = updatedAt
    val usdSource = source
    val eur = priceEur
    val eurAt = eurUpdatedAt
    val eurSrc = eurSource
    if (currency == "eur" && eur != null && eurAt != null && eurSrc != null &&
        (usdAt == null || usdAt - eurAt <= EUR_MAX_LAG_MS)
    ) {
        return DisplayPrice(eur, direct = true, source = eurSrc, at = eurAt)
    }
    if (usd == null || usdAt == null || usdSource == null) return null
    return when (currency) {
        "usd" -> DisplayPrice(usd, direct = true, source = usdSource, at = usdAt)
        "pln", "eur" -> NbpRates.convert(usd, currency, fx)?.let {
            DisplayPrice(it, direct = false, source = usdSource, at = usdAt)
        }
        else -> null
    }
}

/** Stan współdzielony między usługą, alarmami a ekranem (w obrębie procesu aplikacji). */
object PriceState {
    data class Snapshot(
        /** Ostatnia cena BTC w USD (para BTC/USDT na Binance) – podstawa przeliczeń przez NBP. */
        val priceUsd: Double? = null,
        val updatedAt: Long? = null,
        val source: PriceSource? = null,
        /** Ostatnia cena z pary BTC/EUR (bez przeliczania). */
        val priceEur: Double? = null,
        val eurUpdatedAt: Long? = null,
        val eurSource: PriceSource? = null,
        /** Cena w zapisanej walucie [currency] (powiadomienie i alerty). */
        val price: Double? = null,
        val currency: String = "usd",
        val status: LiveStatus = LiveStatus(ConnState.STOPPED),
        val error: String? = null,
        val monitoring: Boolean = false,
        val nextCheckAt: Long = 0L,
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
                priceEur = it.priceEur ?: p.lastPriceEur,
                eurUpdatedAt = it.eurUpdatedAt ?: p.lastEurUpdatedAt.takeIf { at -> at > 0 },
                eurSource = it.eurSource ?: p.lastEurSource,
                price = it.price ?: p.lastPrice?.takeIf { p.lastPriceCurrency == p.currency },
                currency = p.currency,
                monitoring = p.monitoring,
                nextCheckAt = p.nextCheckAt,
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

    /** Zapisuje nową cenę w USD i/lub EUR (z jednego źródła) i zwraca nowy stan. */
    fun applyQuote(quote: PriceSources.Quote, fx: NbpRates.Rates?): Snapshot = _state.updateAndGet {
        val now = System.currentTimeMillis()
        it.copy(
            priceUsd = quote.usd ?: it.priceUsd,
            updatedAt = if (quote.usd != null) now else it.updatedAt,
            source = if (quote.usd != null) quote.source else it.source,
            priceEur = quote.eur ?: it.priceEur,
            eurUpdatedAt = if (quote.eur != null) now else it.eurUpdatedAt,
            eurSource = if (quote.eur != null) quote.source else it.eurSource,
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

    fun setFx(fx: NbpRates.Rates?) = _state.update { it.copy(fx = fx ?: it.fx) }
}
