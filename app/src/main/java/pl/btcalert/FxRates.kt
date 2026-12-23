package pl.btcalert

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * ECB reference rates for converting the BTC price from USD to other currencies.
 *
 * The ECB publishes its rates around 16:00 CET on TARGET working days (not on 1 January, Good Friday,
 * Easter Monday, 1 May, 25 and 26 December), so before 16:00 and on days off the newest rates are those
 * of the previous working day. The app asks for them once a working day, at the first check after 16:00
 * Frankfurt time, and again only while that day's rates have not come ([isDue]). It remembers the last ones,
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
        /** Dates of the rates older than [date]: of currencies the ECB did not quote that day. Normally none. */
        val older: Map<String, String> = emptyMap(),
    ) {
        /** Still the NBP rates of version 1.1.14 or older: no ECB rates have come since the update. */
        val isNbp: Boolean get() = fetchedAt == 0L

        /** Date of the rate of [currency]. */
        fun dateOf(currency: String): String = older[currency.uppercase(Locale.ROOT)] ?: date
    }

    /** Currencies with an ECB rate: USD and every app currency converted from it, except EUR – the base (and ARS). */
    private val codes: List<String> =
        listOf("USD") + Currencies.all.filter { it.needsFx && it.code != "eur" }.map { it.upper }

    /**
     * The newest rates in one small file meant for programs. Not the ECB data API (data-api.ecb.europa.eu) with the
     * same rates: on 19.12.2026 it mostly needed 3 to over 50 s, and every check waits for the rates first.
     */
    private const val LATEST_URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
    private const val TAG = "FxRates"

    /** Frankfurt time, where the ECB publishes its rates (the same zone as ChartMath.FRANKFURT). */
    private val FRANKFURT: ZoneId = ZoneId.of("Europe/Berlin")
    /** About when the ECB publishes the day's rates, and until when without them it is most likely only late. */
    private val PUBLISHED: LocalTime = LocalTime.of(16, 0)
    private val LATE: LocalTime = LocalTime.of(17, 0)
    /** Again after 5 minutes without any answer, or until 17:00 without the day's rates; from 17:00 after an hour. */
    private const val SOON_MS = 5 * 60 * 1000L
    private const val HOUR_MS = 60 * 60 * 1000L

    /** A day or a rate in an ECB file, see [parse]. */
    private val CUBE = Regex("""time=['"](\d{4}-\d{2}-\d{2})['"]|currency=['"]([A-Z]{3})['"]\s+rate=['"]([\d.]+)['"]""")

    @Volatile
    private var cached: Rates? = null
    private val mutex = Mutex()

    /** One rate from an ECB file: on [day] 1 EUR was worth [perEur] units of [code]. */
    data class DayRate(val code: String, val day: String, val perEur: Double)

    fun current(context: Context): Rates? =
        cached ?: Prefs(context).fxRates?.also { cached = it }

    /**
     * Fetches new rates when a question is due ([isDue]). On error returns the old ones (or null).
     * [now] – the time of the check, given only by tests.
     */
    suspend fun refreshIfStale(context: Context, now: Long = System.currentTimeMillis()): Rates? = mutex.withLock {
        val old = current(context)
        if (old != null && !isDue(old, now)) {
            return@withLock old
        }
        try {
            val fresh = merge(old, fetchLatest(now = now))
            cached = fresh
            Prefs(context).fxRates = fresh
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Visible in logcat (adb): without it a rate that stopped refreshing would go unnoticed.
            Log.w(TAG, "ECB rates not refreshed, keeping the rates of ${old?.date}", e)
            old?.copy(triedAt = now)?.also { cached = it }
        }
    }

    /**
     * Whether to ask the ECB at [now] (since 1.2.6; up to 1.2.5 once an hour, so the day's rates could come only at
     * about 17:00, and the other questions brought nothing new). The ECB publishes once a working day, at about 16:00
     * Frankfurt time, so:
     *  1. no answer since the last such 16:00 – the first check asks, also when the phone was off then; while the ECB
     *     does not answer, again every 5 minutes, also after midnight,
     *  2. an answer since then, but without that day's rates – the ECB late, or a TARGET holiday: again every
     *     5 minutes until 17:00, then every hour, until midnight (not over a whole weekend after a holiday),
     *  3. otherwise nothing until 16:00 of the next working day – usually one question a day.
     * An unreadable date, or one still to come (the phone's clock set back), waits for the next working day as well.
     * An answer or an attempt still to come does not count (since 1.2.10): the rates fetched while the phone's date was
     * ahead by mistake stopped all the questions until that day.
     */
    fun isDue(rates: Rates, now: Long): Boolean = isDue(rates.date, rates.fetchedAt, now, rates.triedAt)

    /**
     * [isDue] for rates of [date] fetched at [fetchedAt], the last attempt at [triedAt]. Also for the file with the
     * ECB history behind the chart (HistorySources), which remembers no failed attempts.
     */
    fun isDue(date: String, fetchedAt: Long, now: Long, triedAt: Long = fetchedAt): Boolean {
        val published = lastPublication(now)
        val sinceTried = if (triedAt > now) Long.MAX_VALUE else now - triedAt
        if (fetchedAt !in published.toInstant().toEpochMilli()..now) return sinceTried >= SOON_MS
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return false
        if (day >= published.toLocalDate()) return false
        val frankfurt = Instant.ofEpochMilli(now).atZone(FRANKFURT)
        if (frankfurt.toLocalDate() != published.toLocalDate()) return false
        return sinceTried >= if (frankfurt.toLocalTime() < LATE) SOON_MS else HOUR_MS
    }

    /** The last moment by [now] when the ECB could have published new rates: 16:00 Frankfurt time of a working day. */
    private fun lastPublication(now: Long): ZonedDateTime {
        val frankfurt = Instant.ofEpochMilli(now).atZone(FRANKFURT)
        var day = if (frankfurt.toLocalTime() >= PUBLISHED) frankfurt.toLocalDate() else frankfurt.toLocalDate().minusDays(1)
        while (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) day = day.minusDays(1)
        return day.atTime(PUBLISHED).atZone(FRANKFURT)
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
        val date = newest.values.maxOf { it.day }
        val older = newest.values.filter { it.day != date }.associate { it.code to it.day }
        return Rates(newest.mapValues { it.value.perEur }, date, fetchedAt, older = older)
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

    /** New rates over the remembered ones: a currency missing from the answer keeps its previous rate and its date. */
    fun merge(old: Rates?, fresh: Rates): Rates {
        if (old == null) return fresh
        val kept = old.perEur - fresh.perEur.keys
        return fresh.copy(perEur = kept + fresh.perEur, older = kept.mapValues { old.dateOf(it.key) } + fresh.older)
    }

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
     * Whether the rate of [currency] is outdated: the last attempt to refresh it failed or brought the same one, and
     * it was already older than a week. This never happens while the ECB answers (its longest break, at Easter or
     * Christmas, is 5 days). Rates remembered from long ago do not count until the app tries to refresh them.
     * Prices are still converted with outdated rates, the price card only says so. An unreadable date or one
     * in the future does not count.
     */
    fun isStale(rates: Rates, currency: String): Boolean {
        val date = runCatching { LocalDate.parse(rates.dateOf(currency)) }.getOrNull() ?: return false
        val tried = Instant.ofEpochMilli(rates.triedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        return ChronoUnit.DAYS.between(date, tried) > 7
    }
}
