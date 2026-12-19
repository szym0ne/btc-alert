package pl.btcalert

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * ECB reference rates for converting the BTC price from USD to other currencies.
 *
 * The ECB publishes its rates around 16:00 CET on TARGET working days (not on 1 January, Good Friday,
 * Easter Monday, 1 May, 25 and 26 December), so before 16:00 and on days off the newest rates are those
 * of the previous working day. The app refreshes them at most once an hour and remembers the last ones,
 * so a temporary ECB outage does not block alerts.
 */
object FxRates {

    data class Rates(
        /** How many units of a currency 1 EUR is worth, e.g. "USD" → 1.0704, "PLN" → 4.4383, "JPY" → 172.87. */
        val perEur: Map<String, Double>,
        /** Date of the rates (YYYY-MM-DD) – the newest one in the ECB answer. */
        val date: String,
        /** When the rates were fetched (System.currentTimeMillis); 0 – moved from the NBP rates of an older version. */
        val fetchedAt: Long,
        /** Last attempt to refresh these rates, also a failed one (that only in memory, not in [Prefs]). */
        val triedAt: Long = fetchedAt,
    )

    /** Currencies with an ECB rate: USD and every app currency converted from it, except EUR – the base (and ARS). */
    private val codes: List<String> =
        listOf("USD") + Currencies.all.filter { it.needsFx && it.code != "eur" }.map { it.upper }

    /**
     * The newest rates in one small file meant for programs. Not the ECB data API (data-api.ecb.europa.eu) with the
     * same rates: on 19.12.2026 it mostly needed 3 to over 50 s, and every check waits for the rates first.
     */
    private const val LATEST_URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
    private const val MAX_AGE_MS = 60 * 60 * 1000L
    private const val TAG = "FxRates"

    /** A day or a rate in an ECB file, see [parse]. */
    private val CUBE = Regex("""time=['"](\d{4}-\d{2}-\d{2})['"]|currency=['"]([A-Z]{3})['"]\s+rate=['"]([\d.]+)['"]""")

    @Volatile
    private var cached: Rates? = null
    private val mutex = Mutex()

    /** One rate from an ECB file: on [day] 1 EUR was worth [perEur] units of [code]. */
    data class DayRate(val code: String, val day: String, val perEur: Double)

    fun current(context: Context): Rates? =
        cached ?: Prefs(context).fxRates?.also { cached = it }

    /** Fetches new rates if the remembered ones are older than an hour. On error returns the old ones (or null). */
    suspend fun refreshIfStale(context: Context): Rates? = mutex.withLock {
        val old = current(context)
        if (old != null && System.currentTimeMillis() - old.fetchedAt < MAX_AGE_MS) {
            return@withLock old
        }
        try {
            val fresh = merge(old, fetchLatest())
            cached = fresh
            Prefs(context).fxRates = fresh
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Visible in logcat (adb): without it a rate that stopped refreshing would go unnoticed.
            Log.w(TAG, "ECB rates not refreshed, keeping the rates of ${old?.date}", e)
            old?.copy(triedAt = System.currentTimeMillis())?.also { cached = it }
        }
    }

    /** Asks the ECB for the newest rates. [get] – the HTTP call (url, Accept header), replaced in tests. */
    suspend fun fetchLatest(
        get: suspend (url: String, accept: String) -> String = { url, accept -> Http.get(url, accept) },
        now: Long = System.currentTimeMillis(),
    ): Rates = parseLatest(get(LATEST_URL, "text/xml"), now)

    /**
     * The newest rate of every currency in an ECB file.
     * @throws IllegalArgumentException when there is no valid USD rate – a wrong answer must not pass for new rates.
     */
    fun parseLatest(text: String, fetchedAt: Long): Rates {
        val newest = HashMap<String, DayRate>()
        for (rate in parse(text)) {
            val known = newest[rate.code]
            if (known == null || rate.day >= known.day) newest[rate.code] = rate
        }
        require("USD" in newest) { "No USD rate in the ECB answer" }
        return Rates(newest.mapValues { it.value.perEur }, newest.values.maxOf { it.day }, fetchedAt)
    }

    /** Rates from an ECB file: `<Cube time='2026-12-18'><Cube currency='USD' rate='1.0704'/>…</Cube>`. */
    private fun parse(xml: String): List<DayRate> {
        val rates = mutableListOf<DayRate>()
        var day: String? = null
        for (cube in CUBE.findAll(xml)) {
            val (time, code, rate) = cube.destructured
            if (time.isNotEmpty()) day = time
            val perEur = rate.toDoubleOrNull() ?: continue
            if (day != null && code in codes && perEur > 0) rates += DayRate(code, day, perEur)
        }
        return rates
    }

    /** New rates over the remembered ones: a currency missing from the answer keeps its previous rate. */
    fun merge(old: Rates?, fresh: Rates): Rates =
        if (old == null) fresh else fresh.copy(perEur = old.perEur + fresh.perEur)

    /**
     * NBP rates saved by version 1.1.14 or older ([mids]: how much 1 unit of a currency costs in PLN) in the
     * ECB form: X per EUR = EUR/PLN ÷ X/PLN, and PLN per EUR = EUR/PLN. Prices come out exactly as the older
     * version showed them. fetchedAt = 0, so the first check fetches ECB rates. Null without USD or EUR.
     */
    fun fromNbp(mids: Map<String, Double>, date: String): Rates? {
        fun valid(rate: Double?) = rate?.takeIf { it.isFinite() && it > 0 }
        val eurPln = valid(mids["EUR"]) ?: return null
        if (valid(mids["USD"]) == null) return null
        val perEur = buildMap {
            for (code in codes) {
                val pln = if (code == "PLN") 1.0 else valid(mids[code]) ?: continue
                put(code, eurPln / pln)
            }
        }
        return Rates(perEur, date, fetchedAt = 0L)
    }

    /**
     * Converts a price from USD through EUR: USD price ÷ (USD per 1 EUR) × (currency per 1 EUR).
     * Returns null when there is no rate for that currency.
     */
    fun convert(usd: Double, currency: String, rates: Rates?): Double? {
        if (currency == "usd") return usd
        val r = rates ?: return null
        val usdPerEur = r.perEur["USD"] ?: return null
        val perEur = if (currency == "eur") 1.0 else r.perEur[currency.uppercase(Locale.ROOT)] ?: return null
        return usd / usdPerEur * perEur
    }

    /** How many units of the currency 1 USD is worth by the ECB rates, e.g. 4.1464 PLN or 0.9342 EUR. */
    fun usdRate(currency: String, rates: Rates?): Double? = convert(1.0, currency, rates)

    /**
     * Whether the rates are outdated: the last attempt to refresh them failed or brought the same ones, and they
     * were already older than a week. This never happens while the ECB answers (its longest break, at Easter or
     * Christmas, is 5 days). Rates remembered from long ago do not count until the app tries to refresh them.
     * Prices are still converted with outdated rates, the price card only says so. An unreadable date or one
     * in the future does not count.
     */
    fun isStale(rates: Rates): Boolean {
        val date = runCatching { LocalDate.parse(rates.date) }.getOrNull() ?: return false
        val tried = Instant.ofEpochMilli(rates.triedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        return ChronoUnit.DAYS.between(date, tried) > 7
    }
}
