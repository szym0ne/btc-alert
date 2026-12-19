package pl.btcalert

import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Reference data for the chart tests: real answers of Binance, the ECB and CoinGecko from 19.12.2026, saved
 * byte for byte in `src/test/resources/chart` (the gap in candles is from 2018: Binance was down for 34 hours).
 */
object ChartFixtures {
    const val YEAR_USD = "binance-btcusdt-1d-2026-12-19.json"
    const val ALL_ARS = "binance-btcars-1w-2026-12-19.json"
    const val GAP_2018 = "binance-btcusdt-30m-2018-02-gap.json"
    const val SUSPENDED_GBP = "binance-btcgbp-5m-suspended.json"
    const val ERROR = "binance-error-symbol.json"
    const val COINGECKO_24H = "coingecko-24h-2026-12-19.json"

    /** The ECB history file, unpacked and cut off at 20.12.2024 – the real one goes back to 1999. */
    const val ECB_HISTORY = "ecb-hist-2026-12-18.csv"

    /** When the answers were fetched; the last candle of [YEAR_USD] was still open then. */
    val NOW: Long = at("2026-12-19T11:54:58Z")

    val WARSAW: ZoneId = ZoneId.of("Europe/Warsaw")

    fun at(instant: String): Long = Instant.parse(instant).toEpochMilli()

    /** Contents of a saved answer, exactly as the server sent it. */
    fun text(name: String): String {
        val stream = ChartFixtures::class.java.getResourceAsStream("/chart/$name")
            ?: error("Missing test file src/test/resources/chart/$name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** [csv] packed like the file on the ECB server. */
    fun zip(csv: String = text(ECB_HISTORY)): ByteArray {
        val packed = ByteArrayOutputStream()
        ZipOutputStream(packed).use {
            it.putNextEntry(ZipEntry("eurofxref-hist.csv"))
            it.write(csv.toByteArray())
        }
        return packed.toByteArray()
    }

    /** Rates of USD and PLN since January 2025. */
    fun ecbRates(): List<FxRates.DayRate> = ChartMath.readEcbHistory(zip().inputStream(), "pln", LocalDate.of(2025, 1, 1))
}
