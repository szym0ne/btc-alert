package pl.btcalert

/**
 * Reference data for the exchange-rate tests: real answers of the ECB and NBP servers from 18.12.2026,
 * saved byte for byte in `src/test/resources/fx` (`.gitattributes` marks them `-text`, so Git never changes them).
 *
 * - [ECB_XML] – the file at [ECB_DAILY_URL],
 * - [NBP_TABLE] – NBP table 246/A/NBP/2026, the kind of data version 1.1.14 converts with.
 */
object RatesFixtures {
    const val DATE = "2026-12-18"
    const val ECB_XML = "ecb-daily-2026-12-18.xml"
    const val NBP_TABLE = "nbp-table-a-2026-12-18.json"

    /** The newest reference rates of the ECB, one small file. */
    const val ECB_DAILY_URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"

    /** BTC/USDT price on Binance on 18.12.2026 – the price the tests convert. */
    const val BTC_USD = 45_589.64

    /** NBP table of 18.12.2026: how much 1 unit of a currency costs in PLN (checked against [NBP_TABLE]). */
    val NBP_MIDS: Map<String, Double> = mapOf(
        "USD" to 4.1458, "EUR" to 4.4470, "JPY" to 0.025673, "GBP" to 5.3045,
        "CHF" to 4.7825, "CNY" to 0.6184, "CAD" to 2.8721, "AUD" to 2.6819,
        "MXN" to 0.2080, "BRL" to 0.7317, "CZK" to 0.1815, "TRY" to 0.0806,
    )

    /** ECB reference rates of 18.12.2026: units of a currency per 1 EUR (checked against [ECB_XML]). */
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
