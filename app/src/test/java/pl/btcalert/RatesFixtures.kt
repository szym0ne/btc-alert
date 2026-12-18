package pl.btcalert

/**
 * Reference data for the exchange-rate tests: real answers of the ECB and NBP servers from 18.12.2026,
 * saved byte for byte in `src/test/resources/fx`. `.gitattributes` marks them `-text`, so Git never
 * changes their line endings – the ECB ends lines with CR LF, and the tests check that the app copes with it.
 *
 * - [ECB_CSV] – the ECB answer to [ECB_LATEST_URL] with `Accept: text/csv`,
 * - [ECB_JSON] – the same request with `Accept: application/json`, the header `Http.get` sent up to 1.1.14:
 *   the ECB then answers SDMX-JSON, even though the URL asks for CSV,
 * - [NBP_TABLE] – NBP table 246/A/NBP/2026, the kind of data version 1.1.14 converts with.
 */
object RatesFixtures {
    const val DATE = "2026-12-18"
    const val ECB_CSV = "ecb-latest-2026-12-18.csv"
    const val ECB_JSON = "ecb-latest-2026-12-18-accept-json.json"
    const val NBP_TABLE = "nbp-table-a-2026-12-18.json"

    /** The app's request for the latest ECB rates: every app currency except EUR (the base) and ARS (no ECB rate). */
    const val ECB_LATEST_URL = "https://data-api.ecb.europa.eu/service/data/EXR/" +
        "D.USD+JPY+GBP+CHF+CNY+CAD+AUD+MXN+BRL+PLN+CZK+TRY.EUR.SP00.A" +
        "?lastNObservations=1&format=csvdata&detail=dataonly"

    /** BTC/USDT price on Binance on 18.12.2026 – the price the tests convert. */
    const val BTC_USD = 45_589.64

    /** NBP table of 18.12.2026: how much 1 unit of a currency costs in PLN (checked against [NBP_TABLE]). */
    val NBP_MIDS: Map<String, Double> = mapOf(
        "USD" to 4.1458, "EUR" to 4.4470, "JPY" to 0.025673, "GBP" to 5.3045,
        "CHF" to 4.7825, "CNY" to 0.6184, "CAD" to 2.8721, "AUD" to 2.6819,
        "MXN" to 0.2080, "BRL" to 0.7317, "CZK" to 0.1815, "TRY" to 0.0806,
    )

    /** ECB reference rates of 18.12.2026: units of a currency per 1 EUR (checked against [ECB_CSV]). */
    val ECB_PER_EUR: Map<String, Double> = mapOf(
        "AUD" to 1.6548, "BRL" to 6.0752, "CAD" to 1.5453, "CHF" to 0.9293,
        "CNY" to 7.1757, "CZK" to 24.5, "GBP" to 0.83648, "JPY" to 172.87,
        "MXN" to 21.3959, "PLN" to 4.4383, "TRY" to 55.0372, "USD" to 1.0704,
    )

    /**
     * What version 1.1.14 – the app that works – shows for [BTC_USD] with [NBP_MIDS]; computed with its code
     * on 18.12.2026 ([NbpBaselineTest]). The ECB code is compared with these numbers.
     */
    val PRICES_1_1_14: Map<String, Double> = mapOf(
        "eur" to 42501.8056019789,
        "jpy" to 7362035.1930822264,
        "gbp" to 35631.1677843341,
        "chf" to 39520.2361760585,
        "cny" to 305636.3672574386,
        "cad" to 65807.4334152711,
        "aud" to 70474.4880539916,
        "mxn" to 908680.4303461539,
        "brl" to 258310.1401011343,
        "pln" to 189005.529512,
        "czk" to 1041352.7796804409,
        "try" to 2344981.7557320097,
    )

    /** Contents of a saved answer, exactly as the server sent it (also the line endings). */
    fun text(name: String): String {
        val stream = RatesFixtures::class.java.getResourceAsStream("/fx/$name")
            ?: error("Missing test file src/test/resources/fx/$name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }
}
