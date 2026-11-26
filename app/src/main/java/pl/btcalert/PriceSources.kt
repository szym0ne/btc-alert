package pl.btcalert

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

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
                // Zapis z poprzednich wersji aplikacji ("Binance WebSocket" itp.).
                v.contains("WebSocket") -> BINANCE_WS
                v.contains("REST") -> BINANCE_REST
                v.contains("CoinGecko") -> COINGECKO
                else -> null
            }
        }
    }
}

/**
 * Jednorazowe pobranie ceny BTC przez REST – w USD (para BTC/USDT) i bezpośrednio w EUR (BTC/EUR).
 * Używane w trybie okresowym oraz jako zapas, gdy WebSocket jest rozłączony.
 *
 * Kolejność: Binance (obie pary jednym zapytaniem) → serwer Binance tylko z danymi rynkowymi →
 * Binance tylko BTC/USDT → CoinGecko (USD i EUR).
 */
object PriceSources {

    /** [usd] albo [eur] może być null – np. wiadomość WebSocket dotyczy tylko jednej pary. */
    data class Quote(val usd: Double?, val eur: Double?, val source: PriceSource)

    private const val BOTH_PAIRS = "symbols=%5B%22BTCUSDT%22%2C%22BTCEUR%22%5D" // ["BTCUSDT","BTCEUR"]

    private val binanceBoth = listOf(
        "https://api.binance.com/api/v3/ticker/price?$BOTH_PAIRS",
        "https://data-api.binance.vision/api/v3/ticker/price?$BOTH_PAIRS",
    )
    private val binanceUsdOnly = listOf(
        "https://api.binance.com/api/v3/ticker/price?symbol=BTCUSDT",
        "https://data-api.binance.vision/api/v3/ticker/price?symbol=BTCUSDT",
    )
    private const val COINGECKO =
        "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd,eur"

    suspend fun fetchRest(): Quote {
        var lastError: Exception? = null

        for (url in binanceBoth) {
            try {
                return parseBinanceList(Http.get(url))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        // Gdyby para BTC/EUR była chwilowo niedostępna, całe zapytanie o dwie pary zwraca błąd –
        // wtedy przynajmniej cena w USD (EUR zostanie przeliczone przez kurs NBP).
        for (url in binanceUsdOnly) {
            try {
                val price = JSONObject(Http.get(url)).getString("price").toDouble()
                return Quote(usd = price, eur = null, source = PriceSource.BINANCE_REST)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        try {
            val bitcoin = JSONObject(Http.get(COINGECKO)).getJSONObject("bitcoin")
            return Quote(
                usd = bitcoin.getDouble("usd"),
                eur = bitcoin.optDouble("eur").takeUnless { it.isNaN() },
                source = PriceSource.COINGECKO,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
        }
        throw lastError ?: IOException("No price source available")
    }

    /** [{"symbol":"BTCUSDT","price":"60145.36"},{"symbol":"BTCEUR","price":"54725.20"}] */
    private fun parseBinanceList(body: String): Quote {
        val list = JSONArray(body)
        var usd: Double? = null
        var eur: Double? = null
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            when (item.getString("symbol")) {
                "BTCUSDT" -> usd = item.getString("price").toDouble()
                "BTCEUR" -> eur = item.getString("price").toDouble()
            }
        }
        return Quote(usd = usd ?: throw IOException("BTCUSDT missing"), eur = eur, source = PriceSource.BINANCE_REST)
    }
}
