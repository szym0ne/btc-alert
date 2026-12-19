package pl.btcalert

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.net.UnknownHostException

/** Where the price comes from: the provider and the way it was fetched (WebSocket / REST). */
enum class PriceSource(val provider: String, val channel: String?) {
    BINANCE_WS("Binance", "WebSocket"),
    BINANCE_REST("Binance", "REST"),
    COINGECKO("CoinGecko", null);

    /** "Binance WebSocket", "Binance REST", "CoinGecko". */
    val label: String get() = if (channel == null) provider else "$provider $channel"

    /** Pair the USD price comes from: Binance has no BTC/USD, only BTC/USDT. */
    val usdPair: String get() = if (this == COINGECKO) "BTC/USD" else "BTC/USDT"

    companion object {
        fun fromStored(value: String?): PriceSource? = value?.let { v ->
            entries.firstOrNull { it.name == v } ?: when {
                // Saved by earlier test versions ("Binance WebSocket" etc.).
                v.contains("WebSocket") -> BINANCE_WS
                v.contains("REST") -> BINANCE_REST
                v.contains("CoinGecko") -> COINGECKO
                else -> null
            }
        }
    }
}

/**
 * No price source could even be resolved – the phone has no internet (e.g. airplane mode). The screen then
 * says so plainly instead of the system text about the last source tried ([PriceSources.failure], since 1.1.14).
 */
class NoInternetException(cause: Throwable) : IOException("No internet", cause)

/**
 * One-off BTC price fetch through REST – in USD (BTC/USDT pair) and straight from Binance pairs
 * for currencies that have them (BTC/EUR, BTC/JPY…). Used in periodic mode, on refresh
 * and as a backup when the WebSocket is down.
 *
 * Order: Binance (all pairs in one request) → Binance's market-data-only
 * server → just the BTC/USDT pair → CoinGecko (not for ARS).
 */
object PriceSources {

    /** Price in USD and prices straight from exchange pairs (key: currency code, e.g. "eur"). */
    data class Quote(val usd: Double?, val direct: Map<String, Double>, val source: PriceSource)

    internal val binanceHosts = listOf("https://api.binance.com", "https://data-api.binance.vision")

    /**
     * @param currencies currencies that need a price straight from the exchange (USD is always included).
     * @param get the HTTP call, replaced in tests.
     */
    suspend fun fetchRest(currencies: Collection<String>, get: suspend (url: String) -> String = { Http.get(it) }): Quote {
        val extra = currencies.distinct().mapNotNull { Currencies.of(it) }
            .filter { it.code != "usd" && it.binanceSymbol != null }
        val errors = mutableListOf<Exception>()

        if (extra.isNotEmpty()) {
            val symbols = listOf("BTCUSDT") + extra.mapNotNull { it.binanceSymbol }
            val param = URLEncoder.encode(symbols.joinToString(",", "[", "]") { "\"$it\"" }, "UTF-8")
            for (host in binanceHosts) {
                try {
                    return parseBinanceList(get("$host/api/v3/ticker/price?symbols=$param"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors += e
                }
            }
        }
        // If some pair is temporarily unavailable, a request for many pairs returns an error –
        // then at least the USD price (the rest is converted at the ECB rate).
        for (host in binanceHosts) {
            try {
                val price = JSONObject(get("$host/api/v3/ticker/price?symbol=BTCUSDT")).getString("price").toDouble()
                return Quote(usd = price, direct = emptyMap(), source = PriceSource.BINANCE_REST)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += e
            }
        }
        try {
            // No pesos from CoinGecko: it converts them at a different rate – on 19.12.2026 its price was 7% below
            // BTC/ARS on Binance, enough for a false alert. Better an error than a wrong price.
            val others = extra.filter { it.fxFallback }
            val codes = (listOf("usd") + others.map { it.code }).joinToString(",")
            val bitcoin = JSONObject(
                get("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=$codes")
            ).getJSONObject("bitcoin")
            val direct = others.mapNotNull { c ->
                bitcoin.optDouble(c.code).takeUnless { it.isNaN() }?.let { c.code to it }
            }.toMap()
            return Quote(usd = bitcoin.getDouble("usd"), direct = direct, source = PriceSource.COINGECKO)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors += e
        }
        throw failure(errors)
    }

    /**
     * The error after every source failed. None of them resolved ([UnknownHostException] each time):
     * [NoInternetException]. Until 1.1.13 the screen showed the English system text about the last source only,
     * e.g. `Unable to resolve host "api.coingecko.com"`, although both Binance servers failed the same way.
     * Any other error as it is – e.g. "HTTP 451" when Binance answered but refused.
     */
    internal fun failure(errors: List<Exception>): Exception = when {
        errors.isEmpty() -> IOException("No price source available")
        errors.all { it is UnknownHostException } -> NoInternetException(errors.last())
        else -> errors.last()
    }

    /** [{"symbol":"BTCUSDT","price":"60145.36"},{"symbol":"BTCJPY","price":"9649799.00"}] */
    private fun parseBinanceList(body: String): Quote {
        val list = JSONArray(body)
        var usd: Double? = null
        val direct = mutableMapOf<String, Double>()
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val symbol = item.getString("symbol")
            val price = item.getString("price").toDouble()
            if (symbol == "BTCUSDT") usd = price else Currencies.bySymbol(symbol)?.let { direct[it.code] = price }
        }
        return Quote(usd = usd ?: throw IOException("BTCUSDT missing"), direct = direct, source = PriceSource.BINANCE_REST)
    }
}
