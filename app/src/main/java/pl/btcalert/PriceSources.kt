package pl.btcalert

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** Skąd pochodzi cena: dostawca i sposób pobrania (WebSocket / REST). */
enum class PriceSource(val provider: String, val channel: String?) {
    BINANCE_WS("Binance", "WebSocket"),
    BINANCE_REST("Binance", "REST"),
    COINGECKO("CoinGecko", null);

    /** "Binance WebSocket", "Binance REST", "CoinGecko". */
    val label: String get() = if (channel == null) provider else "$provider $channel"

    /** Para, z której pochodzi cena w USD: Binance nie ma BTC/USD, tylko BTC/USDT. */
    val usdPair: String get() = if (this == COINGECKO) "BTC/USD" else "BTC/USDT"

    companion object {
        fun fromStored(value: String?): PriceSource? = value?.let { v ->
            entries.firstOrNull { it.name == v } ?: when {
                // Zapis z wcześniejszych wersji testowych ("Binance WebSocket" itp.).
                v.contains("WebSocket") -> BINANCE_WS
                v.contains("REST") -> BINANCE_REST
                v.contains("CoinGecko") -> COINGECKO
                else -> null
            }
        }
    }
}

/**
 * Jednorazowe pobranie ceny BTC przez REST – w USD (para BTC/USDT) i prosto z par Binance
 * dla walut, które je mają (BTC/EUR, BTC/JPY…). Używane w trybie okresowym, przy odświeżaniu
 * i jako zapas, gdy WebSocket jest rozłączony.
 *
 * Kolejność: Binance (wszystkie pary jednym zapytaniem) → serwer Binance tylko z danymi
 * rynkowymi → sama para BTC/USDT → CoinGecko.
 */
object PriceSources {

    /** Cena w USD oraz ceny prosto z par giełdowych (klucz: kod waluty, np. "eur"). */
    data class Quote(val usd: Double?, val direct: Map<String, Double>, val source: PriceSource)

    private val binanceHosts = listOf("https://api.binance.com", "https://data-api.binance.vision")

    /** @param currencies waluty, dla których potrzebna jest cena prosto z giełdy (USD jest zawsze). */
    suspend fun fetchRest(currencies: Collection<String>): Quote {
        val extra = currencies.distinct().mapNotNull { Currencies.of(it) }
            .filter { it.code != "usd" && it.binanceSymbol != null }
        var lastError: Exception? = null

        if (extra.isNotEmpty()) {
            val symbols = listOf("BTCUSDT") + extra.mapNotNull { it.binanceSymbol }
            val param = URLEncoder.encode(symbols.joinToString(",", "[", "]") { "\"$it\"" }, "UTF-8")
            for (host in binanceHosts) {
                try {
                    return parseBinanceList(Http.get("$host/api/v3/ticker/price?symbols=$param"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        // Gdy któraś para jest chwilowo niedostępna, zapytanie o wiele par zwraca błąd –
        // wtedy przynajmniej cena w USD (reszta zostanie przeliczona przez kurs NBP).
        for (host in binanceHosts) {
            try {
                val price = JSONObject(Http.get("$host/api/v3/ticker/price?symbol=BTCUSDT")).getString("price").toDouble()
                return Quote(usd = price, direct = emptyMap(), source = PriceSource.BINANCE_REST)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        try {
            val codes = (listOf("usd") + extra.map { it.code }).joinToString(",")
            val bitcoin = JSONObject(
                Http.get("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=$codes")
            ).getJSONObject("bitcoin")
            val direct = extra.mapNotNull { c ->
                bitcoin.optDouble(c.code).takeUnless { it.isNaN() }?.let { c.code to it }
            }.toMap()
            return Quote(usd = bitcoin.getDouble("usd"), direct = direct, source = PriceSource.COINGECKO)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
        }
        throw lastError ?: IOException("No price source available")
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
