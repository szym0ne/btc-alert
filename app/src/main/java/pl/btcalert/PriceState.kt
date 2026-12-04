package pl.btcalert

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/** Connection / checking state shown in the app and in the notification. */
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
    // Only the first letter is lowercased ("every 5 minutes", "alle 5 Minuten" – German nouns stay capitalized).
    ConnState.POLLING -> context.getString(
        R.string.status_polling,
        context.getString(Prefs(context).checkInterval.label).replaceFirstChar { it.lowercase(context.appLocale()) },
    )
}

/** BTC price straight from an exchange pair (e.g. BTC/EUR), not converted. */
data class DirectPrice(val value: Double, val at: Long, val source: PriceSource)

/**
 * Price to show in a given currency.
 * [direct] = straight from the exchange (USD from BTC/USDT, EUR from BTC/EUR…); false = converted from USD at the NBP rate.
 */
data class DisplayPrice(val value: Double, val direct: Boolean, val source: PriceSource, val at: Long)

/** The oldest pair price still used, counted from the last USD price. */
private const val DIRECT_MAX_LAG_MS = 15 * 60_000L

/**
 * Currencies with a Binance pair (EUR, JPY, MXN, BRL, TRY, ARS): price straight from the pair, and if it
 * is missing or much older than the USD price – through the NBP rate (except ARS).
 * Others (PLN, GBP, CHF, CNY, CAD, AUD, CZK): always from the USD price at the NBP rate.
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

/** State shared by the service, alarms and the screen (within the app process). */
object PriceState {
    data class Snapshot(
        /** Last BTC price in USD (BTC/USDT pair on Binance) – the basis for NBP conversions. */
        val priceUsd: Double? = null,
        val updatedAt: Long? = null,
        val source: PriceSource? = null,
        /** Last prices from exchange pairs (key: currency code, e.g. "eur", "jpy"). */
        val direct: Map<String, DirectPrice> = emptyMap(),
        /** Price in the saved currency [currency] (notification and alerts). */
        val price: Double? = null,
        val currency: String = "usd",
        val status: LiveStatus = LiveStatus(ConnState.STOPPED),
        val error: String? = null,
        val monitoring: Boolean = false,
        val nextCheckAt: Long = 0L,
        /** Last failed check in periodic mode; 0 – the last one succeeded. */
        val failedAt: Long = 0L,
        val fx: NbpRates.Rates? = null,
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state

    @Volatile
    private var restored = false

    /** After the process starts, loads the last saved state (e.g. the price from the last check). */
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

    /** Stores new prices (in USD and/or from exchange pairs, from one source) and returns the new state. */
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

    /** Price in the saved currency (for the notification and alerts). */
    fun setPrice(price: Double?, currency: String, error: String?): Snapshot = _state.updateAndGet {
        it.copy(price = price, currency = currency, error = error)
    }

    /** After saving another currency: price in the new currency right away, from the last prices. */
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
